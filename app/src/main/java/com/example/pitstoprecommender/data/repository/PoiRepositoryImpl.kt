package com.example.pitstoprecommender.data.repository

import com.example.pitstoprecommender.core.network.AppError
import com.example.pitstoprecommender.core.network.AppException
import com.example.pitstoprecommender.core.network.AppResult
import com.example.pitstoprecommender.core.network.NetworkModule
import com.example.pitstoprecommender.core.network.toAppError
import com.example.pitstoprecommender.core.util.GeoUtils
import com.example.pitstoprecommender.data.remote.OverpassApi
import com.example.pitstoprecommender.data.remote.OverpassResponse
import com.example.pitstoprecommender.domain.model.GeoPoint
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.PoiCandidate
import com.example.pitstoprecommender.domain.recommendation.CategoryClassifier
import com.example.pitstoprecommender.domain.repository.PoiRepository
import com.example.pitstoprecommender.domain.repository.PoiSearchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/**
 * Corridor POI discovery via the Overpass API.
 *
 * Design (driven by measurements against public instances, see docs/TECHNICAL.md §POI):
 *  - Overpass evaluates a polyline `around` filter once per statement and statements run
 *    sequentially, so one big query costs the SUM of all categories (≈45–55 s for a 150 km
 *    route on a busy mirror). We send ONE QUERY PER CATEGORY with at most [maxConcurrent] in
 *    flight, so wall time ≈ the slowest category (≈10–15 s).
 *  - Public instances are often overloaded, so several mirrors are tried; a mirror that answered
 *    is preferred for the remaining categories ("sticky"). Each round tries every mirror once;
 *    later rounds back off exponentially, as the Overpass operators request.
 *  - A failing category does not fail the search: other categories are returned and the
 *    failure is reported, so the UI can show a partial-result warning.
 */
