package com.example.pitstoprecommender.data.repository

import com.example.pitstoprecommender.core.network.AppError
import com.example.pitstoprecommender.core.network.AppException
import com.example.pitstoprecommender.core.network.AppResult
import com.example.pitstoprecommender.core.network.safeCall
import com.example.pitstoprecommender.data.remote.NominatimApi
import com.example.pitstoprecommender.data.remote.NominatimPlaceDto
import com.example.pitstoprecommender.data.remote.SuggestApi
import com.example.pitstoprecommender.domain.model.GeoPoint
import com.example.pitstoprecommender.domain.model.NamedLocation
import com.example.pitstoprecommender.domain.repository.GeocodingRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale

/**
 * Nominatim geocoding. The public instance allows at most 1 request/second and forbids
 * autocomplete-style querying, so searches are explicit (user presses Search) and throttled.
 * Type-ahead suggestions go to our backend (/v1/autocomplete) when configured.
 */
class GeocodingRepositoryImpl(
    private val api: NominatimApi,
    private val suggestApi: SuggestApi? = null,
    private val baseUrl: String = "",
    private val clock: () -> Long = System::currentTimeMillis,
) : GeocodingRepository {
    private val mutex = Mutex()
    private var lastRequestAt = 0L

    private suspend fun <T> throttled(block: suspend () -> T): T = mutex.withLock {
        val wait = MIN_INTERVAL_MS - (clock() - lastRequestAt)
        if (wait > 0) delay(wait)
        try { block() } finally { lastRequestAt = clock() }
    }

    override suspend fun search(query: String, near: GeoPoint?): AppResult<List<NamedLocation>> {
        val q = query.trim()
        if (q.length < 2) return AppResult.Ok(emptyList())
        return safeCall {
            // Bias (not restrict) results to ~±1° around the user when we know where they are.
            val viewbox = near?.let { String.format(Locale.US, "%.4f,%.4f,%.4f,%.4f", it.lon - 1, it.lat + 1, it.lon + 1, it.lat - 1) }
            throttled { api.search(q, viewbox = viewbox) }.mapNotNull { it.toLocation() }
        }
    }

    override suspend fun suggest(query: String, near: GeoPoint?): AppResult<List<NamedLocation>> {
        val q = query.trim()
        if (q.length < 3) return AppResult.Ok(emptyList())
        val base = baseUrl.trim().trimEnd('/')
        if (suggestApi == null || (!base.startsWith("http://") && !base.startsWith("https://"))) {
            return search(q, near)
        }
        return try {
            val resp = suggestApi.suggest(
                url = "$base/v1/autocomplete",
                text = q,
                lat = near?.lat,
                lon = near?.lon,
            )
            val locations = resp.features.mapNotNull { f ->
                val lat = f.properties.lat ?: return@mapNotNull null
                val lon = f.properties.lon ?: return@mapNotNull null
                val p = GeoPoint(lat, lon)
                if (!p.isValid) return@mapNotNull null
                val full = f.properties.formatted.orEmpty()
                val title = f.properties.name?.takeIf { it.isNotBlank() }
                    ?: full.substringBefore(",").ifBlank { full }.ifBlank { return@mapNotNull null }
                NamedLocation(title, p, full.ifBlank { title })
            }
            AppResult.Ok(locations)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            AppResult.Ok(emptyList())
        }
    }

    override suspend fun reverse(point: GeoPoint): AppResult<NamedLocation> = safeCall {
        val dto = throttled { api.reverse(point.lat, point.lon) }
        if (dto.error != null) throw AppException(AppError.Other(dto.error))
        val label = dto.name?.takeIf { it.isNotBlank() } ?: dto.displayName?.substringBefore(",") ?: "Current location"
        NamedLocation(label, point, dto.displayName.orEmpty())
    }

    companion object {
        const val MIN_INTERVAL_MS = 1100L

        fun NominatimPlaceDto.toLocation(): NamedLocation? {
            val p = GeoPoint(lat?.toDoubleOrNull() ?: return null, lon?.toDoubleOrNull() ?: return null)
            if (!p.isValid) return null
            val full = displayName.orEmpty()
            val title = name?.takeIf { it.isNotBlank() } ?: full.substringBefore(",").ifBlank { return null }
            return NamedLocation(title, p, full)
        }
    }
}
