package com.example.pitstoprecommender.presentation.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.EditRoad
import androidx.compose.material.icons.filled.Luggage
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.pitstoprecommender.presentation.screens.ItineraryScreen
import com.example.pitstoprecommender.presentation.screens.OnboardingScreen
import com.example.pitstoprecommender.presentation.screens.PlaceDetailScreen
import com.example.pitstoprecommender.presentation.screens.PlannerScreen
import com.example.pitstoprecommender.presentation.screens.RecommendationsScreen
import com.example.pitstoprecommender.presentation.screens.RouteMapScreen
import com.example.pitstoprecommender.presentation.screens.SettingsScreen
import com.example.pitstoprecommender.presentation.viewmodel.AppViewModels
import com.example.pitstoprecommender.presentation.viewmodel.TripViewModel
import kotlinx.serialization.Serializable
import kotlin.reflect.KClass

@Serializable data object OnboardingRoute
@Serializable data object PlannerRoute
@Serializable data object MapRoute
@Serializable data object RecommendationsRoute
@Serializable data class PlaceDetailRoute(val id: String)
@Serializable data object ItineraryRoute
@Serializable data object SettingsRoute

private data class TopLevel(val route: Any, val cls: KClass<*>, val label: String, val icon: ImageVector)

private val TOP_LEVEL = listOf(
    TopLevel(PlannerRoute, PlannerRoute::class, "Plan", Icons.Filled.EditRoad),
    TopLevel(MapRoute, MapRoute::class, "Map", Icons.Filled.Map),
    TopLevel(RecommendationsRoute, RecommendationsRoute::class, "Pitstops", Icons.AutoMirrored.Filled.List),
    TopLevel(ItineraryRoute, ItineraryRoute::class, "Itinerary", Icons.Filled.Luggage),
    TopLevel(SettingsRoute, SettingsRoute::class, "Settings", Icons.Filled.Settings),
)

private fun NavHostController.switchTab(route: Any) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
fun AppNavigation(showOnboarding: Boolean, onOnboardingDone: () -> Unit) {
    val nav = rememberNavController()
    // Activity-scoped: the map and the list show the same trip and share category filters.
    val tripVm: TripViewModel = viewModel(factory = AppViewModels.trip)
    val backStack by nav.currentBackStackEntryAsState()
    val dest = backStack?.destination
    val showBar = dest != null && TOP_LEVEL.any { dest.hasRoute(it.cls) }

    Scaffold(
        bottomBar = {
            if (showBar) NavigationBar {
                TOP_LEVEL.forEach { t ->
                    NavigationBarItem(
                        selected = dest?.hasRoute(t.cls) == true,
                        onClick = { nav.switchTab(t.route) },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            NavHost(nav, startDestination = if (showOnboarding) OnboardingRoute else PlannerRoute) {
                composable<OnboardingRoute> {
                    OnboardingScreen(onFinished = {
                        onOnboardingDone()
                        nav.navigate(PlannerRoute) { popUpTo(OnboardingRoute) { inclusive = true } }
                    })
                }
                composable<PlannerRoute> { PlannerScreen(onPlanned = { nav.switchTab(MapRoute) }) }
                composable<MapRoute> {
                    RouteMapScreen(
                        vm = tripVm,
                        onOpenList = { nav.switchTab(RecommendationsRoute) },
                        onOpenDetails = { nav.navigate(PlaceDetailRoute(it)) },
                        onPlanTrip = { nav.switchTab(PlannerRoute) },
                    )
                }
                composable<RecommendationsRoute> {
                    RecommendationsScreen(tripVm, onOpenDetails = { nav.navigate(PlaceDetailRoute(it)) }, onPlanTrip = { nav.switchTab(PlannerRoute) })
                }
                composable<PlaceDetailRoute> { entry ->
                    PlaceDetailScreen(placeId = entry.toRoute<PlaceDetailRoute>().id, onBack = { nav.popBackStack() })
                }
                composable<ItineraryRoute> {
                    ItineraryScreen(onPlanTrip = { nav.switchTab(PlannerRoute) }, onOpenDetails = { nav.navigate(PlaceDetailRoute(it)) })
                }
                composable<SettingsRoute> { SettingsScreen() }
            }
        }
    }
}
