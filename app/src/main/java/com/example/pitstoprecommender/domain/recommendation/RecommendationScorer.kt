package com.example.pitstoprecommender.domain.recommendation

import com.example.pitstoprecommender.domain.model.DetourMetrics
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.PoiCandidate
import com.example.pitstoprecommender.domain.model.ScoreBreakdown
import kotlin.math.abs

/**
 * Stage 2 of the recommender: transparent, deterministic scoring. Every component is in [0, 1].
 *
 *   score = 0.315·E + 0.18·C + 0.135·Q + 0.27·S + 0.10·A
 *
 *   (The original four weights 0.35/0.20/0.15/0.30 were scaled by 0.9 to make room for A,
 *   so their relative balance is unchanged.)
 *
 *   E  detour efficiency   = 1 − (0.6·extraTime/maxTime + 0.4·extraDist/maxDist)
 *   C  category relevance  = 1.0 if the category is a standing user preference, else 0.6
 *   Q  metadata quality    = share of useful OSM fields present (name, hours, contact, …)
 *   S  route suitability   = 0.7·position + 0.3·proximity
 *        position  = 1 when the stop lies between 20 % and 80 % of the trip, decreasing
 *                    linearly to 0 at the very start / end (a "pitstop" 1 km after departure
 *                    or 1 km before arrival is not useful, however small its detour)
 *        proximity = 1 − distanceToRoute / corridorWidth
 *   A  affordability (estimate from place type; OSM has no prices):
 *        restaurant = expensive 0.25, cafe = moderate 0.5, food court = neutral 0.75, else cheap 1.0
 *
 * Weights were tuned on a real 170 km Jakarta→Bandung trip: with a lower position weight, the
 * zero-detour restaurants in the dense city ends outranked every mid-trip rest area.
 */
object RecommendationScorer {

    const val W_DETOUR = 0.315
    const val W_CATEGORY = 0.18
    const val W_METADATA = 0.135
    const val W_ROUTE = 0.27
    const val W_AFFORDABLE = 0.10

    const val PRICE_EXPENSIVE = 0.25
    const val PRICE_MODERATE = 0.5
    const val PRICE_NEUTRAL = 0.75
    const val PRICE_CHEAP = 1.0

    const val CATEGORY_PREFERRED = 1.0
    const val CATEGORY_TRIP_ONLY = 0.6

    data class Context(
        val preferredCategories: Set<PitstopCategory>,
        val maxExtraDistanceMeters: Double,
        val maxExtraDurationSeconds: Double,
        val corridorMeters: Double,
    )

    fun score(candidate: PoiCandidate, metrics: DetourMetrics, ctx: Context): ScoreBreakdown {
        val e = detourEfficiency(metrics, ctx)
        val c = if (candidate.category in ctx.preferredCategories) CATEGORY_PREFERRED else CATEGORY_TRIP_ONLY
        val q = metadataQuality(candidate)
        val s = routeSuitability(metrics, ctx.corridorMeters)
        val a = affordability(candidate)
        val total = W_DETOUR * e + W_CATEGORY * c + W_METADATA * q + W_ROUTE * s + W_AFFORDABLE * a
        return ScoreBreakdown(e, c, q, s, a, total)
    }

    fun affordability(candidate: PoiCandidate): Double = when (candidate.tags["amenity"]) {
        "restaurant" -> PRICE_EXPENSIVE
        "cafe" -> PRICE_MODERATE
        "food_court" -> PRICE_NEUTRAL
        else -> PRICE_CHEAP
    }

    fun detourEfficiency(m: DetourMetrics, ctx: Context): Double {
        val t = normalize(m.extraDurationSeconds, ctx.maxExtraDurationSeconds)
        val d = normalize(m.extraDistanceMeters, ctx.maxExtraDistanceMeters)
        return (1.0 - (0.6 * t + 0.4 * d)).coerceIn(0.0, 1.0)
    }

    fun positionSuitability(fraction: Double): Double {
        val f = fraction.coerceIn(0.0, 1.0)
        val offCentre = abs(f - 0.5) // 0 … 0.5
        return if (offCentre <= 0.3) 1.0 else (1.0 - (offCentre - 0.3) / 0.2).coerceIn(0.0, 1.0)
    }

    fun routeSuitability(m: DetourMetrics, corridorMeters: Double): Double {
        val proximity = 1.0 - normalize(m.distanceToRouteMeters, corridorMeters)
        return (0.7 * positionSuitability(m.routeFraction) + 0.3 * proximity).coerceIn(0.0, 1.0)
    }

    /** OSM fields that make a stop easier to evaluate. Only presence is scored, never invented. */
    val QUALITY_FIELDS: List<List<String>> = listOf(
        listOf("name"),
        listOf("opening_hours"),
        listOf("website", "contact:website", "url"),
        listOf("phone", "contact:phone"),
        listOf("wheelchair"),
        listOf("cuisine", "description", "toilets", "fuel:diesel", "socket:type2", "viewpoint"),
        listOf("wikidata", "wikipedia", "image"),
        listOf("addr:street", "addr:city", "addr:full"),
    )

    fun metadataQuality(candidate: PoiCandidate): Double {
        val present = QUALITY_FIELDS.count { group -> group.any { !candidate.tags[it].isNullOrBlank() } }
        // Four populated groups already describe a place well; more is a bonus up to 1.0.
        return (present / 4.0).coerceIn(0.0, 1.0)
    }

    private fun normalize(value: Double, max: Double): Double =
        if (max <= 0.0) 1.0 else (value / max).coerceIn(0.0, 1.0)
}
