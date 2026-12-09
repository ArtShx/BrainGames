package com.example.braingames.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme = darkColorScheme(
    primary = SteelAccent,
    onPrimary = SteelButtonText,
    primaryContainer = SteelTeal,
    onPrimaryContainer = SteelTextPrimary,
    secondary = SteelTeal,
    onSecondary = SteelButtonText,
    secondaryContainer = SteelAccent,
    onSecondaryContainer = SteelButtonText,
    tertiary = SteelStar,
    onTertiary = SteelNavy,
    background = SteelNavy,
    onBackground = SteelTextPrimary,
    surface = SteelSurface,
    onSurface = SteelTextPrimary,
    surfaceVariant = SteelCell,
    onSurfaceVariant = SteelTextDim,
    surfaceTint = SteelAccent,
    surfaceDim = SteelNavy,
    surfaceBright = SteelSurfaceVariant,
    surfaceContainerLowest = SteelNavyDeep,
    surfaceContainerLow = SteelSurface,
    surfaceContainer = SteelSurfaceMid,
    surfaceContainerHigh = SteelSurfaceHigh,
    surfaceContainerHighest = SteelSurfaceVariant
)

@Composable
fun BrainGamesTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = Typography,
        content = content
    )
}
