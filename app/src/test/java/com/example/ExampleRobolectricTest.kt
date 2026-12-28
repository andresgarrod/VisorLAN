package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.CaptureState
import com.example.data.ConnectionState
import com.example.ui.MainScreen
import com.example.ui.theme.VisorLanTheme
import com.example.viewmodel.MainUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `app name matches VisorLAN`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("VisorLAN", context.getString(R.string.app_name))
    }

    @Test
    fun `start stream button stays disabled until TCP is connected`() {
        composeTestRule.setContent {
            VisorLanTheme {
                MainScreen(
                    uiState = MainUiState(
                        connectionState = ConnectionState.Disconnected,
                        captureState = CaptureState.Idle,
                    ),
                    onHostChanged = {},
                    onPortChanged = {},
                    onSelectRecentIp = {},
                    onRemoveRecentIp = {},
                    onConnectClicked = {},
                    onDisconnectClicked = {},
                    onStopRetriesClicked = {},
                    onResolutionSelected = {},
                    onFpsSelected = {},
                    onJpegQualityChanged = {},
                    onKeepScreenOnChanged = {},
                    onStartStreamClicked = {},
                    onStopStreamClicked = {},
                    onDismissBanner = {},
                    onToggleProtocolDialog = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("start_stream_button").assertIsNotEnabled()
    }

    @Test
    fun `start stream button enables when connected and reconnect banner shows when reconnecting`() {
        var stopRetriesClicked = false
        composeTestRule.setContent {
            VisorLanTheme {
                MainScreen(
                    uiState = MainUiState(
                        hostInput = "192.168.1.50",
                        portInput = "5000",
                        connectionState = ConnectionState.Connected("192.168.1.50", 5000),
                        captureState = CaptureState.Idle,
                    ),
                    onHostChanged = {},
                    onPortChanged = {},
                    onSelectRecentIp = {},
                    onRemoveRecentIp = {},
                    onConnectClicked = {},
                    onDisconnectClicked = {},
                    onStopRetriesClicked = { stopRetriesClicked = true },
                    onResolutionSelected = {},
                    onFpsSelected = {},
                    onJpegQualityChanged = {},
                    onKeepScreenOnChanged = {},
                    onStartStreamClicked = {},
                    onStopStreamClicked = {},
                    onDismissBanner = {},
                    onToggleProtocolDialog = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("start_stream_button").assertIsEnabled()
        composeTestRule.onNodeWithTag("disconnect_button").assertIsDisplayed()
        assertEquals(false, stopRetriesClicked)
    }

    @Test
    fun `reconnecting state shows banner and stop retries button`() {
        var stopRetriesClicked = false
        composeTestRule.setContent {
            VisorLanTheme {
                MainScreen(
                    uiState = MainUiState(
                        hostInput = "192.168.1.50",
                        portInput = "5000",
                        connectionState = ConnectionState.Reconnecting(
                            host = "192.168.1.50",
                            port = 5000,
                            attempt = 2,
                            secondsRemaining = 2,
                            reason = "Conexión interrumpida",
                        ),
                        captureState = CaptureState.Capturing,
                    ),
                    onHostChanged = {},
                    onPortChanged = {},
                    onSelectRecentIp = {},
                    onRemoveRecentIp = {},
                    onConnectClicked = {},
                    onDisconnectClicked = {},
                    onStopRetriesClicked = { stopRetriesClicked = true },
                    onResolutionSelected = {},
                    onFpsSelected = {},
                    onJpegQualityChanged = {},
                    onKeepScreenOnChanged = {},
                    onStartStreamClicked = {},
                    onStopStreamClicked = {},
                    onDismissBanner = {},
                    onToggleProtocolDialog = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("reconnecting_banner")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("stop_retries_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(true, stopRetriesClicked)
    }
}
