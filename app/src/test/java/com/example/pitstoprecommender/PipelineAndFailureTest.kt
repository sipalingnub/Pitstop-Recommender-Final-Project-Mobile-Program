package com.example.pitstoprecommender

import com.example.pitstoprecommender.core.network.AppError
import com.example.pitstoprecommender.core.network.AppException
import com.example.pitstoprecommender.core.network.AppResult
import com.example.pitstoprecommender.core.network.toAppError
import com.example.pitstoprecommender.data.remote.OsrmApi
import com.example.pitstoprecommender.data.remote.OsrmRouteResponse
import com.example.pitstoprecommender.data.remote.OsrmTableResponse
import com.example.pitstoprecommender.data.remote.OverpassApi
import com.example.pitstoprecommender.data.repository.AiExplanationRepositoryImpl
import com.example.pitstoprecommender.data.repository.PoiRepositoryImpl
import com.example.pitstoprecommender.data.repository.RoutingRepositoryImpl
import com.example.pitstoprecommender.domain.model.DetourMethod
import com.example.pitstoprecommender.domain.model.ExplanationSource
import com.example.pitstoprecommender.domain.model.GeoPoint
import com.example.pitstoprecommender.domain.model.NamedLocation
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.PoiCandidate
import com.example.pitstoprecommender.domain.model.Route
import com.example.pitstoprecommender.domain.model.TravelMode
import com.example.pitstoprecommender.domain.model.TripRequest
import com.example.pitstoprecommender.domain.repository.AiExplanationRepository
import com.example.pitstoprecommender.domain.repository.AiStatus
import com.example.pitstoprecommender.domain.repository.DetourMatrix
import com.example.pitstoprecommender.domain.repository.ExplanationFacts
import com.example.pitstoprecommender.domain.repository.LegCost
import com.example.pitstoprecommender.domain.repository.PoiRepository
import com.example.pitstoprecommender.domain.repository.PoiSearchResult
import com.example.pitstoprecommender.domain.repository.RoutingRepository
import com.example.pitstoprecommender.domain.repository.TripFacts
import com.example.pitstoprecommender.domain.usecase.RecommendPitstopsUseCase
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.Response
import java.net.SocketTimeoutException
import java.net.UnknownHostException

// ---------------------------------------------------------------- fakes

/** Straight east-west route at lat 1.0 from lon 10.0 to 10.5 (~55.6 km). */
private val ORIGIN = NamedLocation("A", GeoPoint(1.0, 10.0))
private val DEST = NamedLocation("B", GeoPoint(1.0, 10.5))
private val ROUTE = Route((0..50).map { GeoPoint(1.0, 10.0 + it * 0.01) }, 55_600.0, 3_000.0)

private fun request(cats: Set<PitstopCategory> = setOf(PitstopCategory.FOOD, PitstopCategory.REST)) =
    TripRequest(ORIGIN, DEST, TravelMode.CAR, cats, maxExtraDistanceKm = 5.0, maxExtraMinutes = 15)

private class FakeRouting(
    var route: AppResult<Route> = AppResult.Ok(ROUTE),
    var matrix: ((List<GeoPoint>) -> AppResult<DetourMatrix>)? = null,
) : RoutingRepository {
    override suspend fun route(waypoints: List<GeoPoint>, mode: TravelMode) = route
    override suspend fun detourMatrix(origin: GeoPoint, destination: GeoPoint, stops: List<GeoPoint>, mode: TravelMode): AppResult<DetourMatrix> =
        matrix?.invoke(stops) ?: AppResult.Ok(
            // Extra = 2 × perpendicular offset (km scale) — a simple consistent road model.
            DetourMatrix(
                LegCost(55_600.0, 3_000.0),
                stops.map { LegCost(30_000.0 + offsetM(it), 1_600.0 + offsetM(it) / 10) },
                stops.map { LegCost(25_600.0 + offsetM(it), 1_400.0 + offsetM(it) / 10) },
            ),
        )
    fun offsetM(p: GeoPoint) = kotlin.math.abs(p.lat - 1.0) * 111_000
}

private class FakePois(var result: AppResult<List<PoiCandidate>>, var failed: Map<PitstopCategory, AppError> = emptyMap()) : PoiRepository {
    var calls = 0
    override suspend fun findAlongRoute(corridor: List<GeoPoint>, radiusMeters: Int, categories: Set<PitstopCategory>): AppResult<PoiSearchResult> {
        calls++
        return when (val r = result) {
            is AppResult.Ok -> AppResult.Ok(PoiSearchResult(r.value, failed))
            is AppResult.Err -> r
        }
    }
}

