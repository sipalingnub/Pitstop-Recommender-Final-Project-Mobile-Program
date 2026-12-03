package com.example.pitstoprecommender.presentation.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pitstoprecommender.BuildConfig
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.TravelMode
import com.example.pitstoprecommender.domain.recommendation.RecommendationScorer
import com.example.pitstoprecommender.domain.repository.AiStatus
import com.example.pitstoprecommender.presentation.components.CategoryChip
import com.example.pitstoprecommender.presentation.components.SectionTitle
import com.example.pitstoprecommender.presentation.viewmodel.AppViewModels
import com.example.pitstoprecommender.presentation.viewmodel.SettingsViewModel
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: SettingsViewModel = viewModel(factory = AppViewModels.settings)) {
    val prefs by vm.preferences.collectAsStateWithLifecycle()
    val ai by vm.aiStatus.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Settings") })
        val p = prefs ?: return@Column
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle("Preferred categories")
            Text("Preferred categories score higher (category relevance 1.0 vs 0.6) and are pre-selected when planning.", style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PitstopCategory.entries.forEach { c -> CategoryChip(c, c in p.preferredCategories, onClick = { vm.toggleCategory(c) }) }
            }
            SectionTitle("Default maximum extra distance: ${String.format(Locale.US, "%.1f", p.maxDetourKm)} km")
            Slider(value = p.maxDetourKm.toFloat(), onValueChange = { vm.setMaxKm((it * 2).roundToInt() / 2.0) }, valueRange = 0.5f..30f)
            SectionTitle("Default maximum extra time: ${p.maxDetourMinutes} min")
            Slider(value = p.maxDetourMinutes.toFloat(), onValueChange = { vm.setMaxMin(it.roundToInt()) }, valueRange = 2f..90f)
            SectionTitle("Default travel mode")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                TravelMode.entries.forEachIndexed { i, m ->
                    SegmentedButton(selected = p.travelMode == m, onClick = { vm.setMode(m) }, shape = SegmentedButtonDefaults.itemShape(i, TravelMode.entries.size)) { Text(m.label) }
                }
            }

            SectionTitle("AI explanation service")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        when (val s = ai) {
                            null -> { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Text("  Checking…") }
                            AiStatus.NotConfigured -> Text("Not configured — using rule-based explanations", fontWeight = FontWeight.SemiBold)
                            is AiStatus.Online -> Text("Online" + (s.model?.let { " · $it" } ?: ""), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                            is AiStatus.Unavailable -> Text("Unavailable: ${s.reason}", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    Text(
                        "Backend: " + BuildConfig.AI_BASE_URL.ifBlank { "(none — set pitstop.aiBaseUrl in local.properties)" },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text("Ranking never depends on AI. The AI only writes explanations from the facts the app sends it; if it is unavailable, template explanations are used.", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = vm::refreshAi) { Text("Check again") }
                }
            }

            SectionTitle("How pitstops are scored")
            Text(
                "score = ${RecommendationScorer.W_DETOUR}·detour efficiency + ${RecommendationScorer.W_CATEGORY}·category relevance + " +
                    "${RecommendationScorer.W_METADATA}·place information + ${RecommendationScorer.W_ROUTE}·route suitability",
                style = MaterialTheme.typography.bodySmall,
            )

            SectionTitle("About")
            Text("Pitstop Recommender ${BuildConfig.VERSION_NAME}", fontWeight = FontWeight.SemiBold)
            Text("Location: ${vm.locationBackend}", style = MaterialTheme.typography.bodySmall)
            Text(
                "Map: MapLibre Native with OpenFreeMap vector tiles (© OpenMapTiles). Map data, places and search: © OpenStreetMap contributors (ODbL), " +
                    "via Overpass API and Nominatim. Routing: OSRM (FOSSGIS routing.openstreetmap.de; project-osrm.org fallback). " +
                    "All are free public services with fair-use limits.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
