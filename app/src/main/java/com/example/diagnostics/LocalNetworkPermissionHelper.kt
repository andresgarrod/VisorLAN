package com.example.diagnostics

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Estado objetivo del permiso de acceso a la red local (Android 17 / API 37+).
 */
enum class LocalNetworkPermissionStatus(val label: String) {
    /**
     * En dispositivos con API < 37 o apps con targetSdk < 37, el acceso LAN
     * se concede implícitamente mediante INTERNET.
     */
    NOT_REQUIRED("No requerido (implícito por INTERNET)"),

    /**
     * Autorizado en tiempo de ejecución en Android 17+ (API 37+).
     */
    GRANTED("Concedido"),

    /**
     * Falta autorización en Android 17+ (API 37+); las conexiones LAN serán bloqueadas.
     */
    DENIED("No concedido"),
}

/**
 * Información de entorno Android mostrada en «Registro de actividad».
 */
data class DeviceRuntimeInfo(
    val androidRelease: String = Build.VERSION.RELEASE.orEmpty(),
    val sdkInt: Int = Build.VERSION.SDK_INT,
    val targetSdk: Int = 0,
    val localNetworkStatus: LocalNetworkPermissionStatus = LocalNetworkPermissionStatus.NOT_REQUIRED,
) {
    val androidSummary: String
        get() = "Android ${androidRelease.ifBlank { "?" }} (API $sdkInt)"
}

/**
 * Helper compatible con API 29–37+ para comprobar y solicitar `ACCESS_LOCAL_NETWORK`
 * únicamente cuando tanto el dispositivo como el `targetSdk` son API 37 o superior.
 */
object LocalNetworkPermissionHelper {
    const val ANDROID_17_API_LEVEL = 37
    const val PERMISSION_ACCESS_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

    /**
     * Determina de forma pura (testeable en JVM) si corresponde exigir el permiso en runtime.
     */
    fun requiresRuntimePermission(sdkInt: Int, targetSdk: Int): Boolean =
        sdkInt >= ANDROID_17_API_LEVEL && targetSdk >= ANDROID_17_API_LEVEL

    fun checkStatus(context: Context): LocalNetworkPermissionStatus {
        val targetSdk = context.applicationInfo.targetSdkVersion
        if (!requiresRuntimePermission(Build.VERSION.SDK_INT, targetSdk)) {
            return LocalNetworkPermissionStatus.NOT_REQUIRED
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            PERMISSION_ACCESS_LOCAL_NETWORK,
        ) == PackageManager.PERMISSION_GRANTED
        return if (granted) {
            LocalNetworkPermissionStatus.GRANTED
        } else {
            LocalNetworkPermissionStatus.DENIED
        }
    }

    fun readRuntimeInfo(context: Context): DeviceRuntimeInfo = DeviceRuntimeInfo(
        androidRelease = Build.VERSION.RELEASE.orEmpty(),
        sdkInt = Build.VERSION.SDK_INT,
        targetSdk = context.applicationInfo.targetSdkVersion,
        localNetworkStatus = checkStatus(context),
    )
}