class PoiRepositoryImpl(
    private val api: OverpassApi,
    private val mirrors: List<String> = DEFAULT_MIRRORS,
    private val retryDelayMs: Long = 800,
    private val rounds: Int = 2,
    private val maxConcurrent: Int = 2,
    private val totalBudgetMs: Long = 90_000,
) : PoiRepository {

    @Volatile private var preferredMirror = 0

    override suspend fun findAlongRoute(corridor: List<GeoPoint>, radiusMeters: Int, categories: Set<PitstopCategory>): AppResult<PoiSearchResult> {
        if (corridor.isEmpty() || corridor.any { !it.isValid }) return AppResult.Err(AppError.InvalidCoordinates)
        if (categories.isEmpty()) return AppResult.Ok(PoiSearchResult(emptyList(), emptyMap()))
        val semaphore = Semaphore(maxConcurrent)
        val startedAt = System.currentTimeMillis()
        val outcomes: List<Pair<PitstopCategory, AppResult<List<PoiCandidate>>>> = coroutineScope {
            categories.sortedBy { it.ordinal }.map { cat ->
                async {
                    // One overall deadline for the whole search (including time waiting for a slot):
                    // a slow category becomes a "partial result" warning instead of a long wait.
                    val remaining = totalBudgetMs - (System.currentTimeMillis() - startedAt)
                    val r = withTimeoutOrNull(remaining.coerceAtLeast(1)) {
                        semaphore.withPermit { fetchWithFailover(buildQuery(corridor, radiusMeters, setOf(cat)), setOf(cat)) }
                    }
                    cat to (r ?: AppResult.Err(AppError.Timeout))
                }
            }.awaitAll()
        }
        val ok = outcomes.mapNotNull { (it.second as? AppResult.Ok)?.value }.flatten()
        val failed = outcomes.mapNotNull { (cat, r) -> (r as? AppResult.Err)?.let { cat to it.error } }.toMap()
        return if (failed.size == categories.size) AppResult.Err(failed.values.first())
        else AppResult.Ok(PoiSearchResult(deduplicate(ok), failed))
    }

    private suspend fun fetchWithFailover(query: String, categories: Set<PitstopCategory>): AppResult<List<PoiCandidate>> {
        var lastError: AppError = AppError.InvalidResponse
        repeat(rounds) { round ->
            val start = preferredMirror
            for (step in mirrors.indices) {
                val index = (start + step) % mirrors.size
                try {
                    val resp = api.interpreter(mirrors[index], query)
                    val text = resp.body()?.string() ?: resp.errorBody()?.string().orEmpty()
                    when {
                        resp.code() == 429 -> throw AppException(AppError.RateLimited)
                        resp.code() == 502 || resp.code() == 503 || resp.code() == 504 -> throw AppException(AppError.Timeout)
                        !resp.isSuccessful -> throw AppException(AppError.Http(resp.code()))
                    }
                    val parsed = parse(text, categories)
                    preferredMirror = index
                    return AppResult.Ok(parsed)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    lastError = e.toAppError()
                    if (step < mirrors.lastIndex) delay(retryDelayMs)
                }
            }
            if (round < rounds - 1) delay(retryDelayMs * 3 * (1L shl round))
        }
        return AppResult.Err(lastError)
    }

    companion object {
        /**
         * Public instances listed on https://wiki.openstreetmap.org/wiki/Overpass_API#Public_Overpass_API_instances.
         * Availability changes often (observed during development: the main instance "at capacity",
         * two mirrors with a broken database), hence the ordered fallback list.
         * Note: maps.mail.ru uses a HARICA root CA that older Android versions do not trust.
         */
        val DEFAULT_MIRRORS = listOf(
            "https://overpass-api.de/api/interpreter",
            "https://overpass.openstreetmap.fr/api/interpreter",
            "https://overpass.private.coffee/api/interpreter",
            "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter",
        )

        const val MAX_ELEMENTS = 400
        const val SERVER_TIMEOUT_S = 80

        /**
         * One statement per OSM key. Single values use an exact match (≈3× faster on Overpass
         * than a regex, measured); several values use an anchored regex.
         */
        fun buildQuery(corridor: List<GeoPoint>, radiusMeters: Int, categories: Set<PitstopCategory>): String {
            val line = corridor.joinToString(",") { String.format(Locale.US, "%.5f,%.5f", it.lat, it.lon) }
            val statements = CategoryClassifier.tagFilters(categories).entries.joinToString("\n") { (key, values) ->
                val filter = if (values.size == 1) "[\"$key\"=\"${values.first()}\"]" else "[\"$key\"~\"^(${values.joinToString("|")})$\"]"
                "  nwr$filter(around:$radiusMeters,$line);"
            }
            return "[out:json][timeout:$SERVER_TIMEOUT_S];\n(\n$statements\n);\nout center tags $MAX_ELEMENTS;"
        }

        /** Parses an Overpass JSON response; throws [AppException] for server-side failures. */
        fun parse(text: String, categories: Set<PitstopCategory>): List<PoiCandidate> {
            val trimmed = text.trimStart()
            if (!trimmed.startsWith("{")) {
                // HTML/plain-text error page (overloaded / database unavailable).
                throw AppException(if (trimmed.contains("timeout", ignoreCase = true)) AppError.Timeout else AppError.InvalidResponse)
            }
            val resp = NetworkModule.json.decodeFromString(OverpassResponse.serializer(), trimmed)
            val remark = resp.remark
            if (remark != null && (remark.contains("runtime error", true) || remark.contains("timed out", true))) {
                throw AppException(if (remark.contains("time", true)) AppError.Timeout else AppError.InvalidResponse)
            }
            val candidates = resp.elements.mapNotNull { el ->
                val lat = el.lat ?: el.center?.lat ?: return@mapNotNull null
                val lon = el.lon ?: el.center?.lon ?: return@mapNotNull null
                val point = GeoPoint(lat, lon)
                if (!point.isValid) return@mapNotNull null
                val category = CategoryClassifier.classify(el.tags) ?: return@mapNotNull null
                if (category !in categories) return@mapNotNull null
                PoiCandidate(
                    id = "${el.type}/${el.id}",
                    name = el.tags["name"]?.trim()?.takeIf { it.isNotEmpty() },
                    category = category,
                    point = point,
                    tags = el.tags,
                )
            }
            return deduplicate(candidates)
        }

        /** Removes exact-id duplicates and the same named place mapped twice (e.g. node + building). */
        fun deduplicate(items: List<PoiCandidate>, sameNameRadiusMeters: Double = 80.0): List<PoiCandidate> {
            val byId = items.distinctBy { it.id }
            val kept = mutableListOf<PoiCandidate>()
            for (c in byId) {
                val dup = c.hasName && kept.any { k ->
                    k.hasName && k.category == c.category &&
                        k.name.equals(c.name, ignoreCase = true) &&
                        GeoUtils.haversine(k.point, c.point) < sameNameRadiusMeters
                }
                if (!dup) kept += c
            }
            return kept
        }
    }
}
