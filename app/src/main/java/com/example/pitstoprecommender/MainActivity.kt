package com.example.pitstoprecommender

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pitstoprecommender.presentation.components.SplashLogo
import com.example.pitstoprecommender.presentation.navigation.AppNavigation
import com.example.pitstoprecommender.presentation.theme.PitstopTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SPLASH_MIN_MS = 1400L

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PitstopApplication).container
        setContent {
            val prefs by container.preferences.preferences.collectAsStateWithLifecycle(initialValue = null)
            val scope = rememberCoroutineScope()
            val p = prefs
            // Dark theme follows the Settings toggle once loaded; the system setting is used until then.
            PitstopTheme(darkTheme = p?.darkTheme ?: isSystemInDarkTheme()) {
                Surface(Modifier.fillMaxSize()) {
                    // Logo splash while DataStore loads (decides onboarding vs. planner), shown long enough
                    // for its animation to play. Saveable, so rotating the device does not replay it.
                    var splashDone by rememberSaveable { mutableStateOf(false) }
                    LaunchedEffect(Unit) { if (!splashDone) { delay(SPLASH_MIN_MS); splashDone = true } }
                    if (p == null || !splashDone) {
                        SplashLogo()
                    } else {
                        // Read once; later changes to the flag must not rebuild the NavHost.
                        val showOnboarding = remember { !p.onboardingDone }
                        AppNavigation(
                            showOnboarding = showOnboarding,
                            onOnboardingDone = { scope.launch { container.preferences.update { it.copy(onboardingDone = true) } } },
                        )
                    }
                }
            }
        }
    }
}