package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.visorLanDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "visorlan_preferences"
)

/**
 * Snapshot combinado de configuración e historial local de IPs recientes.
 */
data class StoredPreferences(
    val config: StreamConfig = StreamConfig(),
    val recentIps: List<String> = emptyList(),
)

/**
 * Persistencia local basada en DataStore Preferences para ajustes y últimas IPs usadas.
 */
class PreferencesManager(private val context: Context) {

    private object Keys {
        val HOST = stringPreferencesKey("last_host")
        val PORT = intPreferencesKey("last_port")
        val RESOLUTION_WIDTH = intPreferencesKey("resolution_width")
        val FPS = intPreferencesKey("fps")
        val JPEG_QUALITY = intPreferencesKey("jpeg_quality")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val RECENT_IPS = stringPreferencesKey("recent_ips_csv")
    }

    val preferencesFlow: Flow<StoredPreferences> = context.visorLanDataStore.data
        .catch { error ->
            if (error is IOException) {
                emit(androidx.datastore.preferences.core.emptyPreferences())
            } else {
                throw error
            }
        }
        .map { prefs ->
            val host = prefs[Keys.HOST].orEmpty()
            val port = (prefs[Keys.PORT] ?: StreamConfig.DEFAULT_PORT)
                .coerceIn(StreamConfig.MIN_PORT, StreamConfig.MAX_PORT)
            val width = prefs[Keys.RESOLUTION_WIDTH] ?: ResolutionOption.W720.widthPx
            val fps = prefs[Keys.FPS] ?: FpsOption.FPS_15.fps
            val quality = (prefs[Keys.JPEG_QUALITY] ?: StreamConfig.DEFAULT_JPEG_QUALITY)
                .coerceIn(StreamConfig.MIN_JPEG_QUALITY, StreamConfig.MAX_JPEG_QUALITY)
            val keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true
            val recent = decodeRecentIps(prefs[Keys.RECENT_IPS].orEmpty())

            StoredPreferences(
                config = StreamConfig(
                    host = host,
                    port = port,
                    resolution = ResolutionOption.fromWidth(width),
                    fps = FpsOption.fromFps(fps),
                    jpegQuality = quality,
                    keepScreenOn = keepScreenOn,
                ),
                recentIps = recent,
            )
        }

    suspend fun saveHostAndPort(host: String, port: Int) {
        context.visorLanDataStore.edit { prefs ->
            prefs[Keys.HOST] = host.trim()
            prefs[Keys.PORT] = port.coerceIn(StreamConfig.MIN_PORT, StreamConfig.MAX_PORT)
        }
    }

    suspend fun addRecentIp(host: String) {
        val clean = host.trim()
        if (clean.isEmpty()) return
        context.visorLanDataStore.edit { prefs ->
            val current = decodeRecentIps(prefs[Keys.RECENT_IPS].orEmpty())
            val updated = buildList {
                add(clean)
                current.filterNot { it.equals(clean, ignoreCase = true) }
                    .forEach { add(it) }
            }.take(StreamConfig.MAX_RECENT_IPS)
            prefs[Keys.RECENT_IPS] = encodeRecentIps(updated)
        }
    }

    suspend fun removeRecentIp(host: String) {
        val clean = host.trim()
        context.visorLanDataStore.edit { prefs ->
            val current = decodeRecentIps(prefs[Keys.RECENT_IPS].orEmpty())
            val updated = current.filterNot { it.equals(clean, ignoreCase = true) }
            prefs[Keys.RECENT_IPS] = encodeRecentIps(updated)
        }
    }

    suspend fun saveResolution(option: ResolutionOption) {
        context.visorLanDataStore.edit { prefs ->
            prefs[Keys.RESOLUTION_WIDTH] = option.widthPx
        }
    }

    suspend fun saveFps(option: FpsOption) {
        context.visorLanDataStore.edit { prefs ->
            prefs[Keys.FPS] = option.fps
        }
    }

    suspend fun saveJpegQuality(quality: Int) {
        context.visorLanDataStore.edit { prefs ->
            prefs[Keys.JPEG_QUALITY] = quality.coerceIn(
                StreamConfig.MIN_JPEG_QUALITY,
                StreamConfig.MAX_JPEG_QUALITY,
            )
        }
    }

    suspend fun saveKeepScreenOn(enabled: Boolean) {
        context.visorLanDataStore.edit { prefs ->
            prefs[Keys.KEEP_SCREEN_ON] = enabled
        }
    }

    companion object {
        private const val DELIMITER = "\n"

        internal fun encodeRecentIps(ips: List<String>): String =
            ips.map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .take(StreamConfig.MAX_RECENT_IPS)
                .joinToString(DELIMITER)

        internal fun decodeRecentIps(raw: String): List<String> =
            if (raw.isBlank()) {
                emptyList()
            } else {
                raw.split(DELIMITER)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .take(StreamConfig.MAX_RECENT_IPS)
            }
    }
}
