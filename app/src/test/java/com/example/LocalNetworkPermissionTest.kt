package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.data.ConnectionState
import com.example.diagnostics.DeviceRuntimeInfo
import com.example.diagnostics.LocalNetworkPermissionHelper
import com.example.diagnostics.LocalNetworkPermissionStatus
import com.example.diagnostics.NetworkSnapshot
import com.example.ui.ActivityLogScreen
import com.example.ui.theme.VisorLanTheme
import com.example.viewmodel.MainUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalNetworkPermissionTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `requiresRuntimePermission only returns true for API 37+ with targetSdk 37+`() {
        assertFalse(LocalNetworkPermissionHelper.requiresRuntimePermission(sdkInt = 29, targetSdk = 37))
        assertFalse(LocalNetworkPermissionHelper.requiresRuntimePermission(sdkInt = 34, targetSdk = 37))
        assertFalse(LocalNetworkPermissionHelper.requiresRuntimePermission(sdkInt = 36, targetSdk = 37))
        assertFalse(LocalNetworkPermissionHelper.requiresRuntimePermission(sdkInt = 37, targetSdk = 36))
        assertFalse(LocalNetworkPermissionHelper.requiresRuntimePermission(sdkInt = 35, targetSdk = 35))
        assertTrue(LocalNetworkPermissionHelper.requiresRuntimePermission(sdkInt = 37, targetSdk = 37))
        assertTrue(LocalNetworkPermissionHelper.requiresRuntimePermission(sdkInt = 38, targetSdk = 37))
    }

    @Test
    fun `on Android 16 (API 36) local network permission is reported as NOT_REQUIRED`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(
            LocalNetworkPermissionStatus.NOT_REQUIRED,
            LocalNetworkPermissionHelper.checkStatus(context),
        )
        val info = LocalNetworkPermissionHelper.readRuntimeInfo(context)
        assertEquals(36, info.sdkInt)
        assertEquals(LocalNetworkPermissionStatus.NOT_REQUIRED, info.localNetworkStatus)
    }

    @Test
    fun `MainUiState flags denied local network permission accurately`() {
        val granted = MainUiState(
            deviceRuntimeInfo = DeviceRuntimeInfo(
                androidRelease = "17",
                sdkInt = 37,
                targetSdk = 37,
                localNetworkStatus = LocalNetworkPermissionStatus.GRANTED,
            )
        )
        val notRequired = MainUiState(
            deviceRuntimeInfo = DeviceRuntimeInfo(
                androidRelease = "16",
                sdkInt = 36,
                targetSdk = 37,
                localNetworkStatus = LocalNetworkPermissionStatus.NOT_REQUIRED,
            )
        )
        val denied = MainUiState(
            deviceRuntimeInfo = DeviceRuntimeInfo(
                androidRelease = "17",
                sdkInt = 37,
                targetSdk = 37,
                localNetworkStatus = LocalNetworkPermissionStatus.DENIED,
            )
        )
        assertFalse(granted.isLocalNetworkPermissionDenied)
        assertFalse(notRequired.isLocalNetworkPermissionDenied)
        assertTrue(denied.isLocalNetworkPermissionDenied)
    }

    @Test
    fun `ActivityLogScreen displays Android API, targetSdk, and local network permission status`() {
        composeTestRule.setContent {
            VisorLanTheme {
                ActivityLogScreen(
                    entries = emptyList(),
                    networkSnapshot = NetworkSnapshot(
                        isWifiConnected = true,
                        transportLabel = "Wi-Fi",
                        localIpv4 = "192.168.18.37",
                        hasActiveNetwork = true,
                    ),
                    targetHost = "192.168.18.3",
                    targetPort = "5000",
                    connectionState = ConnectionState.Disconnected,
                    lastConnectLatencyMs = null,
                    onBuildPlainTextExport = { "" },
                    onClearLog = {},
                    onBack = {},
                    deviceRuntimeInfo = DeviceRuntimeInfo(
                        androidRelease = "17",
                        sdkInt = 37,
                        targetSdk = 37,
                        localNetworkStatus = LocalNetworkPermissionStatus.DENIED,
                    ),
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("diag_local_network_permission").assertIsDisplayed()
        composeTestRule.onNodeWithText("Android 17 (API 37)").assertIsDisplayed()
        composeTestRule.onNodeWithText("API 37").assertIsDisplayed()
        composeTestRule.onNodeWithText(LocalNetworkPermissionStatus.DENIED.label).assertIsDisplayed()
    }
}
