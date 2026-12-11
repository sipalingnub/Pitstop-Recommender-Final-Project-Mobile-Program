package com.example.pitstoprecommender.domain.recommendation

import com.example.pitstoprecommender.core.util.Format
import com.example.pitstoprecommender.domain.model.DetourMethod
import com.example.pitstoprecommender.domain.model.DetourMetrics
import com.example.pitstoprecommender.domain.model.PoiCandidate
import com.example.pitstoprecommender.domain.model.ScoreBreakdown

/**
 * Deterministic explanations used when the AI backend is unavailable (and as a safety net
 * for any candidate the AI did not cover). Only facts from OSM tags and computed metrics are used.
 */
object ExplanationTemplates {

    fun explain(c: PoiCandidate, m: DetourMetrics, s: ScoreBreakdown): String {
        val parts = mutableListOf<String>()
        val type = CategoryClassifier.typeLabel(c.tags) ?: c.category.label.lowercase()
        val where = when {
            m.routeFraction < 0.2 -> "early in your trip"
            m.routeFraction > 0.8 -> "near the end of your trip"
            else -> "about ${Format.percent(m.routeFraction)} of the way along your route"
        }
        val article = if (type.first().lowercaseChar() in "aeiou") "an" else "a"
        parts += "${c.displayName} is $article $type $where, ${Format.distance(m.distanceToRouteMeters)} from the route."

        val negligible = m.extraDistanceMeters < 100 && m.extraDurationSeconds < 60
        val estimated = if (m.method == DetourMethod.ESTIMATED) " (estimated)" else ""
        parts += if (negligible) "It is practically on your way: stopping adds less than a minute$estimated."
        else "Stopping here adds ${Format.extraDistance(m.extraDistanceMeters)} and ${Format.extraDuration(m.extraDurationSeconds)} to the journey$estimated."

        when {
            negligible -> Unit
            s.detourEfficiency >= 0.8 -> parts += "That is a very small detour for this trip."
            s.detourEfficiency < 0.35 -> parts += "The detour is near your limit, so it suits a longer break."
        }
        if (s.routeSuitability >= 0.85 && m.routeFraction in 0.25..0.75) parts += "Its mid-trip position makes it a good time to take a break."

        c.tags["cuisine"]?.let { parts += "OSM lists cuisine: ${it.replace(';', ',').replace('_', ' ')}." }
        c.tags["opening_hours"]?.let { parts += "Opening hours on OSM: $it (verify before going)." }
        if (c.tags["wheelchair"] == "yes") parts += "Tagged as wheelchair accessible."
        if (c.tags["opening_hours"] == null && s.metadataQuality < 0.5) parts += "OSM has limited details for this place."
        return parts.joinToString(" ")
    }
}
