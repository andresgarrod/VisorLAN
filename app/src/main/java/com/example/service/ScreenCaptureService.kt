package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.VisorLanApp
import com.example.capture.ScreenCaptureManager
import com.example.data.CaptureState
import com.example.data.ConnectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground Service de tipo `mediaProjection` que mantiene viva la captura de pantalla
 * cuando la aplicación pasa a segundo plano o el usuario rota el dispositivo.
 *
 * Incluye una notificación persistente con botón directo "Detener".
 */
class ScreenCaptureService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var captureManager: ScreenCaptureManager? = null
    private var isForegroundStarted = false

    private val notificationManager by lazy {
        getSystemService(NotificationManager::class.java)
    }

    private val appContainer by lazy {
        (application as VisorLanApp).container
    }

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        observeStatesForNotification()
        observeResolutionChanges()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Int.MIN_VALUE)
                val resultData = extractResultData(intent)
                if (resultCode == Int.MIN_VALUE || resultData == null) {
                    appContainer.updateCaptureState(
                        CaptureState.Error(getString(R.string.error_permission_denied))
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }
                startProjectionSession(resultCode, resultData)
            }
            ACTION_STOP -> {
                stopProjectionAndSelf()
            }
            else -> {
                if (captureManager == null) {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        captureManager?.stop()
        captureManager = null
        serviceScope.cancel()
        if (isForegroundStarted) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            isForegroundStarted = false
        }
        super.onDestroy()
    }

    private fun startProjectionSession(resultCode: Int, resultData: Intent) {
        // Requisito Android 14+: iniciar Foreground Service mediaProjection ANTES de getMediaProjection().
        val initialNotification = buildNotification(
            connectionState = appContainer.connectionManager.connectionState.value,
            captureState = CaptureState.Starting,
        )
        startForeground(
            NOTIFICATION_ID,
            initialNotification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
        )
        isForegroundStarted = true

        // Detener limpiamente cualquier sesión anterior antes de crear una nueva.
        captureManager?.stop()

        val manager = ScreenCaptureManager(
            context = applicationContext,
            configFlow = appContainer.liveConfig,
            onFrameEncoded = { frame ->
                appContainer.connectionManager.offerFrame(frame)
            },
            onFrameDropped = {
                appContainer.connectionManager.recordDroppedFrame()
            },
            onResolutionChanged = { w, h ->
                appContainer.connectionManager.updateEffectiveResolution(w, h)
            },
            onCaptureStateChanged = { state ->
                appContainer.updateCaptureState(state)
                if (state is CaptureState.Idle ||
                    state is CaptureState.StoppedBySystem ||
                    state is CaptureState.Error
                ) {
                    // Cierra el servicio en primer plano si la proyección terminó.
                    serviceScope.launch {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        isForegroundStarted = false
                        stopSelf()
                    }
                }
            },
            onLogEvent = { level, category, stage, message, throwable ->
                appContainer.activityLogStore.log(
                    level = level,
                    category = category,
                    stage = stage,
                    message = message,
                    throwable = throwable,
                )
            },
        )
        captureManager = manager
        manager.start(resultCode, resultData)
    }

    private fun stopProjectionAndSelf() {
        captureManager?.stop()
        captureManager = null
        appContainer.updateCaptureState(CaptureState.Idle)
        if (isForegroundStarted) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            isForegroundStarted = false
        }
        stopSelf()
    }

    private fun observeStatesForNotification() {
        serviceScope.launch {
            appContainer.connectionManager.connectionState.collectLatest { connState ->
                if (!isForegroundStarted) return@collectLatest
                val notif = buildNotification(
                    connectionState = connState,
                    captureState = appContainer.captureState.value,
                )
                notificationManager.notify(NOTIFICATION_ID, notif)
            }
        }
    }

    private fun observeResolutionChanges() {
        var lastWidth = appContainer.liveConfig.value.resolution.widthPx
        serviceScope.launch {
            appContainer.liveConfig.collectLatest { cfg ->
                if (cfg.resolution.widthPx != lastWidth) {
                    lastWidth = cfg.resolution.widthPx
                    captureManager?.applyLiveResolutionIfNeeded()
                }
            }
        }
    }

    private fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun buildNotification(
        connectionState: ConnectionState,
        captureState: CaptureState,
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, ScreenCaptureService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val (title, text) = when {
            connectionState is ConnectionState.Reconnecting -> {
                getString(R.string.notification_title_reconnecting) to getString(
                    R.string.notification_text_reconnecting,
                    connectionState.attempt,
                    connectionState.secondsRemaining,
                )
            }
            captureState is CaptureState.Starting -> {
                getString(R.string.notification_title_starting) to getString(
                    R.string.app_subtitle
                )
            }
            connectionState is ConnectionState.Connected -> {
                getString(R.string.notification_title_streaming) to getString(
                    R.string.notification_text_streaming,
                    connectionState.host,
                    connectionState.port,
                )
            }
            else -> {
                getString(R.string.notification_title_streaming) to getString(
                    R.string.status_disconnected
                )
            }
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_visorlan)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPendingIntent)
            .addAction(
                R.drawable.ic_stat_stop,
                getString(R.string.notification_action_stop),
                stopPendingIntent,
            )
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    @Suppress("DEPRECATION")
    private fun extractResultData(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }

    companion object {
        const val ACTION_START = "com.example.visorlan.ACTION_START"
        const val ACTION_STOP = "com.example.visorlan.ACTION_STOP"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        private const val CHANNEL_ID = "visorlan_capture_channel"
        private const val NOTIFICATION_ID = 1001

        fun createStartIntent(
            context: Context,
            resultCode: Int,
            resultData: Intent,
        ): Intent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ACTION_START
            putExtra(EXTRA_RESULT_CODE, resultCode)
            putExtra(EXTRA_RESULT_DATA, resultData)
        }

        fun createStopIntent(context: Context): Intent =
            Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_STOP
            }
    }
}
