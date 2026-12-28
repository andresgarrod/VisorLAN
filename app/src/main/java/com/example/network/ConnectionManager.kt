package com.example.network

import com.example.data.ConnectionState
import com.example.data.StreamStats
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.ArrayDeque

/**
 * Fotograma JPEG ya comprimido y validado listo para envío por TCP.
 */
data class EncodedFrame(
    val jpegBytes: ByteArray,
    val width: Int,
    val height: Int,
    val capturedAtMs: Long = System.currentTimeMillis(),
)

/**
 * Gestiona el ciclo de vida TCP de VisorLAN:
 * - Evita múltiples conexiones simultáneas y escrituras intercaladas con [connectionMutex] / [writeMutex].
 * - Mantiene una cola con política de backpressure (`CONFLATED`) para priorizar el fotograma más reciente.
 * - Ejecuta heartbeat periódico (longitud `0`) cada [StreamProtocol.HEARTBEAT_INTERVAL_MS] sin tráfico.
 * - Reintenta automáticamente la conexión con intervalos progresivos: 1, 2, 5 y 10 s (fijo en 10 s).
 */
class ConnectionManager(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clientFactory: () -> TcpClient = { TcpClient() },
    private val backoffScheduleSeconds: List<Int> = DEFAULT_BACKOFF_SECONDS,
) {
    private val connectionMutex = Mutex()
    private val writeMutex = Mutex()

    private var activeClient: TcpClient? = null
    private var senderJob: Job? = null
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null

    @Volatile
    private var lastHost: String = ""

    @Volatile
    private var lastPort: Int = 0

    @Volatile
    private var lastTransmissionAtMs: Long = 0L

    @Volatile
    private var shouldAutoReconnect: Boolean = false

    @Volatile
    private var manualDisconnectRequested: Boolean = false

    // Cola de 1 ranura: descarta el fotograma antiguo cuando la red va más lenta que la captura.
    private val frameChannel = Channel<EncodedFrame>(capacity = Channel.CONFLATED)

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _stats = MutableStateFlow(StreamStats())
    val stats: StateFlow<StreamStats> = _stats.asStateFlow()

    // Estructuras de ventana móvil de 1 segundo para métricas reales (accedidas solo desde sender/stats lock).
    private val statsLock = Any()
    private val frameWindow = ArrayDeque<FrameSample>()
    private var totalBytesSampled = 0L
    private var totalFramesSent = 0L
    private var totalFramesDropped = 0L

    /**
     * Calcula el retraso en segundos para un intento de reconexión (1-indexed).
     * Secuencia: 1, 2, 5, 10, 10, 10...
     */
    fun getBackoffDelaySeconds(attempt: Int): Int {
        if (attempt <= 0) return backoffScheduleSeconds.first()
        val index = (attempt - 1).coerceAtMost(backoffScheduleSeconds.lastIndex)
        return backoffScheduleSeconds[index]
    }

    /**
     * Activa o desactiva la reconexión automática cuando la sesión de captura está activa.
     */
    fun setAutoReconnectEnabled(enabled: Boolean) {
        shouldAutoReconnect = enabled
        if (!enabled) {
            cancelReconnectOnly()
        }
    }

    /**
     * Establece una conexión TCP única con la PC destino.
     * Cancela cualquier intento previo en curso antes de abrir el nuevo socket.
     */
    suspend fun connect(
        host: String,
        port: Int,
        onConnected: (suspend () -> Unit)? = null,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanHost = host.trim()
        manualDisconnectRequested = false
        cancelReconnectOnly()

        connectionMutex.withLock {
            if (activeClient?.isConnected == true &&
                lastHost.equals(cleanHost, ignoreCase = true) &&
                lastPort == port
            ) {
                return@withLock Result.success(Unit)
            }

            closeSocketLocked()
            lastHost = cleanHost
            lastPort = port
            _connectionState.value = ConnectionState.Connecting(cleanHost, port)

            val client = clientFactory()
            try {
                client.connect(cleanHost, port)
                activeClient = client
                lastTransmissionAtMs = System.currentTimeMillis()
                resetStats()
                _connectionState.value = ConnectionState.Connected(cleanHost, port)
                startTransportLoopsLocked()
                onConnected?.invoke()
                Result.success(Unit)
            } catch (cancel: CancellationException) {
                runCatching { client.close() }
                throw cancel
            } catch (error: Exception) {
                runCatching { client.close() }
                val message = mapConnectionError(error, cleanHost, port)
                _connectionState.value = ConnectionState.Error(message)
                Result.failure(IOException(message, error))
            }
        }
    }

    /**
     * Desconecta manualmente y detiene cualquier bucle de reconexión en curso.
     */
    suspend fun disconnect() = withContext(Dispatchers.IO) {
        manualDisconnectRequested = true
        shouldAutoReconnect = false
        cancelReconnectOnly()
        connectionMutex.withLock {
            closeSocketLocked()
            clearPendingFrames()
            resetFpsWindow()
            _connectionState.value = ConnectionState.Disconnected
        }
    }

    /**
     * Detiene manualmente los reintentos de reconexión sin cerrar un socket ya activo.
     */
    fun stopReconnectAttempts() {
        manualDisconnectRequested = true
        val wasReconnecting = _connectionState.value is ConnectionState.Reconnecting
        cancelReconnectOnly()
        if (wasReconnecting && activeClient?.isConnected != true) {
            _connectionState.value = ConnectionState.Disconnected
        }
    }

    /**
     * Encola el fotograma más reciente sin bloquear la captura.
     * Si había un fotograma anterior sin enviar, se descarta y se incrementa el contador.
     */
    fun offerFrame(frame: EncodedFrame) {
        if (activeClient?.isConnected != true) {
            incrementDroppedCount(frame.width, frame.height)
            return
        }
        val replaced = frameChannel.trySend(frame)
        if (replaced.isFailure) {
            incrementDroppedCount(frame.width, frame.height)
        } else {
            // Track backpressure drops if channel already had a waiting frame.
            // CONFLATED always succeeds when open; track exact queue occupancy via pending flag.
            synchronized(statsLock) {
                if (hasUnconsumedFrame) {
                    totalFramesDropped++
                }
                hasUnconsumedFrame = true
            }
        }
    }

    @Volatile
    private var hasUnconsumedFrame: Boolean = false

    fun updateEffectiveResolution(width: Int, height: Int) {
        _stats.update { it.copy(currentWidth = width, currentHeight = height) }
    }

    fun recordDroppedFrame() {
        synchronized(statsLock) {
            totalFramesDropped++
            val dropped = totalFramesDropped
            _stats.update { it.copy(totalFramesDropped = dropped) }
        }
    }

    private fun incrementDroppedCount(width: Int, height: Int) {
        synchronized(statsLock) {
            totalFramesDropped++
            val dropped = totalFramesDropped
            _stats.update {
                it.copy(
                    currentWidth = if (width > 0) width else it.currentWidth,
                    currentHeight = if (height > 0) height else it.currentHeight,
                    totalFramesDropped = dropped,
                )
            }
        }
    }

    private fun startTransportLoopsLocked() {
        stopTransportLoopsLocked()

        senderJob = scope.launch {
            for (frame in frameChannel) {
                synchronized(statsLock) { hasUnconsumedFrame = false }
                if (!isActive) break
                val sendOk = sendFrameInternal(frame)
                if (!sendOk) break
            }
        }

        heartbeatJob = scope.launch {
            while (isActive) {
                delay(HEARTBEAT_CHECK_INTERVAL_MS)
                val idleMs = System.currentTimeMillis() - lastTransmissionAtMs
                if (idleMs >= StreamProtocol.HEARTBEAT_INTERVAL_MS) {
                    val heartbeatOk = sendHeartbeatInternal()
                    if (!heartbeatOk) break
                }
            }
        }
    }

    private suspend fun sendFrameInternal(frame: EncodedFrame): Boolean {
        if (!StreamProtocol.isValidFrameSize(frame.jpegBytes.size)) {
            recordDroppedFrame()
            return true
        }
        return writeMutex.withLock {
            val client = activeClient ?: return@withLock false
            try {
                client.sendFrame(frame.jpegBytes)
                val now = System.currentTimeMillis()
                lastTransmissionAtMs = now
                recordSentFrame(frame, now)
                true
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                handleConnectionDropped(mapTransmissionError(error))
                false
            }
        }
    }

    private suspend fun sendHeartbeatInternal(): Boolean {
        return writeMutex.withLock {
            val client = activeClient ?: return@withLock false
            // Re-verificar tras adquirir el mutex para no enviar heartbeat justo después de un frame.
            val idleMs = System.currentTimeMillis() - lastTransmissionAtMs
            if (idleMs < StreamProtocol.HEARTBEAT_INTERVAL_MS) return@withLock true
            try {
                client.sendHeartbeat()
                val now = System.currentTimeMillis()
                lastTransmissionAtMs = now
                _stats.update { it.copy(lastHeartbeatTimestampMs = now) }
                true
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                handleConnectionDropped(mapTransmissionError(error))
                false
            }
        }
    }

    private fun handleConnectionDropped(reason: String) {
        scope.launch {
            val target = connectionMutex.withLock {
                // Evita lanzar múltiples bucles de reconexión si sender y heartbeat fallan a la vez.
                if (activeClient == null && reconnectJob?.isActive == true) {
                    return@withLock null
                }
                closeSocketLocked()
                clearPendingFrames()
                resetFpsWindow()
                val host = lastHost
                val port = lastPort
                val shouldRetry = shouldAutoReconnect &&
                    !manualDisconnectRequested &&
                    host.isNotBlank() &&
                    port > 0
                if (!shouldRetry) {
                    _connectionState.value = ConnectionState.Error(reason)
                    null
                } else {
                    host to port
                }
            }
            if (target != null) {
                startReconnectLoop(target.first, target.second, reason)
            }
        }
    }

    private fun startReconnectLoop(host: String, port: Int, initialReason: String) {
        if (reconnectJob?.isActive == true) return
        reconnectJob = scope.launch {
            var attempt = 1
            var lastReason = initialReason
            while (isActive && shouldAutoReconnect && !manualDisconnectRequested) {
                val delaySeconds = getBackoffDelaySeconds(attempt)
                for (remaining in delaySeconds downTo 1) {
                    if (!isActive || !shouldAutoReconnect || manualDisconnectRequested) {
                        if (activeClient?.isConnected != true) {
                            _connectionState.value = ConnectionState.Disconnected
                        }
                        return@launch
                    }
                    _connectionState.value = ConnectionState.Reconnecting(
                        host = host,
                        port = port,
                        attempt = attempt,
                        secondsRemaining = remaining,
                        reason = lastReason,
                    )
                    delay(1_000L)
                }

                val connected = connectionMutex.withLock {
                    if (manualDisconnectRequested || !shouldAutoReconnect) return@withLock false
                    if (activeClient?.isConnected == true) return@withLock true
                    closeSocketLocked()
                    val candidate = clientFactory()
                    try {
                        candidate.connect(host, port)
                        activeClient = candidate
                        lastTransmissionAtMs = System.currentTimeMillis()
                        _connectionState.value = ConnectionState.Connected(host, port)
                        startTransportLoopsLocked()
                        true
                    } catch (cancel: CancellationException) {
                        runCatching { candidate.close() }
                        throw cancel
                    } catch (error: Exception) {
                        runCatching { candidate.close() }
                        lastReason = mapConnectionError(error, host, port)
                        false
                    }
                }

                if (connected) {
                    return@launch
                }
                attempt++
            }
        }
    }

    private fun recordSentFrame(frame: EncodedFrame, nowMs: Long) {
        val size = frame.jpegBytes.size
        synchronized(statsLock) {
            totalFramesSent++
            totalBytesSampled += size
            frameWindow.addLast(FrameSample(nowMs, size))
            val cutoff = nowMs - STATS_WINDOW_MS
            while (frameWindow.isNotEmpty() && frameWindow.first().timestampMs < cutoff) {
                frameWindow.removeFirst()
            }
            val fps = frameWindow.size
            val windowBytes = frameWindow.sumOf { it.byteSize.toLong() }
            val avgBytes = (totalBytesSampled / totalFramesSent).toInt()
            _stats.value = StreamStats(
                sentFps = fps,
                currentWidth = frame.width,
                currentHeight = frame.height,
                averageFrameBytes = avgBytes,
                estimatedBytesPerSecond = windowBytes,
                totalFramesSent = totalFramesSent,
                totalFramesDropped = totalFramesDropped,
                lastHeartbeatTimestampMs = _stats.value.lastHeartbeatTimestampMs,
            )
        }
    }

    private fun resetStats() {
        synchronized(statsLock) {
            frameWindow.clear()
            totalBytesSampled = 0L
            totalFramesSent = 0L
            totalFramesDropped = 0L
            hasUnconsumedFrame = false
            _stats.value = StreamStats()
        }
    }

    private fun resetFpsWindow() {
        synchronized(statsLock) {
            frameWindow.clear()
            hasUnconsumedFrame = false
            _stats.update { it.copy(sentFps = 0, estimatedBytesPerSecond = 0L) }
        }
    }

    private fun clearPendingFrames() {
        while (frameChannel.tryReceive().isSuccess) {
            // Drain stale frame.
        }
        synchronized(statsLock) { hasUnconsumedFrame = false }
    }

    private fun stopTransportLoopsLocked() {
        senderJob?.cancel()
        senderJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
    }

    private fun closeSocketLocked() {
        stopTransportLoopsLocked()
        val client = activeClient
        activeClient = null
        if (client != null) {
            runCatching { client.close() }
        }
    }

    private fun cancelReconnectOnly() {
        reconnectJob?.cancel()
        reconnectJob = null
    }

    private data class FrameSample(
        val timestampMs: Long,
        val byteSize: Int,
    )

    companion object {
        val DEFAULT_BACKOFF_SECONDS = listOf(1, 2, 5, 10)
        private const val HEARTBEAT_CHECK_INTERVAL_MS = 500L
        private const val STATS_WINDOW_MS = 1_000L

        fun mapConnectionError(error: Exception, host: String, port: Int): String = when (error) {
            is UnknownHostException -> "Dirección IP o host no encontrado: $host"
            is SocketTimeoutException -> "Tiempo de espera agotado al conectar con $host:$port"
            is ConnectException -> {
                val raw = error.message.orEmpty().lowercase()
                if (raw.contains("refused")) {
                    "Puerto cerrado o conexión rechazada en $host:$port"
                } else {
                    "Servidor no disponible en $host:$port"
                }
            }
            is SocketException -> "Error de red al conectar con $host:$port"
            else -> "Error de conexión: ${error.message ?: "fallo desconocido"}"
        }

        fun mapTransmissionError(error: Exception): String = when (error) {
            is SocketException -> "Conexión interrumpida con la PC."
            is SocketTimeoutException -> "Tiempo de espera agotado al transmitir."
            else -> "Error de transmisión: ${error.message ?: "fallo desconocido"}"
        }
    }
}
