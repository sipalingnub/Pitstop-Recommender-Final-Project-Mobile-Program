package com.example.pitstoprecommender.presentation.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import com.example.pitstoprecommender.domain.model.TripRequest
import com.example.pitstoprecommender.presentation.components.isLandscape
import com.example.pitstoprecommender.presentation.viewmodel.ItineraryUiState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pitstoprecommender.R
import com.example.pitstoprecommender.core.map.MapMarker
import com.example.pitstoprecommender.core.map.MarkerKind
import com.example.pitstoprecommender.core.map.PitstopMap
import com.example.pitstoprecommender.core.util.Format
import com.example.pitstoprecommender.presentation.components.ExternalNav
import com.example.pitstoprecommender.presentation.components.MessageCard
import com.example.pitstoprecommender.presentation.theme.PitstopColor
import com.example.pitstoprecommender.presentation.viewmodel.AppViewModels
import com.example.pitstoprecommender.presentation.viewmodel.ItineraryRouteState
import com.example.pitstoprecommender.presentation.viewmodel.ItineraryViewModel
import com.example.pitstoprecommender.presentation.components.DimIconButton
import androidx.compose.ui.draw.alpha

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItineraryScreen(onPlanTrip: () -> Unit, onOpenDetails: (String) -> Unit, vm: ItineraryViewModel = viewModel(factory = AppViewModels.itinerary)) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val trip = ui.trip

    Column(Modifier.fillMaxSize().background(PitstopColor.Background)) {
        TopAppBar(
            title = { Text("My Itinerary", fontWeight = FontWeight.Bold) },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = PitstopColor.Background,
                titleContentColor = PitstopColor.Navy,
            ),
            actions = {
                if (ui.stops.isNotEmpty()) IconButton(onClick = vm::clear) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear itinerary", tint = PitstopColor.Blue)
                }
            },
        )
        if (trip == null) {
            MessageCard(
                "Plan a trip first, then add pitstops from the recommendations.",
                Modifier.padding(16.dp),
                isError = false,
                actionLabel = "Plan trip",
                onAction = onPlanTrip,
            )
            return@Column
        }
        val ready = ui.route as? ItineraryRouteState.Ready
        val map: @Composable (Modifier) -> Unit = { m ->
            PitstopMap(
                route = ready?.summary?.route?.geometry.orEmpty(),
                markers = buildList {
                    add(MapMarker("origin", trip.origin.point, MarkerKind.ORIGIN, ORIGIN_COLOR, "A"))
                    add(MapMarker("destination", trip.destination.point, MarkerKind.DESTINATION, DESTINATION_COLOR, "B"))
                    ui.stops.forEachIndexed { i, s -> add(MapMarker(s.id, s.point, MarkerKind.STOP, s.category.colorHex, "${i + 1}")) }
                },
                fitKey = ready?.summary?.route?.geometry?.size,
                onMarkerClick = onOpenDetails,
                modifier = m.clip(RoundedCornerShape(16.dp)),
            )
        }
        // Portrait: map above the list. Landscape: map and list side by side, so the list keeps its height.
        if (isLandscape()) {
            Row(Modifier.fillMaxSize().padding(start = 16.dp, bottom = 16.dp)) {
                map(Modifier.weight(1f).fillMaxHeight())
                StopList(trip, ui, vm, onOpenDetails, Modifier.weight(1f))
            }
        } else {
            map(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(240.dp))
            StopList(trip, ui, vm, onOpenDetails, Modifier)
        }
    }
}

