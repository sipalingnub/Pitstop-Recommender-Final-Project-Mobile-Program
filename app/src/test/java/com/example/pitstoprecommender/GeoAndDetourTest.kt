package com.example.pitstoprecommender

import com.example.pitstoprecommender.core.util.GeoUtils
import com.example.pitstoprecommender.domain.model.DetourMethod
import com.example.pitstoprecommender.domain.model.GeoPoint
import com.example.pitstoprecommender.domain.model.Route
import com.example.pitstoprecommender.domain.recommendation.DetourCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoUtilsTest {
    private val jakarta = GeoPoint(-6.2088, 106.8456)
    private val bandung = GeoPoint(-6.9175, 107.6191)

    @Test fun haversine_knownCityPair_isAbout116km() {
        val d = GeoUtils.haversine(jakarta, bandung)
        assertEquals(116_000.0, d, 2_000.0)
    }

    @Test fun haversine_samePoint_isZero() = assertEquals(0.0, GeoUtils.haversine(jakarta, jakarta), 1e-9)

    @Test fun oneDegreeOfLatitude_isAbout111km() =
        assertEquals(111_195.0, GeoUtils.haversine(GeoPoint(0.5, 10.0), GeoPoint(1.5, 10.0)), 50.0)

    @Test fun polylineLength_sumsSegments() {
        val a = GeoPoint(1.0, 10.0); val b = GeoPoint(1.0, 10.01); val c = GeoPoint(1.01, 10.01)
        assertEquals(GeoUtils.haversine(a, b) + GeoUtils.haversine(b, c), GeoUtils.polylineLength(listOf(a, b, c)), 1e-6)
    }

    @Test fun projection_pointBesideMiddleOfStraightRoute() {
        // East-west route along the equator-ish latitude, 0.1° long (~11.1 km).
        val line = listOf(GeoPoint(1.0, 10.0), GeoPoint(1.0, 10.1))
        val p = GeoPoint(1.0 + 0.009, 10.05) // ~1 km north of the midpoint
        val proj = GeoUtils.projectOntoPolyline(p, line)
        assertEquals(1_000.0, proj.distanceMeters, 20.0)
        assertEquals(0.5, proj.fraction, 0.01)
    }

    @Test fun projection_pointBeyondEnd_clampsToEndpoint() {
        val line = listOf(GeoPoint(1.0, 10.0), GeoPoint(1.0, 10.1))
        val p = GeoPoint(1.0, 10.11)
        val proj = GeoUtils.projectOntoPolyline(p, line)
        assertEquals(1.0, proj.fraction, 1e-9)
        assertEquals(GeoUtils.haversine(GeoPoint(1.0, 10.1), p), proj.distanceMeters, 5.0)
    }

    @Test fun projection_usesClosestSegmentOfMultiSegmentLine() {
        val line = listOf(GeoPoint(0.0 + 1, 10.0), GeoPoint(1.0, 10.1), GeoPoint(1.1, 10.1))
        val p = GeoPoint(1.05, 10.1 + 0.0045) // ~500 m east of the second (north-going) segment
        val proj = GeoUtils.projectOntoPolyline(p, line)
        assertEquals(500.0, proj.distanceMeters, 15.0)
        assertTrue(proj.fraction > 0.5)
    }

    @Test fun simplify_removesCollinearPoints_keepsEnds() {
        val pts = (0..100).map { GeoPoint(1.0, 10.0 + it * 0.001) }
        val s = GeoUtils.simplify(pts, 5.0)
        assertEquals(2, s.size)
        assertEquals(pts.first(), s.first()); assertEquals(pts.last(), s.last())
    }

    @Test fun simplify_keepsSignificantCorner() {
        val pts = listOf(GeoPoint(1.0, 10.0), GeoPoint(1.0, 10.05), GeoPoint(1.0, 10.1), GeoPoint(1.05, 10.1))
        val s = GeoUtils.simplify(pts, 50.0)
        assertTrue(GeoPoint(1.0, 10.1) in s)
    }

    @Test fun simplifyToMaxPoints_respectsLimit() {
        val zigzag = (0..1000).map { GeoPoint(1.0 + if (it % 2 == 0) 0.0 else 0.002, 10.0 + it * 0.001) }
        assertTrue(GeoUtils.simplifyToMaxPoints(zigzag, 50).size <= 50)
    }

    @Test fun geoPoint_validation() {
        assertTrue(jakarta.isValid)
        assertFalse(GeoPoint(91.0, 0.5).isValid)
        assertFalse(GeoPoint(0.0, 0.0).isValid) // Null Island
        assertFalse(GeoPoint(Double.NaN, 10.0).isValid)
    }
}

class DetourCalculatorTest {

    @Test fun roadNetworkDetour_isViaMinusDirect() {
        val m = DetourCalculator.fromRoadNetwork(
            originToStopMeters = 60_000.0, stopToDestinationMeters = 70_000.0, originToDestinationMeters = 125_000.0,
            originToStopSeconds = 3_000.0, stopToDestinationSeconds = 3_600.0, originToDestinationSeconds = 6_300.0,
            distanceToRouteMeters = 800.0, routeFraction = 0.45,
        )
        assertEquals(5_000.0, m.extraDistanceMeters, 1e-9)
        assertEquals(300.0, m.extraDurationSeconds, 1e-9)
        assertEquals(130_000.0, m.tripDistanceViaStopMeters, 1e-9)
        assertEquals(DetourMethod.ROAD_NETWORK, m.method)
    }

    @Test fun roadNetworkDetour_stopOnRoute_isZeroNotNegative() {
        // Snapping noise can make via < direct by a few meters; must clamp to 0.
        val m = DetourCalculator.fromRoadNetwork(50_000.0, 49_990.0, 100_000.0, 2_000.0, 1_999.0, 4_000.0, 0.0, 0.5)
        assertEquals(0.0, m.extraDistanceMeters, 1e-9)
        assertEquals(0.0, m.extraDurationSeconds, 1e-9)
    }

    @Test fun distanceToRoute_isNotTheDetour() {
        // A place 1 km from the route costs ~2.8 km extra when estimated, never 1 km.
        val route = Route(listOf(GeoPoint(1.0, 10.0), GeoPoint(1.0, 10.1)), 11_000.0, 600.0)
        val m = DetourCalculator.estimate(1_000.0, 0.5, route, speedKmh = 36.0)
        assertEquals(2 * 1_000.0 * DetourCalculator.ROAD_FACTOR, m.extraDistanceMeters, 1e-9)
        // 2800 m at 10 m/s = 280 s + 60 s access penalty
        assertEquals(340.0, m.extraDurationSeconds, 1e-9)
        assertEquals(DetourMethod.ESTIMATED, m.method)
        assertEquals(route.distanceMeters + m.extraDistanceMeters, m.tripDistanceViaStopMeters, 1e-9)
    }

    @Test fun relationToRoute_givesFractionAlongRoute() {
        val geometry = listOf(GeoPoint(1.0, 10.0), GeoPoint(1.0, 10.1), GeoPoint(1.0, 10.2))
        val rel = DetourCalculator.relationToRoute(GeoPoint(1.001, 10.15), geometry)
        assertEquals(0.75, rel.fraction, 0.01)
        assertEquals(111.0, rel.distanceMeters, 5.0)
    }
}
