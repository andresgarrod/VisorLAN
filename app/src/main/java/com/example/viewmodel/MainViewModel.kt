package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.CaptureState
import com.example.data.ConnectionState
import com.example.data.FpsOption
import com.example.data.NetworkValidator
import com.example.data.PreferencesManager
import com.example.data.ResolutionOption
import com.example.data.StreamConfig
import com.example.data.StreamStats
import com.example.data.ValidationResult
import com.example.diagnostics.ActivityLogStore
import com.example.diagnostics.LogCategory
import com.example.diagnostics.LogEntry
import com.example.diagnostics.NetworkDiagnostics
import com.example.diagnostics.NetworkSnapshot
import com.example.network.ConnectionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Estado inmutable completo consumido por la pantalla principal de VisorLAN.
 */
data class MainUiState(
    val hostInput: String = "",
    val portInput: String = StreamConfig.DEFAULT_PORT.toString(),
    val config: StreamConfig = StreamConfig(),
    val recentIps: List<String> = emptyList(),
    val connectionState: ConnectionState = ConnectionState.Disconnected,
    val captureState: CaptureState = CaptureState.Idle,
    val stats: StreamStats = StreamStats(),
    val hostError: String? = null,
    val portError: String? = null,
    val bannerMessage: String? = null,
    val isProtocolDialogVisible: Boolean = false,
    val isActivityLogVisible: Boolean = false,
    val logEntries: List<LogEntry> = emptyList(),
    val networkSnapshot: NetworkSnapshot = NetworkSnapshot(),
    val lastConnectLatencyMs: Long? = null,
    val isLoaded: Boolean = false,
) {
    val canStartStream: Boolean
        get() = connectionState.isConnected && !captureState.isActive

    val keepScreenOnActive: Boolean
        get() = config.keepScreenOn && captureState.isActive
}

/**
 * ViewModel principal de VisorLAN.
 * Separa claramente la validación, persistencia, control TCP y coordinación con el servicio.
 */
