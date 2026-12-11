package com.example.pitstoprecommender.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.pitstoprecommender.PitstopApplication
import com.example.pitstoprecommender.core.location.LocationProvider
import com.example.pitstoprecommender.di.AppContainer
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.TravelMode
import com.example.pitstoprecommender.domain.model.UserPreferences
import com.example.pitstoprecommender.domain.repository.AiExplanationRepository
import com.example.pitstoprecommender.domain.repository.AiStatus
import com.example.pitstoprecommender.domain.repository.PreferencesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val prefs: PreferencesRepository,
    private val ai: AiExplanationRepository,
    location: LocationProvider,
) : ViewModel() {
    val preferences: StateFlow<UserPreferences?> = prefs.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _aiStatus = MutableStateFlow<AiStatus?>(null)
    val aiStatus: StateFlow<AiStatus?> = _aiStatus.asStateFlow()

    val locationBackend: String = if (location.usesPlayServices) "Fused Location Provider (Google Play services)" else "Android LocationManager (no Google Play services)"

    init { refreshAi() }

    fun refreshAi() {
        _aiStatus.value = null
        viewModelScope.launch { _aiStatus.value = ai.status() }
    }

    fun toggleCategory(c: PitstopCategory) = edit { p ->
        val next = if (c in p.preferredCategories) p.preferredCategories - c else p.preferredCategories + c
        p.copy(preferredCategories = next.ifEmpty { p.preferredCategories }) // keep at least one
    }
    fun setMaxKm(v: Double) = edit { it.copy(maxDetourKm = v) }
    fun setMaxMin(v: Int) = edit { it.copy(maxDetourMinutes = v) }
    fun setMode(m: TravelMode) = edit { it.copy(travelMode = m) }
    fun completeOnboarding() = edit { it.copy(onboardingDone = true) }
    fun setSpeedUnitMph(v: Boolean) = edit { it.copy(speedUnitMph = v) }
    fun setDarkTheme(v: Boolean) = edit { it.copy(darkTheme = v) }

    private fun edit(f: (UserPreferences) -> UserPreferences) { viewModelScope.launch { prefs.update(f) } }
}

/** ViewModel factories backed by the manual DI container. */
object AppViewModels {
    private fun CreationExtras.container(): AppContainer = (this[APPLICATION_KEY] as PitstopApplication).container

    val planner = viewModelFactory { initializer { container().run { PlannerViewModel(geocoding, locationProvider, preferences, tripSession) } } }
    val trip = viewModelFactory { initializer { container().run { TripViewModel(tripSession, itinerary, locationProvider) } } }
    val itinerary = viewModelFactory { initializer { container().run { ItineraryViewModel(itinerary, routing, tripSession, preferences) } } }
    val settings = viewModelFactory { initializer { container().run { SettingsViewModel(preferences, ai, locationProvider) } } }
    fun placeDetail(id: String) = viewModelFactory { initializer { container().run { PlaceDetailViewModel(id, tripSession, itinerary) } } }
}
