package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Tokens semánticos adicionales de estado para VisorLAN.
 */
@Immutable
data class VisorLanStatusColors(
    val connected: Color = SignalGreen,
    val connectedContainer: Color = SignalGreenContainer,
    val onConnectedContainer: Color = SignalGreenOnContainer,
    val reconnecting: Color = ReconnectAmber,
    val reconnectingContainer: Color = ReconnectAmberContainer,
    val onReconnectingContainer: Color = ReconnectAmberOnContainer,
    val subtleText: Color = TextMuted,
    val hairlineBorder: Color = HairlineBorder,
)

val LocalStatusColors = staticCompositionLocalOf { VisorLanStatusColors() }

private val VisorLanDarkColorScheme = darkColorScheme(
    primary = CyanPrimary,
    onPrimary = CyanOnPrimary,
    primaryContainer = CyanContainer,
    onPrimaryContainer = CyanOnContainer,
    secondary = SignalGreen,
    onSecondary = Color(0xFF032110),
    secondaryContainer = SignalGreenContainer,
    onSecondaryContainer = SignalGreenOnContainer,
    tertiary = ReconnectAmber,
    onTertiary = Color(0xFF281800),
    tertiaryContainer = ReconnectAmberContainer,
    onTertiaryContainer = ReconnectAmberOnContainer,
    background = ObsidianBackground,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBackground,
    surfaceContainerLow = SlateSurface,
    surfaceContainer = SlateElevated,
    surfaceContainerHigh = SlateHighest,
    surfaceContainerHighest = SlateHighest,
    outline = HairlineBorder,
    outlineVariant = Color(0xFF1D2735),
    error = CoralError,
    onError = CoralOnError,
    errorContainer = CoralErrorContainer,
    onErrorContainer = CoralOnErrorContainer,
)

private val VisorLanShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun VisorLanTheme(
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalStatusColors provides VisorLanStatusColors()) {
        MaterialTheme(
            colorScheme = VisorLanDarkColorScheme,
            typography = Typography,
            shapes = VisorLanShapes,
            content = content,
        )
    }
}

object VisorLanThemeTokens {
    val statusColors: VisorLanStatusColors
        @Composable get() = LocalStatusColors.current
}
