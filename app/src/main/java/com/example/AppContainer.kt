package com.example

import android.content.Context
import com.example.data.CaptureState
import com.example.data.PreferencesManager
import com.example.data.StreamConfig
import com.example.network.ConnectionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Contenedor manual de dependencias compartidas entre la Activity, el ViewModel
 * y el Foreground Service de captura.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val preferencesManager = PreferencesManager(appContext)
    val connectionManager = ConnectionManager(scope = appScope)

    // Configuración viva leída por el procesador de imágenes durante la transmisión.
    private val _liveConfig = MutableStateFlow(StreamConfig())
    val liveConfig: StateFlow<StreamConfig> = _liveConfig.asStateFlow()

    // Estado compartido de captura entre ScreenCaptureService y MainViewModel.
    private val _captureState = MutableStateFlow<CaptureState>(CaptureState.Idle)
    val captureState: StateFlow<CaptureState> = _captureState.asStateFlow()

    fun updateLiveConfig(config: StreamConfig) {
        _liveConfig.value = config
    }

    fun updateCaptureState(state: CaptureState) {
        _captureState.value = state
        connectionManager.setAutoReconnectEnabled(state.isActive)
    }
}
