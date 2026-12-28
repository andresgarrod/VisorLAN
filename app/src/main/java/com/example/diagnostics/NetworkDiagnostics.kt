package com.example.diagnostics

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections

/**
 * Instantánea objetiva del estado de red del dispositivo Android.
 * Usa exclusivamente ACCESS_NETWORK_STATE (permiso normal sin ubicación).
 */
data class NetworkSnapshot(
    val isWifiConnected: Boolean = false,
    val transportLabel: String = "Sin red",
    val localIpv4: String? = null,
    val hasActiveNetwork: Boolean = false,
    val interfaceName: String? = null,
)

/**
 * Monitor ligero de estado Wi-Fi e IP local para el diagnóstico en «Registro de actividad».
 */
class NetworkDiagnostics(context: Context) {
    private val connectivityManager =
        context.applicationContext.getSystemService(ConnectivityManager::class.java)

    private val _snapshot = MutableStateFlow(readSnapshot())
    val snapshot: StateFlow<NetworkSnapshot> = _snapshot.asStateFlow()

    private var callbackRegistered = false
    private var changeListener: ((NetworkSnapshot, String) -> Unit)? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            emitIfChanged("Red disponible")
        }

        override fun onLost(network: Network) {
            emitIfChanged("Red perdida")
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            emitIfChanged("Capacidades de red actualizadas")
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            emitIfChanged("Propiedades de enlace actualizadas")
        }
    }

    fun startMonitoring(onChanged: (NetworkSnapshot, String) -> Unit) {
        changeListener = onChanged
        val current = readSnapshot()
        _snapshot.value = current
        if (!callbackRegistered && connectivityManager != null) {
            runCatching {
                connectivityManager.registerDefaultNetworkCallback(networkCallback)
                callbackRegistered = true
            }
        }
    }

    fun stopMonitoring() {
        changeListener = null
        if (callbackRegistered && connectivityManager != null) {
            runCatching {
                connectivityManager.unregisterNetworkCallback(networkCallback)
            }
            callbackRegistered = false
        }
    }

    fun refresh(): NetworkSnapshot {
        val current = readSnapshot()
        _snapshot.value = current
        return current
    }

    private fun emitIfChanged(reason: String) {
        val previous = _snapshot.value
        val updated = readSnapshot()
        _snapshot.value = updated

        val changed = previous.isWifiConnected != updated.isWifiConnected ||
            previous.transportLabel != updated.transportLabel ||
            previous.localIpv4 != updated.localIpv4 ||
            previous.hasActiveNetwork != updated.hasActiveNetwork

        if (changed) {
            changeListener?.invoke(updated, reason)
        }
    }

    private fun readSnapshot(): NetworkSnapshot {
        val cm = connectivityManager
        val activeNetwork = cm?.activeNetwork
        val capabilities = activeNetwork?.let { runCatching { cm.getNetworkCapabilities(it) }.getOrNull() }
        val linkProps = activeNetwork?.let { runCatching { cm.getLinkProperties(it) }.getOrNull() }

        val hasWifi = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val hasEthernet = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        val hasCellular = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val hasVpn = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true

        val transportLabel = buildList {
            if (hasWifi) add("Wi-Fi")
            if (hasEthernet) add("Ethernet")
            if (hasCellular) add("Datos móviles")
            if (hasVpn) add("VPN")
        }.joinToString(" + ").ifEmpty {
            if (activeNetwork != null) "Otra red" else "Sin conexión"
        }

        val ipFromLink = linkProps?.linkAddresses
            ?.mapNotNull { it.address }
            ?.firstOrNull { addr -> addr is Inet4Address && !addr.isLoopbackAddress }
            ?.hostAddress

        val localIp = ipFromLink ?: readFallbackIpv4()
        return NetworkSnapshot(
            isWifiConnected = hasWifi,
            transportLabel = transportLabel,
            localIpv4 = localIp,
            hasActiveNetwork = activeNetwork != null,
            interfaceName = linkProps?.interfaceName,
        )
    }

    private fun readFallbackIpv4(): String? = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
        for (intf in Collections.list(interfaces)) {
            if (!intf.isUp || intf.isLoopback) continue
            for (addr in Collections.list(intf.inetAddresses)) {
                if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                    return addr.hostAddress
                }
            }
        }
        null
    }.getOrNull()
}
