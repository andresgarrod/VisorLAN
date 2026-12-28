package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CaptureState
import com.example.data.ConnectionState
import com.example.ui.components.SectionCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.VisorLanThemeTokens

@Composable
fun StreamControlSection(
    connectionState: ConnectionState,
    captureState: CaptureState,
    canStartStream: Boolean,
    onStartStreamClicked: () -> Unit,
    onStopStreamClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = VisorLanThemeTokens.statusColors
    val isCapturing = captureState.isActive
    val isTransmitting = isCapturing && connectionState.isConnected

    SectionCard(
        title = stringResource(R.string.section_transmission),
        icon = Icons.Rounded.Cast,
        modifier = modifier,
    ) {
        // Indicadores de captura y transmisión
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StatusTile(
                title = stringResource(R.string.label_capture_indicator),
                statusText = when (captureState) {
                    is CaptureState.Capturing -> stringResource(R.string.status_capturing)
                    is CaptureState.Starting -> stringResource(R.string.status_connecting)
                    is CaptureState.RequestingPermission -> stringResource(R.string.status_connecting)
                    is CaptureState.StoppedBySystem -> stringResource(R.string.status_stopped_system)
                    is CaptureState.Error -> stringResource(R.string.status_error)
                    is CaptureState.Idle -> stringResource(R.string.status_idle)
                },
                active = isCapturing,
                dotColor = when {
                    isCapturing -> statusColors.connected
                    captureState is CaptureState.Error -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("capture_indicator"),
            )

            StatusTile(
                title = stringResource(R.string.label_stream_indicator),
                statusText = when {
                    isTransmitting -> stringResource(R.string.status_capturing)
                    isCapturing && connectionState is ConnectionState.Reconnecting ->
                        stringResource(R.string.status_reconnecting)
                    else -> stringResource(R.string.status_idle)
                },
                active = isTransmitting,
                dotColor = when {
                    isTransmitting -> statusColors.connected
                    isCapturing && connectionState is ConnectionState.Reconnecting -> statusColors.reconnecting
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("transmission_indicator"),
            )
        }

        // Banner ámbar de reconexión automática mientras la captura sigue viva
        AnimatedVisibility(visible = connectionState is ConnectionState.Reconnecting) {
            val rec = connectionState as? ConnectionState.Reconnecting
            if (rec != null) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = statusColors.reconnectingContainer,
                    border = BorderStroke(1.dp, statusColors.reconnecting.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reconnecting_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Sync,
                            contentDescription = null,
                            tint = statusColors.reconnecting,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(
                                    R.string.reconnect_detail,
                                    rec.attempt,
                                    rec.secondsRemaining,
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                color = statusColors.onReconnectingContainer,
                            )
                            Text(
                                text = stringResource(R.string.reconnect_keep_capture),
                                style = MaterialTheme.typography.bodySmall,
                                color = statusColors.onReconnectingContainer.copy(alpha = 0.85f),
                            )
                        }
                    }
                }
            }
        }

        // Botones Iniciar / Detener transmisión
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onStartStreamClicked,
                enabled = canStartStream,
                colors = ButtonDefaults.buttonColors(
                    containerColor = statusColors.connected,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    disabledContentColor = statusColors.subtleText,
                ),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .testTag("start_stream_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Cast,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.action_start_stream),
                    maxLines = 1,
                )
            }

            Button(
                onClick = onStopStreamClicked,
                enabled = isCapturing,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    disabledContentColor = statusColors.subtleText,
                ),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .testTag("stop_stream_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.StopCircle,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.action_stop_stream),
                    maxLines = 1,
                )
            }
        }

        // Guía contextual del flujo separado
        val hintText = when {
            isTransmitting -> null
            !connectionState.isConnected && !isCapturing -> stringResource(R.string.hint_connect_first)
            connectionState.isConnected && !isCapturing -> stringResource(R.string.hint_ready_to_stream)
            else -> null
        }

        if (hintText != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = hintText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Security,
                contentDescription = null,
                tint = statusColors.subtleText,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = stringResource(R.string.hint_only_view),
                style = MaterialTheme.typography.bodySmall,
                color = statusColors.subtleText,
            )
        }
    }
}

@Composable
private fun StatusTile(
    title: String,
    statusText: String,
    active: Boolean,
    dotColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    val statusColors = VisorLanThemeTokens.statusColors
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(
            width = 1.dp,
            color = if (active) dotColor.copy(alpha = 0.45f) else statusColors.hairlineBorder,
        ),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            StatusPill(
                label = statusText,
                dotColor = dotColor,
                containerColor = dotColor.copy(alpha = 0.14f),
                contentColor = if (active) dotColor else MaterialTheme.colorScheme.onSurfaceVariant,
                pulsing = active,
            )
        }
    }
}
