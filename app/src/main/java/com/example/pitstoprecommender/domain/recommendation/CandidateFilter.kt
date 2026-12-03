package com.example.pitstoprecommender.domain.recommendation

import com.example.pitstoprecommender.domain.model.DetourMetrics
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.PoiCandidate

/** Stage 1 of the recommender: hard constraints. Anything rejected here is never ranked. */
object CandidateFilter {

    enum class Rejection { CATEGORY, INVALID_COORDINATES, TOO_FAR_DISTANCE, TOO_LONG_DURATION, MISSING_NAME }

    data class Limits(
        val categories: Set<PitstopCategory>,
        val maxExtraDistanceMeters: Double,
        val maxExtraDurationSeconds: Double,
    )

    /** Returns null if the candidate passes, otherwise the first reason it was rejected. */
    fun check(candidate: PoiCandidate, metrics: DetourMetrics?, limits: Limits): Rejection? {
        if (candidate.category !in limits.categories) return Rejection.CATEGORY
        if (!candidate.point.isValid) return Rejection.INVALID_COORDINATES
        if (!candidate.hasName && CategoryClassifier.RULES.any { r ->
                r.requiresName && r.category == candidate.category && candidate.tags[r.key] in r.values
            }) return Rejection.MISSING_NAME
        if (metrics != null) {
            if (metrics.extraDistanceMeters > limits.maxExtraDistanceMeters) return Rejection.TOO_FAR_DISTANCE
            if (metrics.extraDurationSeconds > limits.maxExtraDurationSeconds) return Rejection.TOO_LONG_DURATION
        }
        return null
    }

    fun <T> apply(items: List<T>, limits: Limits, candidate: (T) -> PoiCandidate, metrics: (T) -> DetourMetrics?): List<T> =
        items.filter { check(candidate(it), metrics(it), limits) == null }

    /** A candidate with its geometric relation to the route. */
    data class Located(val candidate: PoiCandidate, val distanceToRoute: Double, val routeFraction: Double)

    /**
     * Pre-selection before the (rate-limited) routing-table call.
     *
     * Picking simply the [perCategory] places closest to the route fails on real data: dense
     * city streets at the start/end of a trip contain hundreds of places 0–30 m from the route
     * and crowd out the mid-trip stops that matter. So the route is split into [sections] equal
     * parts and candidates are taken round-robin from the sections (best first within each:
     * named, then closest), giving coverage along the whole journey.
     */
    fun preselect(candidates: List<Located>, perCategory: Int, sections: Int = 6): List<Located> =
        candidates.groupBy { it.candidate.category }.flatMap { (_, list) ->
            val queues = list.groupBy { (it.routeFraction * sections).toInt().coerceIn(0, sections - 1) }
                .toSortedMap()
                .values
                .map { bin -> ArrayDeque(bin.sortedWith(compareBy<Located>({ !it.candidate.hasName }, { it.distanceToRoute }))) }
            buildList {
                while (size < perCategory && queues.any { it.isNotEmpty() }) {
                    for (q in queues) if (size < perCategory) q.removeFirstOrNull()?.let(::add)
                }
            }
        }
}
