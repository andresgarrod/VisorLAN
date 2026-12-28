package com.example.diagnostics

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Niveles de severidad para el registro de diagnóstico de VisorLAN.
 */
enum class LogLevel(val label: String) {
    INFO("INFO"),
    WARNING("WARNING"),
    ERROR("ERROR"),
}

/**
 * Categorías funcionales del registro de actividad.
 */
enum class LogCategory(val label: String) {
    CONEXION("CONEXIÓN"),
    RED("RED"),
    TRANSMISION("TRANSMISIÓN"),
    SISTEMA("SISTEMA"),
}

/**
 * Evento cronológico inmutable mostrado en «Registro de actividad».
 */
data class LogEntry(
    val id: Long,
    val timestampMs: Long,
    val level: LogLevel,
    val category: LogCategory,
    val stage: String,
    val message: String,
    val exceptionType: String? = null,
    val originalError: String? = null,
) {
    fun formatTime(): String = ActivityLogFormatter.formatTimeOnly(timestampMs)
    fun formatDateTime(): String = ActivityLogFormatter.formatDateTime(timestampMs)
}

/**
 * Utilidad de formato en texto plano legible para copiar/compartir el diagnóstico completo.
 */
object ActivityLogFormatter {
    private val TIME_PATTERN = "HH:mm:ss.SSS"
    private val DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss.SSS"

    fun formatTimeOnly(timestampMs: Long): String {
        val formatter = SimpleDateFormat(TIME_PATTERN, Locale.getDefault())
        return formatter.format(Date(timestampMs))
    }

    fun formatDateTime(timestampMs: Long): String {
        val formatter = SimpleDateFormat(DATE_TIME_PATTERN, Locale.getDefault())
        return formatter.format(Date(timestampMs))
    }

    fun formatPlainText(
        entries: List<LogEntry>,
        headerSummary: String? = null,
    ): String {
        val sb = StringBuilder()
        sb.appendLine("=== Registro de actividad VisorLAN ===")
        if (!headerSummary.isNullOrBlank()) {
            sb.appendLine(headerSummary.trim())
            sb.appendLine("--------------------------------------")
        }
        if (entries.isEmpty()) {
            sb.appendLine("(Sin eventos registrados)")
            return sb.toString().trimEnd()
        }
        entries.forEach { entry ->
            sb.append("[")
                .append(formatDateTime(entry.timestampMs))
                .append("] [")
                .append(entry.level.label)
                .append("] [")
                .append(entry.category.label)
                .append("] [")
                .append(entry.stage)
                .append("] ")
                .append(entry.message)
            if (!entry.exceptionType.isNullOrBlank()) {
                sb.append(" | Excepción: ").append(entry.exceptionType)
                if (!entry.originalError.isNullOrBlank()) {
                    sb.append(": ").append(entry.originalError)
                }
            }
            sb.appendLine()
        }
        return sb.toString().trimEnd()
    }
}

/**
 * Almacén en memoria seguro para concurrencia que conserva los eventos de la sesión actual.
 *
 * - Orden cronológico estricto (más antiguo primero, más reciente al final).
 * - Límite máximo de [maxEntries] (1.000 por defecto) para controlar el uso de memoria.
 * - Deduplicación por ventana de tiempo y por instancia exacta de excepción para evitar ruido.
 * - Nunca bloquea el hilo principal.
 */
class ActivityLogStore(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val dedupWindowMs: Long = DEFAULT_DEDUP_WINDOW_MS,
) {
    private val lock = Any()
    private val entriesList = ArrayList<LogEntry>(128)
    private var nextId = 1L

    private var lastSignature: String? = null
    private var lastSignatureTimeMs: Long = 0L

    // Guarda identidades recientes de Throwables para no registrar dos veces la misma excepción.
    private val recentExceptionIds = ArrayDeque<Int>(MAX_TRACKED_EXCEPTIONS)

    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    fun info(category: LogCategory, stage: String, message: String) {
        append(LogLevel.INFO, category, stage, message, null)
    }

    fun warning(
        category: LogCategory,
        stage: String,
        message: String,
        throwable: Throwable? = null,
    ) {
        append(LogLevel.WARNING, category, stage, message, throwable)
    }

    fun error(
        category: LogCategory,
        stage: String,
        message: String,
        throwable: Throwable? = null,
    ) {
        append(LogLevel.ERROR, category, stage, message, throwable)
    }

    fun log(
        level: LogLevel,
        category: LogCategory,
        stage: String,
        message: String,
        throwable: Throwable? = null,
    ) {
        append(level, category, stage, message, throwable)
    }

    private fun append(
        level: LogLevel,
        category: LogCategory,
        stage: String,
        message: String,
        throwable: Throwable?,
    ) {
        val cleanStage = stage.trim().ifEmpty { "GENERAL" }
        val cleanMessage = sanitize(message.trim())
        val exceptionType = throwable?.let { it::class.java.simpleName.ifEmpty { it::class.java.name } }
        val originalError = throwable?.message?.let { sanitize(it.trim()) }?.takeIf { it.isNotEmpty() }

        val now = clockMs()
        val signature = "${level.name}|${category.name}|$cleanStage|$cleanMessage|${exceptionType.orEmpty()}|${originalError.orEmpty()}"

        synchronized(lock) {
            if (throwable != null) {
                val throwableId = System.identityHashCode(throwable)
                if (recentExceptionIds.contains(throwableId)) {
                    return
                }
                if (recentExceptionIds.size >= MAX_TRACKED_EXCEPTIONS) {
                    recentExceptionIds.removeFirst()
                }
                recentExceptionIds.addLast(throwableId)
            }

            if (signature == lastSignature && (now - lastSignatureTimeMs) < dedupWindowMs) {
                return
            }

            lastSignature = signature
            lastSignatureTimeMs = now

            val entry = LogEntry(
                id = nextId++,
                timestampMs = now,
                level = level,
                category = category,
                stage = cleanStage,
                message = cleanMessage,
                exceptionType = exceptionType,
                originalError = originalError,
            )

            entriesList.add(entry)
            while (entriesList.size > maxEntries) {
                entriesList.removeAt(0)
            }
            _entries.value = entriesList.toList()
        }
    }

    fun clear() {
        synchronized(lock) {
            entriesList.clear()
            recentExceptionIds.clear()
            lastSignature = null
            lastSignatureTimeMs = 0L
            _entries.value = emptyList()
        }
    }

    fun exportPlainText(headerSummary: String? = null): String {
        val snapshot = synchronized(lock) { entriesList.toList() }
        return ActivityLogFormatter.formatPlainText(snapshot, headerSummary)
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 1_000
        const val DEFAULT_DEDUP_WINDOW_MS = 1_000L
        private const val MAX_TRACKED_EXCEPTIONS = 32

        private val SENSITIVE_REGEX = Regex(
            pattern = """(password|passwd|secret|token|apikey|api_key)\s*[:=]\s*\S+""",
            option = RegexOption.IGNORE_CASE,
        )

        internal fun sanitize(raw: String): String =
            SENSITIVE_REGEX.replace(raw) { match ->
                val key = match.groupValues[1]
                "$key=[OCULTO]"
            }
    }
}
