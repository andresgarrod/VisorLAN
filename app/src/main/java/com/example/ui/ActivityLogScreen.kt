package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ConnectionState
import com.example.diagnostics.DeviceRuntimeInfo
import com.example.diagnostics.LocalNetworkPermissionStatus
import com.example.diagnostics.LogEntry
import com.example.diagnostics.LogLevel
import com.example.diagnostics.NetworkSnapshot
import com.example.ui.components.SectionCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MonoNumericStyle
import com.example.ui.theme.VisorLanThemeTokens
import kotlinx.coroutines.launch

/**
 * Tarjeta de acceso compacto a «Registro de actividad» mostrada en la pantalla principal.
 */
@Composable
fun ActivityLogEntryCard(
    entries: List<LogEntry>,
    onOpenLog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = VisorLanThemeTokens.statusColors
    val errorCount = remember(entries) { entries.count { it.level == LogLevel.ERROR } }
    val latest = entries.lastOrNull()

    SectionCard(
        title = stringResource(R.string.section_activity_log),
        icon = Icons.Outlined.Article,
        modifier = modifier,
        trailing = {
            if (errorCount > 0) {
                StatusPill(
                    label = stringResource(R.string.log_errors_badge, errorCount),
                    dotColor = MaterialTheme.colorScheme.error,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )
            } else {
                Text(
                    text = stringResource(R.string.log_events_count, entries.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    ) {
        if (latest != null) {
            val latestColor = when (latest.level) {
                LogLevel.ERROR -> MaterialTheme.colorScheme.error
                LogLevel.WARNING -> statusColors.reconnecting
                LogLevel.INFO -> MaterialTheme.colorScheme.primary
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, statusColors.hairlineBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = "${latest.formatTime()} · ${latest.level.label} · ${latest.category.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = latestColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = latest.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            Text(
                text = stringResource(R.string.log_empty_state),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        OutlinedButton(
            onClick = onOpenLog,
            shape = MaterialTheme.shapes.medium,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.primary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("open_activity_log_button"),
        ) {
            Text(stringResource(R.string.action_open_log))
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * Pantalla completa de «Registro de actividad» para diagnóstico técnico detallado.
 */
@Composable
fun ActivityLogScreen(
    entries: List<LogEntry>,
    networkSnapshot: NetworkSnapshot,
    targetHost: String,
    targetPort: String,
    connectionState: ConnectionState,
    lastConnectLatencyMs: Long?,
    onBuildPlainTextExport: () -> String,
    onClearLog: () -> Unit,
    onBack: () -> Unit,
    deviceRuntimeInfo: DeviceRuntimeInfo = DeviceRuntimeInfo(),
) {
    BackHandler(onBack = onBack)

    val statusColors = VisorLanThemeTokens.statusColors
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var showClearDialog by remember { mutableStateOf(false) }
    var copiedBannerVisible by remember { mutableStateOf(false) }
    var autoScrollEnabled by remember { mutableStateOf(true) }

    val isAtBottom by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            if (total == 0) true
            else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= total - 2
            }
        }
    }

    LaunchedEffect(isAtBottom) {
        autoScrollEnabled = isAtBottom
    }

    // Desplazamiento automático hacia el evento más reciente.
    LaunchedEffect(entries.size) {
        if (entries.isNotEmpty() && autoScrollEnabled) {
            listState.animateScrollToItem(entries.lastIndex)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Cabecera de navegación
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, statusColors.hairlineBorder),
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("activity_log_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.section_activity_log),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = stringResource(R.string.activity_log_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Text(
                        text = stringResource(R.string.log_events_count, entries.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                // Resumen objetivo de diagnóstico de red
                NetworkDiagnosticsHeader(
                    snapshot = networkSnapshot,
                    targetHost = targetHost,
                    targetPort = targetPort,
                    connectionState = connectionState,
                    lastConnectLatencyMs = lastConnectLatencyMs,
                    deviceRuntimeInfo = deviceRuntimeInfo,
                )

                // Herramientas: Copiar registro completo y Limpiar registro
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            val text = onBuildPlainTextExport()
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard?.setPrimaryClip(
                                ClipData.newPlainText("Registro VisorLAN", text)
                            )
                            copiedBannerVisible = true
                        },
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("copy_log_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_copy_log),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                        )
                    }

                    OutlinedButton(
                        onClick = { showClearDialog = true },
                        enabled = entries.isNotEmpty(),
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(
                            1.dp,
                            if (entries.isNotEmpty()) {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                            } else {
                                statusColors.hairlineBorder
                            },
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("clear_log_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_clear_log),
                            maxLines = 1,
                        )
                    }
                }

                AnimatedVisibility(visible = copiedBannerVisible) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = statusColors.connectedContainer,
                        border = BorderStroke(1.dp, statusColors.connected.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("log_copied_banner"),
                    ) {
                        Text(
                            text = stringResource(R.string.log_copied_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = statusColors.onConnectedContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }

                // Lista cronológica de eventos
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, statusColors.hairlineBorder),
                ) {
                    if (entries.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.log_empty_state),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        Box(modifier = Modifier.fillMaxSize()) {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("activity_log_list"),
                            ) {
                                items(items = entries, key = { it.id }) { entry ->
                                    LogEntryRow(entry = entry)
                                }
                            }

                            if (!isAtBottom) {
                                SmallFloatingActionButton(
                                    onClick = {
                                        autoScrollEnabled = true
                                        coroutineScope.launch {
                                            listState.animateScrollToItem(entries.lastIndex)
                                        }
                                    },
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(12.dp)
                                        .testTag("log_scroll_bottom_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.KeyboardArrowDown,
                                        contentDescription = stringResource(R.string.action_scroll_to_latest),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = stringResource(R.string.log_clear_confirm_title),
                    style = MaterialTheme.typography.titleMedium,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.log_clear_confirm_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onClearLog()
                        copiedBannerVisible = false
                        showClearDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.testTag("confirm_clear_log_button"),
                ) {
                    Text(stringResource(R.string.log_clear_confirm_action))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearDialog = false },
                    modifier = Modifier.testTag("cancel_clear_log_button"),
                ) {
                    Text(stringResource(R.string.log_clear_cancel_action))
                }
            },
        )
    }
}

@Composable
private fun NetworkDiagnosticsHeader(
    snapshot: NetworkSnapshot,
    targetHost: String,
    targetPort: String,
    connectionState: ConnectionState,
    lastConnectLatencyMs: Long?,
    deviceRuntimeInfo: DeviceRuntimeInfo = DeviceRuntimeInfo(),
) {
    val statusColors = VisorLanThemeTokens.statusColors
    val tcpStatus = when (connectionState) {
        is ConnectionState.Connected -> "Conectado"
        is ConnectionState.Connecting -> "Conectando…"
        is ConnectionState.Reconnecting -> "Reconectando #${connectionState.attempt} (${connectionState.secondsRemaining}s)"
        is ConnectionState.Error -> "Error"
        is ConnectionState.Disconnected -> "Desconectado"
    }
    val serverTarget = "${targetHost.trim().ifEmpty { "—" }}:${targetPort.trim().ifEmpty { "—" }}"
    val latencyLabel = lastConnectLatencyMs?.let { "$it ms" } ?: "—"

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, statusColors.hairlineBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("network_diagnostics_card"),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Wifi,
                    contentDescription = null,
                    tint = if (snapshot.isWifiConnected) statusColors.connected else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = "${stringResource(R.string.log_diag_wifi)}: ${if (snapshot.isWifiConnected) stringResource(R.string.log_diag_wifi_on) else stringResource(R.string.log_diag_wifi_off)} (${snapshot.transportLabel})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                InlineDiagItem(
                    label = stringResource(R.string.log_diag_local_ip),
                    value = snapshot.localIpv4 ?: "—",
                    modifier = Modifier.weight(1f),
                )
                InlineDiagItem(
                    label = stringResource(R.string.log_diag_target),
                    value = serverTarget,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                InlineDiagItem(
                    label = stringResource(R.string.log_diag_tcp),
                    value = tcpStatus,
                    modifier = Modifier.weight(1f),
                )
                InlineDiagItem(
                    label = stringResource(R.string.log_diag_latency),
                    value = latencyLabel,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                InlineDiagItem(
                    label = stringResource(R.string.log_diag_android),
                    value = deviceRuntimeInfo.androidSummary,
                    modifier = Modifier.weight(1.4f),
                )
                InlineDiagItem(
                    label = stringResource(R.string.log_diag_target_sdk),
                    value = if (deviceRuntimeInfo.targetSdk > 0) "API ${deviceRuntimeInfo.targetSdk}" else "—",
                    modifier = Modifier.weight(1f),
                )
            }
            val permColor = when (deviceRuntimeInfo.localNetworkStatus) {
                LocalNetworkPermissionStatus.DENIED -> MaterialTheme.colorScheme.error
                LocalNetworkPermissionStatus.GRANTED -> statusColors.connected
                LocalNetworkPermissionStatus.NOT_REQUIRED -> MaterialTheme.colorScheme.primary
            }
            InlineDiagItem(
                label = stringResource(R.string.log_diag_local_network_perm),
                value = deviceRuntimeInfo.localNetworkStatus.label,
                valueColor = permColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("diag_local_network_permission"),
            )
        }
    }
}

@Composable
private fun InlineDiagItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            text = value,
            style = MonoNumericStyle.copy(
                fontSize = MaterialTheme.typography.labelSmall.fontSize,
                color = valueColor,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LogEntryRow(entry: LogEntry) {
    val statusColors = VisorLanThemeTokens.statusColors
    val (accentColor, containerColor) = when (entry.level) {
        LogLevel.ERROR -> MaterialTheme.colorScheme.error to MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
        LogLevel.WARNING -> statusColors.reconnecting to statusColors.reconnectingContainer.copy(alpha = 0.55f)
        LogLevel.INFO -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("log_entry_${entry.id}"),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .background(
                                color = accentColor.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(6.dp),
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = entry.level.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = accentColor,
                        )
                    }
                    Text(
                        text = entry.category.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "· ${entry.stage}",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColors.subtleText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = entry.formatTime(),
                    style = MonoNumericStyle.copy(
                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
            }

            Text(
                text = entry.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (!entry.exceptionType.isNullOrBlank()) {
                Text(
                    text = buildString {
                        append(entry.exceptionType)
                        if (!entry.originalError.isNullOrBlank()) {
                            append(": ")
                            append(entry.originalError)
                        }
                    },
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                )
            }
        }
    }
}
