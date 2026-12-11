package com.example.pitstoprecommender.presentation.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// ---- Pitstop palette (blue, from the Color Hunt palette) ----------------------------------------
val PitstopNavy = Color(0xFF1B365D)
val PitstopBlue = Color(0xFF005A9C)
val PitstopSky = Color(0xFF60C1E4)
val PitstopIce = Color(0xFFA0E0EF)
val PitstopBackground = Color(0xFFF5FBFE)
val PitstopWhite = Color(0xFFFFFFFF)

// Old names kept as aliases so existing references still compile.
val PaisleyBody = PitstopBlue
val PaisleyShadow = PitstopNavy
val PaisleyHair = PitstopIce
val PaisleyAccent = PitstopSky
val PaisleyLines = PitstopWhite
val PaisleyBlue = PitstopBlue
val PaisleyYellow = PitstopSky

/** Hex strings for MapLibre layers. The route stays magenta as in the mockup. */
const val PAISLEY_ACCENT_HEX = "#2A7EA6"
const val PAISLEY_BLUE_HEX = "#005A9C"

private val LightColors = lightColorScheme(
    primary = PitstopBlue,
    onPrimary = PitstopWhite,
    primaryContainer = PitstopIce,
    onPrimaryContainer = PitstopNavy,
    inversePrimary = PitstopSky,
    secondary = PitstopSky,
    onSecondary = PitstopNavy,
    secondaryContainer = PitstopIce,
    onSecondaryContainer = PitstopNavy,
    tertiary = PitstopNavy,
    onTertiary = PitstopWhite,
    tertiaryContainer = Color(0xFFD6EEF8),
    onTertiaryContainer = PitstopNavy,
    background = PitstopBackground,
    onBackground = PitstopNavy,
    surface = PitstopBackground,
    onSurface = PitstopNavy,
    surfaceVariant = PitstopIce,
    onSurfaceVariant = PitstopNavy,
    surfaceContainerLowest = PitstopWhite,
    surfaceContainerLow = Color(0xFFEFF9FC),
    surfaceContainer = Color(0xFFE6F6FB),
    surfaceContainerHigh = Color(0xFFDCF1F8),
    surfaceContainerHighest = Color(0xFFD2ECF5),
    outline = Color(0xFF5B7896),
    outlineVariant = PitstopIce,
)

private val DarkColors = darkColorScheme(
    primary = PitstopSky,
    onPrimary = PitstopNavy,
    primaryContainer = PitstopBlue,
    onPrimaryContainer = PitstopWhite,
    inversePrimary = PitstopBlue,
    secondary = PitstopSky,
    onSecondary = PitstopNavy,
    secondaryContainer = Color(0xFF1F4A6B),
    onSecondaryContainer = PitstopIce,
    tertiary = PitstopIce,
    onTertiary = PitstopNavy,
    tertiaryContainer = Color(0xFF1F4A6B),
    onTertiaryContainer = PitstopIce,
    background = Color(0xFF0B1A2E),
    onBackground = Color(0xFFE6F4FA),
    surface = Color(0xFF0B1A2E),
    onSurface = Color(0xFFE6F4FA),
    surfaceVariant = Color(0xFF1F3A56),
    onSurfaceVariant = PitstopIce,
    surfaceContainerLow = Color(0xFF112540),
    surfaceContainer = Color(0xFF15304F),
    surfaceContainerHigh = Color(0xFF1B3A5E),
    surfaceContainerHighest = Color(0xFF224669),
    outline = PitstopSky,
    outlineVariant = Color(0xFF2E4D6B),
)

/** Rounded, chunky corners: cards and chips use 16dp. */
private val PitstopShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Fixed brand palette (no dynamic colour), so the blue theme looks the same on every device. */
@Composable
fun PitstopTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, shapes = PitstopShapes, content = content)
}