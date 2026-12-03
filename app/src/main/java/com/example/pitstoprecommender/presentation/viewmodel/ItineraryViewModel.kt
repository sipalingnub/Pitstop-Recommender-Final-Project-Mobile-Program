package com.example.pitstoprecommender.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.pitstoprecommender.core.network.AppResult
import com.example.pitstoprecommender.domain.model.ItinerarySummary
import com.example.pitstoprecommender.domain.model.ItineraryStop
import com.example.pitstoprecommender.domain.model.TripRequest
import com.example.pitstoprecommender.domain.recommendation.ItineraryCalculator
import com.example.pitstoprecommender.domain.repository.ItineraryRepository
import com.example.pitstoprecommender.domain.repository.PreferencesRepository
import com.example.pitstoprecommender.domain.repository.RoutingRepository
import com.example.pitstoprecommender.presentation.state.TripSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ItineraryRouteState {
    data object NoTrip : ItineraryRouteState
    data object Loading : ItineraryRouteState
    data class Ready(val summary: ItinerarySummary) : ItineraryRouteState
    data class Error(val message: String) : ItineraryRouteState
}

data class ItineraryUiState(
    val trip: TripRequest? = null,
    val stops: List<ItineraryStop> = emptyList(),
    val route: ItineraryRouteState = ItineraryRouteState.NoTrip,
) {
    val hasBacktracking: Boolean get() = ItineraryCalculator.hasBacktracking(stops)
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class ItineraryViewModel(
    private val itinerary: ItineraryRepository,
    private val routing: RoutingRepository,
    session: TripSession,
    prefs: PreferencesRepository,
) : ViewModel() {

    private val retryTick = MutableStateFlow(0)

    private val trip = combine(session.request, prefs.lastTrip) { current, last -> current ?: last }.distinctUntilChanged()

    private val routeState = combine(trip, itinerary.stops, retryTick) { t, s, _ -> t to s }
        .debounce(350) // collapse rapid re-orders into one routing request
        .flatMapLatest { (t, stops) ->
            flow {
                if (t == null) { emit(ItineraryRouteState.NoTrip); return@flow }
                emit(ItineraryRouteState.Loading)
                val base = routing.route(listOf(t.origin.point, t.destination.point), t.mode)
                val full = if (stops.isEmpty()) base
                else routing.route(ItineraryCalculator.waypoints(t.origin.point, stops, t.destination.point), t.mode)
                emit(
                    when {
                        base is AppResult.Err -> ItineraryRouteState.Error(base.error.userMessage)
                        full is AppResult.Err -> ItineraryRouteState.Error(full.error.userMessage)
                        else -> {
                            val b = (base as AppResult.Ok).value
                            ItineraryRouteState.Ready(ItinerarySummary((full as AppResult.Ok).value, b.distanceMeters, b.durationSeconds))
                        }
                    },
                )
            }
        }

    val ui: StateFlow<ItineraryUiState> = combine(trip, itinerary.stops, routeState) { t, s, r -> ItineraryUiState(t, s, r) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ItineraryUiState())

    fun moveUp(index: Int) = reorder(ItineraryCalculator.move(ui.value.stops, index, index - 1))
    fun moveDown(index: Int) = reorder(ItineraryCalculator.move(ui.value.stops, index, index + 1))
    fun orderAlongRoute() = reorder(ItineraryCalculator.orderAlongRoute(ui.value.stops))
    fun remove(id: String) { viewModelScope.launch { itinerary.remove(id) } }
    fun clear() { viewModelScope.launch { itinerary.clear() } }
    fun retry() { retryTick.value++ }

    private fun reorder(stops: List<ItineraryStop>) { viewModelScope.launch { itinerary.replaceAll(stops) } }
}
