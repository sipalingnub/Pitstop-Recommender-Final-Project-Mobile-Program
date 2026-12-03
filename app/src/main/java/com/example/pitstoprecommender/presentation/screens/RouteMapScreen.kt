package com.example.pitstoprecommender.presentation.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pitstoprecommender.core.map.MapMarker
import com.example.pitstoprecommender.core.map.MarkerKind
import com.example.pitstoprecommender.core.map.PitstopMap
import com.example.pitstoprecommender.core.util.Format
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.Route
import com.example.pitstoprecommender.presentation.components.CategoryBadge
import com.example.pitstoprecommender.presentation.components.CategoryChip
import com.example.pitstoprecommender.presentation.components.HorizontalGap
import com.example.pitstoprecommender.presentation.components.MessageCard
import com.example.pitstoprecommender.presentation.components.MetricPill
import com.example.pitstoprecommender.presentation.state.PlanState
import com.example.pitstoprecommender.presentation.viewmodel.TripViewModel

const val ORIGIN_COLOR = "#2E7D32"
const val DESTINATION_COLOR = "#C62828"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouteMapScreen(
    vm: TripViewModel,
    onOpenList: () -> Unit,
    onOpenDetails: (String) -> Unit,
    onPlanTrip: () -> Unit,
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val user by vm.userLocation.collectAsStateWithLifecycle()
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val request = ui.request

    val route: Route? = when (val p = ui.plan) {
        is PlanState.Success -> p.result.route
        is PlanState.Running -> p.route
        is PlanState.Failed -> p.route
        PlanState.Idle -> null
    }
    val recs = ui.visibleRecommendations
    val markers = remember(request, recs, selectedId, user) {
        buildList {
            request?.let {
                add(MapMarker("origin", it.origin.point, MarkerKind.ORIGIN, ORIGIN_COLOR, "A"))
                add(MapMarker("destination", it.destination.point, MarkerKind.DESTINATION, DESTINATION_COLOR, "B"))
            }
            recs.forEach { r -> add(MapMarker(r.candidate.id, r.candidate.point, MarkerKind.POI, r.candidate.category.colorHex, selected = r.candidate.id == selectedId)) }
            user?.let { add(MapMarker("me", it, MarkerKind.USER, "#1976D2")) }
        }
    }

    Box(Modifier.fillMaxSize()) {
        PitstopMap(
            route = route?.geometry.orEmpty(),
            markers = markers,
            fitKey = route?.geometry?.size to request,
            onMarkerClick = { selectedId = it },
            modifier = Modifier.fillMaxSize(),
        )

        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (request == null) {
                MessageCard("No trip planned yet.", isError = false, actionLabel = "Plan trip", onAction = onPlanTrip)
                return@Column
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f))) {
                Column(Modifier.padding(12.dp)) {
                    Text("${request.origin.name} → ${request.destination.name}", fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = HorizontalGap, verticalAlignment = Alignment.CenterVertically) {
                        route?.let {
                            MetricPill("distance", Format.distance(it.distanceMeters))
                            MetricPill("duration (${request.mode.label.lowercase()})", Format.duration(it.durationSeconds))
                        }
                        when (val p = ui.plan) {
                            is PlanState.Running -> {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text(p.stage.label, style = MaterialTheme.typography.bodySmall)
                            }
                            is PlanState.Success -> MetricPill("pitstops", "${p.result.recommendations.size}", emphasize = true)
                            else -> Unit
                        }
                    }
                }
            }
            (ui.plan as? PlanState.Failed)?.let { MessageCard(it.error.userMessage, actionLabel = "Retry", onAction = vm::retry) }
            (ui.plan as? PlanState.Success)?.result?.warnings?.firstOrNull()?.let { MessageCard(it, isError = false) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = HorizontalGap) {
                request.categories.forEach { c -> CategoryChip(c, c in ui.visibleCategories, onClick = { vm.toggleCategory(c) }) }
            }
        }

        if (ui.plan is PlanState.Success) {
            ExtendedFloatingActionButton(
                onClick = onOpenList,
                icon = { Icon(Icons.AutoMirrored.Filled.List, null) },
                text = { Text("Ranked pitstops (${recs.size})") },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
            )
        }
    }

    val selected = recs.firstOrNull { it.candidate.id == selectedId }
    if (selected != null) {
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val inItinerary = selected.candidate.id in ui.itineraryIds
        ModalBottomSheet(onDismissRequest = { selectedId = null }, sheetState = sheet) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CategoryBadge(selected.candidate.category)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(selected.candidate.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(selected.candidate.category.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                DetourPills(selected)
                Text(selected.explanation, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = HorizontalGap) {
                    Button(onClick = { vm.toggleItinerary(selected) }) { Text(if (inItinerary) "Remove from itinerary" else "Add to itinerary") }
                    OutlinedButton(onClick = { val id = selected.candidate.id; selectedId = null; onOpenDetails(id) }) { Text("Details") }
                }
            }
        }
    }
}

@Composable
fun DetourPills(rec: com.example.pitstoprecommender.domain.model.Recommendation) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = HorizontalGap) {
        MetricPill("extra distance", Format.extraDistance(rec.metrics.extraDistanceMeters), emphasize = true)
        MetricPill("extra time", Format.extraDuration(rec.metrics.extraDurationSeconds), emphasize = true)
        MetricPill("from route", Format.distance(rec.metrics.distanceToRouteMeters))
        MetricPill("into trip", Format.percent(rec.metrics.routeFraction))
    }
}

