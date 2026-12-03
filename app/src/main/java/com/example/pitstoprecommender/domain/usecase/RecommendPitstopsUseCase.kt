package com.example.pitstoprecommender.domain.usecase

import com.example.pitstoprecommender.core.network.AppError
import com.example.pitstoprecommender.core.network.AppResult
import com.example.pitstoprecommender.core.util.GeoUtils
import com.example.pitstoprecommender.domain.model.DetourMethod
import com.example.pitstoprecommender.domain.model.DetourMetrics
import com.example.pitstoprecommender.domain.model.ExplanationSource
import com.example.pitstoprecommender.domain.model.PoiCandidate
import com.example.pitstoprecommender.domain.model.Recommendation
import com.example.pitstoprecommender.domain.model.RecommendationResult
import com.example.pitstoprecommender.domain.model.Route
import com.example.pitstoprecommender.domain.model.TripRequest
import com.example.pitstoprecommender.domain.recommendation.CandidateFilter
import com.example.pitstoprecommender.domain.recommendation.CategoryClassifier
import com.example.pitstoprecommender.domain.recommendation.DetourCalculator
import com.example.pitstoprecommender.domain.recommendation.ExplanationTemplates
import com.example.pitstoprecommender.domain.recommendation.RecommendationScorer
import com.example.pitstoprecommender.domain.repository.AiExplanationRepository
import com.example.pitstoprecommender.domain.repository.ExplanationFacts
import com.example.pitstoprecommender.domain.repository.PoiRepository
import com.example.pitstoprecommender.domain.repository.RoutingRepository
import com.example.pitstoprecommender.domain.repository.TripFacts
import com.example.pitstoprecommender.domain.model.PitstopCategory
import kotlin.math.roundToInt

enum class PlanStage(val label: String) {
    ROUTING("Calculating route…"),
    SEARCHING("Searching places along the route…"),
    DETOURS("Measuring detours on the road network…"),
    RANKING("Ranking pitstops…"),
    EXPLAINING("Writing explanations…"),
}

/**
 * The end-to-end recommendation pipeline.
 *
 * 1. Route O→D (OSRM).
 * 2. Corridor search: Overpass `around` on the simplified route polyline.
 * 3. Geometry: distance to route + position along route for each place; drop out-of-corridor.
 * 4. Pre-selection: nearest N per category (keeps routing-table calls small and polite).
 * 5. Detours: OSRM table → O→P, P→D, O→D on the road network (estimate as fallback).
 * 6. Stage 1 filter (hard limits) → Stage 2 scoring → Stage 3 explanations (AI or template).
 */
