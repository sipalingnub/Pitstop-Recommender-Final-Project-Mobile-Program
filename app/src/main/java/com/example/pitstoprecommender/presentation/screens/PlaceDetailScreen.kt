package com.example.pitstoprecommender.presentation.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pitstoprecommender.core.map.MapMarker
import com.example.pitstoprecommender.core.map.MarkerKind
import com.example.pitstoprecommender.core.map.PitstopMap
import com.example.pitstoprecommender.core.util.Format
import com.example.pitstoprecommender.domain.model.DetourMethod
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.TravelMode
import com.example.pitstoprecommender.domain.recommendation.CategoryClassifier
import com.example.pitstoprecommender.domain.recommendation.RecommendationScorer
import com.example.pitstoprecommender.presentation.components.readableWidth
import com.example.pitstoprecommender.presentation.components.DimButton
import com.example.pitstoprecommender.presentation.components.DimIconButton
import com.example.pitstoprecommender.presentation.components.DimOutlinedButton
import com.example.pitstoprecommender.presentation.components.DimTextButton
import com.example.pitstoprecommender.presentation.components.ExternalNav
import com.example.pitstoprecommender.presentation.components.MessageCard
import com.example.pitstoprecommender.presentation.components.iconRes
import com.example.pitstoprecommender.presentation.theme.PitstopColor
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

@Composable
fun PlaceDetailScreen(
    placeId: String,
    onBack: () -> Unit,
    vm: PlaceDetailViewModel = viewModel(key = placeId, factory = AppViewModels.placeDetail(placeId)),
) {
    val rec by vm.recommendation.collectAsStateWithLifecycle()
    val inItinerary by vm.inItinerary.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showAllTags by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(PitstopColor.Background).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DimIconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = PitstopColor.Navy)
            }
            Spacer(Modifier.width(4.dp))
            Text("Place details", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PitstopColor.Navy)
        }

        val r = rec
        if (r == null) {
            MessageCard(
                "This place is no longer part of the current recommendations. Plan the trip again to see it.",
                Modifier.padding(16.dp),
                isError = false,
            )
            return@Column
        }
        val c = r.candidate
        val req = vm.request

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .readableWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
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
                modifier = Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(24.dp)),
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                PlaceIcon(c.category)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        c.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = PitstopColor.Navy,
                    )
                    Text(
                        listOfNotNull(c.category.label, CategoryClassifier.typeLabel(c.tags)).distinct().joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = PitstopColor.Navy.copy(alpha = 0.7f),
                    )
                    Text(
                        String.format(Locale.US, "%.5f, %.5f", c.point.lat, c.point.lon),
                        style = MaterialTheme.typography.bodySmall,
                        color = PitstopColor.Navy.copy(alpha = 0.6f),
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DimButton(
                    onClick = vm::toggle,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (inItinerary) PitstopColor.Navy else PitstopColor.Blue,
                        contentColor = Color.White,
                    ),
                ) {
                    Text(if (inItinerary) "Remove from itinerary" else "Add to itinerary")
                }
                DimOutlinedButton(
                    onClick = { ExternalNav.navigateTo(context, c.point, c.displayName, req?.mode ?: TravelMode.CAR) },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, PitstopColor.Sky),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PitstopColor.Navy),
                ) {
                    Icon(Icons.Filled.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Navigate")
                }
            }

            SectionHeading("Detour impact")
            DetourPills(r)
            Text(
                if (r.metrics.method == DetourMethod.ROAD_NETWORK)
                    "Measured on the road network: trip via this stop is ${Format.distance(r.metrics.tripDistanceViaStopMeters)} / ${Format.duration(r.metrics.tripDurationViaStopSeconds)}."
                else "Estimated (routing table unavailable): 2 × distance to route × 1.4 road factor.",
                style = MaterialTheme.typography.bodySmall,
                color = PitstopColor.Navy.copy(alpha = 0.7f),
            )

            SectionHeading("Why this pitstop")
            Text(r.explanation, style = MaterialTheme.typography.bodyLarge, color = PitstopColor.Navy)

            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(PitstopColor.Ice.copy(alpha = 0.5f))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Score ${(r.score.total * 100).roundToInt()} / 100",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = PitstopColor.Navy,
                )
                ScoreRow("Detour efficiency", r.score.detourEfficiency, RecommendationScorer.W_DETOUR)
                ScoreRow("Category relevance", r.score.categoryRelevance, RecommendationScorer.W_CATEGORY)
                ScoreRow("Place information", r.score.metadataQuality, RecommendationScorer.W_METADATA)
                ScoreRow("Route suitability", r.score.routeSuitability, RecommendationScorer.W_ROUTE)
                ScoreRow("Affordability (estimate)", r.score.affordability, RecommendationScorer.W_AFFORDABLE)
            }

            SectionHeading("Available information")
            val shown = KEY_FIELDS.entries.mapNotNull { (k, label) -> c.tags[k]?.let { label to it } }.distinctBy { it.first }
            if (shown.isEmpty()) {
                Text(
                    "OpenStreetMap has no opening hours, contact or other details for this place.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PitstopColor.Navy,
                )
            }
            shown.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        label,
                        modifier = Modifier.width(130.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = PitstopColor.Navy,
                    )
                    if (label == "Website" && value.startsWith("http")) {
                        DimTextButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(value))) } }) {
                            Text(value, maxLines = 1)
                        }
                    } else {
                        Text(value, style = MaterialTheme.typography.bodyMedium, color = PitstopColor.Navy)
                    }
                }
            }

            Text(
                "No ratings or reviews are shown: OpenStreetMap does not provide them, and the app never invents them.",
                style = MaterialTheme.typography.bodySmall,
                color = PitstopColor.Navy.copy(alpha = 0.7f),
            )
            DimTextButton(onClick = { showAllTags = !showAllTags }) {
                Text(if (showAllTags) "Hide raw OSM tags" else "Show all OSM tags (${c.tags.size})")
            }
            if (showAllTags) {
                c.tags.toSortedMap().forEach { (k, v) ->
                    Text("$k = $v", style = MaterialTheme.typography.bodySmall, color = PitstopColor.Navy)
                }
            }

            Text(
                "Source: ${c.source} · ${c.id}",
                style = MaterialTheme.typography.labelSmall,
                color = PitstopColor.Navy.copy(alpha = 0.6f),
            )
            DimTextButton(onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/${c.id}"))) }
            }) {
                Text("View / improve on openstreetmap.org")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionHeading(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = PitstopColor.Navy,
    )
}

@Composable
private fun PlaceIcon(category: PitstopCategory) {
    Box(
        Modifier.size(56.dp).clip(CircleShape).background(PitstopColor.Ice),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(category.iconRes()),
            contentDescription = category.label,
            modifier = Modifier.size(32.dp),
        )
    }
}

@Composable
private fun ScoreRow(label: String, value: Double, weight: Double) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = PitstopColor.Navy,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${(value * 100).roundToInt()}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = PitstopColor.Blue,
            )
        }
        Text(
            "weight ${(weight * 100).roundToInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = PitstopColor.Navy.copy(alpha = 0.6f),
        )
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { value.toFloat() },
            modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(16.dp)),
            color = PitstopColor.Blue,
            trackColor = PitstopColor.Ice,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    }
}