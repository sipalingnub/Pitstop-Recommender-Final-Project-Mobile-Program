package com.example.pitstoprecommender

import com.example.pitstoprecommender.domain.model.DetourMethod
import com.example.pitstoprecommender.domain.model.DetourMetrics
import com.example.pitstoprecommender.domain.model.GeoPoint
import com.example.pitstoprecommender.domain.model.ItineraryStop
import com.example.pitstoprecommender.domain.model.ItinerarySummary
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.PoiCandidate
import com.example.pitstoprecommender.domain.model.Route
import com.example.pitstoprecommender.domain.model.RouteLeg
import com.example.pitstoprecommender.domain.model.TravelMode
import com.example.pitstoprecommender.domain.model.UserPreferences
import com.example.pitstoprecommender.domain.recommendation.CandidateFilter
import com.example.pitstoprecommender.domain.recommendation.CategoryClassifier
import com.example.pitstoprecommender.domain.recommendation.ExplanationTemplates
import com.example.pitstoprecommender.domain.recommendation.ItineraryCalculator
import com.example.pitstoprecommender.domain.recommendation.RecommendationScorer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun poi(
    id: String, category: PitstopCategory, name: String? = "Place $id",
    tags: Map<String, String> = emptyMap(), point: GeoPoint = GeoPoint(-6.5, 107.0),
) = PoiCandidate(id, name, category, point, tags + (name?.let { mapOf("name" to it) } ?: emptyMap()))

internal fun metrics(extraM: Double, extraS: Double, toRoute: Double = 200.0, fraction: Double = 0.5) =
    DetourMetrics(toRoute, fraction, extraM, extraS, 100_000.0 + extraM, 6_000.0 + extraS, DetourMethod.ROAD_NETWORK)

class CategoryClassifierTest {
    @Test fun classifiesCommonTags() {
        assertEquals(PitstopCategory.FOOD, CategoryClassifier.classify(mapOf("amenity" to "restaurant", "name" to "Sate")))
        assertEquals(PitstopCategory.REST, CategoryClassifier.classify(mapOf("highway" to "rest_area")))
        assertEquals(PitstopCategory.SCENIC, CategoryClassifier.classify(mapOf("tourism" to "viewpoint")))
        assertEquals(PitstopCategory.PHOTO, CategoryClassifier.classify(mapOf("historic" to "monument", "name" to "Tugu")))
        assertEquals(PitstopCategory.ATTRACTION, CategoryClassifier.classify(mapOf("tourism" to "museum", "name" to "Museum")))
        assertEquals(PitstopCategory.FACILITY, CategoryClassifier.classify(mapOf("amenity" to "fuel")))
    }

    @Test fun minimarket_onlyIndomaretAlfamartAlfamidi() {
        assertEquals(PitstopCategory.MINIMARKET, CategoryClassifier.classify(mapOf("shop" to "convenience", "name" to "Indomaret Cipularang")))
        assertEquals(PitstopCategory.MINIMARKET, CategoryClassifier.classify(mapOf("shop" to "convenience", "brand" to "Alfamart")))
        assertEquals(PitstopCategory.MINIMARKET, CategoryClassifier.classify(mapOf("shop" to "convenience", "name" to "ALFAMIDI Karawang")))
        assertNull(CategoryClassifier.classify(mapOf("shop" to "convenience", "name" to "Warung Bu Sri")))
        assertNull(CategoryClassifier.classify(mapOf("shop" to "convenience")))
    }

    @Test fun minimarketQuery_filtersByExactBrand() {
        val q = com.example.pitstoprecommender.data.repository.PoiRepositoryImpl.buildQuery(
            listOf(com.example.pitstoprecommender.domain.model.GeoPoint(-6.2, 106.8), com.example.pitstoprecommender.domain.model.GeoPoint(-6.9, 107.6)),
            1000, setOf(PitstopCategory.MINIMARKET))
        assertTrue(q, q.contains("nwr[\"shop\"=\"convenience\"][\"brand\"~\"^(Indomaret|Alfamart|Alfamidi)$\"](around:1000,"))
    }

    @Test fun unsupportedTags_returnNull() = assertNull(CategoryClassifier.classify(mapOf("amenity" to "bank", "name" to "BCA")))

