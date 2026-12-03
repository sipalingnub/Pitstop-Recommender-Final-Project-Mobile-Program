package com.example.pitstoprecommender.domain.recommendation

import com.example.pitstoprecommender.domain.model.GeoPoint
import com.example.pitstoprecommender.domain.model.ItineraryStop
import com.example.pitstoprecommender.domain.model.Route

/** Multi-stop itinerary helpers. Route totals themselves come from the routing provider. */
object ItineraryCalculator {

    /** Re-numbers stops 0..n-1 in list order. */
    fun renumber(stops: List<ItineraryStop>): List<ItineraryStop> = stops.mapIndexed { i, s -> s.copy(order = i) }

    /** Orders stops by their position along the base route — the natural, no-backtracking order. */
    fun orderAlongRoute(stops: List<ItineraryStop>): List<ItineraryStop> = renumber(stops.sortedBy { it.routeFraction })

    fun move(stops: List<ItineraryStop>, fromIndex: Int, toIndex: Int): List<ItineraryStop> {
        if (fromIndex !in stops.indices || toIndex !in stops.indices || fromIndex == toIndex) return stops
        val list = stops.toMutableList()
        val item = list.removeAt(fromIndex)
        list.add(toIndex, item)
        return renumber(list)
    }

    fun remove(stops: List<ItineraryStop>, id: String): List<ItineraryStop> = renumber(stops.filterNot { it.id == id })

    /** Origin, stops (in order) and destination, as routing waypoints. */
    fun waypoints(origin: GeoPoint, stops: List<ItineraryStop>, destination: GeoPoint): List<GeoPoint> =
        buildList {
            add(origin)
            stops.sortedBy { it.order }.forEach { add(it.point) }
            add(destination)
        }

    /** Sums leg distances/durations; must equal the route totals (consistency check). */
    fun sumLegs(route: Route): Pair<Double, Double> =
        route.legs.sumOf { it.distanceMeters } to route.legs.sumOf { it.durationSeconds }

    /** True when the stop order backtracks along the base route (a hint to re-order). */
    fun hasBacktracking(stops: List<ItineraryStop>): Boolean =
        stops.sortedBy { it.order }.zipWithNext().any { (a, b) -> b.routeFraction + 0.02 < a.routeFraction }
}