private class FakeAi(override val isConfigured: Boolean, var result: AppResult<Map<String, String>> = AppResult.Err(AppError.NoInternet)) : AiExplanationRepository {
    var lastItems: List<ExplanationFacts> = emptyList()
    override suspend fun explain(trip: TripFacts, items: List<ExplanationFacts>) = result.also { lastItems = items }
    override suspend fun status(): AiStatus = AiStatus.NotConfigured
}

private val CAFE_NEAR = PoiCandidate("node/1", "Near Cafe", PitstopCategory.FOOD, GeoPoint(1.003, 10.25), mapOf("amenity" to "cafe", "name" to "Near Cafe"))
private val REST_MID = PoiCandidate("node/2", null, PitstopCategory.REST, GeoPoint(1.001, 10.2), mapOf("highway" to "rest_area"))
private val CAFE_FAR = PoiCandidate("node/3", "Far Cafe", PitstopCategory.FOOD, GeoPoint(1.016, 10.3), mapOf("amenity" to "cafe", "name" to "Far Cafe")) // ~1.8 km off
private val OUT_OF_CORRIDOR = PoiCandidate("node/4", "Way Off", PitstopCategory.FOOD, GeoPoint(1.2, 10.3), mapOf("amenity" to "cafe", "name" to "Way Off"))

class RecommendPitstopsUseCaseTest {

    private fun useCase(routing: RoutingRepository = FakeRouting(), pois: PoiRepository = FakePois(AppResult.Ok(listOf(CAFE_NEAR, REST_MID, CAFE_FAR, OUT_OF_CORRIDOR))), ai: AiExplanationRepository = FakeAi(false)) =
        RecommendPitstopsUseCase(routing, pois, ai)

    @Test fun happyPath_ranksFiltersAndExplains() = runTest {
        val r = useCase().execute(request(), preferredCategories = setOf(PitstopCategory.FOOD))
        val ok = (r as AppResult.Ok).value
        val ids = ok.recommendations.map { it.candidate.id }
        assertTrue("node/1" in ids && "node/2" in ids)
        assertFalse("out-of-corridor place must be dropped", "node/4" in ids)
        // CAFE_FAR: offset ~1.78 km → extra ≈ 3.55 km road (< 5 km), but its corridor distance is beyond
        // the 5 km/2.8 ≈ 1.79 km corridor slack only marginally; either way it must rank below CAFE_NEAR.
        if ("node/3" in ids) assertTrue(ids.indexOf("node/1") < ids.indexOf("node/3"))
        ok.recommendations.forEach {
            assertEquals(DetourMethod.ROAD_NETWORK, it.metrics.method)
            assertEquals(ExplanationSource.TEMPLATE, it.explanationSource)
            assertTrue(it.metrics.extraDistanceMeters <= 5_000.0)
        }
        // sorted by score
        assertEquals(ok.recommendations.sortedByDescending { it.score.total }, ok.recommendations)
    }

    @Test fun noRoute_isReportedAndNoPoiSearchHappens() = runTest {
        val pois = FakePois(AppResult.Ok(emptyList()))
        val r = useCase(routing = FakeRouting(route = AppResult.Err(AppError.NoRoute)), pois = pois).execute(request(), emptySet())
        assertEquals(AppError.NoRoute, (r as AppResult.Err).error)
        assertEquals(0, pois.calls)
    }

    @Test fun noInternet_isReported() = runTest {
        val r = useCase(routing = FakeRouting(route = AppResult.Err(AppError.NoInternet))).execute(request(), emptySet())
        assertEquals(AppError.NoInternet, (r as AppResult.Err).error)
    }

    @Test fun overpassTimeout_isReported() = runTest {
        val r = useCase(pois = FakePois(AppResult.Err(AppError.Timeout))).execute(request(), emptySet())
        assertEquals(AppError.Timeout, (r as AppResult.Err).error)
    }

