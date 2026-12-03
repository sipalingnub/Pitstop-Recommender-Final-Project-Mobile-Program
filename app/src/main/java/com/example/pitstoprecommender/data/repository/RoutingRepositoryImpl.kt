package com.example.pitstoprecommender.data.repository

import com.example.pitstoprecommender.core.network.AppError
import com.example.pitstoprecommender.core.network.AppException
import com.example.pitstoprecommender.core.network.AppResult
import com.example.pitstoprecommender.core.network.NetworkModule
import com.example.pitstoprecommender.core.network.safeCall
import com.example.pitstoprecommender.data.remote.OsrmApi
import com.example.pitstoprecommender.data.remote.OsrmRouteResponse
import com.example.pitstoprecommender.data.remote.OsrmTableResponse
import com.example.pitstoprecommender.domain.model.GeoPoint
import com.example.pitstoprecommender.domain.model.Route
import com.example.pitstoprecommender.domain.model.RouteLeg
import com.example.pitstoprecommender.domain.model.TravelMode
import com.example.pitstoprecommender.domain.repository.DetourMatrix
import com.example.pitstoprecommender.domain.repository.LegCost
import com.example.pitstoprecommender.domain.repository.RoutingRepository
import retrofit2.Response
import java.util.Locale

/**
 * OSRM routing.
 *  - Primary: FOSSGIS OSRM (routing.openstreetmap.de) — has car, bike and foot profiles.
 *  - Fallback (car only): OSRM project demo server (router.project-osrm.org).
 * Both are free public demo servers with fair-use limits; see docs/THIRD_PARTY_SERVICES.md.
 */
class RoutingRepositoryImpl(
    private val api: OsrmApi,
    private val primaryBase: String = "https://routing.openstreetmap.de",
    private val carFallbackBase: String? = "https://router.project-osrm.org",
) : RoutingRepository {

    private fun bases(mode: TravelMode): List<String> = buildList {
        add("$primaryBase/${mode.osrmProfile}")
        if (mode == TravelMode.CAR && carFallbackBase != null) add(carFallbackBase)
    }

    private fun coords(points: List<GeoPoint>) =
        points.joinToString(";") { String.format(Locale.US, "%.6f,%.6f", it.lon, it.lat) }

    override suspend fun route(waypoints: List<GeoPoint>, mode: TravelMode): AppResult<Route> {
        if (waypoints.size < 2 || waypoints.any { !it.isValid }) return AppResult.Err(AppError.InvalidCoordinates)
        var last: AppResult<Route> = AppResult.Err(AppError.NoRoute)
        for (base in bases(mode)) {
            val url = "$base/route/v1/driving/${coords(waypoints)}?overview=full&geometries=geojson&steps=false"
            last = safeCall { parseRoute(api.route(url)) }
            // Only fall back on transport/server problems; "no route" is a definitive answer.
            if (last is AppResult.Ok || (last as AppResult.Err).error == AppError.NoRoute) return last
        }
        return last
    }

    private fun parseRoute(resp: Response<OsrmRouteResponse>): Route {
        val body = resp.body() ?: errorBody(resp)
        if (body == null) throw retrofit2.HttpException(resp)
        when (body.code) {
            "Ok" -> Unit
            "NoRoute", "NoSegment", "NoMatch" -> throw AppException(AppError.NoRoute)
            "InvalidQuery", "InvalidValue", "InvalidUrl" -> throw AppException(AppError.InvalidCoordinates)
            "TooBig" -> throw AppException(AppError.Other("Too many stops for the routing service."))
            else -> throw AppException(AppError.Other(body.message ?: "Routing failed (${body.code})"))
        }
        val r = body.routes.firstOrNull() ?: throw AppException(AppError.NoRoute)
        val geometry = r.geometry?.coordinates.orEmpty()
            .filter { it.size >= 2 }
            .map { GeoPoint(lat = it[1], lon = it[0]) }
        if (geometry.size < 2) throw AppException(AppError.InvalidResponse)
        return Route(geometry, r.distance, r.duration, r.legs.map { RouteLeg(it.distance, it.duration) })
    }

    private fun errorBody(resp: Response<OsrmRouteResponse>): OsrmRouteResponse? = runCatching {
        resp.errorBody()?.string()?.let { NetworkModule.json.decodeFromString(OsrmRouteResponse.serializer(), it) }
    }.getOrNull()

    override suspend fun detourMatrix(origin: GeoPoint, destination: GeoPoint, stops: List<GeoPoint>, mode: TravelMode): AppResult<DetourMatrix> {
        if (!origin.isValid || !destination.isValid) return AppResult.Err(AppError.InvalidCoordinates)
        if (stops.isEmpty()) return safeCall {
            val od = route(listOf(origin, destination), mode)
            val r = (od as? AppResult.Ok)?.value ?: throw AppException((od as AppResult.Err).error)
            DetourMatrix(LegCost(r.distanceMeters, r.durationSeconds), emptyList(), emptyList())
        }
        var last: AppResult<DetourMatrix> = AppResult.Err(AppError.NoRoute)
        for (base in bases(mode)) {
            last = safeCall { matrixFrom(base, origin, destination, stops) }
            if (last is AppResult.Ok) return last
        }
        return last
    }

    /** Coordinates: [O, D, P1…Pn]. Two table calls per batch: O→{D,P*} and {P*}→D. */
    private suspend fun matrixFrom(base: String, origin: GeoPoint, destination: GeoPoint, stops: List<GeoPoint>): DetourMatrix {
        val op = ArrayList<LegCost?>(stops.size)
        val pd = ArrayList<LegCost?>(stops.size)
        var od: LegCost? = null
        for (batch in stops.chunked(BATCH)) {
            val all = listOf(origin, destination) + batch
            val stopIdx = (2 until all.size).joinToString(";")
            val ann = "annotations=distance,duration"
            val fromOrigin = table("$base/table/v1/driving/${coords(all)}?sources=0&destinations=1;$stopIdx&$ann")
            val toDest = table("$base/table/v1/driving/${coords(all)}?sources=$stopIdx&destinations=1&$ann")
            val d0 = fromOrigin.distances?.firstOrNull() ?: throw AppException(AppError.InvalidResponse)
            val t0 = fromOrigin.durations?.firstOrNull() ?: throw AppException(AppError.InvalidResponse)
            if (od == null) {
                val d = d0.getOrNull(0); val t = t0.getOrNull(0)
                if (d == null || t == null) throw AppException(AppError.NoRoute)
                od = LegCost(d, t)
            }
            batch.indices.forEach { i ->
                op += leg(d0.getOrNull(i + 1), t0.getOrNull(i + 1))
                pd += leg(toDest.distances?.getOrNull(i)?.firstOrNull(), toDest.durations?.getOrNull(i)?.firstOrNull())
            }
        }
        return DetourMatrix(od!!, op, pd)
    }

    private fun leg(d: Double?, t: Double?): LegCost? = if (d == null || t == null) null else LegCost(d, t)

    private suspend fun table(url: String): OsrmTableResponse {
        val resp = api.table(url)
        val body = resp.body() ?: throw retrofit2.HttpException(resp)
        if (body.code != "Ok") throw AppException(AppError.Other(body.message ?: "Routing table failed (${body.code})"))
        return body
    }

    companion object { const val BATCH = 40 }
}