@Composable
private fun StopList(trip: TripRequest, ui: ItineraryUiState, vm: ItineraryViewModel, onOpenDetails: (String) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    LazyColumn(
        modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                "${trip.origin.name} > ${trip.destination.name}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = PitstopColor.Navy,
            )
        }
        item { RouteStats(ui.route, onRetry = vm::retry) }
        if (ui.stops.isNotEmpty()) {
            item { GradientButton("Order along route", onClick = vm::orderAlongRoute) }
        }

        if (ui.stops.isEmpty()) {
            item { MessageCard("No pitstops yet. Add some from the recommendations list or the map.", isError = false) }
        } else {
            if (ui.hasBacktracking) item {
                MessageCard("Your stop order goes back and forth along the route.", isError = false, actionLabel = "Fix order", onAction = vm::orderAlongRoute)
            }
            itemsIndexed(ui.stops, key = { _, s -> s.id }) { index, stop ->
                val leg = (ui.route as? ItineraryRouteState.Ready)?.summary?.route?.legs?.getOrNull(index)
                StopCard(
                    number = index + 1,
                    name = stop.name,
                    subtitle = "${stop.category.label} · ${Format.percent(stop.routeFraction)} into trip" +
                            (leg?.let { " · ${Format.distance(it.distanceMeters)} / ${Format.duration(it.durationSeconds)} from previous" } ?: ""),
                    canMoveUp = index > 0,
                    canMoveDown = index < ui.stops.lastIndex,
                    onMoveUp = { vm.moveUp(index) },
                    onMoveDown = { vm.moveDown(index) },
                    onNavigate = { ExternalNav.navigateTo(context, stop.point, stop.name, trip.mode) },
                    onRemove = { vm.remove(stop.id) },
                    modifier = Modifier.animateItem(
                        placementSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
                    ),
                )
            }
        }

        item {
            Button(
                onClick = { ExternalNav.openItinerary(context, trip.origin.point, trip.destination.point, ui.stops.map { it.point }, trip.mode) },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PitstopColor.Blue),
            ) {
                Icon(Icons.Filled.Navigation, null)
                Spacer(Modifier.width(8.dp))
                Text("Start navigation (external app)", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun RouteStats(route: ItineraryRouteState, onRetry: () -> Unit) {
    when (route) {
        ItineraryRouteState.Loading, ItineraryRouteState.NoTrip -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = PitstopColor.Blue)
            Spacer(Modifier.width(8.dp))
            Text("Updating route…", color = PitstopColor.Navy)
        }
        is ItineraryRouteState.Error -> MessageCard(route.message, actionLabel = "Retry", onAction = onRetry)
        is ItineraryRouteState.Ready -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard(Format.distance(route.summary.route.distanceMeters), "Total distance", Modifier.weight(1f))
            StatCard(Format.duration(route.summary.route.durationSeconds), "Total time", Modifier.weight(1f))
            StatCard(Format.extraDistance(route.summary.extraDistanceMeters), "Added by stops", Modifier.weight(1f))
            StatCard(Format.extraDuration(route.summary.extraDurationSeconds), "Added time", Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatCard(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .padding(12.dp),
    ) {
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = PitstopColor.Navy,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = PitstopColor.Navy.copy(alpha = 0.7f),
            maxLines = 2,
        )
    }
}

@Composable
private fun StopCard(
    number: Int,
    name: String,
    subtitle: String,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onNavigate: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White)
            .border(1.dp, PitstopColor.Navy.copy(alpha = 0.4f), shape)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "$number",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = PitstopColor.Navy,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(28.dp),
        )
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = PitstopColor.Navy, maxLines = 2)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = PitstopColor.Navy.copy(alpha = 0.7f))
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PngIconButton(R.drawable.ic_move_up, "Move up", onMoveUp, enabled = canMoveUp)
            PngIconButton(R.drawable.ic_move_down, "Move down", onMoveDown, enabled = canMoveDown)
        }
        Spacer(Modifier.width(4.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PngIconButton(R.drawable.ic_navigate, "Navigate to stop", onNavigate)
            PngIconButton(R.drawable.ic_delete, "Remove stop", onRemove)
        }
    }
}

@Composable
private fun PngIconButton(iconRes: Int, description: String, onClick: () -> Unit, enabled: Boolean = true) {
    DimIconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(32.dp)) {
        Image(
            painter = painterResource(iconRes),
            contentDescription = description,
            modifier = Modifier.size(22.dp).alpha(if (enabled) 1f else 0.3f),
        )
    }
}

@Composable
private fun GradientButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.horizontalGradient(listOf(PitstopColor.Blue, PitstopColor.Sky)))
            .clickable(onClick = onClick)
            .padding(horizontal = 28.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}