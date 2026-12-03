package com.example.pitstoprecommender.presentation.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pitstoprecommender.core.map.MapMarker
import com.example.pitstoprecommender.core.map.MarkerKind
import com.example.pitstoprecommender.core.map.PitstopMap
import com.example.pitstoprecommender.core.util.Format
import com.example.pitstoprecommender.presentation.components.CategoryBadge
import com.example.pitstoprecommender.presentation.components.ExternalNav
import com.example.pitstoprecommender.presentation.components.HorizontalGap
import com.example.pitstoprecommender.presentation.components.MessageCard
import com.example.pitstoprecommender.presentation.components.MetricPill
import com.example.pitstoprecommender.presentation.components.PopCard
import com.example.pitstoprecommender.presentation.viewmodel.AppViewModels
import com.example.pitstoprecommender.presentation.viewmodel.ItineraryRouteState
import com.example.pitstoprecommender.presentation.viewmodel.ItineraryViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItineraryScreen(onPlanTrip: () -> Unit, onOpenDetails: (String) -> Unit, vm: ItineraryViewModel = viewModel(factory = AppViewModels.itinerary)) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val trip = ui.trip

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("My itinerary") },
            actions = {
                if (ui.stops.isNotEmpty()) IconButton(onClick = vm::clear) { Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear itinerary") }
            },
        )
        if (trip == null) {
            MessageCard("Plan a trip first, then add pitstops from the recommendations.", Modifier.padding(16.dp), isError = false, actionLabel = "Plan trip", onAction = onPlanTrip)
            return@Column
        }
        val ready = ui.route as? ItineraryRouteState.Ready
        PitstopMap(
            route = ready?.summary?.route?.geometry.orEmpty(),
            markers = buildList {
                add(MapMarker("origin", trip.origin.point, MarkerKind.ORIGIN, ORIGIN_COLOR, "A"))
                add(MapMarker("destination", trip.destination.point, MarkerKind.DESTINATION, DESTINATION_COLOR, "B"))
                ui.stops.forEachIndexed { i, s -> add(MapMarker(s.id, s.point, MarkerKind.STOP, s.category.colorHex, "${i + 1}")) }
            },
            fitKey = ready?.summary?.route?.geometry?.size,
            onMarkerClick = onOpenDetails,
            modifier = Modifier.fillMaxWidth().height(260.dp),
        )
        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("${trip.origin.name} → ${trip.destination.name}", fontWeight = FontWeight.SemiBold)
                when (val r = ui.route) {
                    ItineraryRouteState.Loading, ItineraryRouteState.NoTrip -> Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Text("  Updating route…")
                    }
                    is ItineraryRouteState.Error -> MessageCard(r.message, Modifier.padding(top = 8.dp), actionLabel = "Retry", onAction = vm::retry)
                    is ItineraryRouteState.Ready -> Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = HorizontalGap) {
                        MetricPill("total distance", Format.distance(r.summary.route.distanceMeters))
                        MetricPill("total time", Format.duration(r.summary.route.durationSeconds))
                        MetricPill("added by stops", Format.extraDistance(r.summary.extraDistanceMeters), emphasize = true)
                        MetricPill("added time", Format.extraDuration(r.summary.extraDurationSeconds), emphasize = true)
                    }
                }
            }
            if (ui.stops.isEmpty()) {
                item { MessageCard("No pitstops yet. Add some from the recommendations list or the map.", isError = false) }
            } else {
                if (ui.hasBacktracking) item {
                    MessageCard("Your stop order goes back and forth along the route.", isError = false, actionLabel = "Fix order", onAction = vm::orderAlongRoute)
                }
                itemsIndexed(ui.stops, key = { _, s -> s.id }) { index, stop ->
                    val leg = (ui.route as? ItineraryRouteState.Ready)?.summary?.route?.legs?.getOrNull(index)
                    PopCard(Modifier.fillMaxWidth().animateItem(placementSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow))) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${index + 1}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.width(28.dp))
                            CategoryBadge(stop.category)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(stop.name, fontWeight = FontWeight.SemiBold, maxLines = 2)
                                Text(
                                    "${stop.category.label} · ${Format.percent(stop.routeFraction)} into trip" +
                                        (leg?.let { " · ${Format.distance(it.distanceMeters)} / ${Format.duration(it.durationSeconds)} from previous" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Column {
                                IconButton(onClick = { vm.moveUp(index) }, enabled = index > 0, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.KeyboardArrowUp, "Move up") }
                                IconButton(onClick = { vm.moveDown(index) }, enabled = index < ui.stops.lastIndex, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.KeyboardArrowDown, "Move down") }
                            }
                            Column {
                                IconButton(onClick = { ExternalNav.navigateTo(context, stop.point, stop.name, trip.mode) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.Navigation, "Navigate to stop") }
                                IconButton(onClick = { vm.remove(stop.id) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.Delete, "Remove stop") }
                            }
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = HorizontalGap) {
                        OutlinedButton(onClick = vm::orderAlongRoute) { Icon(Icons.Filled.Sort, null); Text(" Order along route") }
                    }
                }
            }
            item {
                Button(
                    onClick = { ExternalNav.openItinerary(context, trip.origin.point, trip.destination.point, ui.stops.map { it.point }, trip.mode) },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                ) { Icon(Icons.Filled.Navigation, null); Text("  Start navigation (external app)") }
            }
        }
    }
}
