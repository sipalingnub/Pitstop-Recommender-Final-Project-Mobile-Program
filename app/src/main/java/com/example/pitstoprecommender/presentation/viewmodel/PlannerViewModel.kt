package com.example.pitstoprecommender.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.pitstoprecommender.core.location.LocationOutcome
import com.example.pitstoprecommender.core.location.LocationProvider
import com.example.pitstoprecommender.core.network.AppResult
import com.example.pitstoprecommender.domain.model.NamedLocation
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.TravelMode
import com.example.pitstoprecommender.domain.model.TripRequest
import com.example.pitstoprecommender.domain.model.UserPreferences
import com.example.pitstoprecommender.domain.repository.GeocodingRepository
import com.example.pitstoprecommender.domain.repository.PreferencesRepository
import com.example.pitstoprecommender.presentation.state.TripSession
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.example.pitstoprecommender.domain.model.GeoPoint

enum class LocationField { ORIGIN, DESTINATION }
enum class LocationIssue { PERMISSION_DENIED, SERVICES_DISABLED, UNAVAILABLE }

data class FieldState(
    val query: String = "",
    val selected: NamedLocation? = null,
    val results: List<NamedLocation> = emptyList(),
    val searching: Boolean = false,
    val error: String? = null,
)

data class PlannerUiState(
    val origin: FieldState = FieldState(),
    val destination: FieldState = FieldState(),
    val mode: TravelMode = TravelMode.CAR,
    val categories: Set<PitstopCategory> = PitstopCategory.DEFAULT,
    val maxKm: Double = UserPreferences.DEFAULT_MAX_KM,
    val maxMin: Int = UserPreferences.DEFAULT_MAX_MIN,
    val locating: Boolean = false,
    val locationIssue: LocationIssue? = null,
    val validationError: String? = null,
) {
    val canPlan: Boolean get() = origin.selected != null && destination.selected != null && categories.isNotEmpty()
}

