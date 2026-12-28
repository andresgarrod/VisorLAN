package com.example.data

/**
 * Resoluciones de ancho soportadas para la transmisión manteniendo la proporción real.
 */
enum class ResolutionOption(val widthPx: Int, val label: String) {
    W480(480, "480p"),
    W720(720, "720p"),
    W960(960, "960p"),
    W1280(1280, "1280p");

    companion object {
        fun fromWidth(width: Int): ResolutionOption =
            entries.firstOrNull { it.widthPx == width } ?: W720
    }
}

/**
 * Frecuencias de fotogramas objetivo configurables.
 */
enum class FpsOption(val fps: Int, val label: String) {
    FPS_10(10, "10"),
    FPS_15(15, "15"),
    FPS_20(20, "20"),
    FPS_30(30, "30");

    companion object {
        fun fromFps(value: Int): FpsOption =
            entries.firstOrNull { it.fps == value } ?: FPS_15
    }
}

/**
 * Configuración persistente de conexión y calidad de transmisión.
 */
data class StreamConfig(
    val host: String = "",
    val port: Int = DEFAULT_PORT,
    val resolution: ResolutionOption = ResolutionOption.W720,
    val fps: FpsOption = FpsOption.FPS_15,
    val jpegQuality: Int = DEFAULT_JPEG_QUALITY,
    val keepScreenOn: Boolean = true,
) {
    companion object {
        const val DEFAULT_PORT = 5000
        const val DEFAULT_JPEG_QUALITY = 65
        const val MIN_JPEG_QUALITY = 40
        const val MAX_JPEG_QUALITY = 90
        const val MIN_PORT = 1
        const val MAX_PORT = 65535
        const val MAX_RECENT_IPS = 6
    }
}

/**
 * Estado del enlace TCP hacia el servidor Python en LAN.
 */
sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data class Connecting(val host: String, val port: Int) : ConnectionState
    data class Connected(val host: String, val port: Int) : ConnectionState
    data class Reconnecting(
        val host: String,
        val port: Int,
        val attempt: Int,
        val secondsRemaining: Int,
        val reason: String,
    ) : ConnectionState
    data class Error(val message: String) : ConnectionState

    val isConnected: Boolean get() = this is Connected
    val isConnectingOrReconnecting: Boolean get() = this is Connecting || this is Reconnecting
}

/**
 * Estado del ciclo de vida de captura MediaProjection.
 */
sealed interface CaptureState {
    data object Idle : CaptureState
    data object RequestingPermission : CaptureState
    data object Starting : CaptureState
    data object Capturing : CaptureState
    data object StoppedBySystem : CaptureState
    data class Error(val message: String) : CaptureState

    val isActive: Boolean get() = this is Starting || this is Capturing
}

/**
 * Métricas reales de telemetría actualizadas durante la transmisión.
 */
data class StreamStats(
    val sentFps: Int = 0,
    val currentWidth: Int = 0,
    val currentHeight: Int = 0,
    val averageFrameBytes: Int = 0,
    val estimatedBytesPerSecond: Long = 0L,
    val totalFramesSent: Long = 0L,
    val totalFramesDropped: Long = 0L,
    val lastHeartbeatTimestampMs: Long = 0L,
) {
    val resolutionLabel: String
        get() = if (currentWidth > 0 && currentHeight > 0) {
            "${currentWidth}×${currentHeight}"
        } else {
            "—"
        }

    val averageSizeKb: Double
        get() = averageFrameBytes / 1024.0

    val estimatedKbps: Double
        get() = (estimatedBytesPerSecond * 8.0) / 1000.0
}

/**
 * Resultado de validación para dirección IP/host y puerto TCP.
 */
sealed interface ValidationResult {
    data class Valid(val host: String, val port: Int) : ValidationResult
    data class InvalidHost(val raw: String) : ValidationResult
    data class InvalidPort(val raw: String) : ValidationResult
}

/**
 * Validador puro (JVM-friendly) de direcciones IPv4, nombres de host LAN y puertos TCP.
 */
object NetworkValidator {
    private val IPV4_REGEX = Regex(
        """^((25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\.){3}(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)$"""
    )

    // Permite nombres de host locales sencillos (ej. mi-pc.local, laptop) sin espacios ni esquema URL.
    private val HOSTNAME_REGEX = Regex(
        """^(?=.{1,253}$)([a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)(\.([a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?))*$"""
    )

    fun isValidHost(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.contains("://") || trimmed.contains('/') || trimmed.contains(' ')) return false
        // Si parece exclusivamente numérico con puntos, exigir IPv4 estricta (evita 999.999.1.1).
        if (trimmed.all { it.isDigit() || it == '.' }) {
            return IPV4_REGEX.matches(trimmed)
        }
        return IPV4_REGEX.matches(trimmed) || HOSTNAME_REGEX.matches(trimmed)
    }

    fun parsePort(raw: String): Int? {
        val trimmed = raw.trim()
        val parsed = trimmed.toIntOrNull() ?: return null
        return if (parsed in StreamConfig.MIN_PORT..StreamConfig.MAX_PORT) parsed else null
    }

    fun validate(rawHost: String, rawPort: String): ValidationResult {
        val host = rawHost.trim()
        if (!isValidHost(host)) return ValidationResult.InvalidHost(rawHost)
        val port = parsePort(rawPort) ?: return ValidationResult.InvalidPort(rawPort)
        return ValidationResult.Valid(host, port)
    }
}
