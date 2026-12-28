package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.MonitorHeart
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
import com.example.data.ConnectionState
import com.example.data.StreamStats
import com.example.ui.components.SectionCard
import com.example.ui.theme.MonoNumericStyle
import com.example.ui.theme.VisorLanThemeTokens
import java.util.Locale

@Composable
fun StatisticsSection(
    stats: StreamStats,
    connectionState: ConnectionState,
    modifier: Modifier = Modifier,
) {
    val statusColors = VisorLanThemeTokens.statusColors
    val placeholder = stringResource(R.string.stat_placeholder)

    val avgSizeLabel = if (stats.averageFrameBytes > 0) {
        String.format(Locale.US, "%.1f KB", stats.averageSizeKb)
    } else {
        placeholder
    }

    val bitrateLabel = if (stats.estimatedBytesPerSecond > 0L) {
        val kbps = stats.estimatedKbps
        if (kbps >= 1000.0) {
            String.format(Locale.US, "%.2f Mbps", kbps / 1000.0)
        } else {
            String.format(Locale.US, "%.0f kbps", kbps)
        }
    } else {
        placeholder
    }

    val connectionLabel = when (connectionState) {
        is ConnectionState.Disconnected -> stringResource(R.string.status_disconnected)
        is ConnectionState.Connecting -> stringResource(R.string.status_connecting)
        is ConnectionState.Connected -> "${connectionState.host}:${connectionState.port}"
        is ConnectionState.Reconnecting -> "Reintento #${connectionState.attempt} (${connectionState.secondsRemaining}s)"
        is ConnectionState.Error -> stringResource(R.string.status_error)
    }

    val connectionColor = when (connectionState) {
        is ConnectionState.Connected -> statusColors.connected
        is ConnectionState.Reconnecting -> statusColors.reconnecting
        is ConnectionState.Error -> MaterialTheme.colorScheme.error
        is ConnectionState.Connecting -> MaterialTheme.colorScheme.primary
        is ConnectionState.Disconnected -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    SectionCard(
        title = stringResource(R.string.section_statistics),
        icon = Icons.Outlined.MonitorHeart,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MetricTile(
                label = stringResource(R.string.stat_fps),
                value = if (stats.totalFramesSent > 0L) "${stats.sentFps}" else placeholder,
                accentColor = if (stats.sentFps > 0) statusColors.connected else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .testTag("stat_fps"),
            )
            MetricTile(
                label = stringResource(R.string.stat_resolution),
                value = stats.resolutionLabel,
                modifier = Modifier
                    .weight(1f)
                    .testTag("stat_resolution"),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MetricTile(
                label = stringResource(R.string.stat_avg_size),
                value = avgSizeLabel,
                modifier = Modifier
                    .weight(1f)
                    .testTag("stat_avg_size"),
            )
            MetricTile(
                label = stringResource(R.string.stat_bitrate),
                value = bitrateLabel,
                accentColor = if (stats.estimatedBytesPerSecond > 0L) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("stat_bitrate"),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MetricTile(
                label = stringResource(R.string.stat_frames_sent),
                value = stats.totalFramesSent.toString(),
                modifier = Modifier
                    .weight(1f)
                    .testTag("stat_frames_sent"),
            )
            MetricTile(
                label = stringResource(R.string.stat_frames_dropped),
                value = stats.totalFramesDropped.toString(),
                accentColor = if (stats.totalFramesDropped > 0L) {
                    statusColors.reconnecting
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("stat_frames_dropped"),
            )
        }

        // Estado de conexión compacto + nota de heartbeat
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, statusColors.hairlineBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.stat_connection_state),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = connectionLabel,
                        style = MonoNumericStyle.copy(
                            fontSize = MaterialTheme.typography.labelMedium.fontSize,
                            color = connectionColor,
                        ),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FavoriteBorder,
                        contentDescription = null,
                        tint = statusColors.subtleText,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = stringResource(R.string.stat_heartbeat),
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColors.subtleText,
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accentColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
    val statusColors = VisorLanThemeTokens.statusColors
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, statusColors.hairlineBorder),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = value,
                style = MonoNumericStyle.copy(
                    fontSize = MaterialTheme.typography.titleMedium.fontSize,
                    color = accentColor,
                ),
                maxLines = 1,
            )
        }
    }
}
