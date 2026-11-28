package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val AstralisColorScheme = darkColorScheme(
    primary = CyanTelemetry,
    onPrimary = CosmicVoid,
    primaryContainer = CosmicPanelElevated,
    onPrimaryContainer = CyanGlow,
    secondary = AmberStar,
    onSecondary = CosmicVoid,
    tertiary = VioletNebula,
    onTertiary = CosmicVoid,
    background = CosmicVoid,
    onBackground = TextPrimary,
    surface = CosmicObsidian,
    onSurface = TextPrimary,
    surfaceVariant = CosmicPanel,
    onSurfaceVariant = TextSecondary,
    outline = CosmicBorder,
    outlineVariant = CosmicBorderBright,
    error = CrimsonAlert,
    onError = CosmicVoid
)

@Composable
fun AstralisTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = AstralisColorScheme,
        typography = AstralisTypography,
        content = content
    )
}
