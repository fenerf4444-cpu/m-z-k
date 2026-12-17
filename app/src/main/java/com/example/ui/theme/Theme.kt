package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val MelodiDarkColorScheme = darkColorScheme(
    primary = SpotifyEmerald,
    onPrimary = BackgroundObsidian,
    primaryContainer = EmeraldDeep,
    onPrimaryContainer = EmeraldBright,
    secondary = AnatolianAmber,
    onSecondary = BackgroundObsidian,
    tertiary = CrimsonAccent,
    background = BackgroundObsidian,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = OutlineSubtle,
    outlineVariant = TextMuted
)

@Composable
fun MelodiTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MelodiDarkColorScheme,
        typography = MelodiTypography,
        content = content
    )
}
