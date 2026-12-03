package com.example.pitstoprecommender.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.pitstoprecommender.core.location.LocationProvider
import com.example.pitstoprecommender.domain.model.GeoPoint
import com.example.pitstoprecommender.domain.model.ItineraryStop
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.Recommendation
import com.example.pitstoprecommender.domain.model.TripRequest
import com.example.pitstoprecommender.domain.repository.ItineraryRepository
import com.example.pitstoprecommender.presentation.state.PlanState
import com.example.pitstoprecommender.presentation.state.TripSession
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TripUiState(
    val request: TripRequest? = null,
    val plan: PlanState = PlanState.Idle,
    val visibleCategories: Set<PitstopCategory> = emptySet(),
    val itineraryIds: Set<String> = emptySet(),
) {
    val recommendations: List<Recommendation>
        get() = (plan as? PlanState.Success)?.result?.recommendations.orEmpty()
    val visibleRecommendations: List<Recommendation>
        get() = recommendations.filter { it.candidate.category in visibleCategories }
}

/** Shared by the route map and the recommendation list (same trip, same filters). */
class TripViewModel(
    private val session: TripSession,
    private val itinerary: ItineraryRepository,
    location: LocationProvider,
) : ViewModel() {

    val ui: StateFlow<TripUiState> = combine(
        session.request, session.state, session.visibleCategories, itinerary.stops.map { s -> s.map { it.id }.toSet() },
    ) { req, plan, vis, ids -> TripUiState(req, plan, vis, ids) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TripUiState())

    /** Live device position while the map is on screen (stops 5 s after the UI stops collecting). */
    val userLocation: StateFlow<GeoPoint?> = flow { if (location.hasPermission()) emitAll(location.updates()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun toggleCategory(c: PitstopCategory) = session.toggleVisible(c)
    fun retry() = session.retry()

    fun toggleItinerary(rec: Recommendation) {
        viewModelScope.launch {
            if (rec.candidate.id in ui.value.itineraryIds) itinerary.remove(rec.candidate.id)
            else itinerary.add(rec.toStop())
        }
    }
}

fun Recommendation.toStop() = ItineraryStop(
    id = candidate.id,
    name = candidate.displayName,
    category = candidate.category,
    point = candidate.point,
    routeFraction = metrics.routeFraction,
    order = Int.MAX_VALUE,
)

class PlaceDetailViewModel(
    private val placeId: String,
    private val session: TripSession,
    private val itinerary: ItineraryRepository,
) : ViewModel() {
    val recommendation: StateFlow<Recommendation?> = session.state
        .map { session.findRecommendation(placeId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), session.findRecommendation(placeId))

    val inItinerary: StateFlow<Boolean> = itinerary.stops.map { list -> list.any { it.id == placeId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val request get() = session.request.value

    fun toggle() {
        val rec = recommendation.value ?: return
        viewModelScope.launch { if (inItinerary.value) itinerary.remove(placeId) else itinerary.add(rec.toStop()) }
    }
}
