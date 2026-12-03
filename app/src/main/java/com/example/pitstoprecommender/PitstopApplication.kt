package com.example.pitstoprecommender

import android.app.Application
import com.example.pitstoprecommender.di.AppContainer
import org.maplibre.android.MapLibre

class PitstopApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // MapLibre must be initialised before any MapView is created. No API key is needed for
        // the OpenFreeMap tile source.
        MapLibre.getInstance(this)
        container = AppContainer(this)
    }
}
