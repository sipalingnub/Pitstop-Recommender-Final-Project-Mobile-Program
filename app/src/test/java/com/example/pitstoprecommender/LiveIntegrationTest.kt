package com.example.pitstoprecommender

import com.example.pitstoprecommender.core.network.AppResult
import com.example.pitstoprecommender.core.network.NetworkModule
import com.example.pitstoprecommender.core.util.Format
import com.example.pitstoprecommender.data.repository.AiExplanationRepositoryImpl
import com.example.pitstoprecommender.data.repository.GeocodingRepositoryImpl
import com.example.pitstoprecommender.data.repository.PoiRepositoryImpl
import com.example.pitstoprecommender.data.repository.RoutingRepositoryImpl
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.TravelMode
import com.example.pitstoprecommender.domain.model.TripRequest
import com.example.pitstoprecommender.domain.recommendation.ItineraryCalculator
import com.example.pitstoprecommender.domain.usecase.RecommendPitstopsUseCase
import com.example.pitstoprecommender.presentation.viewmodel.toStop
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * End-to-end check against the REAL public services (Nominatim, OSRM, Overpass and, if
 * PITSTOP_AI_URL is set, the AI backend). Skipped unless PITSTOP_LIVE=1, so normal test runs
 * stay offline and deterministic:
 *
 *   PITSTOP_LIVE=1 ./gradlew :app:testDebugUnitTest --tests "*LiveIntegrationTest*" -i
 */
class LiveIntegrationTest {
    @Test fun jakartaToBandung_fullPipeline() = runBlocking {
        assumeTrue("set PITSTOP_LIVE=1 to run", System.getenv("PITSTOP_LIVE") == "1")
        val geo = GeocodingRepositoryImpl(NetworkModule.nominatim)
        val origin = (geo.search("Monumen Nasional, Jakarta") as AppResult.Ok).value.first()
        val dest = (geo.search("Gedung Sate, Bandung") as AppResult.Ok).value.first()
        println("Origin: ${origin.name} ${origin.point}\nDestination: ${dest.name} ${dest.point}")

        val routing = RoutingRepositoryImpl(NetworkModule.osrm)
        val ai = AiExplanationRepositoryImpl(NetworkModule.aiBackend, System.getenv("PITSTOP_AI_URL").orEmpty())
        val uc = RecommendPitstopsUseCase(routing, PoiRepositoryImpl(NetworkModule.overpass), ai)
        val req = TripRequest(origin, dest, TravelMode.CAR, setOf(PitstopCategory.REST, PitstopCategory.FOOD, PitstopCategory.SCENIC), 5.0, 15)
        val t0 = System.currentTimeMillis()
        val result = uc.execute(req, setOf(PitstopCategory.FOOD), onStage = { println("  stage: ${it.label}") })
        println("Pipeline took ${System.currentTimeMillis() - t0} ms")
        if (result is AppResult.Err) error("Pipeline failed: ${result.error}")
        val r = (result as AppResult.Ok).value
        println("Route: ${Format.distance(r.route.distanceMeters)}, ${Format.duration(r.route.durationSeconds)}, ${r.route.geometry.size} pts")
        println("Found ${r.candidatesFound}, measured ${r.candidatesEvaluated}, recommended ${r.recommendations.size}; warnings=${r.warnings}")
        r.recommendations.take(10).forEachIndexed { i, rec ->
            println("#${i + 1} [${rec.candidate.category}] ${rec.candidate.displayName} (${rec.candidate.id}) " +
                "+${Format.distance(rec.metrics.extraDistanceMeters)} +${Format.duration(rec.metrics.extraDurationSeconds)} " +
                "toRoute=${Format.distance(rec.metrics.distanceToRouteMeters)} at ${Format.percent(rec.metrics.routeFraction)} " +
                "score=${"%.2f".format(rec.score.total)} ${rec.metrics.method} ${rec.explanationSource}\n    ${rec.explanation}")
        }
        assertTrue(r.route.distanceMeters > 100_000)
        assertTrue("expected real pitstops", r.recommendations.isNotEmpty())

        // Multi-stop itinerary with the top 2 recommendations, re-ordered along the route.
        val stops = ItineraryCalculator.orderAlongRoute(r.recommendations.take(2).map { it.toStop() })
        val itin = routing.route(ItineraryCalculator.waypoints(origin.point, stops, dest.point), TravelMode.CAR)
        val route = (itin as AppResult.Ok).value
        println("Itinerary with ${stops.size} stops: ${Format.distance(route.distanceMeters)} / ${Format.duration(route.durationSeconds)}; " +
            "added ${Format.distance(route.distanceMeters - r.route.distanceMeters)} / ${Format.duration(route.durationSeconds - r.route.durationSeconds)}; legs=${route.legs.size}")
        assertTrue(route.legs.size == stops.size + 1)
        assertTrue(route.distanceMeters >= r.route.distanceMeters - 50)
    }
}
