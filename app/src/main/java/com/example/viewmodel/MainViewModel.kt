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
        when (val validation = NetworkValidator.validate(current.hostInput, current.portInput)) {
            is ValidationResult.InvalidHost -> {
                _uiState.update {
                    it.copy(
                        hostError = "Dirección IP o nombre de host no válido.",
                        portError = null,
                    )
                }
            }
            is ValidationResult.InvalidPort -> {
                _uiState.update {
                    it.copy(
                        hostError = null,
                        portError = "El puerto debe estar entre 1 y 65535.",
                    )
                }
            }
            is ValidationResult.Valid -> {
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
        onCaptureStateUpdate(CaptureState.RequestingPermission)
    }

    fun onPermissionDenied() {
        onCaptureStateUpdate(CaptureState.Idle)
        _uiState.update {
            it.copy(bannerMessage = "Permiso de captura de pantalla denegado.")
        }
    }

    fun onNotificationPermissionDenied() {
        _uiState.update {
            it.copy(
                bannerMessage = "Sin permiso de notificaciones; la captura seguirá funcionando, pero no verás el aviso rápido."
            )
        }
    }

    fun onCannotStartWithoutConnection() {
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
                    ) as T
                }
            }
    }
}