class RecommendPitstopsUseCase(
    private val routing: RoutingRepository,
    private val pois: PoiRepository,
    private val ai: AiExplanationRepository,
) {
    data class Config(
        val perCategoryForDetour: Int = 12,
        val maxResults: Int = 25,
        val maxAiItems: Int = 12,
        val maxCorridorPoints: Int = 120,
    )

    /** Corridor half-width: a stop d meters off-route costs ≈ 2·d·1.4 extra, so d ≈ maxExtra / 2.8. */
    fun corridorMeters(maxExtraKm: Double): Int = (maxExtraKm * 1000 / 2.8).roundToInt().coerceIn(250, 2500)

    suspend fun execute(
        request: TripRequest,
        preferredCategories: Set<PitstopCategory>,
        config: Config = Config(),
        onRoute: (Route) -> Unit = {},
        onStage: (PlanStage) -> Unit = {},
    ): AppResult<RecommendationResult> {
        if (!request.origin.point.isValid || !request.destination.point.isValid) return AppResult.Err(AppError.InvalidCoordinates)
        if (request.categories.isEmpty()) return AppResult.Err(AppError.Other("Select at least one pitstop category."))
        val warnings = mutableListOf<String>()

        // 1. Route
        onStage(PlanStage.ROUTING)
        val route = when (val r = routing.route(listOf(request.origin.point, request.destination.point), request.mode)) {
            is AppResult.Ok -> r.value
            is AppResult.Err -> return r
        }
        if (route.geometry.size < 2) return AppResult.Err(AppError.NoRoute)
        onRoute(route)

        // 2. Corridor search
        onStage(PlanStage.SEARCHING)
        val corridor = corridorMeters(request.maxExtraDistanceKm)
        val simplified = GeoUtils.simplifyToMaxPoints(route.geometry, config.maxCorridorPoints, startToleranceMeters = corridor / 5.0)
        val found = when (val r = pois.findAlongRoute(simplified, corridor, request.categories)) {
            is AppResult.Ok -> {
                if (r.value.failedCategories.isNotEmpty()) {
                    warnings += "Couldn't load ${r.value.failedCategories.keys.joinToString { it.label }} " +
                        "(${r.value.failedCategories.values.first().userMessage}) Other categories are shown."
                }
                r.value.candidates
            }
            is AppResult.Err -> return AppResult.Err(r.error)
        }
        if (found.isEmpty()) {
            return AppResult.Ok(RecommendationResult(route, emptyList(), 0, 0, warnings + "No matching places were found within ${corridor} m of the route."))
        }

        // 3. Geometry against the full-resolution route
        val withGeo = found.mapNotNull { c ->
            if (!c.point.isValid) return@mapNotNull null
            val proj = DetourCalculator.relationToRoute(c.point, route.geometry)
            // Simplification can shift the line slightly; allow 25 % slack.
            if (proj.distanceMeters > corridor * 1.25) null else CandidateFilter.Located(c, proj.distanceMeters, proj.fraction)
        }

        // 4. Pre-select (spread along the route)
        val pre = CandidateFilter.preselect(withGeo, config.perCategoryForDetour)
        val fractionById = withGeo.associate { it.candidate.id to it.routeFraction }
        val distById = withGeo.associate { it.candidate.id to it.distanceToRoute }

        // 5. Detours on the road network
        onStage(PlanStage.DETOURS)
        val candidates = pre.map { it.candidate }
        val metrics: List<DetourMetrics> =
            when (val m = routing.detourMatrix(request.origin.point, request.destination.point, candidates.map { it.point }, request.mode)) {
                is AppResult.Ok -> candidates.mapIndexed { i, c ->
                    val op = m.value.originToStop.getOrNull(i)
                    val pd = m.value.stopToDestination.getOrNull(i)
                    if (op == null || pd == null) {
                        DetourCalculator.estimate(distById.getValue(c.id), fractionById.getValue(c.id), route, request.mode.fallbackSpeedKmh)
                    } else {
                        DetourCalculator.fromRoadNetwork(
                            op.distanceMeters, pd.distanceMeters, m.value.originToDestination.distanceMeters,
                            op.durationSeconds, pd.durationSeconds, m.value.originToDestination.durationSeconds,
                            distById.getValue(c.id), fractionById.getValue(c.id),
                        )
                    }
                }
                is AppResult.Err -> {
                    warnings += "Road-network detours unavailable (${m.error.userMessage}). Showing estimated detours."
                    candidates.map { c ->
                        DetourCalculator.estimate(distById.getValue(c.id), fractionById.getValue(c.id), route, request.mode.fallbackSpeedKmh)
                    }
                }
            }

        // 6a. Stage 1: hard filter
        onStage(PlanStage.RANKING)
        val limits = CandidateFilter.Limits(request.categories, request.maxExtraDistanceKm * 1000, request.maxExtraMinutes * 60.0)
        val passed = candidates.zip(metrics).filter { (c, m) -> CandidateFilter.check(c, m, limits) == null }

        // 6b. Stage 2: score
        val ctx = RecommendationScorer.Context(
            preferredCategories = preferredCategories,
            maxExtraDistanceMeters = limits.maxExtraDistanceMeters,
            maxExtraDurationSeconds = limits.maxExtraDurationSeconds,
            corridorMeters = corridor.toDouble(),
        )
        val ranked = passed
            .map { (c, m) -> Triple(c, m, RecommendationScorer.score(c, m, ctx)) }
            .sortedByDescending { it.third.total }
            .take(config.maxResults)

        // 6c. Stage 3: explanations
        val aiTexts: Map<String, String> = if (ranked.isNotEmpty() && ai.isConfigured) {
            onStage(PlanStage.EXPLAINING)
            val trip = TripFacts(
                origin = request.origin.name, destination = request.destination.name, travelMode = request.mode.label,
                routeDistanceKm = route.distanceMeters / 1000, routeDurationMin = route.durationSeconds / 60,
            )
            val facts = ranked.take(config.maxAiItems).map { (c, m, _) -> factsFor(c, m) }
            when (val r = ai.explain(trip, facts)) {
                is AppResult.Ok -> r.value
                is AppResult.Err -> {
                    warnings += "AI explanations unavailable (${r.error.userMessage}). Using rule-based explanations."
                    emptyMap()
                }
            }
        } else emptyMap()

        val recommendations = ranked.map { (c, m, s) ->
            val ai = aiTexts[c.id]
            Recommendation(
                candidate = c, metrics = m, score = s,
                explanation = ai ?: ExplanationTemplates.explain(c, m, s),
                explanationSource = if (ai != null) ExplanationSource.AI else ExplanationSource.TEMPLATE,
            )
        }
        if (recommendations.isEmpty()) warnings += "Places were found, but none fit your detour limits. Try a larger maximum detour."
        return AppResult.Ok(RecommendationResult(route, recommendations, found.size, candidates.size, warnings))
    }

    companion object {
        /** OSM tags that are safe, factual context for the AI. */
        val AI_FACT_KEYS = listOf(
            "cuisine", "opening_hours", "wheelchair", "brand", "operator", "description", "toilets",
            "fuel:diesel", "socket:type2", "internet_access", "outdoor_seating", "takeaway", "diet:vegetarian", "diet:halal",
        )

        fun factsFor(c: PoiCandidate, m: DetourMetrics) = ExplanationFacts(
            id = c.id,
            name = c.displayName,
            category = c.category.label,
            placeType = CategoryClassifier.typeLabel(c.tags),
            extraDistanceKm = (m.extraDistanceMeters / 100).roundToInt() / 10.0,
            extraMinutes = (m.extraDurationSeconds / 6).roundToInt() / 10.0,
            distanceToRouteM = m.distanceToRouteMeters.roundToInt(),
            positionPercent = (m.routeFraction * 100).roundToInt(),
            detourEstimated = m.method == DetourMethod.ESTIMATED,
            osmFacts = AI_FACT_KEYS.mapNotNull { k -> c.tags[k]?.take(120)?.let { k to it } }.toMap(),
        )
    }
}