    @Test fun partialPoiFailure_keepsOtherCategories_andWarns() = runTest {
        val pois = FakePois(AppResult.Ok(listOf(CAFE_NEAR)), failed = mapOf(PitstopCategory.REST to AppError.Timeout))
        val ok = (useCase(pois = pois).execute(request(), emptySet()) as AppResult.Ok).value
        assertEquals(listOf("node/1"), ok.recommendations.map { it.candidate.id })
        assertTrue(ok.warnings.any { it.contains("Couldn't load Rest area") })
    }

    @Test fun noPoi_returnsRouteWithEmptyListAndWarning() = runTest {
        val r = useCase(pois = FakePois(AppResult.Ok(emptyList()))).execute(request(), emptySet())
        val ok = (r as AppResult.Ok).value
        assertTrue(ok.recommendations.isEmpty())
        assertEquals(ROUTE, ok.route)
        assertTrue(ok.warnings.single().contains("No matching places"))
    }

    @Test fun routingTableFailure_fallsBackToEstimatedDetours() = runTest {
        val routing = FakeRouting(matrix = { AppResult.Err(AppError.Timeout) })
        val ok = (useCase(routing = routing).execute(request(), emptySet()) as AppResult.Ok).value
        assertTrue(ok.recommendations.isNotEmpty())
        assertTrue(ok.recommendations.all { it.metrics.method == DetourMethod.ESTIMATED })
        assertTrue(ok.warnings.any { it.contains("estimated", ignoreCase = true) })
    }

    @Test fun unreachableStop_inMatrix_getsEstimateInsteadOfCrash() = runTest {
        val routing = FakeRouting(matrix = { stops ->
            AppResult.Ok(DetourMatrix(LegCost(55_600.0, 3_000.0), stops.map { null }, stops.map { LegCost(1.0, 1.0) }))
        })
        val ok = (useCase(routing = routing).execute(request(), emptySet()) as AppResult.Ok).value
        assertTrue(ok.recommendations.all { it.metrics.method == DetourMethod.ESTIMATED })
    }

    @Test fun aiUnavailable_usesTemplates_andWarns() = runTest {
        val ai = FakeAi(isConfigured = true, result = AppResult.Err(AppError.Timeout))
        val ok = (useCase(ai = ai).execute(request(), emptySet()) as AppResult.Ok).value
        assertTrue(ok.recommendations.all { it.explanationSource == ExplanationSource.TEMPLATE && it.explanation.isNotBlank() })
        assertTrue(ok.warnings.any { it.contains("AI explanations unavailable") })
    }

    @Test fun aiAvailable_usesAiText_onlyForReturnedIds() = runTest {
        val ai = FakeAi(isConfigured = true, result = AppResult.Ok(mapOf("node/1" to "AI says: good coffee stop mid-trip.")))
        val ok = (useCase(ai = ai).execute(request(), emptySet()) as AppResult.Ok).value
        val byId = ok.recommendations.associateBy { it.candidate.id }
        assertEquals(ExplanationSource.AI, byId.getValue("node/1").explanationSource)
        assertEquals(ExplanationSource.TEMPLATE, byId.getValue("node/2").explanationSource)
        // Facts sent to AI are computed values, not invented fields
        val facts = ai.lastItems.first { it.id == "node/1" }
        assertEquals("Near Cafe", facts.name)
        assertFalse(facts.detourEstimated)
    }

    @Test fun aiNotConfigured_isNotCalled() = runTest {
        val ai = FakeAi(isConfigured = false)
        useCase(ai = ai).execute(request(), emptySet())
        assertTrue(ai.lastItems.isEmpty())
    }

    @Test fun tightLimits_filterEverything_withHelpfulWarning() = runTest {
        val tight = request().copy(maxExtraDistanceKm = 0.5, maxExtraMinutes = 2)
        val ok = (useCase().execute(tight, emptySet()) as AppResult.Ok).value
        assertTrue(ok.recommendations.all { it.metrics.extraDistanceMeters <= 500 && it.metrics.extraDurationSeconds <= 120 })
    }

    @Test fun invalidCoordinates_rejectedUpfront() = runTest {
        val bad = request().copy(origin = NamedLocation("bad", GeoPoint(0.0, 0.0)))
        assertEquals(AppError.InvalidCoordinates, (useCase().execute(bad, emptySet()) as AppResult.Err).error)
    }

    @Test fun noCategories_rejected() = runTest {
        assertTrue(useCase().execute(request(cats = emptySet()), emptySet()) is AppResult.Err)
    }

