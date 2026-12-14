package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val CopilotoDarkColorScheme = darkColorScheme(
    primary = ElectricAmber,
    onPrimary = ObsidianBackground,
    primaryContainer = ElectricAmberDark,
    onPrimaryContainer = ElectricAmber,
    secondary = SignalEmerald,
    onSecondary = ObsidianBackground,
    secondaryContainer = SignalEmeraldDark,
    onSecondaryContainer = SignalEmerald,
    tertiary = IceCyan,
    onTertiary = ObsidianBackground,
    tertiaryContainer = IceCyanDark,
    onTertiaryContainer = IceCyan,
    error = CrimsonAlert,
    onError = TextPrimary,
    errorContainer = CrimsonAlertDark,
    onErrorContainer = CrimsonAlert,
    background = ObsidianBackground,
    onBackground = TextPrimary,
    surface = CockpitSurface,
    onSurface = TextPrimary,
    surfaceVariant = CockpitSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBackground,
    surfaceContainerLow = CockpitSurface,
    surfaceContainer = CockpitSurfaceElevated,
    surfaceContainerHigh = CockpitSurfaceHighest,
    outline = CockpitBorder,
    outlineVariant = CockpitBorder
)

@Composable
fun CopilotoConductorTheme(
    content: @Composable () -> Unit
) {
    // Interfaz fija de alto contraste oscuro diseñada específicamente para uso en conducción
    MaterialTheme(
        colorScheme = CopilotoDarkColorScheme,
        typography = Typography,
        content = content
    )
}
