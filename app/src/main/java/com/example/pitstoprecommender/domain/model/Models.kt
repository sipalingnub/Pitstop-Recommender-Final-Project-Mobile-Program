package com.example.pitstoprecommender.domain.model

import kotlinx.serialization.Serializable

/** WGS84 coordinate. */
@Serializable
data class GeoPoint(val lat: Double, val lon: Double) {
    val isValid: Boolean
        get() = lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0 &&
            !(lat == 0.0 && lon == 0.0) // (0,0) "Null Island" is almost always a data error
}

/** A named location chosen by the user (origin / destination). */
@Serializable
data class NamedLocation(
    val name: String,
    val point: GeoPoint,
    val detail: String = "",
)

/** Travel modes. [osrmProfile] is the path segment of the FOSSGIS OSRM server. */
enum class TravelMode(val label: String, val osrmProfile: String, val fallbackSpeedKmh: Double) {
    CAR("Car", "routed-car", 45.0),
    BIKE("Bicycle", "routed-bike", 15.0),
    FOOT("Walking", "routed-foot", 4.5),
}

/** Pitstop categories. Colours are used for map markers and chips (ARGB hex). */
enum class PitstopCategory(val label: String, val colorHex: String) {
    REST("Rest area", "#2E7D32"),
    FOOD("Food & drink", "#E65100"),
    SCENIC("Scenic viewpoint", "#1565C0"),
    PHOTO("Photo spot", "#6A1B9A"),
    ATTRACTION("Attraction", "#C2185B"),
    FACILITY("Travel facility", "#455A64"),
    MINIMARKET("Minimarket", "#D32F2F");

    companion object {
        val DEFAULT: Set<PitstopCategory> = setOf(REST, FOOD, SCENIC)
        fun fromNameOrNull(name: String): PitstopCategory? = entries.firstOrNull { it.name == name }
    }
}

/** A driven / ridden route returned by the routing provider. */
data class Route(
    val geometry: List<GeoPoint>,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val legs: List<RouteLeg> = emptyList(),
)

data class RouteLeg(val distanceMeters: Double, val durationSeconds: Double)

/** A place discovered from OpenStreetMap. Tags are kept verbatim; nothing is invented. */
data class PoiCandidate(
    val id: String,            // e.g. "node/123456"
    val name: String?,         // null when OSM has no name tag
    val category: PitstopCategory,
    val point: GeoPoint,
    val tags: Map<String, String>,
    val source: String = "OpenStreetMap via Overpass API (ODbL)",
) {
    val displayName: String get() = name ?: tags["brand"] ?: tags["operator"] ?: "Unnamed ${category.label.lowercase()}"
    val hasName: Boolean get() = !name.isNullOrBlank()
}

enum class DetourMethod {
    /** O→P + P→D − O→D measured on the road network (OSRM table service). */
    ROAD_NETWORK,
    /** Fallback when the routing table failed: 2 × distance-to-route × road factor. */
    ESTIMATED,
}

data class DetourMetrics(
    /** Shortest straight-line distance from the place to the route polyline. */
    val distanceToRouteMeters: Double,
    /** Position of the closest route point as a fraction of route length (0 = origin, 1 = destination). */
    val routeFraction: Double,
    /** Additional road distance caused by inserting the stop. */
    val extraDistanceMeters: Double,
    /** Additional travel duration caused by inserting the stop. */
    val extraDurationSeconds: Double,
    /** Total trip distance / duration via the stop. */
    val tripDistanceViaStopMeters: Double,
    val tripDurationViaStopSeconds: Double,
    val method: DetourMethod,
)

data class ScoreBreakdown(
    val detourEfficiency: Double,
    val categoryRelevance: Double,
    val metadataQuality: Double,
    val routeSuitability: Double,
    val affordability: Double,
    val total: Double,
)

enum class ExplanationSource { AI, TEMPLATE }

data class Recommendation(
    val candidate: PoiCandidate,
    val metrics: DetourMetrics,
    val score: ScoreBreakdown,
    val explanation: String,
    val explanationSource: ExplanationSource,
)

data class TripRequest(
    val origin: NamedLocation,
    val destination: NamedLocation,
    val mode: TravelMode,
    val categories: Set<PitstopCategory>,
    val maxExtraDistanceKm: Double,
    val maxExtraMinutes: Int,
)

data class RecommendationResult(
    val route: Route,
    val recommendations: List<Recommendation>,
    val candidatesFound: Int,
    val candidatesEvaluated: Int,
    val warnings: List<String>,
)

/** Persisted user preferences. Use [sanitized] before using values from storage. */
data class UserPreferences(
    val preferredCategories: Set<PitstopCategory> = PitstopCategory.DEFAULT,
    val maxDetourKm: Double = DEFAULT_MAX_KM,
    val maxDetourMinutes: Int = DEFAULT_MAX_MIN,
    val travelMode: TravelMode = TravelMode.CAR,
    val onboardingDone: Boolean = false,
    val speedUnitMph: Boolean = false,
    val darkTheme: Boolean = false,
) {
    fun sanitized(): UserPreferences = copy(
        preferredCategories = preferredCategories.ifEmpty { PitstopCategory.DEFAULT },
        maxDetourKm = if (maxDetourKm.isFinite()) maxDetourKm.coerceIn(MIN_KM, MAX_KM) else DEFAULT_MAX_KM,
        maxDetourMinutes = maxDetourMinutes.coerceIn(MIN_MIN, MAX_MIN),
    )

    companion object {
        const val MIN_KM = 0.5
        const val MAX_KM = 30.0
        const val DEFAULT_MAX_KM = 5.0
        const val MIN_MIN = 2
        const val MAX_MIN = 90
        const val DEFAULT_MAX_MIN = 15
    }
}

/** A stop saved in the itinerary. [routeFraction] is used for "order along route". */
data class ItineraryStop(
    val id: String,
    val name: String,
    val category: PitstopCategory,
    val point: GeoPoint,
    val routeFraction: Double,
    val order: Int,
)

data class ItinerarySummary(
    val route: Route,
    val baseDistanceMeters: Double,
    val baseDurationSeconds: Double,
) {
    val extraDistanceMeters: Double get() = (route.distanceMeters - baseDistanceMeters).coerceAtLeast(0.0)
    val extraDurationSeconds: Double get() = (route.durationSeconds - baseDurationSeconds).coerceAtLeast(0.0)
}