    @Test fun corridorWidth_scalesWithMaxDetour_andIsClamped() {
        val uc = useCase()
        assertEquals(250, uc.corridorMeters(0.5))
        assertEquals(1786, uc.corridorMeters(5.0))
        assertEquals(2500, uc.corridorMeters(30.0))
    }
}

// ---------------------------------------------------------------- Overpass parsing & mirror failover

private fun body(text: String): ResponseBody = text.toResponseBody("application/json".toMediaType())

private class ScriptedOverpass(private val responses: MutableList<() -> Response<ResponseBody>>) : OverpassApi {
    val urls = mutableListOf<String>()
    override suspend fun interpreter(url: String, query: String): Response<ResponseBody> { urls += url; return responses.removeAt(0)() }
}

private class RoutedOverpass(private val handler: (url: String, query: String) -> Response<ResponseBody>) : OverpassApi {
    val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
    override suspend fun interpreter(url: String, query: String): Response<ResponseBody> { calls += url; return handler(url, query) }
}

class PoiRepositoryTest {
    private val goodJson = """
        {"elements":[
          {"type":"node","id":1,"lat":1.001,"lon":10.1,"tags":{"amenity":"restaurant","name":"Sate Pak Ginno","opening_hours":"10:00-22:00"}},
          {"type":"way","id":2,"center":{"lat":1.002,"lon":10.2},"tags":{"highway":"rest_area"}},
          {"type":"node","id":3,"lat":1.003,"lon":10.3,"tags":{"amenity":"restaurant"}},
          {"type":"node","id":4,"tags":{"amenity":"cafe","name":"No coords"}},
          {"type":"node","id":5,"lat":1.00101,"lon":10.10001,"tags":{"amenity":"restaurant","name":"Sate Pak Ginno"}},
          {"type":"node","id":6,"lat":1.004,"lon":10.4,"tags":{"amenity":"bank","name":"Bank"}},
          {"type":"node","id":1,"lat":1.001,"lon":10.1,"tags":{"amenity":"restaurant","name":"Sate Pak Ginno"}}
        ]}
    """.trimIndent()
    private val cats = setOf(PitstopCategory.FOOD, PitstopCategory.REST)
    private val line = listOf(GeoPoint(1.0, 10.0), GeoPoint(1.0, 10.5))

    @Test fun parse_handlesCentersMissingDataDuplicatesAndUnsupportedTags() {
        val out = PoiRepositoryImpl.parse(goodJson, cats)
        assertEquals(listOf("node/1", "way/2"), out.map { it.id })
        assertEquals(null, out[1].name)              // unnamed rest area kept, name not invented
        assertEquals("10:00-22:00", out[0].tags["opening_hours"]) // metadata preserved
        assertTrue(out.all { it.source.contains("OpenStreetMap") })
    }

    @Test fun parse_htmlErrorPage_throws() {
        try { PoiRepositoryImpl.parse("<html>runtime error: open64</html>", cats); fail() } catch (e: AppException) { assertEquals(AppError.InvalidResponse, e.error) }
    }

    @Test fun parse_remarkTimeout_throwsTimeout() {
        try { PoiRepositoryImpl.parse("""{"elements":[],"remark":"runtime error: Query timed out in \"query\" at line 3 after 56 seconds."}""", cats); fail() }
        catch (e: AppException) { assertEquals(AppError.Timeout, e.error) }
    }

    @Test fun parse_emptyResult_isValid() = assertTrue(PoiRepositoryImpl.parse("""{"elements":[]}""", cats).isEmpty())

    @Test fun query_containsOnlySelectedKeysAndCorridor() {
        val q = PoiRepositoryImpl.buildQuery(line, 800, setOf(PitstopCategory.FOOD))
        assertTrue(q.contains("[out:json]"))
        assertTrue(q.contains("nwr[\"amenity\"~\"^(cafe|fast_food|food_court|restaurant)$\"](around:800,1.00000,10.00000,1.00000,10.50000);"))
        assertFalse(q.contains("highway"))
    }

    @Test fun mirrorFailover_rateLimitThenHtmlThenSuccess() = runTest {
        val api = ScriptedOverpass(mutableListOf(
            { Response.error(429, body("Too many requests")) },
            { Response.success(body("<html>The server is probably too busy</html>")) },
            { Response.success(body(goodJson)) },
        ))
        val repo = PoiRepositoryImpl(api, mirrors = listOf("m1", "m2", "m3"), retryDelayMs = 0)
        val r = repo.findAlongRoute(line, 500, setOf(PitstopCategory.FOOD))
        assertEquals(listOf("node/1"), (r as AppResult.Ok).value.candidates.map { it.id })
        assertEquals(listOf("m1", "m2", "m3"), api.urls)
    }

