package com.example.pitstoprecommender.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query
import retrofit2.http.Url

// ---------------------------------------------------------------- Nominatim (geocoding)

/** https://nominatim.org/release-docs/latest/api/Search/ — max 1 request/second, identifying User-Agent. */
interface NominatimApi {
    @GET("search")
    suspend fun search(
        @Query("q") query: String,
        @Query("format") format: String = "jsonv2",
        @Query("limit") limit: Int = 8,
        @Query("viewbox") viewbox: String? = null,
        @Query("bounded") bounded: Int? = null,
    ): List<NominatimPlaceDto>

    @GET("reverse")
    suspend fun reverse(
        @Query("lat") lat: Double,
        @Query("lon") lon: Double,
        @Query("format") format: String = "jsonv2",
        @Query("zoom") zoom: Int = 16,
    ): NominatimPlaceDto
}

@Serializable
data class NominatimPlaceDto(
    val lat: String? = null,
    val lon: String? = null,
    val name: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    val error: String? = null,
)

// ---------------------------------------------------------------- OSRM (routing)

/** OSRM HTTP API v5. URLs are absolute because each travel mode has its own server path. */
interface OsrmApi {
    @GET
    suspend fun route(@Url url: String): Response<OsrmRouteResponse>

    @GET
    suspend fun table(@Url url: String): Response<OsrmTableResponse>
}

@Serializable
data class OsrmRouteResponse(
    val code: String,
    val message: String? = null,
    val routes: List<OsrmRouteDto> = emptyList(),
)

@Serializable
data class OsrmRouteDto(
    val distance: Double,
    val duration: Double,
    val geometry: GeoJsonLineDto? = null,
    val legs: List<OsrmLegDto> = emptyList(),
)

@Serializable
data class GeoJsonLineDto(val type: String, val coordinates: List<List<Double>>)

@Serializable
data class OsrmLegDto(val distance: Double, val duration: Double)

@Serializable
data class OsrmTableResponse(
    val code: String,
    val message: String? = null,
    val distances: List<List<Double?>>? = null,
    val durations: List<List<Double?>>? = null,
)

// ---------------------------------------------------------------- Overpass (POIs)

/** Overpass QL over HTTP POST. Raw body is returned so HTML error pages can be detected. */
interface OverpassApi {
    @FormUrlEncoded
    @POST
    suspend fun interpreter(@Url url: String, @Field("data") query: String): Response<ResponseBody>
}

@Serializable
data class OverpassResponse(
    val elements: List<OverpassElement> = emptyList(),
    /** Present when the server aborted the query (e.g. "runtime error: Query timed out"). */
    val remark: String? = null,
)

@Serializable
data class OverpassElement(
    val type: String,
    val id: Long,
    val lat: Double? = null,
    val lon: Double? = null,
    val center: OverpassCenter? = null,
    val tags: Map<String, String> = emptyMap(),
)

@Serializable
data class OverpassCenter(val lat: Double, val lon: Double)

// ---------------------------------------------------------------- AI backend (our own server)

interface AiBackendApi {
    @POST
    suspend fun explain(@Url url: String, @Body body: AiExplainRequest): AiExplainResponse

    @GET
    suspend fun health(@Url url: String): AiHealthResponse
}

@Serializable
data class AiExplainRequest(val trip: AiTripDto, val items: List<AiItemDto>)

@Serializable
data class AiTripDto(
    val origin: String,
    val destination: String,
    val travelMode: String,
    val routeDistanceKm: Double,
    val routeDurationMin: Double,
)

@Serializable
data class AiItemDto(
    val id: String,
    val name: String,
    val category: String,
    val placeType: String? = null,
    val extraDistanceKm: Double,
    val extraMinutes: Double,
    val distanceToRouteM: Int,
    val positionPercent: Int,
    val detourEstimated: Boolean,
    val osmFacts: Map<String, String> = emptyMap(),
)

@Serializable
data class AiExplainResponse(val explanations: List<AiExplanationDto> = emptyList(), val model: String? = null)

@Serializable
data class AiExplanationDto(val id: String, val text: String)

@Serializable
data class AiHealthResponse(val ok: Boolean = false, val aiConfigured: Boolean = false, val model: String? = null)


// ---------------------------------------------------------------- Places via our backend (Geoapify)

/** POST {AI_BASE_URL}/v1/places. The backend adds the Geoapify key; the app never sees it. */
interface PlacesApi {
    @POST
    suspend fun places(@Url url: String, @Body body: PlacesRequestDto): PlacesFeatureCollectionDto
}

// No default values here: kotlinx.serialization skips defaults unless encodeDefaults is on,
// and the backend requires `type` and `limit`.
@Serializable
data class PlacesRequestDto(
    val categories: List<String>,
    val filter: PlacesFilterDto,
    val limit: Int,
)

@Serializable
data class PlacesFilterDto(
    val type: String,
    val geometry: List<List<Double>>, // [lon, lat] pairs, GeoJSON order
    val buffer: Int,                  // metres
)

@Serializable
data class PlacesFeatureCollectionDto(val features: List<PlacesFeatureDto> = emptyList())

@Serializable
data class PlacesFeatureDto(val geometry: PlacesGeometryDto, val properties: PlacesPropertiesDto)

@Serializable
data class PlacesGeometryDto(val coordinates: List<Double> = emptyList())

@Serializable
data class PlacesPropertiesDto(
    val name: String? = null,
    @SerialName("place_id") val placeId: String? = null,
    val categories: List<String> = emptyList(),
)

// ---------------------------------------------------------------- Type-ahead suggestions (via our backend)

/** GET {AI_BASE_URL}/v1/autocomplete. Called after a short pause while the user types. */
interface SuggestApi {
    @GET
    suspend fun suggest(
        @Url url: String,
        @Query("text") text: String,
        @Query("lat") lat: Double?,
        @Query("lon") lon: Double?,
    ): SuggestResponseDto
}

@Serializable
data class SuggestResponseDto(val features: List<SuggestFeatureDto> = emptyList())

@Serializable
data class SuggestFeatureDto(val properties: SuggestPropertiesDto)

@Serializable
data class SuggestPropertiesDto(
    val name: String? = null,
    val formatted: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
)