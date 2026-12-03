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

// ---- Paisley Park (Manga Version) palette ------------------------------------------------------
val PaisleyBody = Color(0xFFD85A7F)       // Primary (#D85A7F)
val PaisleyShadow = Color(0xFFA63A5B)     // Dark Primary / Shadow (#A63A5B)
val PaisleyHair = Color(0xFFF4A4C0)       // Surface Variant / Soft Pink (#F4A4C0)
val PaisleyAccent = Color(0xFFE0218A)     // Accent / Hot Pink (#E0218A)
val PaisleyLines = Color(0xFFFFFFFF)      // Lines / OnPrimary (#FFFFFF)
val PaisleyBlue = Color(0xFF3B82F6)       // Symbol Blue / Tertiary (#3B82F6)
val PaisleyYellow = Color(0xFFFACC15)     // Symbol Yellow / Secondary (#FACC15)

/** Ink colours for text on the light/soft fills of the palette (keeps contrast readable). */
private val PaisleyInk = Color(0xFF3B0A1E)
private val PaisleyInkSoft = Color(0xFF6B2A42)
private val YellowInk = Color(0xFF3A2E00)

/** Hex strings for MapLibre layers, which take colours as strings. */
const val PAISLEY_ACCENT_HEX = "#E0218A"
const val PAISLEY_BLUE_HEX = "#3B82F6"

private val LightColors = lightColorScheme(
    primary = PaisleyBody,
    onPrimary = PaisleyLines,
    primaryContainer = PaisleyHair,
    onPrimaryContainer = PaisleyInk,
    inversePrimary = PaisleyHair,
    secondary = PaisleyAccent,
    onSecondary = PaisleyLines,
    secondaryContainer = PaisleyYellow,
    onSecondaryContainer = YellowInk,
    tertiary = PaisleyBlue,
    onTertiary = PaisleyLines,
    tertiaryContainer = Color(0xFFDBEAFE),
    onTertiaryContainer = Color(0xFF0B2A5B),
    background = Color(0xFFFFF7FA),
    onBackground = PaisleyInk,
    surface = Color(0xFFFFF7FA),
    onSurface = PaisleyInk,
    surfaceVariant = PaisleyHair,
    onSurfaceVariant = PaisleyInkSoft,
    surfaceContainerLowest = PaisleyLines,
    surfaceContainerLow = Color(0xFFFFF0F5),
    surfaceContainer = Color(0xFFFFEAF1),
    surfaceContainerHigh = Color(0xFFFDE3EC),
    surfaceContainerHighest = Color(0xFFFBDCE7),
    outline = PaisleyShadow,
    outlineVariant = PaisleyHair,
)

private val DarkColors = darkColorScheme(
    primary = PaisleyHair,
    onPrimary = PaisleyInk,
    primaryContainer = PaisleyShadow,
    onPrimaryContainer = PaisleyLines,
    inversePrimary = PaisleyBody,
    secondary = PaisleyAccent,
    onSecondary = PaisleyLines,
    secondaryContainer = PaisleyYellow,
    onSecondaryContainer = YellowInk,
    tertiary = Color(0xFF93C5FD),
    onTertiary = Color(0xFF0B2A5B),
    tertiaryContainer = PaisleyBlue,
    onTertiaryContainer = PaisleyLines,
    background = Color(0xFF1C1116),
    onBackground = Color(0xFFFBE7EE),
    surface = Color(0xFF1C1116),
    onSurface = Color(0xFFFBE7EE),
    // #F4A4C0 is too bright as a fill behind light text in dark mode: use a deep tint of it.
    surfaceVariant = Color(0xFF4A2433),
    onSurfaceVariant = PaisleyHair,
    surfaceContainerLow = Color(0xFF241720),
    surfaceContainer = Color(0xFF2A1B24),
    surfaceContainerHigh = Color(0xFF33212C),
    surfaceContainerHighest = Color(0xFF3D2834),
    outline = PaisleyBody,
    outlineVariant = Color(0xFF5C2E40),
)

/** Rounded, chunky corners for the manga look: cards and chips use 16dp. */
private val PitstopShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Fixed brand palette (no dynamic colour) so category colours stay legible and consistent. */
@Composable
fun PitstopTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, shapes = PitstopShapes, content = content)
}
