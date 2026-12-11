package com.example.pitstoprecommender.presentation.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * App palette. Every colour switches with dark mode, so screens that read these values
 * follow the Settings choice. PitstopTheme sets [dark] on each composition.
 */
object PitstopColor {
    var dark: Boolean by mutableStateOf(false)

    val Navy: Color get() = if (dark) Color(0xFFE6F1F8) else Color(0xFF1B365D)
    val Blue: Color get() = if (dark) Color(0xFF3A8FCB) else Color(0xFF005A9C)
    val Sky: Color get() = if (dark) Color(0xFF5AB4E8) else Color(0xFF60C1E4)
    val Ice: Color get() = if (dark) Color(0xFF28435E) else Color(0xFFA0E0EF)
    val Background: Color get() = if (dark) Color(0xFF0E1A27) else Color(0xFFF5FBFE)
    val Surface: Color get() = if (dark) Color(0xFF172A3F) else Color(0xFFFFFFFF)
    val Glass: Color get() = if (dark) Color(0xCC172A3F) else Color(0xB8FFFFFF)
}