    @Test fun unnamedRestaurant_isRejected_butUnnamedViewpointIsKept() {
        assertNull(CategoryClassifier.classify(mapOf("amenity" to "restaurant")))
        assertEquals(PitstopCategory.SCENIC, CategoryClassifier.classify(mapOf("tourism" to "viewpoint")))
    }

    @Test fun firstMatchingRuleWins() =
        assertEquals(PitstopCategory.FOOD, CategoryClassifier.classify(mapOf("tourism" to "viewpoint", "amenity" to "cafe", "name" to "View Cafe")))

    @Test fun tagFilters_onlyIncludeSelectedCategories() {
        val f = CategoryClassifier.tagFilters(setOf(PitstopCategory.FOOD))
        assertEquals(setOf("amenity"), f.keys)
        assertTrue("restaurant" in f.getValue("amenity"))
        assertFalse("fuel" in f.getValue("amenity"))
    }
}

class CandidateFilterTest {
    private val limits = CandidateFilter.Limits(setOf(PitstopCategory.FOOD, PitstopCategory.REST), 5_000.0, 900.0)

    @Test fun passesWithinLimits() = assertNull(CandidateFilter.check(poi("1", PitstopCategory.FOOD, tags = mapOf("amenity" to "cafe")), metrics(4_000.0, 600.0), limits))

    @Test fun rejectsUnselectedCategory() =
        assertEquals(CandidateFilter.Rejection.CATEGORY, CandidateFilter.check(poi("1", PitstopCategory.SCENIC), metrics(10.0, 10.0), limits))

    @Test fun rejectsTooMuchExtraDistance() =
        assertEquals(CandidateFilter.Rejection.TOO_FAR_DISTANCE, CandidateFilter.check(poi("1", PitstopCategory.FOOD), metrics(5_001.0, 100.0), limits))

    @Test fun rejectsTooMuchExtraTime() =
        assertEquals(CandidateFilter.Rejection.TOO_LONG_DURATION, CandidateFilter.check(poi("1", PitstopCategory.FOOD), metrics(1_000.0, 901.0), limits))

    @Test fun rejectsInvalidCoordinates() = assertEquals(
        CandidateFilter.Rejection.INVALID_COORDINATES,
        CandidateFilter.check(poi("1", PitstopCategory.FOOD, point = GeoPoint(0.0, 0.0)), metrics(1.0, 1.0), limits),
    )

    @Test fun rejectsUnnamedPlaceOfNameRequiredType() = assertEquals(
        CandidateFilter.Rejection.MISSING_NAME,
        CandidateFilter.check(poi("1", PitstopCategory.FOOD, name = null, tags = mapOf("amenity" to "restaurant")), metrics(1.0, 1.0), limits),
    )

    @Test fun keepsUnnamedRestArea() = assertNull(
        CandidateFilter.check(poi("1", PitstopCategory.REST, name = null, tags = mapOf("highway" to "rest_area")), metrics(1.0, 1.0), limits),
    )

    @Test fun preselect_keepsClosestPerCategory_preferringNamed() {
        val input = listOf(
            CandidateFilter.Located(poi("a", PitstopCategory.FOOD), 900.0, 0.5),
            CandidateFilter.Located(poi("b", PitstopCategory.FOOD), 100.0, 0.5),
            CandidateFilter.Located(poi("c", PitstopCategory.FOOD, name = null), 10.0, 0.5),
            CandidateFilter.Located(poi("d", PitstopCategory.REST), 500.0, 0.5),
        )
        val out = CandidateFilter.preselect(input, perCategory = 2).map { it.candidate.id }.toSet()
        assertEquals(setOf("b", "a", "d"), out)
    }

    @Test fun preselect_spreadsAlongRoute_insteadOfTakingDenseCityEnds() {
        // 20 restaurants right on the route in the start city, 1 mid-trip place 400 m away.
        val city = (1..20).map { CandidateFilter.Located(poi("city$it", PitstopCategory.FOOD), 5.0 + it, 0.01) }
        val mid = CandidateFilter.Located(poi("mid", PitstopCategory.FOOD), 400.0, 0.5)
        val out = CandidateFilter.preselect(city + mid, perCategory = 4).map { it.candidate.id }
        assertTrue("mid-trip place must survive pre-selection", "mid" in out)
        assertEquals(4, out.size)
    }
}

