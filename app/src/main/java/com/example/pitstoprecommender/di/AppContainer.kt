package com.example.pitstoprecommender.di

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import com.example.pitstoprecommender.BuildConfig
import com.example.pitstoprecommender.core.location.LocationProvider
import com.example.pitstoprecommender.core.network.NetworkModule
import com.example.pitstoprecommender.data.local.PitstopDatabase
import com.example.pitstoprecommender.data.repository.AiExplanationRepositoryImpl
import com.example.pitstoprecommender.data.repository.GeocodingRepositoryImpl
import com.example.pitstoprecommender.data.repository.ItineraryRepositoryImpl
import com.example.pitstoprecommender.data.repository.PlacesPoiRepositoryImpl
import com.example.pitstoprecommender.data.repository.PreferencesRepositoryImpl
import com.example.pitstoprecommender.data.repository.RoutingRepositoryImpl
import com.example.pitstoprecommender.domain.repository.AiExplanationRepository
import com.example.pitstoprecommender.domain.repository.GeocodingRepository
import com.example.pitstoprecommender.domain.repository.ItineraryRepository
import com.example.pitstoprecommender.domain.repository.PoiRepository
import com.example.pitstoprecommender.domain.repository.PreferencesRepository
import com.example.pitstoprecommender.domain.repository.RoutingRepository
import com.example.pitstoprecommender.domain.usecase.RecommendPitstopsUseCase
import com.example.pitstoprecommender.presentation.state.TripSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

private val Context.dataStore by preferencesDataStore(name = "pitstop_prefs")

/**
 * Manual dependency injection. Every dependency is constructed here once and exposed via
 * interfaces, so tests can swap fakes.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val database: PitstopDatabase by lazy {
        Room.databaseBuilder(appContext, PitstopDatabase::class.java, "pitstop.db").build()
    }

    val locationProvider by lazy { LocationProvider(appContext) }
    val geocoding: GeocodingRepository by lazy {
        GeocodingRepositoryImpl(NetworkModule.nominatim, NetworkModule.autocomplete, BuildConfig.AI_BASE_URL)
    }
    val routing: RoutingRepository by lazy { RoutingRepositoryImpl(NetworkModule.osrm) }
    // Places go through our backend (Geoapify). Overpass is no longer called from the app.
    val pois: PoiRepository by lazy { PlacesPoiRepositoryImpl(NetworkModule.places, BuildConfig.AI_BASE_URL) }
    val ai: AiExplanationRepository by lazy { AiExplanationRepositoryImpl(NetworkModule.aiBackend, BuildConfig.AI_BASE_URL) }
    val itinerary: ItineraryRepository by lazy { ItineraryRepositoryImpl(database.itineraryDao()) }
    val preferences: PreferencesRepository by lazy { PreferencesRepositoryImpl(appContext.dataStore) }

    val recommendPitstops by lazy { RecommendPitstopsUseCase(routing, pois, ai) }
    val tripSession by lazy { TripSession(appScope, recommendPitstops, preferences) }
}