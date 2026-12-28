package com.example

import android.content.Context
import com.example.data.CaptureState
import com.example.data.PreferencesManager
import com.example.data.StreamConfig
import com.example.diagnostics.ActivityLogStore
import com.example.diagnostics.DeviceRuntimeInfo
import com.example.diagnostics.LocalNetworkPermissionHelper
import com.example.diagnostics.LogCategory
import com.example.diagnostics.NetworkDiagnostics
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

    val activityLogStore = ActivityLogStore()
    val networkDiagnostics = NetworkDiagnostics(appContext)
    val preferencesManager = PreferencesManager(appContext)
    val connectionManager = ConnectionManager(
        scope = appScope,
        activityLog = activityLogStore,
    )

    // Configuración viva leída por el procesador de imágenes durante la transmisión.
    private val _liveConfig = MutableStateFlow(StreamConfig())
    val liveConfig: StateFlow<StreamConfig> = _liveConfig.asStateFlow()

    // Estado compartido de captura entre ScreenCaptureService y MainViewModel.
    private val _captureState = MutableStateFlow<CaptureState>(CaptureState.Idle)
    val captureState: StateFlow<CaptureState> = _captureState.asStateFlow()

    private val _deviceRuntimeInfo = MutableStateFlow(LocalNetworkPermissionHelper.readRuntimeInfo(appContext))
    val deviceRuntimeInfo: StateFlow<DeviceRuntimeInfo> = _deviceRuntimeInfo.asStateFlow()

    init {
        val env = _deviceRuntimeInfo.value
        activityLogStore.info(
            category = LogCategory.SISTEMA,
            stage = "INICIO_APP",
            message = "VisorLAN iniciado. Protocolo TCP binario (cabecera 4B BE, heartbeat 0B/3s, máx. 5 MB).",
        )
        activityLogStore.info(
            category = LogCategory.SISTEMA,
            stage = "ENTORNO_ANDROID",
            message = "${env.androidSummary} · targetSdk=${env.targetSdk} · ACCESS_LOCAL_NETWORK: ${env.localNetworkStatus.label}.",
        )
        val initialNet = networkDiagnostics.snapshot.value
        activityLogStore.info(
            category = LogCategory.RED,
            stage = "ESTADO_INICIAL",
            message = "Transporte: ${initialNet.transportLabel} · Wi-Fi: ${if (initialNet.isWifiConnected) "conectado" else "no conectado"} · IP local: ${initialNet.localIpv4 ?: "no disponible"}",
        )
        networkDiagnostics.startMonitoring { snapshot, reason ->
            activityLogStore.info(
                category = LogCategory.RED,
                stage = "CAMBIO_RED",
                message = "$reason · Transporte: ${snapshot.transportLabel} · Wi-Fi: ${if (snapshot.isWifiConnected) "conectado" else "no conectado"} · IP local: ${snapshot.localIpv4 ?: "no disponible"}",
            )
        }
    }

    fun updateLiveConfig(config: StreamConfig) {
        _liveConfig.value = config
    }

    fun updateCaptureState(state: CaptureState) {
        _captureState.value = state
        connectionManager.setAutoReconnectEnabled(state.isActive)
    }

    fun refreshDeviceRuntimeInfo(): DeviceRuntimeInfo {
        val updated = LocalNetworkPermissionHelper.readRuntimeInfo(appContext)
        _deviceRuntimeInfo.value = updated
        return updated
    }
}
