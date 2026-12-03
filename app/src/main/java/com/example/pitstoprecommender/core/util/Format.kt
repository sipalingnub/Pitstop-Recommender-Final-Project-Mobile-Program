package com.example.pitstoprecommender.core.util

import java.util.Locale
import kotlin.math.roundToInt

object Format {
    fun distance(meters: Double): String = when {
        meters < 950 -> "${(meters / 10).roundToInt() * 10} m"
        meters < 10_000 -> String.format(Locale.US, "%.1f km", meters / 1000)
        else -> "${(meters / 1000).roundToInt()} km"
    }

    fun duration(seconds: Double): String {
        val totalMin = (seconds / 60).roundToInt()
        return when {
            totalMin < 1 -> "< 1 min"
            totalMin < 60 -> "$totalMin min"
            else -> "${totalMin / 60} h ${totalMin % 60} min"
        }
    }

    fun extraDistance(meters: Double): String = "+" + distance(meters)
    fun extraDuration(seconds: Double): String = if (seconds < 60) "+<1 min" else "+" + duration(seconds)
    fun percent(fraction: Double): String = "${(fraction * 100).roundToInt()}%"
}
