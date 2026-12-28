package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.SyncProblem
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ConnectionState
import com.example.ui.components.SectionCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.VisorLanThemeTokens

@Composable
fun ConnectionSection(
    hostInput: String,
    portInput: String,
    recentIps: List<String>,
    connectionState: ConnectionState,
    hostError: String?,
    portError: String?,
    onHostChanged: (String) -> Unit,
    onPortChanged: (String) -> Unit,
    onSelectRecentIp: (String) -> Unit,
    onRemoveRecentIp: (String) -> Unit,
    onConnectClicked: () -> Unit,
    onDisconnectClicked: () -> Unit,
    onStopRetriesClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = VisorLanThemeTokens.statusColors
    val inputsEnabled = connectionState !is ConnectionState.Connecting

    val (pillLabel, dotColor, bgColor, fgColor, pulsing) = when (connectionState) {
        is ConnectionState.Disconnected -> Quintuple(
            stringResource(R.string.status_disconnected),
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            false,
        )
        is ConnectionState.Connecting -> Quintuple(
            stringResource(R.string.status_connecting),
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            true,
        )
        is ConnectionState.Connected -> Quintuple(
            stringResource(R.string.status_connected),
            statusColors.connected,
            statusColors.connectedContainer,
            statusColors.onConnectedContainer,
            true,
        )
        is ConnectionState.Reconnecting -> Quintuple(
            stringResource(R.string.status_reconnecting),
            statusColors.reconnecting,
            statusColors.reconnectingContainer,
            statusColors.onReconnectingContainer,
            true,
        )
        is ConnectionState.Error -> Quintuple(
            stringResource(R.string.status_error),
            MaterialTheme.colorScheme.error,
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            false,
        )
    }

    SectionCard(
        title = stringResource(R.string.section_connection),
        icon = Icons.Outlined.Lan,
        modifier = modifier,
        trailing = {
            StatusPill(
                label = pillLabel,
                dotColor = dotColor,
                containerColor = bgColor,
                contentColor = fgColor,
                pulsing = pulsing,
                modifier = Modifier.testTag("connection_status_pill"),
            )
        },
    ) {
        val textFieldColors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = statusColors.hairlineBorder,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            errorBorderColor = MaterialTheme.colorScheme.error,
            cursorColor = MaterialTheme.colorScheme.primary,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            OutlinedTextField(
                value = hostInput,
                onValueChange = onHostChanged,
                enabled = inputsEnabled,
                singleLine = true,
                label = { Text(stringResource(R.string.label_ip_address)) },
                placeholder = {
                    Text(
                        text = stringResource(R.string.hint_ip_address),
                        fontFamily = JetBrainsMonoFontFamily,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Dns,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                isError = hostError != null,
                supportingText = hostError?.let { msg -> { Text(msg) } },
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Next,
                ),
                colors = textFieldColors,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .weight(1f)
                    .testTag("ip_input"),
            )

            OutlinedTextField(
                value = portInput,
                onValueChange = onPortChanged,
                enabled = inputsEnabled,
                singleLine = true,
                label = { Text(stringResource(R.string.label_port)) },
                placeholder = {
                    Text(
                        text = stringResource(R.string.hint_port),
                        fontFamily = JetBrainsMonoFontFamily,
                    )
                },
                isError = portError != null,
                supportingText = portError?.let { msg -> { Text(msg) } },
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (!connectionState.isConnected && !connectionState.isConnectingOrReconnecting) {
                            onConnectClicked()
                        }
                    },
                ),
                colors = textFieldColors,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .width(114.dp)
                    .testTag("port_input"),
            )
        }

        // Historial local de IPs recientes
        AnimatedVisibility(visible = recentIps.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = stringResource(R.string.label_recent_ips),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    recentIps.forEach { ip ->
                        val selected = hostInput.trim().equals(ip, ignoreCase = true)
                        Surface(
                            onClick = { if (inputsEnabled) onSelectRecentIp(ip) },
                            enabled = inputsEnabled,
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    statusColors.hairlineBorder
                                },
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("recent_ip_chip_$ip"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 12.dp, end = 2.dp),
                            ) {
                                Text(
                                    text = ip,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                                IconButton(
                                    onClick = { onRemoveRecentIp(ip) },
                                    modifier = Modifier.testTag("remove_recent_ip_$ip"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.cd_remove_recent_ip, ip),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Mensaje de error TCP claro
        AnimatedVisibility(visible = connectionState is ConnectionState.Error) {
            val errorMsg = (connectionState as? ConnectionState.Error)?.message.orEmpty()
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("connection_error_banner"),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SyncProblem,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = errorMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }

        // Botón principal de conexión / desconexión / detener reintentos
        when (connectionState) {
            is ConnectionState.Connected -> {
                OutlinedButton(
                    onClick = onDisconnectClicked,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("disconnect_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LinkOff,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_disconnect))
                }
            }
            is ConnectionState.Reconnecting -> {
                OutlinedButton(
                    onClick = onStopRetriesClicked,
                    border = BorderStroke(1.dp, statusColors.reconnecting),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = statusColors.reconnecting,
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("stop_retries_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_stop_retries))
                }
            }
            is ConnectionState.Connecting -> {
                Button(
                    onClick = {},
                    enabled = false,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("connect_button_loading"),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.status_connecting))
                }
            }
            else -> {
                Button(
                    onClick = onConnectClicked,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("connect_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cable,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_connect))
                }
            }
        }
    }
}

private data class Quintuple<A, B, C, D, E>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
    val fifth: E,
)
