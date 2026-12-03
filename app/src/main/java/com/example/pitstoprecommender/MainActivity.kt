package com.example.pitstoprecommender

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pitstoprecommender.presentation.navigation.AppNavigation
import com.example.pitstoprecommender.presentation.theme.PitstopTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PitstopApplication).container
        setContent {
            PitstopTheme {
                Surface(Modifier.fillMaxSize()) {
                    val prefs by container.preferences.preferences.collectAsStateWithLifecycle(initialValue = null)
                    val scope = rememberCoroutineScope()
                    val p = prefs
                    if (p == null) {
                        // Brief splash while DataStore loads (decides onboarding vs. planner).
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    } else {
                        // Read once; later changes to the flag must not rebuild the NavHost.
                        val showOnboarding = androidx.compose.runtime.remember { !p.onboardingDone }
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
