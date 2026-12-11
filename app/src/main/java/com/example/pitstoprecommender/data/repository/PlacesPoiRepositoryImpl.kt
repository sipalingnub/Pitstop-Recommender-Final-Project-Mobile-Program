package com.example.pitstoprecommender.data.repository

import com.example.pitstoprecommender.core.network.AppError
import com.example.pitstoprecommender.core.network.AppResult
import com.example.pitstoprecommender.core.network.toAppError
import com.example.pitstoprecommender.data.remote.PlacesApi
import com.example.pitstoprecommender.data.remote.PlacesFeatureCollectionDto
import com.example.pitstoprecommender.data.remote.PlacesFilterDto
import com.example.pitstoprecommender.data.remote.PlacesRequestDto
import com.example.pitstoprecommender.domain.model.GeoPoint
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.PoiCandidate
import com.example.pitstoprecommender.domain.recommendation.CategoryClassifier
import com.example.pitstoprecommender.domain.repository.PoiRepository
import com.example.pitstoprecommender.domain.repository.PoiSearchResult
import kotlinx.coroutines.CancellationException

/**
 * Corridor POI search through our backend (POST /v1/places, Geoapify Places underneath).
 *
 * One request covers all selected categories, so there is no per-category fan-out. Mirrors and
 * the Overpass query builder are not needed here; the backend owns the API key and the upstream.
 */
class PlacesPoiRepositoryImpl(
    private val api: PlacesApi,
    private val baseUrl: String, // BuildConfig.AI_BASE_URL, e.g. http://10.0.2.2:8787
) : PoiRepository {

    override suspend fun findAlongRoute(
        corridor: List<GeoPoint>,
        radiusMeters: Int,
        categories: Set<PitstopCategory>,
    ): AppResult<PoiSearchResult> {
        if (corridor.isEmpty() || corridor.any { !it.isValid }) return AppResult.Err(AppError.InvalidCoordinates)
        val wanted = categories.sortedBy { it.ordinal }.flatMap { GeoapifyCategories.keysFor(it) }.distinct()
        // Categories without a verified Geoapify key (rest, photo) produce no request.
        if (wanted.isEmpty()) return AppResult.Ok(PoiSearchResult(emptyList(), emptyMap()))

        return try {
            val body = PlacesRequestDto(
                categories = wanted,
                filter = PlacesFilterDto(
                    type = "polyline",
                    geometry = corridor.map { listOf(it.lon, it.lat) },
                    buffer = radiusMeters,
                ),
                limit = LIMIT,
            )
            val fc = api.places(url = "$baseUrl/v1/places", body = body)
            AppResult.Ok(PoiSearchResult(toCandidates(fc, categories), emptyMap()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            AppResult.Err(e.toAppError())
        }
    }

    private fun toCandidates(fc: PlacesFeatureCollectionDto, categories: Set<PitstopCategory>): List<PoiCandidate> {
        val items = fc.features.mapNotNull { f ->
            val coords = f.geometry.coordinates
            if (coords.size < 2) return@mapNotNull null
            val point = GeoPoint(coords[1], coords[0]) // GeoJSON is [lon, lat]
            if (!point.isValid) return@mapNotNull null
            val category = GeoapifyCategories.toPitstop(f.properties.categories)?.takeIf { it in categories }
                ?: return@mapNotNull null
            if (category == PitstopCategory.MINIMARKET && !CategoryClassifier.isMinimarketBrand(f.properties.name)) return@mapNotNull null
            val placeId = f.properties.placeId ?: return@mapNotNull null
            PoiCandidate(
                id = "geoapify/$placeId",
                name = f.properties.name?.trim()?.takeIf { it.isNotEmpty() },
                category = category,
                point = point,
                // Geoapify does not return OSM tags; keep the food type so affordability can be estimated.
                tags = GeoapifyCategories.osmAmenity(f.properties.categories)?.let { mapOf("amenity" to it) } ?: emptyMap(),
                source = "Geoapify Places (OpenStreetMap data)",
            )
        }
        return PoiRepositoryImpl.deduplicate(items)
    }

    companion object {
        const val LIMIT = 100
    }
}

/**
 * Pitstop category to Geoapify category keys. A place matches a key when one of its categories
 * equals the key or is a sub-category of it (e.g. "catering.restaurant.italian").
 *
 * Verified against the Geoapify Places docs: catering.restaurant, catering.fast_food,
 * catering.food_court, catering.cafe, tourism.attraction, tourism.attraction.viewpoint,
 * tourism.sights, service.vehicle.fuel, service.vehicle.charging_station.
 * REST and PHOTO are empty until their keys are checked with the list_place_categories tool.
 */
object GeoapifyCategories {
    // Insertion order matters: the first matching category wins (SCENIC before ATTRACTION).
    private val KEYS: Map<PitstopCategory, List<String>> = mapOf(
        PitstopCategory.FOOD to listOf("catering.restaurant", "catering.fast_food", "catering.food_court", "catering.cafe"),
        PitstopCategory.SCENIC to listOf("tourism.attraction.viewpoint"),
        PitstopCategory.ATTRACTION to listOf("tourism.attraction", "tourism.sights"),
        PitstopCategory.FACILITY to listOf("service.vehicle.fuel", "service.vehicle.charging_station"),
        PitstopCategory.REST to emptyList(),
        PitstopCategory.PHOTO to emptyList(),
        PitstopCategory.MINIMARKET to listOf("commercial.convenience"), // brand filtered by name afterwards
    )

    fun keysFor(category: PitstopCategory): List<String> = KEYS[category].orEmpty()

    /** OSM `amenity` value equivalent to a Geoapify food category, e.g. "catering.cafe" -> "cafe". */
    fun osmAmenity(placeCategories: List<String>): String? =
        listOf("food_court", "fast_food", "cafe", "restaurant")
            .firstOrNull { type -> placeCategories.any { it == "catering.$type" || it.startsWith("catering.$type.") } }

    fun toPitstop(placeCategories: List<String>): PitstopCategory? {
        for ((pitstop, keys) in KEYS) {
            for (key in keys) {
                if (placeCategories.any { it == key || it.startsWith("$key.") }) return pitstop
            }
        }
        return null
    }
}