class RecommendationScorerTest {
    private val ctx = RecommendationScorer.Context(setOf(PitstopCategory.FOOD), 5_000.0, 900.0, 1_800.0)

    @Test fun weightsSumToOne() = assertEquals(1.0,
        RecommendationScorer.W_DETOUR + RecommendationScorer.W_CATEGORY + RecommendationScorer.W_METADATA + RecommendationScorer.W_ROUTE +
            RecommendationScorer.W_AFFORDABLE, 1e-9)

    @Test fun affordability_restaurantExpensive_cafeModerate_foodCourtNeutral_restCheap() {
        fun a(tags: Map<String, String>, cat: PitstopCategory = PitstopCategory.FOOD) = RecommendationScorer.affordability(poi("x", cat, tags = tags))
        assertEquals(RecommendationScorer.PRICE_EXPENSIVE, a(mapOf("amenity" to "restaurant")), 1e-9)
        assertEquals(RecommendationScorer.PRICE_MODERATE, a(mapOf("amenity" to "cafe")), 1e-9)
        assertEquals(RecommendationScorer.PRICE_NEUTRAL, a(mapOf("amenity" to "food_court")), 1e-9)
        assertEquals(RecommendationScorer.PRICE_CHEAP, a(mapOf("amenity" to "fast_food")), 1e-9)
        assertEquals(RecommendationScorer.PRICE_CHEAP, a(mapOf("shop" to "convenience"), PitstopCategory.MINIMARKET), 1e-9)
        assertEquals(RecommendationScorer.PRICE_CHEAP, a(mapOf("highway" to "rest_area"), PitstopCategory.REST), 1e-9)
    }

    @Test fun cheaperPlace_scoresHigher_allElseEqual() {
        val resto = RecommendationScorer.score(poi("1", PitstopCategory.FOOD, tags = mapOf("amenity" to "restaurant")), metrics(1_000.0, 120.0), ctx)
        val fastFood = RecommendationScorer.score(poi("2", PitstopCategory.FOOD, tags = mapOf("amenity" to "fast_food")), metrics(1_000.0, 120.0), ctx)
        assertTrue(fastFood.total > resto.total)
    }

    @Test fun geoapifyFoodCategory_mapsToOsmAmenity() {
        val g = com.example.pitstoprecommender.data.repository.GeoapifyCategories
        assertEquals("restaurant", g.osmAmenity(listOf("catering", "catering.restaurant", "catering.restaurant.indonesian")))
        assertEquals("cafe", g.osmAmenity(listOf("catering.cafe")))
        assertEquals("food_court", g.osmAmenity(listOf("catering.food_court")))
        assertEquals(null, g.osmAmenity(listOf("commercial.convenience")))
    }

    @Test fun smallerDetour_scoresHigher_allElseEqual() {
        val c = poi("1", PitstopCategory.FOOD)
        val near = RecommendationScorer.score(c, metrics(500.0, 60.0), ctx)
        val far = RecommendationScorer.score(c, metrics(4_500.0, 800.0), ctx)
        assertTrue(near.total > far.total)
        assertTrue(near.detourEfficiency > far.detourEfficiency)
    }

    @Test fun detourEfficiency_isNormalized() {
        assertEquals(1.0, RecommendationScorer.detourEfficiency(metrics(0.0, 0.0), ctx), 1e-9)
        assertEquals(0.0, RecommendationScorer.detourEfficiency(metrics(5_000.0, 900.0), ctx), 1e-9)
        assertEquals(0.0, RecommendationScorer.detourEfficiency(metrics(50_000.0, 9_000.0), ctx), 1e-9) // clamped
    }

    @Test fun preferredCategory_scoresHigherThanTripOnlyCategory() {
        val food = RecommendationScorer.score(poi("1", PitstopCategory.FOOD), metrics(1_000.0, 120.0), ctx)
        val rest = RecommendationScorer.score(poi("2", PitstopCategory.REST), metrics(1_000.0, 120.0), ctx)
        assertEquals(RecommendationScorer.CATEGORY_PREFERRED, food.categoryRelevance, 1e-9)
        assertEquals(RecommendationScorer.CATEGORY_TRIP_ONLY, rest.categoryRelevance, 1e-9)
        assertTrue(food.total > rest.total)
    }

