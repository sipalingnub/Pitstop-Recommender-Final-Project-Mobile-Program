package com.example.pitstoprecommender.presentation.state

import com.example.pitstoprecommender.core.network.AppError
import com.example.pitstoprecommender.core.network.AppResult
import com.example.pitstoprecommender.core.network.toAppError
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.Recommendation
import com.example.pitstoprecommender.domain.model.RecommendationResult
import com.example.pitstoprecommender.domain.model.Route
import com.example.pitstoprecommender.domain.model.TripRequest
import com.example.pitstoprecommender.domain.repository.PreferencesRepository
import com.example.pitstoprecommender.domain.usecase.PlanStage
import com.example.pitstoprecommender.domain.usecase.RecommendPitstopsUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface PlanState {
    data object Idle : PlanState
    data class Running(val stage: PlanStage, val route: Route?) : PlanState
    data class Success(val result: RecommendationResult) : PlanState
    data class Failed(val error: AppError, val route: Route?) : PlanState
}

/**
 * App-scoped state of the current trip, shared by the map, recommendation, details and itinerary
 * screens. Lives in the application container, so it survives configuration changes and
 * navigation; the planning job runs in the application scope and is not cancelled by leaving a screen.
 */
class TripSession(
    private val scope: CoroutineScope,
    private val useCase: RecommendPitstopsUseCase,
    private val prefs: PreferencesRepository,
) {
    private val _request = MutableStateFlow<TripRequest?>(null)
    val request: StateFlow<TripRequest?> = _request.asStateFlow()

    private val _state = MutableStateFlow<PlanState>(PlanState.Idle)
    val state: StateFlow<PlanState> = _state.asStateFlow()

    /** Categories currently visible on the map / list (UI filter, not a new search). */
    private val _visibleCategories = MutableStateFlow<Set<PitstopCategory>>(PitstopCategory.entries.toSet())
    val visibleCategories: StateFlow<Set<PitstopCategory>> = _visibleCategories.asStateFlow()

    private var job: Job? = null

    fun plan(request: TripRequest) {
        job?.cancel()
        _request.value = request
        _visibleCategories.value = request.categories
        _state.value = PlanState.Running(PlanStage.ROUTING, null)
        job = scope.launch {
            var route: Route? = null
            try {
                prefs.saveLastTrip(request)
                val preferred = prefs.preferences.first().preferredCategories
                val result = useCase.execute(
                    request, preferred,
                    onRoute = { r -> route = r; _state.update { s -> if (s is PlanState.Running) s.copy(route = r) else s } },
                    onStage = { stage -> _state.update { s -> if (s is PlanState.Running) s.copy(stage = stage) else s } },
                )
                _state.value = when (result) {
                    is AppResult.Ok -> PlanState.Success(result.value)
                    is AppResult.Err -> PlanState.Failed(result.error, route)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.value = PlanState.Failed(e.toAppError(), route)
            }
        }
    }

    fun cancel() {
        job?.cancel()
        if (_state.value is PlanState.Running) {
            _state.value = PlanState.Idle
        }
    }

    fun retry() { _request.value?.let(::plan) }

    fun toggleVisible(category: PitstopCategory) = _visibleCategories.update { if (category in it) it - category else it + category }

    fun findRecommendation(id: String): Recommendation? =
        (state.value as? PlanState.Success)?.result?.recommendations?.firstOrNull { it.candidate.id == id }

    fun routeOrNull(): Route? = when (val s = state.value) {
        is PlanState.Success -> s.result.route
        is PlanState.Running -> s.route
        is PlanState.Failed -> s.route
        PlanState.Idle -> null
    }
}