class PlannerViewModel(
    private val geocoding: GeocodingRepository,
    private val location: LocationProvider,
    private val prefs: PreferencesRepository,
    private val session: TripSession,
) : ViewModel() {

    private val _ui = MutableStateFlow(PlannerUiState())
    val ui: StateFlow<PlannerUiState> = _ui.asStateFlow()
    private var searchJob: Job? = null
    private val suggestJobs = mutableMapOf<LocationField, Job>()

    companion object {
        const val SUGGEST_DEBOUNCE_MS = 350L // wait this long after the last keystroke
        const val SUGGEST_MIN_CHARS = 3
        const val SUGGEST_TIMEOUT_MS = 8_000L
    }

    init {
        viewModelScope.launch {
            val p = prefs.preferences.first()
            val last = session.request.value ?: prefs.lastTrip.first()
            _ui.update {
                it.copy(
                    mode = last?.mode ?: p.travelMode,
                    categories = last?.categories?.ifEmpty { null } ?: p.preferredCategories,
                    maxKm = p.maxDetourKm,
                    maxMin = p.maxDetourMinutes,
                    origin = last?.origin?.let { o -> FieldState(o.name, o) } ?: it.origin,
                    destination = last?.destination?.let { d -> FieldState(d.name, d) } ?: it.destination,
                )
            }
        }
    }

    private fun updateField(field: LocationField, f: (FieldState) -> FieldState) = _ui.update {
        when (field) {
            LocationField.ORIGIN -> it.copy(origin = f(it.origin), validationError = null)
            LocationField.DESTINATION -> it.copy(destination = f(it.destination), validationError = null)
        }
    }

    /** Type-ahead: waits for a short pause in typing, then asks for suggestions. */
    fun onQueryChange(field: LocationField, text: String) {
        updateField(field) { it.copy(query = text, selected = null, error = null) }
        suggestJobs.remove(field)?.cancel() // a newer keystroke cancels the older request
        val q = text.trim()
        if (q.length < SUGGEST_MIN_CHARS) {
            updateField(field) { it.copy(results = emptyList(), searching = false) }
            return
        }
        suggestJobs[field] = viewModelScope.launch {
            delay(SUGGEST_DEBOUNCE_MS)
            updateField(field) { it.copy(searching = true) }
            // The destination is biased toward the origin, so suggestions come from the trip's area.
            val near = if (field == LocationField.DESTINATION) _ui.value.origin.selected?.point else null
            val results = withTimeoutOrNull(SUGGEST_TIMEOUT_MS) {
                (geocoding.suggest(q, near) as? AppResult.Ok)?.value
            }.orEmpty()
            updateField(field) { it.copy(searching = false, results = results) }
        }
    }

    /** Explicit search (Nominatim policy: no autocomplete-as-you-type). */
    fun search(field: LocationField) {
        val state = if (field == LocationField.ORIGIN) _ui.value.origin else _ui.value.destination
        if (state.query.trim().length < 2) {
            updateField(field) { it.copy(error = "Type at least 2 characters") }
            return
        }
        searchJob?.cancel()
        updateField(field) { it.copy(searching = true, error = null, results = emptyList()) }
        searchJob = viewModelScope.launch {
            val near = _ui.value.origin.selected?.point
            when (val r = geocoding.search(state.query, near)) {
                is AppResult.Ok -> updateField(field) {
                    it.copy(searching = false, results = r.value, error = if (r.value.isEmpty()) "No places found for \"${state.query}\"" else null)
                }
                is AppResult.Err -> updateField(field) { it.copy(searching = false, error = r.error.userMessage) }
            }
        }
    }

    /** Map picker: names the chosen point with reverse geocoding, or falls back to its coordinates. */
    fun pickOnMap(field: LocationField, point: GeoPoint) {
        viewModelScope.launch {
            val named = (geocoding.reverse(point) as? AppResult.Ok)?.value
            val loc = named ?: NamedLocation(
                String.format(java.util.Locale.US, "%.5f, %.5f", point.lat, point.lon),
                point,
                "",
            )
            select(field, loc)
        }
    }

    fun select(field: LocationField, loc: NamedLocation) =
        updateField(field) { FieldState(query = loc.name, selected = loc) }

    fun clearResults(field: LocationField) = updateField(field) { it.copy(results = emptyList()) }

    fun swap() = _ui.update { it.copy(origin = it.destination, destination = it.origin) }

    fun hasLocationPermission() = location.hasPermission()

    fun onPermissionDenied() = _ui.update { it.copy(locationIssue = LocationIssue.PERMISSION_DENIED, locating = false) }

    /** Called after permission is granted. Fills the origin with the device position. */
    fun useCurrentLocation() {
        _ui.update { it.copy(locating = true, locationIssue = null) }
        viewModelScope.launch {
            when (val out = location.currentLocation()) {
                is LocationOutcome.Success -> {
                    val label = (geocoding.reverse(out.point) as? AppResult.Ok)?.value?.detail?.substringBefore(",")?.takeIf { it.isNotBlank() }
                    val loc = NamedLocation("My location" + (label?.let { " · $it" } ?: ""), out.point, "GPS" + (out.accuracyMeters?.let { " ±${it.toInt()} m" } ?: ""))
                    _ui.update { it.copy(locating = false, origin = FieldState(loc.name, loc)) }
                }
                LocationOutcome.PermissionDenied -> _ui.update { it.copy(locating = false, locationIssue = LocationIssue.PERMISSION_DENIED) }
                LocationOutcome.ServicesDisabled -> _ui.update { it.copy(locating = false, locationIssue = LocationIssue.SERVICES_DISABLED) }
                LocationOutcome.Unavailable -> _ui.update { it.copy(locating = false, locationIssue = LocationIssue.UNAVAILABLE) }
            }
        }
    }

    fun dismissLocationIssue() = _ui.update { it.copy(locationIssue = null) }

    fun setMode(mode: TravelMode) = _ui.update { it.copy(mode = mode) }
    fun toggleCategory(c: PitstopCategory) = _ui.update { it.copy(categories = if (c in it.categories) it.categories - c else it.categories + c, validationError = null) }
    fun setMaxKm(v: Double) = _ui.update { it.copy(maxKm = v.coerceIn(UserPreferences.MIN_KM, UserPreferences.MAX_KM)) }
    fun setMaxMin(v: Int) = _ui.update { it.copy(maxMin = v.coerceIn(UserPreferences.MIN_MIN, UserPreferences.MAX_MIN)) }

    /** Validates and starts planning. Returns true when navigation to the map should happen. */
    fun planTrip(): Boolean {
        val s = _ui.value
        val o = s.origin.selected
        val d = s.destination.selected
        val error = when {
            o == null -> "Choose an origin: search for a place or use your current location."
            d == null -> "Search for a destination and pick it from the results."
            s.categories.isEmpty() -> "Select at least one pitstop category."
            !o.point.isValid || !d.point.isValid -> "One of the locations has invalid coordinates."
            com.example.pitstoprecommender.core.util.GeoUtils.haversine(o.point, d.point) < 300 -> "Origin and destination are too close together for a pitstop."
            else -> null
        }
        if (error != null) {
            _ui.update { it.copy(validationError = error) }
            return false
        }
        session.plan(TripRequest(o!!, d!!, s.mode, s.categories, s.maxKm, s.maxMin))
        return true
    }
}