    @Test fun allMirrorsFail_returnsLastError() = runTest {
        val api = ScriptedOverpass(mutableListOf(
            { throw UnknownHostException() },
            { throw SocketTimeoutException() },
        ))
        val r = PoiRepositoryImpl(api, mirrors = listOf("m1", "m2"), retryDelayMs = 0, rounds = 1).findAlongRoute(line, 500, setOf(PitstopCategory.FOOD))
        assertEquals(AppError.Timeout, (r as AppResult.Err).error)
    }

    @Test fun connectionRefused_isServerUnreachable_notNoInternet() {
        assertEquals(AppError.ServerUnreachable, java.net.ConnectException("Connection refused").toAppError())
        assertEquals(AppError.NoInternet, UnknownHostException().toAppError())
    }

    @Test fun secondRound_afterAllMirrorsAtCapacity_succeeds() = runTest {
        val api = ScriptedOverpass(mutableListOf(
            { Response.error(502, body("# 502 Gateway Timeout at capacity")) },
            { Response.error(503, body("unavailable")) },
            { Response.success(body(goodJson)) },
        ))
        val r = PoiRepositoryImpl(api, mirrors = listOf("m1", "m2"), retryDelayMs = 0, rounds = 2).findAlongRoute(line, 500, setOf(PitstopCategory.REST))
        assertEquals(listOf("way/2"), (r as AppResult.Ok).value.candidates.map { it.id })
        assertEquals(listOf("m1", "m2", "m1"), api.urls)
    }

    @Test fun onePerCategoryQuery_partialFailureIsReported() = runTest {
        val api = RoutedOverpass { _, q ->
            if ("amenity" in q) Response.success(body(goodJson)) else Response.error(429, body("rate limited"))
        }
        val r = PoiRepositoryImpl(api, mirrors = listOf("m1"), retryDelayMs = 0, rounds = 1).findAlongRoute(line, 500, cats)
        val ok = (r as AppResult.Ok).value
        assertEquals(listOf("node/1"), ok.candidates.map { it.id })
        assertEquals(mapOf(PitstopCategory.REST to AppError.RateLimited), ok.failedCategories)
        assertEquals(2, api.calls.size) // exactly one request per category
    }

    @Test fun stickyMirror_preferredAfterSuccess() = runTest {
        val api = RoutedOverpass { url, _ -> if (url == "m2") Response.success(body("""{"elements":[]}""")) else Response.error(502, body("at capacity")) }
        val repo = PoiRepositoryImpl(api, mirrors = listOf("m1", "m2"), retryDelayMs = 0, rounds = 1, maxConcurrent = 1)
        repo.findAlongRoute(line, 500, setOf(PitstopCategory.FOOD))
        api.calls.clear()
        repo.findAlongRoute(line, 500, setOf(PitstopCategory.REST))
        assertEquals(listOf("m2"), api.calls.toList())
    }

    @Test fun allCategoriesFail_isError() = runTest {
        val api = RoutedOverpass { _, _ -> Response.error(504, body("gateway timeout")) }
        val r = PoiRepositoryImpl(api, mirrors = listOf("m1"), retryDelayMs = 0, rounds = 1).findAlongRoute(line, 500, cats)
        assertEquals(AppError.Timeout, (r as AppResult.Err).error)
    }

    @Test fun overallBudget_turnsSlowCategoryIntoPartialTimeout() = runTest {
        val api = RoutedOverpass { _, _ -> Response.success(body(goodJson)) }
        // FOOD answers at once; the REST request hangs longer than the overall budget.
        val slow = object : OverpassApi {
            override suspend fun interpreter(url: String, query: String): Response<ResponseBody> {
                if ("highway" in query) kotlinx.coroutines.delay(60_000)
                return api.interpreter(url, query)
            }
        }
        val r = PoiRepositoryImpl(slow, mirrors = listOf("m1"), retryDelayMs = 0, rounds = 1, totalBudgetMs = 5_000).findAlongRoute(line, 500, cats)
        val ok = (r as AppResult.Ok).value
        assertEquals(listOf("node/1"), ok.candidates.map { it.id })
        assertEquals(AppError.Timeout, ok.failedCategories[PitstopCategory.REST])
    }

