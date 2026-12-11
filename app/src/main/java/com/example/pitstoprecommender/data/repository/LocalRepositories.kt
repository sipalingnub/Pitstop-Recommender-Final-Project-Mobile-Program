package com.example.pitstoprecommender.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.example.pitstoprecommender.core.network.NetworkModule
import com.example.pitstoprecommender.data.local.ItineraryDao
import com.example.pitstoprecommender.data.local.ItineraryStopEntity
import com.example.pitstoprecommender.domain.model.GeoPoint
import com.example.pitstoprecommender.domain.model.ItineraryStop
import com.example.pitstoprecommender.domain.model.NamedLocation
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.TravelMode
import com.example.pitstoprecommender.domain.model.TripRequest
import com.example.pitstoprecommender.domain.model.UserPreferences
import com.example.pitstoprecommender.domain.repository.ItineraryRepository
import com.example.pitstoprecommender.domain.repository.PreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

class ItineraryRepositoryImpl(private val dao: ItineraryDao) : ItineraryRepository {
    override val stops: Flow<List<ItineraryStop>> = dao.observeAll().map { list -> list.mapNotNull { it.toDomain() } }

    override suspend fun add(stop: ItineraryStop) {
        dao.upsert(stop.toEntity(order = dao.maxOrder() + 1))
    }

    override suspend fun remove(id: String) = dao.delete(id)

    override suspend fun replaceAll(stops: List<ItineraryStop>) =
        dao.replaceAll(stops.mapIndexed { i, s -> s.toEntity(order = i) })

    override suspend fun clear() = dao.clear()

    private fun ItineraryStopEntity.toDomain(): ItineraryStop? {
        val cat = PitstopCategory.fromNameOrNull(category) ?: return null
        return ItineraryStop(id, name, cat, GeoPoint(lat, lon), routeFraction, orderIndex)
    }

    private fun ItineraryStop.toEntity(order: Int) = ItineraryStopEntity(
        id, name, category.name, point.lat, point.lon, routeFraction, order, System.currentTimeMillis(),
    )
}

class PreferencesRepositoryImpl(private val store: DataStore<Preferences>) : PreferencesRepository {
    private object Keys {
        val CATEGORIES = stringSetPreferencesKey("preferred_categories")
        val MAX_KM = doublePreferencesKey("max_detour_km")
        val MAX_MIN = intPreferencesKey("max_detour_min")
        val MODE = stringPreferencesKey("travel_mode")
        val ONBOARDED = booleanPreferencesKey("onboarding_done")
        val LAST_TRIP = stringPreferencesKey("last_trip_json")
    }

    override val preferences: Flow<UserPreferences> = store.data.map { p ->
        UserPreferences(
            preferredCategories = p[Keys.CATEGORIES]?.mapNotNull { PitstopCategory.fromNameOrNull(it) }?.toSet() ?: PitstopCategory.DEFAULT,
            maxDetourKm = p[Keys.MAX_KM] ?: UserPreferences.DEFAULT_MAX_KM,
            maxDetourMinutes = p[Keys.MAX_MIN] ?: UserPreferences.DEFAULT_MAX_MIN,
            travelMode = p[Keys.MODE]?.let { runCatching { TravelMode.valueOf(it) }.getOrNull() } ?: TravelMode.CAR,
            onboardingDone = p[Keys.ONBOARDED] ?: false,
        ).sanitized()
    }

    override val lastTrip: Flow<TripRequest?> = store.data.map { p ->
        p[Keys.LAST_TRIP]?.let { raw -> runCatching { NetworkModule.json.decodeFromString(StoredTrip.serializer(), raw).toDomain() }.getOrNull() }
    }

    override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
        store.edit { p ->
            val current = UserPreferences(
                preferredCategories = p[Keys.CATEGORIES]?.mapNotNull { PitstopCategory.fromNameOrNull(it) }?.toSet() ?: PitstopCategory.DEFAULT,
                maxDetourKm = p[Keys.MAX_KM] ?: UserPreferences.DEFAULT_MAX_KM,
                maxDetourMinutes = p[Keys.MAX_MIN] ?: UserPreferences.DEFAULT_MAX_MIN,
                travelMode = p[Keys.MODE]?.let { runCatching { TravelMode.valueOf(it) }.getOrNull() } ?: TravelMode.CAR,
                onboardingDone = p[Keys.ONBOARDED] ?: false,
            )
            val next = transform(current).sanitized()
            p[Keys.CATEGORIES] = next.preferredCategories.map { it.name }.toSet()
            p[Keys.MAX_KM] = next.maxDetourKm
            p[Keys.MAX_MIN] = next.maxDetourMinutes
            p[Keys.MODE] = next.travelMode.name
            p[Keys.ONBOARDED] = next.onboardingDone
        }
    }

    override suspend fun saveLastTrip(trip: TripRequest) {
        store.edit { it[Keys.LAST_TRIP] = NetworkModule.json.encodeToString(StoredTrip.serializer(), StoredTrip.from(trip)) }
    }

    @Serializable
    private data class StoredTrip(
        val origin: NamedLocation,
        val destination: NamedLocation,
        val mode: String,
        val categories: List<String>,
        val maxKm: Double,
        val maxMin: Int,
    ) {
        fun toDomain() = TripRequest(
            origin, destination,
            runCatching { TravelMode.valueOf(mode) }.getOrDefault(TravelMode.CAR),
            categories.mapNotNull { PitstopCategory.fromNameOrNull(it) }.toSet(),
            maxKm, maxMin,
        )

        companion object {
            fun from(t: TripRequest) = StoredTrip(
                t.origin, t.destination, t.mode.name, t.categories.map { it.name }, t.maxExtraDistanceKm, t.maxExtraMinutes,
            )
        }
    }
}