    @Test fun positionSuitability_peaksMidTrip() {
        assertEquals(1.0, RecommendationScorer.positionSuitability(0.5), 1e-9)
        assertEquals(1.0, RecommendationScorer.positionSuitability(0.25), 1e-9)
        assertEquals(1.0, RecommendationScorer.positionSuitability(0.2), 1e-9)
        assertEquals(0.0, RecommendationScorer.positionSuitability(0.0), 1e-9)
        assertEquals(0.0, RecommendationScorer.positionSuitability(1.0), 1e-9)
        assertEquals(0.5, RecommendationScorer.positionSuitability(0.1), 1e-9)
        assertTrue(RecommendationScorer.positionSuitability(0.1) < RecommendationScorer.positionSuitability(0.3))
    }

    @Test fun metadataQuality_countsOnlyPresentFields() {
        val bare = poi("1", PitstopCategory.FOOD)
        val rich = poi("2", PitstopCategory.FOOD, tags = mapOf("opening_hours" to "Mo-Su 08:00-22:00", "phone" to "+62", "cuisine" to "indonesian"))
        assertEquals(0.25, RecommendationScorer.metadataQuality(bare), 1e-9)
        assertEquals(1.0, RecommendationScorer.metadataQuality(rich), 1e-9)
    }

    @Test fun midTripStop_outranksZeroDetourStopAtTripEnd() {
        // Real-data regression (Jakarta→Bandung): a city restaurant 98 % into the trip with no detour
        // must not beat a mid-trip rest stop with a small detour.
        val cityEnd = RecommendationScorer.score(poi("1", PitstopCategory.FOOD, tags = mapOf("opening_hours" to "24/7", "cuisine" to "chicken")), metrics(640.0, 60.0, 20.0, 0.98), ctx)
        val midTrip = RecommendationScorer.score(poi("2", PitstopCategory.REST), metrics(800.0, 120.0, 60.0, 0.45), ctx)
        assertTrue(midTrip.total > cityEnd.total)
    }

    @Test fun totalScore_isWithinUnitInterval() {
        val s = RecommendationScorer.score(poi("1", PitstopCategory.FOOD), metrics(0.0, 0.0, 0.0), ctx)
        assertTrue(s.total in 0.0..1.0)
    }
}

class ExplanationTemplateTest {
    @Test fun negligibleDetour_isPhrasedNaturally() {
        val c = poi("1", PitstopCategory.REST, name = "Rest Area KM 57", tags = mapOf("highway" to "services"))
        val m = metrics(0.0, 20.0)
        val text = ExplanationTemplates.explain(c, m, RecommendationScorer.score(c, m, RecommendationScorer.Context(emptySet(), 5_000.0, 900.0, 1_800.0)))
        assertTrue(text, text.contains("is a service area"))
        assertTrue(text.contains("practically on your way"))
        assertFalse(text.contains("+0 m"))
    }

    @Test fun usesOnlyRealFacts_andMentionsDetour() {
        val c = poi("1", PitstopCategory.FOOD, name = "Warung Sunda", tags = mapOf("amenity" to "restaurant", "cuisine" to "sundanese"))
        val m = metrics(1_200.0, 180.0, fraction = 0.5)
        val text = ExplanationTemplates.explain(c, m, RecommendationScorer.score(c, m, RecommendationScorer.Context(emptySet(), 5_000.0, 900.0, 1_800.0)))
        assertTrue(text.contains("Warung Sunda"))
        assertTrue(text.contains("+1.2 km"))
        assertTrue(text.contains("+3 min"))
        assertTrue(text.contains("sundanese"))
        assertFalse(text.contains("rating", ignoreCase = true))
    }

    @Test fun missingMetadata_isStatedNotInvented() {
        val c = poi("1", PitstopCategory.REST, name = null, tags = mapOf("highway" to "rest_area"))
        val m = metrics(400.0, 60.0)
        val text = ExplanationTemplates.explain(c, m, RecommendationScorer.score(c, m, RecommendationScorer.Context(emptySet(), 5_000.0, 900.0, 1_800.0)))
        assertTrue(text.contains("limited details"))
        assertFalse(text.contains("Opening hours"))
    }

