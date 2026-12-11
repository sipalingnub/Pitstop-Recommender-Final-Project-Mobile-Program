package com.example.pitstoprecommender.core.util

import com.example.pitstoprecommender.domain.model.GeoPoint
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure geospatial helpers (no Android dependencies → unit-testable).
 *
 * Distances to the route use a local equirectangular projection per segment, which is accurate to
 * well under 1 % for the short distances (< a few km) involved in corridor analysis.
 */
object GeoUtils {
    const val EARTH_RADIUS_M = 6_371_008.8

    private fun Double.rad() = this * PI / 180.0

    /** Great-circle (straight-line) distance in meters. */
    fun haversine(a: GeoPoint, b: GeoPoint): Double {
        val dLat = (b.lat - a.lat).rad()
        val dLon = (b.lon - a.lon).rad()
        val h = sin(dLat / 2).let { it * it } +
            cos(a.lat.rad()) * cos(b.lat.rad()) * sin(dLon / 2).let { it * it }
        return 2 * EARTH_RADIUS_M * asin(min(1.0, sqrt(h)))
    }

    fun polylineLength(points: List<GeoPoint>): Double =
        points.zipWithNext().sumOf { (a, b) -> haversine(a, b) }

    /** Result of projecting a point onto a polyline. */
    data class Projection(
        val distanceMeters: Double,   // perpendicular (or end-point) distance to the polyline
        val alongMeters: Double,      // distance along the polyline to the projected point
        val totalMeters: Double,      // polyline length
    ) {
        val fraction: Double get() = if (totalMeters <= 0.0) 0.0 else (alongMeters / totalMeters).coerceIn(0.0, 1.0)
    }

    /** Projects [p] onto [line]; returns the closest distance and the position along the line. */
    fun projectOntoPolyline(p: GeoPoint, line: List<GeoPoint>): Projection {
        require(line.isNotEmpty()) { "Polyline must not be empty" }
        if (line.size == 1) return Projection(haversine(p, line[0]), 0.0, 0.0)
        var best = Double.MAX_VALUE
        var bestAlong = 0.0
        var cumulative = 0.0
        for (i in 0 until line.size - 1) {
            val a = line[i]
            val b = line[i + 1]
            val segLen = haversine(a, b)
            // Local planar coordinates (meters) centred on a.
            val kx = cos(a.lat.rad()) * EARTH_RADIUS_M * PI / 180.0
            val ky = EARTH_RADIUS_M * PI / 180.0
            val bx = (b.lon - a.lon) * kx
            val by = (b.lat - a.lat) * ky
            val px = (p.lon - a.lon) * kx
            val py = (p.lat - a.lat) * ky
            val len2 = bx * bx + by * by
            val t = if (len2 == 0.0) 0.0 else ((px * bx + py * by) / len2).coerceIn(0.0, 1.0)
            val dx = px - t * bx
            val dy = py - t * by
            val d = sqrt(dx * dx + dy * dy)
            if (d < best) {
                best = d
                bestAlong = cumulative + t * segLen
            }
            cumulative += segLen
        }
        return Projection(best, bestAlong, cumulative)
    }

    /**
     * Douglas–Peucker simplification with tolerance in meters. Keeps first and last points.
     * Used to shrink a route geometry before sending it to Overpass.
     */
    fun simplify(points: List<GeoPoint>, toleranceMeters: Double): List<GeoPoint> {
        if (points.size < 3) return points
        val keep = BooleanArray(points.size)
        keep[0] = true
        keep[points.size - 1] = true
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to points.size - 1)
        while (stack.isNotEmpty()) {
            val (s, e) = stack.removeLast()
            if (e <= s + 1) continue
            var maxD = -1.0
            var idx = -1
            val seg = listOf(points[s], points[e])
            for (i in s + 1 until e) {
                val d = projectOntoPolyline(points[i], seg).distanceMeters
                if (d > maxD) { maxD = d; idx = i }
            }
            if (maxD > toleranceMeters && idx > 0) {
                keep[idx] = true
                stack.addLast(s to idx)
                stack.addLast(idx to e)
            }
        }
        return points.filterIndexed { i, _ -> keep[i] }
    }

    /** Simplifies progressively until the line has at most [maxPoints] points. */
    fun simplifyToMaxPoints(points: List<GeoPoint>, maxPoints: Int, startToleranceMeters: Double = 25.0): List<GeoPoint> {
        var tol = startToleranceMeters
        var out = simplify(points, tol)
        while (out.size > maxPoints && tol < 50_000) {
            tol *= 1.6
            out = simplify(points, tol)
        }
        return out
    }

    /**
     * Samples coordinates along a route polyline at fixed distance intervals (e.g. every ~40-50 km),
     * capped at a maximum of [maxSamples] points, always including start, midpoint, and end segments.
     */
    fun sampleRoutePoints(points: List<GeoPoint>, intervalKm: Double = 45.0, maxSamples: Int = 10): List<GeoPoint> {
        if (points.size <= 2) return points
        val totalLen = polylineLength(points)
        if (totalLen <= 0.0) return points

        val intervalMeters = intervalKm * 1000.0
        val targetCount = (totalLen / intervalMeters).toInt() + 1
        val numSamples = targetCount.coerceIn(2, maxSamples)

        if (numSamples >= points.size) return points

        val cumulative = DoubleArray(points.size)
        cumulative[0] = 0.0
        for (i in 0 until points.size - 1) {
            cumulative[i + 1] = cumulative[i] + haversine(points[i], points[i + 1])
        }

        val stepMeters = totalLen / (numSamples - 1)
        val sampled = mutableListOf<GeoPoint>()
        sampled.add(points.first())

        var pointIdx = 0
        for (s in 1 until numSamples - 1) {
            val targetDist = s * stepMeters
            while (pointIdx < points.size - 1 && cumulative[pointIdx + 1] < targetDist) {
                pointIdx++
            }
            if (pointIdx >= points.size - 1) {
                sampled.add(points.last())
            } else {
                val segStartDist = cumulative[pointIdx]
                val segEndDist = cumulative[pointIdx + 1]
                val segLen = segEndDist - segStartDist
                val t = if (segLen <= 0.0) 0.0 else (targetDist - segStartDist) / segLen
                val p1 = points[pointIdx]
                val p2 = points[pointIdx + 1]
                val lat = p1.lat + t * (p2.lat - p1.lat)
                val lon = p1.lon + t * (p2.lon - p1.lon)
                sampled.add(GeoPoint(lat, lon))
            }
        }
        sampled.add(points.last())
        return sampled
    }

    data class Bounds(val south: Double, val west: Double, val north: Double, val east: Double)

    fun bounds(points: List<GeoPoint>): Bounds {
        require(points.isNotEmpty())
        var s = 90.0; var w = 180.0; var n = -90.0; var e = -180.0
        for (p in points) {
            s = min(s, p.lat); n = max(n, p.lat); w = min(w, p.lon); e = max(e, p.lon)
        }
        return Bounds(s, w, n, e)
    }
}
