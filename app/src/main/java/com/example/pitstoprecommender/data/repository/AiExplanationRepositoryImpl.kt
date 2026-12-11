package com.example.pitstoprecommender.data.repository

import com.example.pitstoprecommender.core.network.AppError
import com.example.pitstoprecommender.core.network.AppResult
import com.example.pitstoprecommender.core.network.safeCall
import com.example.pitstoprecommender.core.network.toAppError
import com.example.pitstoprecommender.data.remote.AiBackendApi
import com.example.pitstoprecommender.data.remote.AiExplainRequest
import com.example.pitstoprecommender.data.remote.AiItemDto
import com.example.pitstoprecommender.data.remote.AiTripDto
import com.example.pitstoprecommender.domain.repository.AiExplanationRepository
import com.example.pitstoprecommender.domain.repository.AiStatus
import com.example.pitstoprecommender.domain.repository.ExplanationFacts
import com.example.pitstoprecommender.domain.repository.TripFacts
import kotlinx.coroutines.CancellationException

/**
 * Talks to OUR backend (see /backend), never to the LLM provider directly, so no LLM API key is
 * ever shipped in the APK. [baseUrl] is empty when no backend is configured → AI disabled.
 */
class AiExplanationRepositoryImpl(
    private val api: AiBackendApi,
    baseUrl: String,
) : AiExplanationRepository {
    private val base = baseUrl.trim().trimEnd('/')
    override val isConfigured: Boolean = base.startsWith("http://") || base.startsWith("https://")

    override suspend fun explain(trip: TripFacts, items: List<ExplanationFacts>): AppResult<Map<String, String>> {
        if (!isConfigured) return AppResult.Err(AppError.NotConfigured)
        if (items.isEmpty()) return AppResult.Ok(emptyMap())
        return safeCall {
            val req = AiExplainRequest(
                trip = AiTripDto(trip.origin, trip.destination, trip.travelMode, trip.routeDistanceKm, trip.routeDurationMin),
                items = items.map {
                    AiItemDto(it.id, it.name, it.category, it.placeType, it.extraDistanceKm, it.extraMinutes,
                        it.distanceToRouteM, it.positionPercent, it.detourEstimated, it.osmFacts)
                },
            )
            val resp = api.explain("$base/v1/explanations", req)
            sanitize(resp.explanations.map { it.id to it.text }, items.map { it.id }.toSet())
        }
    }

    override suspend fun status(): AiStatus {
        if (!isConfigured) return AiStatus.NotConfigured
        return try {
            val h = api.health("$base/health")
            if (h.ok && h.aiConfigured) AiStatus.Online(h.model)
            else AiStatus.Unavailable("Backend is running but has no LLM API key configured")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            AiStatus.Unavailable(e.toAppError().userMessage)
        }
    }

    companion object {
        const val MAX_LEN = 600

        /** Keeps only explanations for ids we asked about, non-blank and of sane length. */
        fun sanitize(pairs: List<Pair<String, String>>, requestedIds: Set<String>): Map<String, String> =
            pairs.filter { (id, text) -> id in requestedIds && text.isNotBlank() }
                .associate { (id, text) -> id to text.trim().let { if (it.length > MAX_LEN) it.take(MAX_LEN).trimEnd() + "…" else it } }
    }
}
