package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.FpsOption
import com.example.data.ResolutionOption
import com.example.data.StreamConfig
import com.example.ui.components.SectionCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.VisorLanThemeTokens
import kotlin.math.roundToInt

@Composable
fun StreamSettings(
    config: StreamConfig,
    isStreaming: Boolean,
    onResolutionSelected: (ResolutionOption) -> Unit,
    onFpsSelected: (FpsOption) -> Unit,
    onJpegQualityChanged: (Int) -> Unit,
    onKeepScreenOnChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = VisorLanThemeTokens.statusColors

    SectionCard(
        title = stringResource(R.string.section_quality),
        icon = Icons.Outlined.Tune,
        modifier = modifier,
        trailing = {
            if (isStreaming) {
                StatusPill(
                    label = stringResource(R.string.badge_live),
                    dotColor = statusColors.connected,
                    containerColor = statusColors.connectedContainer,
                    contentColor = statusColors.onConnectedContainer,
                    pulsing = true,
                )
            }
        },
    ) {
        // Resolución (ancho)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.label_resolution),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ResolutionOption.entries.forEach { option ->
                    val selected = config.resolution == option
                    SelectableSegment(
                        label = option.label,
                        selected = selected,
                        onClick = { onResolutionSelected(option) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("resolution_${option.widthPx}"),
                    )
                }
            }
        }

        // FPS objetivo
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.label_fps),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FpsOption.entries.forEach { option ->
                    val selected = config.fps == option
                    SelectableSegment(
                        label = "${option.label} fps",
                        selected = selected,
                        onClick = { onFpsSelected(option) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("fps_${option.fps}"),
                    )
                }
            }
        }

        // Calidad JPEG
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.label_jpeg_quality),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box(
                    modifier = Modifier
                        .background(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(8.dp),
                        )
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "${config.jpegQuality}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.testTag("jpeg_quality_value"),
                    )
                }
            }
            Slider(
                value = config.jpegQuality.toFloat(),
                onValueChange = { onJpegQualityChanged(it.roundToInt()) },
                valueRange = StreamConfig.MIN_JPEG_QUALITY.toFloat()..StreamConfig.MAX_JPEG_QUALITY.toFloat(),
                steps = (StreamConfig.MAX_JPEG_QUALITY - StreamConfig.MIN_JPEG_QUALITY) - 1,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                    activeTickColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.0f),
                    inactiveTickColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.0f),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("jpeg_quality_slider"),
            )
            Text(
                text = stringResource(R.string.live_tuning_hint),
                style = MaterialTheme.typography.bodySmall,
                color = statusColors.subtleText,
            )
        }

        HorizontalDivider(color = statusColors.hairlineBorder)

        // Mantener pantalla encendida
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.label_keep_screen_on),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.desc_keep_screen_on),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = config.keepScreenOn,
                onCheckedChange = onKeepScreenOnChanged,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                    uncheckedBorderColor = statusColors.hairlineBorder,
                ),
                modifier = Modifier.testTag("keep_screen_on_switch"),
            )
        }
    }
}

@Composable
private fun SelectableSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = VisorLanThemeTokens.statusColors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                statusColors.hairlineBorder
            },
        ),
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
            )
        }
    }
}
