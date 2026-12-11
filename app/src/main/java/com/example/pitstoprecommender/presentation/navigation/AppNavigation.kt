package com.example.pitstoprecommender.presentation.navigation

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.EditRoad
import androidx.compose.material.icons.filled.Luggage
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.pitstoprecommender.R
import com.example.pitstoprecommender.presentation.components.BottomBarInset
import com.example.pitstoprecommender.presentation.components.BottomBarTab
import com.example.pitstoprecommender.presentation.components.LocalBottomBarInset
import com.example.pitstoprecommender.presentation.components.LocalSideBarInset
import com.example.pitstoprecommender.presentation.components.PitstopBottomBar
import com.example.pitstoprecommender.presentation.components.PitstopSideBar
import com.example.pitstoprecommender.presentation.components.SideBarInset
import com.example.pitstoprecommender.presentation.screens.ItineraryScreen
import com.example.pitstoprecommender.presentation.screens.OnboardingScreen
import com.example.pitstoprecommender.presentation.screens.PlaceDetailScreen
import com.example.pitstoprecommender.presentation.screens.PlannerScreen
import com.example.pitstoprecommender.presentation.screens.RecommendationsScreen
import com.example.pitstoprecommender.presentation.screens.RouteMapScreen
import com.example.pitstoprecommender.presentation.screens.SettingsScreen
import com.example.pitstoprecommender.presentation.screens.SpeedometerScreen
import com.example.pitstoprecommender.presentation.theme.PitstopColor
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
@Serializable data object SpeedometerRoute

private data class TopLevel(val route: Any, val cls: KClass<*>, val label: String, val icon: ImageVector)

private val TOP_LEVEL = listOf(
    TopLevel(PlannerRoute, PlannerRoute::class, "Plan", Icons.Filled.EditRoad),
    TopLevel(MapRoute, MapRoute::class, "Map", Icons.Filled.Map),
    TopLevel(RecommendationsRoute, RecommendationsRoute::class, "Pitstops", Icons.AutoMirrored.Filled.List),
    TopLevel(ItineraryRoute, ItineraryRoute::class, "Itinerary", Icons.Filled.Luggage),
    TopLevel(SettingsRoute, SettingsRoute::class, "Settings", Icons.Filled.Settings),
)

/** Height of the soft fade that sits just above the bar, so content dissolves into it. */
private val FadeHeight = 56.dp

private val GlassTopFromBottom = 76.dp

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
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val onMap = dest?.hasRoute(MapRoute::class) == true

    val density = LocalDensity.current
    val navBottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val sideInset = if (showBar && landscape) SideBarInset else 0.dp
//    val bottomInset = if (showBar && !landscape) navBottom + BottomBarInset else 0.dp
    val bottomInset = if (showBar && !landscape) navBottom + GlassTopFromBottom else 0.dp
    val tabsByLabel = TOP_LEVEL.associateBy { it.label }
    fun tab(label: String, name: String, iconRes: Int, center: Boolean = false): BottomBarTab? {
        val t = tabsByLabel[label] ?: return null
        return BottomBarTab(
            label = name,
            iconRes = iconRes,
            selected = dest?.hasRoute(t.cls) == true,
            onClick = { nav.switchTab(t.route) },
            isCenter = center,
        )
    }
    val tabs = listOfNotNull(
        BottomBarTab(
            label = "Speedometer",
            iconRes = R.drawable.ic_nav_speedometer,
            selected = dest?.hasRoute(SpeedometerRoute::class) == true,
            onClick = { nav.navigate(SpeedometerRoute) { launchSingleTop = true } },
        ),
        tab("Map", "Maps", R.drawable.ic_nav_maps),
        tab("Plan", "Plan", R.drawable.ic_nav_plan, center = true),
        tab("Itinerary", "Itinerary", R.drawable.ic_nav_itinerary),
        tab("Settings", "Settings", R.drawable.ic_nav_settings),
    )

    CompositionLocalProvider(
        LocalSideBarInset provides sideInset,
        LocalBottomBarInset provides bottomInset,
    ) {
        Box(Modifier.fillMaxSize()) {
            // Every screen keeps clear of the bar, except the map, which runs underneath it.
            AppNavHost(
                nav = nav,
                showOnboarding = showOnboarding,
                tripVm = tripVm,
                onOnboardingDone = onOnboardingDone,
                modifier = Modifier
                    .fillMaxSize()
                    .displayCutoutPadding()
                    .padding(
                        end = if (landscape && !onMap) sideInset else 0.dp,
                        bottom = if (!landscape && !onMap) bottomInset else 0.dp,
                    ),
            )

            // Soft fade just above the bar on non-map screens: content dissolves instead of stopping at a hard edge.
            if (showBar && !landscape && !onMap) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = navBottom + GlassTopFromBottom)
                        .height(FadeHeight)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    PitstopColor.Background.copy(alpha = 0f),
                                    PitstopColor.Background,
                                ),
                            ),
                        ),
                )
            }

            if (showBar) {
                if (landscape) {
                    PitstopSideBar(tabs, Modifier.align(Alignment.CenterEnd))
                } else {
                    PitstopBottomBar(tabs, Modifier.align(Alignment.BottomCenter))
                }
            }
        }
    }
}

@Composable
private fun AppNavHost(
    nav: NavHostController,
    showOnboarding: Boolean,
    tripVm: TripViewModel,
    onOnboardingDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NavHost(nav, startDestination = if (showOnboarding) OnboardingRoute else PlannerRoute, modifier = modifier) {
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
        composable<SpeedometerRoute> { SpeedometerScreen(onBack = { nav.popBackStack() }) }
    }
}