    @Test fun estimatedDetour_isLabelled() {
        val c = poi("1", PitstopCategory.SCENIC, tags = mapOf("tourism" to "viewpoint"))
        val m = metrics(400.0, 60.0).copy(method = DetourMethod.ESTIMATED)
        val text = ExplanationTemplates.explain(c, m, RecommendationScorer.score(c, m, RecommendationScorer.Context(emptySet(), 5_000.0, 900.0, 1_800.0)))
        assertTrue(text.contains("(estimated)"))
    }
}

class UserPreferencesTest {
    @Test fun sanitize_clampsOutOfRangeValues() {
        val p = UserPreferences(maxDetourKm = 999.0, maxDetourMinutes = -5).sanitized()
        assertEquals(UserPreferences.MAX_KM, p.maxDetourKm, 1e-9)
        assertEquals(UserPreferences.MIN_MIN, p.maxDetourMinutes)
    }

    @Test fun sanitize_emptyCategories_fallBackToDefaults() =
        assertEquals(PitstopCategory.DEFAULT, UserPreferences(preferredCategories = emptySet()).sanitized().preferredCategories)

    @Test fun sanitize_nonFiniteDistance_usesDefault() =
        assertEquals(UserPreferences.DEFAULT_MAX_KM, UserPreferences(maxDetourKm = Double.NaN).sanitized().maxDetourKm, 1e-9)

    @Test fun sanitize_keepsValidValues() {
        val p = UserPreferences(setOf(PitstopCategory.PHOTO), 7.5, 20, TravelMode.BIKE, true)
        assertEquals(p, p.sanitized())
    }
}

class ItineraryCalculatorTest {
    private fun stop(id: String, f: Double, order: Int) = ItineraryStop(id, id, PitstopCategory.FOOD, GeoPoint(-6.5, 107.0 + f), f, order)
    private val stops = listOf(stop("late", 0.8, 0), stop("early", 0.2, 1), stop("mid", 0.5, 2))

    @Test fun orderAlongRoute_sortsByFraction_andRenumbers() {
        val out = ItineraryCalculator.orderAlongRoute(stops)
        assertEquals(listOf("early", "mid", "late"), out.map { it.id })
        assertEquals(listOf(0, 1, 2), out.map { it.order })
    }

    @Test fun move_swapsAndRenumbers() {
        val out = ItineraryCalculator.move(stops, 2, 0)
        assertEquals(listOf("mid", "late", "early"), out.map { it.id })
        assertEquals(listOf(0, 1, 2), out.map { it.order })
    }

    @Test fun move_outOfBounds_isNoOp() = assertEquals(stops, ItineraryCalculator.move(stops, 0, 5))

    @Test fun remove_renumbers() {
        val out = ItineraryCalculator.remove(stops, "early")
        assertEquals(listOf("late", "mid"), out.map { it.id })
        assertEquals(listOf(0, 1), out.map { it.order })
    }

    @Test fun waypoints_areOriginStopsInOrderDestination() {
        val o = GeoPoint(-6.2, 106.8); val d = GeoPoint(-6.9, 107.6)
        val wp = ItineraryCalculator.waypoints(o, stops, d)
        assertEquals(5, wp.size)
        assertEquals(o, wp.first()); assertEquals(d, wp.last())
        assertEquals(stops[0].point, wp[1])
    }

    @Test fun backtracking_detected() {
        assertTrue(ItineraryCalculator.hasBacktracking(stops))
        assertFalse(ItineraryCalculator.hasBacktracking(ItineraryCalculator.orderAlongRoute(stops)))
    }

    @Test fun multiStopSummary_extraIsTotalMinusDirect_andLegsSumToTotal() {
        val route = Route(
            listOf(GeoPoint(-6.2, 106.8), GeoPoint(-6.9, 107.6)), 130_000.0, 7_000.0,
            legs = listOf(RouteLeg(40_000.0, 2_000.0), RouteLeg(50_000.0, 2_800.0), RouteLeg(40_000.0, 2_200.0)),
        )
        val s = ItinerarySummary(route, baseDistanceMeters = 122_000.0, baseDurationSeconds = 6_500.0)
        assertEquals(8_000.0, s.extraDistanceMeters, 1e-9)
        assertEquals(500.0, s.extraDurationSeconds, 1e-9)
        val (d, t) = ItineraryCalculator.sumLegs(route)
        assertEquals(route.distanceMeters, d, 1e-9)
        assertEquals(route.durationSeconds, t, 1e-9)
    }
}