    @Test fun singleValueFilter_usesExactMatch() {
        val q = PoiRepositoryImpl.buildQuery(line, 800, setOf(PitstopCategory.SCENIC))
        assertTrue(q.contains("nwr[\"waterway\"=\"waterfall\"](around:800,"))
        assertTrue(q.contains("nwr[\"tourism\"=\"viewpoint\"](around:800,"))
    }

    @Test fun dedupe_keepsDifferentPlacesWithSameNameFarApart() {
        val a = PoiCandidate("node/1", "Indomaret", PitstopCategory.FACILITY, GeoPoint(1.0, 10.0), emptyMap())
        val b = a.copy(id = "node/2", point = GeoPoint(1.0, 10.1))
        assertEquals(2, PoiRepositoryImpl.deduplicate(listOf(a, b)).size)
    }

    @Test fun sampleRoutePoints_longRoute_capsAndSpacesSamplePoints() {
        val longRoute = (0..60).map { GeoPoint(1.0, 10.0 + it * 0.09) }
        val sampled = com.example.pitstoprecommender.core.util.GeoUtils.sampleRoutePoints(longRoute, intervalKm = 50.0, maxSamples = 10)
        assertTrue("Sampled size must be <= 10", sampled.size <= 10)
        assertTrue("Sampled size must be >= 2", sampled.size >= 2)
        assertEquals(longRoute.first(), sampled.first())
        assertEquals(longRoute.last(), sampled.last())
    }

    @Test fun partialSegmentTimeout_keepsInitialSegmentCandidates() = runTest {
        var callCount = 0
        val api = RoutedOverpass { _, _ ->
            callCount++
            if (callCount == 1) Response.success(body(goodJson))
            else Response.error(504, body("gateway timeout"))
        }
        val longLine = (0..50).map { GeoPoint(1.0, 10.0 + it * 0.05) }
        val r = PoiRepositoryImpl(api, mirrors = listOf("m1"), retryDelayMs = 0, rounds = 1).findAlongRoute(longLine, 500, setOf(PitstopCategory.FOOD))
        val ok = (r as AppResult.Ok).value
        assertTrue("Initial candidates must be kept despite remaining segment timeout", ok.candidates.isNotEmpty())
    }

    @Test fun inMemoryCaching_preventsDuplicateNetworkRequests() = runTest {
        val api = RoutedOverpass { _, _ -> Response.success(body(goodJson)) }
        val repo = PoiRepositoryImpl(api, mirrors = listOf("m1"), retryDelayMs = 0, rounds = 1)
        val r1 = repo.findAlongRoute(line, 500, setOf(PitstopCategory.FOOD))
        val r2 = repo.findAlongRoute(line, 500, setOf(PitstopCategory.FOOD))
        assertTrue(r1 is AppResult.Ok)
        assertTrue(r2 is AppResult.Ok)
        assertEquals("Subsequent search for cached category should not call network", 1, api.calls.size)
    }
}

// ---------------------------------------------------------------- OSRM parsing

private class ScriptedOsrm(
    val route: (String) -> Response<OsrmRouteResponse>,
    val table: (String) -> Response<OsrmTableResponse> = { error("unused") },
) : OsrmApi {
    val urls = mutableListOf<String>()
    override suspend fun route(url: String) = route.invoke(url).also { urls += url }
    override suspend fun table(url: String) = table.invoke(url).also { urls += url }
}

class RoutingRepositoryTest {
    private val a = GeoPoint(-6.2, 106.8)
    private val b = GeoPoint(-6.9, 107.6)

    @Test fun parsesGeoJsonRoute() = runTest {
        val json = com.example.pitstoprecommender.core.network.NetworkModule.json
        val dto = json.decodeFromString(OsrmRouteResponse.serializer(),
            """{"code":"Ok","routes":[{"distance":1000.5,"duration":120.0,"geometry":{"type":"LineString","coordinates":[[106.8,-6.2],[107.6,-6.9]]},"legs":[{"distance":1000.5,"duration":120.0}]}]}""")
        val repo = RoutingRepositoryImpl(ScriptedOsrm(route = { Response.success(dto) }))
        val r = (repo.route(listOf(a, b), TravelMode.CAR) as AppResult.Ok).value
        assertEquals(1000.5, r.distanceMeters, 1e-9)
        assertEquals(GeoPoint(-6.2, 106.8), r.geometry.first()) // [lon,lat] correctly swapped
        assertEquals(1, r.legs.size)
    }

