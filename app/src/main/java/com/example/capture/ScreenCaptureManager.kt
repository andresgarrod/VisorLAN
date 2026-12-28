package com.example.capture

import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import com.example.data.CaptureState
import com.example.data.StreamConfig
import com.example.diagnostics.LogCategory
import com.example.diagnostics.LogLevel
import com.example.network.EncodedFrame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Gestiona una única sesión de MediaProjection cumpliendo las restricciones de Android 10–15+:
 * - Usa el token de autorización para UNA sola sesión (nunca lo reutiliza).
 * - Registra [MediaProjection.Callback] ANTES de llamar a `createVirtualDisplay()`.
 * - Crea UN solo [VirtualDisplay] por sesión.
 * - Ante cambios de orientación o de resolución, redimensiona el [VirtualDisplay] existente
 *   (`resize()` + `setSurface()`) hacia un nuevo [ImageReader] antes de cerrar el anterior.
 * - Libera todos los recursos de forma determinística en caso de detención o error.
 */
class ScreenCaptureManager(
    private val context: Context,
    private val configFlow: StateFlow<StreamConfig>,
    private val onFrameEncoded: (EncodedFrame) -> Unit,
    private val onFrameDropped: () -> Unit,
    private val onResolutionChanged: (width: Int, height: Int) -> Unit,
    private val onCaptureStateChanged: (CaptureState) -> Unit,
    private val onLogEvent: ((LogLevel, LogCategory, String, String, Throwable?) -> Unit)? = null,
) {
    private val displayManager = context.getSystemService(DisplayManager::class.java)
    private val projectionManager = context.getSystemService(MediaProjectionManager::class.java)

    private val lock = Any()
    private val isStopped = AtomicBoolean(false)

    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var workerScope: CoroutineScope? = null

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val imageProcessor = ImageProcessor()

    // Señal ligera para despertar el hilo de procesamiento y aplicar backpressure.
    private var frameAvailableSignal: Channel<Unit>? = null

    private var currentWidth: Int = 0
    private var currentHeight: Int = 0
    private var currentDensityDpi: Int = DisplayMetrics.DENSITY_DEFAULT

    private var displayListenerRegistered = false
    private var componentCallbacksRegistered = false

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            if (!isStopped.get()) {
                stopInternal(stoppedBySystem = true)
            }
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) {
                scheduleSurfaceReconfigure()
            }
        }
    }

    private val componentCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            scheduleSurfaceReconfigure()
        }

        @Deprecated("Deprecated in Java")
        override fun onLowMemory() = Unit
    }

    /**
     * Inicia la captura a partir del consentimiento recién otorgado por el usuario.
     * Debe llamarse únicamente después de iniciar el Foreground Service `mediaProjection`.
     */
    fun start(resultCode: Int, resultData: Intent) {
        synchronized(lock) {
            if (mediaProjection != null) {
                throw IllegalStateException("Ya existe una sesión de captura activa.")
            }
            isStopped.set(false)
            onCaptureStateChanged(CaptureState.Starting)

            val thread = HandlerThread("VisorLAN-Capture").apply { start() }
            val handler = Handler(thread.looper)
            captureThread = thread
            captureHandler = handler

            val signal = Channel<Unit>(capacity = Channel.CONFLATED)
            frameAvailableSignal = signal
            imageProcessor.resetTiming()

            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            workerScope = scope

            try {
                val projection = projectionManager.getMediaProjection(resultCode, resultData)
                    ?: throw IllegalStateException("No se pudo obtener MediaProjection.")
                mediaProjection = projection

                // Requisito obligatorio en Android 14+: registrar callback ANTES de createVirtualDisplay.
                projection.registerCallback(projectionCallback, handler)

                val metrics = readDisplayMetrics()
                val (targetW, targetH) = ImageProcessor.computeTargetDimensions(
                    sourceWidth = metrics.widthPx,
                    sourceHeight = metrics.heightPx,
                    targetWidth = configFlow.value.resolution.widthPx,
                )
                currentWidth = targetW
                currentHeight = targetH
                currentDensityDpi = metrics.densityDpi

                val reader = createImageReader(targetW, targetH, handler, signal)
                imageReader = reader

                // Único VirtualDisplay para toda la sesión.
                virtualDisplay = projection.createVirtualDisplay(
                    VIRTUAL_DISPLAY_NAME,
                    targetW,
                    targetH,
                    metrics.densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    reader.surface,
                    null,
                    handler,
                ) ?: throw IllegalStateException("No se pudo crear VirtualDisplay.")

                registerEnvironmentCallbacks(handler)
                startProcessingLoop(scope, signal)

                onResolutionChanged(targetW, targetH)
                onCaptureStateChanged(CaptureState.Capturing)
                onLogEvent?.invoke(
                    LogLevel.INFO,
                    LogCategory.TRANSMISION,
                    "CAPTURA_INICIO",
                    "MediaProjection y VirtualDisplay iniciados (${targetW}×${targetH}, ${metrics.densityDpi} dpi, objetivo ${configFlow.value.fps.fps} fps, JPEG ${configFlow.value.jpegQuality}%).",
                    null,
                )
            } catch (error: Exception) {
                onLogEvent?.invoke(
                    LogLevel.ERROR,
                    LogCategory.TRANSMISION,
                    "CAPTURA_ERROR_INICIO",
                    "Error al iniciar MediaProjection o VirtualDisplay.",
                    error,
                )
                stopInternal(
                    stoppedBySystem = false,
                    errorMessage = error.message ?: "Error al iniciar captura de pantalla.",
                )
            }
        }
    }

    /**
     * Reajusta la resolución en vivo sin crear un segundo VirtualDisplay ni reutilizar el token.
     */
    fun applyLiveResolutionIfNeeded() {
        scheduleSurfaceReconfigure()
    }

    /**
     * Detiene la captura solicitada por el usuario y libera todos los recursos.
     */
    fun stop() {
        stopInternal(stoppedBySystem = false)
    }

    private fun scheduleSurfaceReconfigure() {
        val handler = captureHandler ?: return
        if (isStopped.get()) return
        handler.post {
            synchronized(lock) {
                if (isStopped.get()) return@post
                val display = virtualDisplay ?: return@post
                val metrics = readDisplayMetrics()
                val (targetW, targetH) = ImageProcessor.computeTargetDimensions(
                    sourceWidth = metrics.widthPx,
                    sourceHeight = metrics.heightPx,
                    targetWidth = configFlow.value.resolution.widthPx,
                )

                if (targetW == currentWidth &&
                    targetH == currentHeight &&
                    metrics.densityDpi == currentDensityDpi
                ) {
                    return@post
                }

                val signal = frameAvailableSignal ?: return@post
                val oldReader = imageReader
                try {
                    val newReader = createImageReader(targetW, targetH, handler, signal)
                    // Primero redimensionar y cambiar la superficie del ÚNICO VirtualDisplay existente.
                    display.resize(targetW, targetH, metrics.densityDpi)
                    display.setSurface(newReader.surface)
                    imageReader = newReader
                    currentWidth = targetW
                    currentHeight = targetH
                    currentDensityDpi = metrics.densityDpi
                    // Cerrar el ImageReader anterior solo después de sustituir la superficie.
                    oldReader?.let { reader ->
                        reader.setOnImageAvailableListener(null, null)
                        runCatching { reader.close() }
                    }
                    onResolutionChanged(targetW, targetH)
                    onLogEvent?.invoke(
                        LogLevel.INFO,
                        LogCategory.TRANSMISION,
                        "CAPTURA_RESIZE",
                        "VirtualDisplay redimensionado en sitio a ${targetW}×${targetH} (${metrics.densityDpi} dpi).",
                        null,
                    )
                } catch (error: Exception) {
                    onLogEvent?.invoke(
                        LogLevel.ERROR,
                        LogCategory.TRANSMISION,
                        "CAPTURA_ERROR_RESIZE",
                        "Error al redimensionar VirtualDisplay o sustituir Surface.",
                        error,
                    )
                    onCaptureStateChanged(
                        CaptureState.Error("Error al reajustar resolución: ${error.message ?: "fallo desconocido"}")
                    )
                }
            }
        }
    }

    private fun createImageReader(
        width: Int,
        height: Int,
        handler: Handler,
        signal: Channel<Unit>,
    ): ImageReader = ImageReader.newInstance(
        width,
        height,
        PixelFormat.RGBA_8888,
        MAX_READER_IMAGES,
    ).apply {
        setOnImageAvailableListener(
            { signal.trySend(Unit) },
            handler,
        )
    }

    private fun startProcessingLoop(scope: CoroutineScope, signal: Channel<Unit>) {
        scope.launch {
            for (ignored in signal) {
                if (!isActive || isStopped.get()) break
                val latestImage = synchronized(lock) {
                    if (isStopped.get()) null
                    else runCatching { imageReader?.acquireLatestImage() }.getOrNull()
                } ?: continue

                when (val result = imageProcessor.process(latestImage, configFlow.value)) {
                    is FrameProcessResult.Ready -> onFrameEncoded(result.frame)
                    is FrameProcessResult.TooLarge -> {
                        onFrameDropped()
                        onLogEvent?.invoke(
                            LogLevel.WARNING,
                            LogCategory.TRANSMISION,
                            "CAPTURA_LÍMITE_5MB",
                            "Fotograma comprimido descartado por superar el límite máximo de 5 MB.",
                            null,
                        )
                    }
                    is FrameProcessResult.SkippedByFps -> Unit
                    is FrameProcessResult.Empty -> Unit
                    is FrameProcessResult.Error -> {
                        onFrameDropped()
                        onLogEvent?.invoke(
                            LogLevel.ERROR,
                            LogCategory.TRANSMISION,
                            "PROCESAMIENTO_ERROR",
                            "Error al convertir o comprimir fotograma RGBA_8888 a JPEG.",
                            result.cause,
                        )
                    }
                }
            }
        }
    }

    private fun stopInternal(
        stoppedBySystem: Boolean,
        errorMessage: String? = null,
    ) {
        if (!isStopped.compareAndSet(false, true)) return

        synchronized(lock) {
            unregisterEnvironmentCallbacks()

            workerScope?.cancel()
            workerScope = null

            frameAvailableSignal?.close()
            frameAvailableSignal = null

            val vd = virtualDisplay
            virtualDisplay = null
            if (vd != null) {
                runCatching { vd.setSurface(null) }
                runCatching { vd.release() }
            }

            val reader = imageReader
            imageReader = null
            if (reader != null) {
                runCatching { reader.setOnImageAvailableListener(null, null) }
                runCatching { reader.close() }
            }

            val projection = mediaProjection
            mediaProjection = null
            if (projection != null) {
                runCatching { projection.unregisterCallback(projectionCallback) }
                runCatching { projection.stop() }
            }

            imageProcessor.release()

            val thread = captureThread
            captureThread = null
            captureHandler = null
            if (thread != null) {
                runCatching { thread.quitSafely() }
            }

            currentWidth = 0
            currentHeight = 0
        }

        val finalState = when {
            errorMessage != null -> CaptureState.Error(errorMessage)
            stoppedBySystem -> CaptureState.StoppedBySystem
            else -> CaptureState.Idle
        }
        when (finalState) {
            is CaptureState.StoppedBySystem -> onLogEvent?.invoke(
                LogLevel.WARNING,
                LogCategory.TRANSMISION,
                "CAPTURA_ON_STOP",
                "MediaProjection detenida por el sistema operativo (onStop).",
                null,
            )
            is CaptureState.Idle -> onLogEvent?.invoke(
                LogLevel.INFO,
                LogCategory.TRANSMISION,
                "CAPTURA_DETENIDA",
                "MediaProjection, VirtualDisplay e ImageReader liberados correctamente.",
                null,
            )
            else -> Unit
        }
        onCaptureStateChanged(finalState)
    }

    private fun registerEnvironmentCallbacks(handler: Handler) {
        if (!displayListenerRegistered) {
            displayManager.registerDisplayListener(displayListener, handler)
            displayListenerRegistered = true
        }
        if (!componentCallbacksRegistered) {
            context.registerComponentCallbacks(componentCallbacks)
            componentCallbacksRegistered = true
        }
    }

    private fun unregisterEnvironmentCallbacks() {
        if (displayListenerRegistered) {
            runCatching { displayManager.unregisterDisplayListener(displayListener) }
            displayListenerRegistered = false
        }
        if (componentCallbacksRegistered) {
            runCatching { context.unregisterComponentCallbacks(componentCallbacks) }
            componentCallbacksRegistered = false
        }
    }

    private fun readDisplayMetrics(): ScreenMetrics {
        val windowManager = context.getSystemService(WindowManager::class.java)
        val densityDpi = context.resources.displayMetrics.densityDpi.coerceAtLeast(DisplayMetrics.DENSITY_DEFAULT)

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && windowManager != null) {
            val bounds = windowManager.currentWindowMetrics.bounds
            ScreenMetrics(
                widthPx = bounds.width().coerceAtLeast(2),
                heightPx = bounds.height().coerceAtLeast(2),
                densityDpi = densityDpi,
            )
        } else {
            val display = displayManager.getDisplay(Display.DEFAULT_DISPLAY)
            val realMetrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            display?.getRealMetrics(realMetrics)
            val fallback = context.resources.displayMetrics
            ScreenMetrics(
                widthPx = realMetrics.widthPixels.takeIf { it > 0 } ?: fallback.widthPixels.coerceAtLeast(2),
                heightPx = realMetrics.heightPixels.takeIf { it > 0 } ?: fallback.heightPixels.coerceAtLeast(2),
                densityDpi = realMetrics.densityDpi.takeIf { it > 0 } ?: densityDpi,
            )
        }
    }

    private data class ScreenMetrics(
        val widthPx: Int,
        val heightPx: Int,
        val densityDpi: Int,
    )

    companion object {
        private const val VIRTUAL_DISPLAY_NAME = "VisorLAN-VirtualDisplay"
        private const val MAX_READER_IMAGES = 2
    }
}
