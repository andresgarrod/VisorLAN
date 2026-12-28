package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ValidationResult
import com.example.diagnostics.LocalNetworkPermissionHelper
import com.example.diagnostics.LocalNetworkPermissionStatus
import com.example.service.ScreenCaptureService
import com.example.ui.MainScreen
import com.example.ui.theme.VisorLanTheme
import com.example.viewmodel.MainViewModel

class MainActivity : ComponentActivity() {

    private val appContainer: AppContainer by lazy {
        (application as VisorLanApp).container
    }

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.factory(appContainer)
    }

    private val projectionManager: MediaProjectionManager by lazy {
        getSystemService(MediaProjectionManager::class.java)
    }

    // Lanzador oficial de consentimiento de pantalla (un token por sesión).
    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == RESULT_OK && data != null) {
            val serviceIntent = ScreenCaptureService.createStartIntent(
                context = this,
                resultCode = result.resultCode,
                resultData = data,
            )
            ContextCompat.startForegroundService(this, serviceIntent)
        } else {
            viewModel.onPermissionDenied()
        }
    }

    // Permiso en tiempo de ejecución para notificación persistente en Android 13+.
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            viewModel.onNotificationPermissionDenied()
        }
        launchScreenCaptureConsent()
    }

    // Destino TCP pendiente cuando se solicita ACCESS_LOCAL_NETWORK en Android 17+ (API 37+).
    private var pendingConnectTarget: Pair<String, Int>? = null

    // Permiso en tiempo de ejecución para acceder a dispositivos de la red local en Android 17+ (API 37+).
    private val localNetworkPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onLocalNetworkPermissionResult(granted)
        val pending = pendingConnectTarget
        pendingConnectTarget = null
        if (granted && pending != null) {
            viewModel.connectToValidatedTarget(pending.first, pending.second)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            VisorLanTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(uiState.keepScreenOnActive) {
                    if (uiState.keepScreenOnActive) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                MainScreen(
                    uiState = uiState,
                    onHostChanged = viewModel::onHostChanged,
                    onPortChanged = viewModel::onPortChanged,
                    onSelectRecentIp = viewModel::onSelectRecentIp,
                    onRemoveRecentIp = viewModel::onRemoveRecentIp,
                    onConnectClicked = ::handleConnectRequested,
                    onDisconnectClicked = {
                        viewModel.onDisconnectClicked(onStopCaptureRequested = ::stopCaptureService)
                    },
                    onStopRetriesClicked = viewModel::onStopRetriesClicked,
                    onResolutionSelected = viewModel::onResolutionSelected,
                    onFpsSelected = viewModel::onFpsSelected,
                    onJpegQualityChanged = viewModel::onJpegQualityChanged,
                    onKeepScreenOnChanged = viewModel::onKeepScreenOnChanged,
                    onStartStreamClicked = ::requestStartStreaming,
                    onStopStreamClicked = ::stopCaptureService,
                    onDismissBanner = viewModel::onDismissBanner,
                    onRequestLocalNetworkPermission = ::requestLocalNetworkPermissionOnly,
                    onToggleProtocolDialog = viewModel::onToggleProtocolDialog,
                    onToggleActivityLog = viewModel::onToggleActivityLog,
                    onClearActivityLog = viewModel::onClearActivityLog,
                    onBuildPlainTextLogExport = viewModel::buildPlainTextLogExport,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshDeviceRuntimeInfo()
    }

    private fun handleConnectRequested() {
        val validation = viewModel.validateConnectionInput()
        if (validation !is ValidationResult.Valid) return

        val status = viewModel.refreshDeviceRuntimeInfo().localNetworkStatus
        if (status == LocalNetworkPermissionStatus.DENIED) {
            pendingConnectTarget = validation.host to validation.port
            viewModel.onConnectionBlockedByLocalNetworkPermission(validation.host, validation.port)
            localNetworkPermissionLauncher.launch(LocalNetworkPermissionHelper.PERMISSION_ACCESS_LOCAL_NETWORK)
            return
        }

        viewModel.connectToValidatedTarget(validation.host, validation.port)
    }

    private fun requestLocalNetworkPermissionOnly() {
        val status = viewModel.refreshDeviceRuntimeInfo().localNetworkStatus
        if (status == LocalNetworkPermissionStatus.DENIED) {
            pendingConnectTarget = null
            localNetworkPermissionLauncher.launch(LocalNetworkPermissionHelper.PERMISSION_ACCESS_LOCAL_NETWORK)
        }
    }

    private fun requestStartStreaming() {
        if (!viewModel.uiState.value.connectionState.isConnected) {
            viewModel.onCannotStartWithoutConnection()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasPermission = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasPermission) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        launchScreenCaptureConsent()
    }

    private fun launchScreenCaptureConsent() {
        viewModel.onPermissionRequestStarted()
        // Nunca reutilizamos el Intent previo; solicitamos autorización fresca por cada sesión.
        screenCaptureLauncher.launch(projectionManager.createScreenCaptureIntent())
    }

    private fun stopCaptureService() {
        startService(ScreenCaptureService.createStopIntent(this))
    }
}