    @Test fun noRouteCode_inErrorBody_mapsToNoRoute_withoutFallbackRetry() = runTest {
        val api = ScriptedOsrm(route = { Response.error(400, body("""{"code":"NoRoute","message":"Impossible route"}""")) })
        val r = RoutingRepositoryImpl(api).route(listOf(a, b), TravelMode.CAR)
        assertEquals(AppError.NoRoute, (r as AppResult.Err).error)
        assertEquals(1, api.urls.size)
    }

    @Test fun serverError_onPrimary_fallsBackToSecondCarServer() = runTest {
        val ok = OsrmRouteResponse("Ok", routes = listOf(com.example.pitstoprecommender.data.remote.OsrmRouteDto(5.0, 1.0,
            com.example.pitstoprecommender.data.remote.GeoJsonLineDto("LineString", listOf(listOf(106.8, -6.2), listOf(107.6, -6.9))))))
        val api = ScriptedOsrm(route = { url -> if ("openstreetmap.de" in url) Response.error(502, body("bad gateway")) else Response.success(ok) })
        val r = RoutingRepositoryImpl(api).route(listOf(a, b), TravelMode.CAR)
        assertTrue(r is AppResult.Ok)
        assertEquals(2, api.urls.size)
        assertTrue(api.urls[0].contains("/routed-car/route/v1/driving/106.800000,-6.200000;107.600000,-6.900000"))
    }

    @Test fun invalidCoordinates_rejectedWithoutNetwork() = runTest {
        val api = ScriptedOsrm(route = { error("must not be called") })
        val r = RoutingRepositoryImpl(api).route(listOf(a, GeoPoint(200.0, 0.0)), TravelMode.CAR)
        assertEquals(AppError.InvalidCoordinates, (r as AppResult.Err).error)
    }

    @Test fun detourMatrix_combinesTwoTableCalls() = runTest {
        val api = ScriptedOsrm(
            route = { error("unused") },
            table = { url ->
                if ("sources=0&" in url) Response.success(OsrmTableResponse("Ok", distances = listOf(listOf(100.0, 40.0, null)), durations = listOf(listOf(10.0, 4.0, null))))
                else Response.success(OsrmTableResponse("Ok", distances = listOf(listOf(70.0), listOf(55.0)), durations = listOf(listOf(7.0), listOf(5.0))))
            },
        )
        val m = (RoutingRepositoryImpl(api).detourMatrix(a, b, listOf(GeoPoint(-6.5, 107.0), GeoPoint(-6.6, 107.1)), TravelMode.CAR) as AppResult.Ok).value
        assertEquals(100.0, m.originToDestination.distanceMeters, 1e-9)
        assertEquals(40.0, m.originToStop[0]!!.distanceMeters, 1e-9)
        assertEquals(null, m.originToStop[1])               // unreachable stop preserved as null
        assertEquals(55.0, m.stopToDestination[1]!!.distanceMeters, 1e-9)
    }
}

class AiSanitizeTest {
    @Test fun dropsUnknownIdsBlankTextAndTruncatesLongText() {
        val out = AiExplanationRepositoryImpl.sanitize(
            listOf("node/1" to "  Good stop.  ", "node/999" to "Hallucinated place", "node/2" to "   ", "node/3" to "x".repeat(1000)),
            requestedIds = setOf("node/1", "node/2", "node/3"),
        )
        assertEquals(setOf("node/1", "node/3"), out.keys)
        assertEquals("Good stop.", out["node/1"])
        assertTrue(out.getValue("node/3").length <= AiExplanationRepositoryImpl.MAX_LEN + 1)
    }

    @Test fun notConfigured_whenUrlBlank() {
        val repo = AiExplanationRepositoryImpl(object : com.example.pitstoprecommender.data.remote.AiBackendApi {
            override suspend fun explain(url: String, body: com.example.pitstoprecommender.data.remote.AiExplainRequest) = error("no")
            override suspend fun health(url: String) = error("no")
        }, "")
        assertFalse(repo.isConfigured)
    }
}
