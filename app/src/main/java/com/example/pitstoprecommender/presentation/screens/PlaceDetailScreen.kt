package com.example.pitstoprecommender.presentation.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.example.pitstoprecommender.domain.model.DetourMethod
import com.example.pitstoprecommender.domain.model.TravelMode
import com.example.pitstoprecommender.domain.recommendation.CategoryClassifier
import com.example.pitstoprecommender.domain.recommendation.RecommendationScorer
import com.example.pitstoprecommender.presentation.components.CategoryBadge
import com.example.pitstoprecommender.presentation.components.ExternalNav
import com.example.pitstoprecommender.presentation.components.HorizontalGap
import com.example.pitstoprecommender.presentation.components.MessageCard
import com.example.pitstoprecommender.presentation.components.SectionTitle
import com.example.pitstoprecommender.presentation.viewmodel.AppViewModels
import com.example.pitstoprecommender.presentation.viewmodel.PlaceDetailViewModel
import java.util.Locale
import kotlin.math.roundToInt

/** Human-friendly labels for the OSM tags shown first. Everything else is listed under "All OSM tags". */
private val KEY_FIELDS = linkedMapOf(
    "opening_hours" to "Opening hours", "cuisine" to "Cuisine", "phone" to "Phone", "contact:phone" to "Phone",
    "website" to "Website", "contact:website" to "Website", "wheelchair" to "Wheelchair", "brand" to "Brand",
    "operator" to "Operator", "addr:street" to "Street", "addr:city" to "City", "description" to "Description",
    "toilets" to "Toilets", "fuel:diesel" to "Diesel", "socket:type2" to "EV Type 2 sockets",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaceDetailScreen(placeId: String, onBack: () -> Unit, vm: PlaceDetailViewModel = viewModel(key = placeId, factory = AppViewModels.placeDetail(placeId))) {
    val rec by vm.recommendation.collectAsStateWithLifecycle()
    val inItinerary by vm.inItinerary.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showAllTags by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Place details") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
        )
        val r = rec
        if (r == null) {
            MessageCard("This place is no longer part of the current recommendations. Plan the trip again to see it.", Modifier.padding(16.dp), isError = false)
            return@Column
        }
        val c = r.candidate
        val req = vm.request
        PitstopMap(
            route = emptyList(),
            markers = buildList {
                add(MapMarker(c.id, c.point, MarkerKind.POI, c.category.colorHex, selected = true))
                req?.let {
                    add(MapMarker("origin", it.origin.point, MarkerKind.ORIGIN, ORIGIN_COLOR, "A"))
                    add(MapMarker("destination", it.destination.point, MarkerKind.DESTINATION, DESTINATION_COLOR, "B"))
                }
            },
            focus = c.point,
            modifier = Modifier.fillMaxWidth().height(220.dp),
        )
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CategoryBadge(c.category)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(c.displayName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(listOfNotNull(c.category.label, CategoryClassifier.typeLabel(c.tags)).distinct().joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(String.format(Locale.US, "%.5f, %.5f", c.point.lat, c.point.lon), style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(horizontalArrangement = HorizontalGap) {
                Button(onClick = vm::toggle) { Text(if (inItinerary) "Remove from itinerary" else "Add to itinerary") }
                OutlinedButton(onClick = { ExternalNav.navigateTo(context, c.point, c.displayName, req?.mode ?: TravelMode.CAR) }) {
                    Icon(Icons.Filled.Navigation, null); Text(" Navigate")
                }
            }

            SectionTitle("Detour impact")
            DetourPills(r)
            Text(
                if (r.metrics.method == DetourMethod.ROAD_NETWORK)
                    "Measured on the road network: trip via this stop is ${Format.distance(r.metrics.tripDistanceViaStopMeters)} / ${Format.duration(r.metrics.tripDurationViaStopSeconds)}."
                else "Estimated (routing table unavailable): 2 × distance to route × 1.4 road factor.",
                style = MaterialTheme.typography.bodySmall,
            )

            SectionTitle("Why this pitstop")
            Text(r.explanation)
            Card {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Score ${(r.score.total * 100).roundToInt()} / 100", fontWeight = FontWeight.SemiBold)
                    ScoreRow("Detour efficiency", r.score.detourEfficiency, RecommendationScorer.W_DETOUR)
                    ScoreRow("Category relevance", r.score.categoryRelevance, RecommendationScorer.W_CATEGORY)
                    ScoreRow("Place information", r.score.metadataQuality, RecommendationScorer.W_METADATA)
                    ScoreRow("Route suitability", r.score.routeSuitability, RecommendationScorer.W_ROUTE)
                }
            }

            SectionTitle("Available information")
            val shown = KEY_FIELDS.entries.mapNotNull { (k, label) -> c.tags[k]?.let { label to it } }.distinctBy { it.first }
            if (shown.isEmpty()) Text("OpenStreetMap has no opening hours, contact or other details for this place.", style = MaterialTheme.typography.bodyMedium)
            shown.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth()) {
                    Text(label, Modifier.width(130.dp), fontWeight = FontWeight.Medium)
                    if (label == "Website" && value.startsWith("http")) {
                        TextButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(value))) } }) { Text(value, maxLines = 1) }
                    } else Text(value)
                }
            }
            Text("No ratings or reviews are shown: OpenStreetMap does not provide them, and the app never invents them.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { showAllTags = !showAllTags }) { Text(if (showAllTags) "Hide raw OSM tags" else "Show all OSM tags (${c.tags.size})") }
            if (showAllTags) c.tags.toSortedMap().forEach { (k, v) -> Text("$k = $v", style = MaterialTheme.typography.bodySmall) }
            HorizontalDivider()
            Text("Source: ${c.source} · ${c.id}", style = MaterialTheme.typography.labelSmall)
            TextButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/${c.id}"))) } }) {
                Text("View / improve on openstreetmap.org")
            }
        }
    }
}

@Composable
private fun ScoreRow(label: String, value: Double, weight: Double) {
    Column {
        Row(Modifier.fillMaxWidth()) {
            Text("$label (weight ${(weight * 100).roundToInt()}%)", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Text("${(value * 100).roundToInt()}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        }
        LinearProgressIndicator(progress = { value.toFloat() }, modifier = Modifier.fillMaxWidth())
    }
}