class MainViewModel(
    private val preferencesManager: PreferencesManager,
    private val connectionManager: ConnectionManager,
    private val liveConfigSink: (StreamConfig) -> Unit,
    private val captureStateFlow: StateFlow<CaptureState>,
    private val onCaptureStateUpdate: (CaptureState) -> Unit,
    private val activityLogStore: ActivityLogStore,
    private val networkDiagnostics: NetworkDiagnostics? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val initial = preferencesManager.preferencesFlow.first()
            liveConfigSink(initial.config)
            _uiState.update {
                it.copy(
                    hostInput = initial.config.host,
                    portInput = initial.config.port.toString(),
                    config = initial.config,
                    recentIps = initial.recentIps,
                    isLoaded = true,
                )
            }
            preferencesManager.preferencesFlow.collect { stored ->
                liveConfigSink(stored.config)
                _uiState.update { current ->
                    current.copy(
                        config = stored.config,
                        recentIps = stored.recentIps,
                    )
                }
            }
        }

        viewModelScope.launch {
            connectionManager.connectionState.collect { connState ->
                _uiState.update { it.copy(connectionState = connState) }
            }
        }

        viewModelScope.launch {
            captureStateFlow.collect { capState ->
                _uiState.update { current ->
                    val notice = when (capState) {
                        is CaptureState.StoppedBySystem -> "La captura de pantalla fue detenida por el sistema."
                        is CaptureState.Error -> capState.message
                        else -> current.bannerMessage
                    }
                    current.copy(
                        captureState = capState,
                        bannerMessage = notice,
                    )
                }
            }
        }

        viewModelScope.launch {
            connectionManager.stats.collect { streamStats ->
                _uiState.update { it.copy(stats = streamStats) }
            }
        }

        viewModelScope.launch {
            activityLogStore.entries.collect { entries ->
                _uiState.update { it.copy(logEntries = entries) }
            }
        }

        viewModelScope.launch {
            connectionManager.lastConnectLatencyMs.collect { latencyMs ->
                _uiState.update { it.copy(lastConnectLatencyMs = latencyMs) }
            }
        }

        networkDiagnostics?.let { diag ->
            viewModelScope.launch {
                diag.snapshot.collect { snap ->
                    _uiState.update { it.copy(networkSnapshot = snap) }
                }
            }
        }
    }

    fun onHostChanged(value: String) {
        _uiState.update {
            it.copy(hostInput = value, hostError = null, bannerMessage = null)
        }
    }

    fun onPortChanged(value: String) {
        val digitsOnly = value.filter { it.isDigit() }.take(5)
        _uiState.update {
            it.copy(portInput = digitsOnly, portError = null, bannerMessage = null)
        }
    }

    fun onSelectRecentIp(ip: String) {
        _uiState.update {
            it.copy(hostInput = ip, hostError = null, bannerMessage = null)
        }
    }

    fun onRemoveRecentIp(ip: String) {
        viewModelScope.launch {
            preferencesManager.removeRecentIp(ip)
        }
    }

    fun onResolutionSelected(option: ResolutionOption) {
        val updated = _uiState.value.config.copy(resolution = option)
        liveConfigSink(updated)
        _uiState.update { it.copy(config = updated) }
        viewModelScope.launch {
            preferencesManager.saveResolution(option)
        }
    }

    fun onFpsSelected(option: FpsOption) {
        val updated = _uiState.value.config.copy(fps = option)
        liveConfigSink(updated)
        _uiState.update { it.copy(config = updated) }
        viewModelScope.launch {
            preferencesManager.saveFps(option)
        }
    }

    fun onJpegQualityChanged(quality: Int) {
        val clamped = quality.coerceIn(StreamConfig.MIN_JPEG_QUALITY, StreamConfig.MAX_JPEG_QUALITY)
        val updated = _uiState.value.config.copy(jpegQuality = clamped)
        liveConfigSink(updated)
        _uiState.update { it.copy(config = updated) }
        viewModelScope.launch {
            preferencesManager.saveJpegQuality(clamped)
        }
    }

    fun onKeepScreenOnChanged(enabled: Boolean) {
        val updated = _uiState.value.config.copy(keepScreenOn = enabled)
        liveConfigSink(updated)
        _uiState.update { it.copy(config = updated) }
        viewModelScope.launch {
            preferencesManager.saveKeepScreenOn(enabled)
        }
    }

    fun onConnectClicked() {
        val current = _uiState.value
        val netSnap = networkDiagnostics?.refresh() ?: current.networkSnapshot
        activityLogStore.info(
            category = LogCategory.RED,
            stage = "DIAGNÓSTICO_RED",
            message = "Wi-Fi: ${if (netSnap.isWifiConnected) "conectado" else "no conectado"} (${netSnap.transportLabel}) · IP local: ${netSnap.localIpv4 ?: "no disponible"} · Destino solicitado: '${current.hostInput.trim()}':${current.portInput.trim()}",
        )
        when (val validation = NetworkValidator.validate(current.hostInput, current.portInput)) {
            is ValidationResult.InvalidHost -> {
                activityLogStore.warning(
                    category = LogCategory.CONEXION,
                    stage = "VALIDACIÓN_IP",
                    message = "Formato de dirección IP o nombre de host inválido: '${validation.raw.trim()}'.",
                )
                _uiState.update {
                    it.copy(
                        hostError = "Dirección IP o nombre de host no válido.",
                        portError = null,
                    )
                }
            }
            is ValidationResult.InvalidPort -> {
                activityLogStore.warning(
                    category = LogCategory.CONEXION,
                    stage = "VALIDACIÓN_PUERTO",
                    message = "Puerto TCP inválido: '${validation.raw.trim()}'. Debe estar entre ${StreamConfig.MIN_PORT} y ${StreamConfig.MAX_PORT}.",
                )
                _uiState.update {
                    it.copy(
                        hostError = null,
                        portError = "El puerto debe estar entre 1 y 65535.",
                    )
                }
            }
            is ValidationResult.Valid -> {
                activityLogStore.info(
                    category = LogCategory.CONEXION,
                    stage = "VALIDACIÓN_OK",
                    message = "Formato de IP/host y puerto válidos (${validation.host}:${validation.port}).",
                )
                _uiState.update {
                    it.copy(hostError = null, portError = null, bannerMessage = null)
                }
                viewModelScope.launch {
                    preferencesManager.saveHostAndPort(validation.host, validation.port)
                    connectionManager.connect(
                        host = validation.host,
                        port = validation.port,
                        onConnected = {
                            preferencesManager.addRecentIp(validation.host)
                        },
                    )
                }
            }
        }
    }

    fun onDisconnectClicked(onStopCaptureRequested: () -> Unit) {
        if (_uiState.value.captureState.isActive) {
            onStopCaptureRequested()
        }
        viewModelScope.launch {
            connectionManager.disconnect()
        }
    }

    fun onStopRetriesClicked() {
        connectionManager.stopReconnectAttempts()
    }

    fun onPermissionRequestStarted() {
        activityLogStore.info(
            category = LogCategory.TRANSMISION,
            stage = "PERMISO_SOLICITADO",
            message = "Solicitando autorización oficial de MediaProjection al usuario.",
        )
        onCaptureStateUpdate(CaptureState.RequestingPermission)
    }

    fun onPermissionDenied() {
        activityLogStore.warning(
            category = LogCategory.TRANSMISION,
            stage = "PERMISO_DENEGADO",
            message = "El usuario canceló o denegó el permiso de captura de pantalla.",
        )
        onCaptureStateUpdate(CaptureState.Idle)
        _uiState.update {
            it.copy(bannerMessage = "Permiso de captura de pantalla denegado.")
        }
    }

    fun onNotificationPermissionDenied() {
        activityLogStore.warning(
            category = LogCategory.SISTEMA,
            stage = "NOTIFICACIÓN_DENEGADA",
            message = "Permiso POST_NOTIFICATIONS denegado; la captura continuará sin aviso visible.",
        )
        _uiState.update {
            it.copy(
                bannerMessage = "Sin permiso de notificaciones; la captura seguirá funcionando, pero no verás el aviso rápido."
            )
        }
    }

    fun onCannotStartWithoutConnection() {
        activityLogStore.warning(
            category = LogCategory.TRANSMISION,
            stage = "INICIO_BLOQUEADO",
            message = "Se intentó iniciar la transmisión sin una conexión TCP activa.",
        )
        _uiState.update {
            it.copy(
                bannerMessage = "Establece primero una conexión TCP antes de iniciar la transmisión."
            )
        }
    }

    fun onDismissBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    fun onToggleProtocolDialog(visible: Boolean) {
        _uiState.update { it.copy(isProtocolDialogVisible = visible) }
    }

    fun onToggleActivityLog(visible: Boolean) {
        if (visible) {
            networkDiagnostics?.refresh()
        }
        _uiState.update { it.copy(isActivityLogVisible = visible) }
    }

    fun onClearActivityLog() {
        activityLogStore.clear()
    }

    fun buildPlainTextLogExport(): String {
        val state = _uiState.value
        val net = state.networkSnapshot
        val target = "${state.hostInput.trim().ifEmpty { "—" }}:${state.portInput.trim().ifEmpty { "—" }}"
        val tcpLabel = when (val conn = state.connectionState) {
            is ConnectionState.Connected -> "Conectado (${conn.host}:${conn.port})"
            is ConnectionState.Connecting -> "Conectando (${conn.host}:${conn.port})"
            is ConnectionState.Reconnecting -> "Reconectando #${conn.attempt} en ${conn.secondsRemaining}s"
            is ConnectionState.Error -> "Error (${conn.message})"
            is ConnectionState.Disconnected -> "Desconectado"
        }
        val latencyLabel = state.lastConnectLatencyMs?.let { "$it ms" } ?: "—"
        val header = buildString {
            appendLine("Wi-Fi: ${if (net.isWifiConnected) "Conectado" else "No conectado"} (${net.transportLabel})")
            appendLine("IP local del dispositivo: ${net.localIpv4 ?: "No disponible"}")
            appendLine("Servidor configurado: $target")
            appendLine("Estado TCP: $tcpLabel")
            append("Tiempo de conexión: $latencyLabel")
        }
        return activityLogStore.exportPlainText(headerSummary = header)
    }

    fun onLogCopiedFeedback() {
        _uiState.update {
            it.copy(bannerMessage = "Registro completo copiado al portapapeles.")
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return MainViewModel(
                        preferencesManager = container.preferencesManager,
                        connectionManager = container.connectionManager,
                        liveConfigSink = container::updateLiveConfig,
                        captureStateFlow = container.captureState,
                        onCaptureStateUpdate = container::updateCaptureState,
                        activityLogStore = container.activityLogStore,
                        networkDiagnostics = container.networkDiagnostics,
                    ) as T
                }
            }
    }
}
