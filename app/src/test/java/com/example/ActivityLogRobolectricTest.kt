package com.example

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.ConnectionState
import com.example.diagnostics.LogCategory
import com.example.diagnostics.LogEntry
import com.example.diagnostics.LogLevel
import com.example.diagnostics.NetworkSnapshot
import com.example.ui.ActivityLogScreen
import com.example.ui.theme.VisorLanTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ActivityLogRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `activity log screen displays entries, copies plain text, and confirms before clearing`() {
        val sampleEntries = listOf(
            LogEntry(
                id = 1L,
                timestampMs = 1_700_000_000_000L,
                level = LogLevel.INFO,
                category = LogCategory.RED,
                stage = "ESTADO_INICIAL",
                message = "Wi-Fi conectado",
            ),
            LogEntry(
                id = 2L,
                timestampMs = 1_700_000_001_000L,
                level = LogLevel.WARNING,
                category = LogCategory.CONEXION,
                stage = "RECONEXIÓN",
                message = "Reintento #1 en 1s",
            ),
            LogEntry(
                id = 3L,
                timestampMs = 1_700_000_002_000L,
                level = LogLevel.ERROR,
                category = LogCategory.CONEXION,
                stage = "TIMEOUT",
                message = "Tiempo agotado",
                exceptionType = "SocketTimeoutException",
                originalError = "connect timed out",
            ),
        )
        var cleared = false
        val exportText = "=== Registro VisorLAN ===\nSocketTimeoutException: connect timed out"

        composeTestRule.setContent {
            VisorLanTheme {
                ActivityLogScreen(
                    entries = sampleEntries,
                    networkSnapshot = NetworkSnapshot(
                        isWifiConnected = true,
                        transportLabel = "Wi-Fi",
                        localIpv4 = "192.168.1.44",
                        hasActiveNetwork = true,
                    ),
                    targetHost = "192.168.1.100",
                    targetPort = "5000",
                    connectionState = ConnectionState.Error("Tiempo de espera agotado"),
                    lastConnectLatencyMs = null,
                    onBuildPlainTextExport = { exportText },
                    onClearLog = { cleared = true },
                    onBack = {},
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("network_diagnostics_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("copy_log_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("log_copied_banner").assertIsDisplayed()

        val context = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        assertEquals(exportText, clipboard?.primaryClip?.getItemAt(0)?.text?.toString())

        // Cancelar no borra el registro.
        composeTestRule.onNodeWithTag("clear_log_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("cancel_clear_log_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(false, cleared)

        // Confirmar sí ejecuta limpieza.
        composeTestRule.onNodeWithTag("clear_log_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_clear_log_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue(cleared)
    }
}
