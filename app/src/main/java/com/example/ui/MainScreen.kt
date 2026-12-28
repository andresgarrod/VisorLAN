package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.FpsOption
import com.example.data.ResolutionOption
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VisorLanThemeTokens
import com.example.viewmodel.MainUiState

@Composable
fun MainScreen(
    uiState: MainUiState,
    onHostChanged: (String) -> Unit,
    onPortChanged: (String) -> Unit,
    onSelectRecentIp: (String) -> Unit,
    onRemoveRecentIp: (String) -> Unit,
    onConnectClicked: () -> Unit,
    onDisconnectClicked: () -> Unit,
    onStopRetriesClicked: () -> Unit,
    onResolutionSelected: (ResolutionOption) -> Unit,
    onFpsSelected: (FpsOption) -> Unit,
    onJpegQualityChanged: (Int) -> Unit,
    onKeepScreenOnChanged: (Boolean) -> Unit,
    onStartStreamClicked: () -> Unit,
    onStopStreamClicked: () -> Unit,
    onDismissBanner: () -> Unit,
    onToggleProtocolDialog: (Boolean) -> Unit,
    onRequestLocalNetworkPermission: () -> Unit = {},
    onToggleActivityLog: (Boolean) -> Unit = {},
    onClearActivityLog: () -> Unit = {},
    onBuildPlainTextLogExport: () -> String = { "" },
) {
    if (uiState.isActivityLogVisible) {
        ActivityLogScreen(
            entries = uiState.logEntries,
            networkSnapshot = uiState.networkSnapshot,
            targetHost = uiState.hostInput,
            targetPort = uiState.portInput,
            connectionState = uiState.connectionState,
            lastConnectLatencyMs = uiState.lastConnectLatencyMs,
            onBuildPlainTextExport = onBuildPlainTextLogExport,
            onClearLog = onClearActivityLog,
            onBack = { onToggleActivityLog(false) },
            deviceRuntimeInfo = uiState.deviceRuntimeInfo,
        )
        return
    }
    val primaryGlow = MaterialTheme.colorScheme.primary
    val bgColor = MaterialTheme.colorScheme.background

    Scaffold(
        containerColor = bgColor,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor)
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                primaryGlow.copy(alpha = 0.14f),
                                bgColor.copy(alpha = 0f),
                            ),
                            center = Offset(size.width * 0.15f, size.height * 0.04f),
                            radius = size.maxDimension * 0.55f,
                        ),
                        center = Offset(size.width * 0.15f, size.height * 0.04f),
                        radius = size.maxDimension * 0.55f,
                    )
                }
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isWideLayout = maxWidth >= 760.dp
                val scrollState = rememberScrollState()

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val containerModifier = if (isWideLayout) {
                        Modifier
                            .fillMaxWidth()
                            .widthIn(max = 1120.dp)
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .widthIn(max = 600.dp)
                    }

                    Column(
                        modifier = containerModifier,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        // Encabezado de marca
                        TopBrandHeader(
                            onProtocolInfoClicked = { onToggleProtocolDialog(true) },
                        )

                        // Aviso contextual (permiso denegado, parada del sistema, etc.)
                        AnimatedVisibility(visible = uiState.bannerMessage != null) {
                            val message = uiState.bannerMessage.orEmpty()
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("global_banner"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(
                                            onClick = onDismissBanner,
                                            modifier = Modifier.testTag("dismiss_banner_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Close,
                                                contentDescription = "Cerrar aviso",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    if (uiState.isLocalNetworkPermissionDenied) {
                                        TextButton(
                                            onClick = onRequestLocalNetworkPermission,
                                            modifier = Modifier.testTag("request_local_network_button"),
                                        ) {
                                            Text(
                                                text = stringResource(R.string.action_request_local_network),
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                ),
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (isWideLayout) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    ConnectionSection(
                                        hostInput = uiState.hostInput,
                                        portInput = uiState.portInput,
                                        recentIps = uiState.recentIps,
                                        connectionState = uiState.connectionState,
                                        hostError = uiState.hostError,
                                        portError = uiState.portError,
                                        onHostChanged = onHostChanged,
                                        onPortChanged = onPortChanged,
                                        onSelectRecentIp = onSelectRecentIp,
                                        onRemoveRecentIp = onRemoveRecentIp,
                                        onConnectClicked = onConnectClicked,
                                        onDisconnectClicked = onDisconnectClicked,
                                        onStopRetriesClicked = onStopRetriesClicked,
                                    )
                                    StreamSettings(
                                        config = uiState.config,
                                        isStreaming = uiState.captureState.isActive,
                                        onResolutionSelected = onResolutionSelected,
                                        onFpsSelected = onFpsSelected,
                                        onJpegQualityChanged = onJpegQualityChanged,
                                        onKeepScreenOnChanged = onKeepScreenOnChanged,
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    StreamControlSection(
                                        connectionState = uiState.connectionState,
                                        captureState = uiState.captureState,
                                        canStartStream = uiState.canStartStream,
                                        onStartStreamClicked = onStartStreamClicked,
                                        onStopStreamClicked = onStopStreamClicked,
                                    )
                                    StatisticsSection(
                                        stats = uiState.stats,
                                        connectionState = uiState.connectionState,
                                    )
                                    ActivityLogEntryCard(
                                        entries = uiState.logEntries,
                                        onOpenLog = { onToggleActivityLog(true) },
                                    )
                                }
                            }
                        } else {
                            ConnectionSection(
                                hostInput = uiState.hostInput,
                                portInput = uiState.portInput,
                                recentIps = uiState.recentIps,
                                connectionState = uiState.connectionState,
                                hostError = uiState.hostError,
                                portError = uiState.portError,
                                onHostChanged = onHostChanged,
                                onPortChanged = onPortChanged,
                                onSelectRecentIp = onSelectRecentIp,
                                onRemoveRecentIp = onRemoveRecentIp,
                                onConnectClicked = onConnectClicked,
                                onDisconnectClicked = onDisconnectClicked,
                                onStopRetriesClicked = onStopRetriesClicked,
                            )

                            StreamControlSection(
                                connectionState = uiState.connectionState,
                                captureState = uiState.captureState,
                                canStartStream = uiState.canStartStream,
                                onStartStreamClicked = onStartStreamClicked,
                                onStopStreamClicked = onStopStreamClicked,
                            )

                            StreamSettings(
                                config = uiState.config,
                                isStreaming = uiState.captureState.isActive,
                                onResolutionSelected = onResolutionSelected,
                                onFpsSelected = onFpsSelected,
                                onJpegQualityChanged = onJpegQualityChanged,
                                onKeepScreenOnChanged = onKeepScreenOnChanged,
                            )

                            StatisticsSection(
                                stats = uiState.stats,
                                connectionState = uiState.connectionState,
                            )

                            ActivityLogEntryCard(
                                entries = uiState.logEntries,
                                onOpenLog = { onToggleActivityLog(true) },
                            )
                        }

                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
    }

    if (uiState.isProtocolDialogVisible) {
        ProtocolInfoDialog(onDismiss = { onToggleProtocolDialog(false) })
    }
}

@Composable
private fun TopBrandHeader(
    onProtocolInfoClicked: () -> Unit,
) {
    val statusColors = VisorLanThemeTokens.statusColors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.ScreenShare,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Column {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.app_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, statusColors.hairlineBorder),
        ) {
            IconButton(
                onClick = onProtocolInfoClicked,
                modifier = Modifier.testTag("protocol_info_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Code,
                    contentDescription = stringResource(R.string.cd_protocol_info),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun ProtocolInfoDialog(
    onDismiss: () -> Unit,
) {
    val statusColors = VisorLanThemeTokens.statusColors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.protocol_dialog_title),
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Especificación compartida Android ↔ Python sobre TCP binario (sin JSON ni Base64):",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(1.dp, statusColors.hairlineBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "[4B BE uint32 len][datos JPEG]\n\n" +
                            "len == 0       → Heartbeat (3 s)\n" +
                            "1..5 242 880   → Fotograma JPEG (≤ 5 MB)\n" +
                            "len > 5 MB     → Cabecera inválida",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(12.dp),
                    )
                }
                Text(
                    text = "• Python lee la cabecera con struct.unpack('>I', header).\n" +
                        "• Si len == 0, descarta el mensaje sin intentar decodificar.\n" +
                        "• Reconexión automática: 1, 2, 5 y 10 s (fijo en 10 s).\n" +
                        "• TCP KeepAlive activo y socket anterior liberado al reconectar.",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Normal),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("protocol_dialog_close_button"),
            ) {
                Text(stringResource(R.string.protocol_dialog_close))
            }
        },
    )
}
