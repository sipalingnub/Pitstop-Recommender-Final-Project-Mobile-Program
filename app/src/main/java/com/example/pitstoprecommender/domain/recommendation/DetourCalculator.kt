package com.example.pitstoprecommender.domain.recommendation

import com.example.pitstoprecommender.core.util.GeoUtils
import com.example.pitstoprecommender.domain.model.DetourMethod
import com.example.pitstoprecommender.domain.model.DetourMetrics
import com.example.pitstoprecommender.domain.model.GeoPoint
import com.example.pitstoprecommender.domain.model.Route

/**
 * Detour maths.
 *
 *   extraDistance = d(O→P) + d(P→D) − d(O→D)
 *   extraDuration = t(O→P) + t(P→D) − t(O→D)
 *
 * All three terms must come from the same road-network source so they are comparable.
 * Three different quantities are kept separate on purpose:
 *  - straight-line distance (haversine between two points) — never used as a detour;
 *  - distance to the route (perpendicular distance to the polyline) — used for the corridor;
 *  - extra road-network distance — the real cost of the stop.
 */
object DetourCalculator {

    /** Detour from road-network legs. Small negative values (snapping noise) are clamped to 0. */
    fun fromRoadNetwork(
        originToStopMeters: Double,
        stopToDestinationMeters: Double,
        originToDestinationMeters: Double,
        originToStopSeconds: Double,
        stopToDestinationSeconds: Double,
        originToDestinationSeconds: Double,
        distanceToRouteMeters: Double,
        routeFraction: Double,
    ): DetourMetrics {
        val via = originToStopMeters + stopToDestinationMeters
        val viaT = originToStopSeconds + stopToDestinationSeconds
        return DetourMetrics(
            distanceToRouteMeters = distanceToRouteMeters,
            routeFraction = routeFraction,
            extraDistanceMeters = (via - originToDestinationMeters).coerceAtLeast(0.0),
            extraDurationSeconds = (viaT - originToDestinationSeconds).coerceAtLeast(0.0),
            tripDistanceViaStopMeters = via,
            tripDurationViaStopSeconds = viaT,
            method = DetourMethod.ROAD_NETWORK,
        )
    }

    /** Typical ratio of road distance to straight-line distance for short local trips. */
    const val ROAD_FACTOR = 1.4
    /** Fixed time cost of leaving and re-joining the route (turning, parking). */
    const val ACCESS_PENALTY_SECONDS = 60.0

    /**
     * Fallback estimate when the routing table is unavailable: the stop is reached by a
     * there-and-back trip from the nearest route point at [speedKmh].
     */
    fun estimate(distanceToRouteMeters: Double, routeFraction: Double, route: Route, speedKmh: Double): DetourMetrics {
        val extra = 2 * distanceToRouteMeters * ROAD_FACTOR
        val extraT = extra / (speedKmh * 1000 / 3600) + ACCESS_PENALTY_SECONDS
        return DetourMetrics(
            distanceToRouteMeters = distanceToRouteMeters,
            routeFraction = routeFraction,
            extraDistanceMeters = extra,
            extraDurationSeconds = extraT,
            tripDistanceViaStopMeters = route.distanceMeters + extra,
            tripDurationViaStopSeconds = route.durationSeconds + extraT,
            method = DetourMethod.ESTIMATED,
        )
    }

    /** Geometric relation of a point to the route: (distance to polyline, fraction along route). */
    fun relationToRoute(point: GeoPoint, routeGeometry: List<GeoPoint>): GeoUtils.Projection =
        GeoUtils.projectOntoPolyline(point, routeGeometry)
}
