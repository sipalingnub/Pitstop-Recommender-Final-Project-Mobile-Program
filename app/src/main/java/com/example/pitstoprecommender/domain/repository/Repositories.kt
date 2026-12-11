package com.example.pitstoprecommender.domain.repository

import com.example.pitstoprecommender.core.network.AppResult
import com.example.pitstoprecommender.domain.model.GeoPoint
import com.example.pitstoprecommender.domain.model.ItineraryStop
import com.example.pitstoprecommender.domain.model.NamedLocation
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.PoiCandidate
import com.example.pitstoprecommender.domain.model.Route
import com.example.pitstoprecommender.domain.model.TravelMode
import com.example.pitstoprecommender.domain.model.TripRequest
import com.example.pitstoprecommender.domain.model.UserPreferences
import kotlinx.coroutines.flow.Flow

interface GeocodingRepository {
    suspend fun search(query: String, near: GeoPoint? = null): AppResult<List<NamedLocation>>
    /** Type-ahead suggestions while typing. Not throttled: the caller debounces. */
    suspend fun suggest(query: String, near: GeoPoint? = null): AppResult<List<NamedLocation>>
    suspend fun reverse(point: GeoPoint): AppResult<NamedLocation>
}

/** One row of a road-network distance/duration matrix. */
data class LegCost(val distanceMeters: Double, val durationSeconds: Double)

data class DetourMatrix(
    val originToDestination: LegCost,
    val originToStop: List<LegCost?>,      // index-aligned with the requested stops; null = unreachable
    val stopToDestination: List<LegCost?>,
)

interface RoutingRepository {
    /** Route through all [waypoints] in order (≥ 2). */
    suspend fun route(waypoints: List<GeoPoint>, mode: TravelMode): AppResult<Route>
    suspend fun detourMatrix(origin: GeoPoint, destination: GeoPoint, stops: List<GeoPoint>, mode: TravelMode): AppResult<DetourMatrix>
}

/** Places found, plus categories whose search failed (partial results are still useful). */
data class PoiSearchResult(
    val candidates: List<PoiCandidate>,
    val failedCategories: Map<PitstopCategory, com.example.pitstoprecommender.core.network.AppError>,
)

interface PoiRepository {
    /**
     * Places of [categories] within [radiusMeters] of the (simplified) [corridor] polyline.
     * Returns Err only when every category failed.
     */
    suspend fun findAlongRoute(corridor: List<GeoPoint>, radiusMeters: Int, categories: Set<PitstopCategory>): AppResult<PoiSearchResult>
}

/** Facts sent to the AI service for one recommendation. */
data class ExplanationFacts(
    val id: String,
    val name: String,
    val category: String,
    val placeType: String?,
    val extraDistanceKm: Double,
    val extraMinutes: Double,
    val distanceToRouteM: Int,
    val positionPercent: Int,
    val detourEstimated: Boolean,
    val osmFacts: Map<String, String>,
)

data class TripFacts(
    val origin: String,
    val destination: String,
    val travelMode: String,
    val routeDistanceKm: Double,
    val routeDurationMin: Double,
)

sealed interface AiStatus {
    data object NotConfigured : AiStatus
    data class Online(val model: String?) : AiStatus
    data class Unavailable(val reason: String) : AiStatus
}

interface AiExplanationRepository {
    val isConfigured: Boolean
    /** Returns explanations keyed by candidate id. Unknown ids in the response are discarded. */
    suspend fun explain(trip: TripFacts, items: List<ExplanationFacts>): AppResult<Map<String, String>>
    suspend fun status(): AiStatus
}

interface ItineraryRepository {
    val stops: Flow<List<ItineraryStop>>
    suspend fun add(stop: ItineraryStop)
    suspend fun remove(id: String)
    suspend fun replaceAll(stops: List<ItineraryStop>)
    suspend fun clear()
}

interface PreferencesRepository {
    val preferences: Flow<UserPreferences>
    val lastTrip: Flow<TripRequest?>
    suspend fun update(transform: (UserPreferences) -> UserPreferences)
    suspend fun saveLastTrip(trip: TripRequest)
}