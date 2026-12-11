package com.example.pitstoprecommender.presentation.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Rule
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pitstoprecommender.domain.model.ExplanationSource
import com.example.pitstoprecommender.domain.model.Recommendation
import com.example.pitstoprecommender.domain.recommendation.CategoryClassifier
import com.example.pitstoprecommender.presentation.components.CategoryBadge
import com.example.pitstoprecommender.presentation.components.CategoryChip
import com.example.pitstoprecommender.presentation.components.HorizontalGap
import com.example.pitstoprecommender.presentation.components.MessageCard
import com.example.pitstoprecommender.presentation.components.PitstopLoader
import com.example.pitstoprecommender.presentation.components.PopCard
import com.example.pitstoprecommender.presentation.components.readableWidth
import androidx.compose.foundation.layout.Box
import com.example.pitstoprecommender.presentation.state.PlanState
import com.example.pitstoprecommender.presentation.viewmodel.TripViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecommendationsScreen(vm: TripViewModel, onOpenDetails: (String) -> Unit, onPlanTrip: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Recommended pitstops") })
        // Cross-fade between loading / error / results instead of hard-cutting.
        AnimatedContent(
            targetState = ui.plan,
            contentKey = { it::class },
            transitionSpec = { (fadeIn(tween(220)) + slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 12 }) togetherWith fadeOut(tween(150)) },
            label = "planState",
        ) { plan -> when (plan) {
            PlanState.Idle -> Column(Modifier.padding(16.dp)) {
                MessageCard("Plan a trip to get pitstop recommendations along your route.", isError = false, actionLabel = "Plan trip", onAction = onPlanTrip)
            }
            is PlanState.Running -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                PitstopLoader(plan.stage.label)
            }
            is PlanState.Failed -> Column(Modifier.padding(16.dp)) {
                MessageCard(plan.error.userMessage, actionLabel = "Retry", onAction = vm::retry)
            }
            is PlanState.Success -> LazyColumn(
                Modifier.fillMaxSize().readableWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Text(
                        "${plan.result.candidatesFound} places found along the route · ${plan.result.candidatesEvaluated} measured on the road network · ${plan.result.recommendations.size} within your limits",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(plan.result.warnings) { MessageCard(it, isError = false) }
                ui.request?.let { req ->
                    item {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = HorizontalGap) {
                            req.categories.forEach { c -> CategoryChip(c, c in ui.visibleCategories, onClick = { vm.toggleCategory(c) }) }
                        }
                    }
                }
                val list = ui.visibleRecommendations
                if (list.isEmpty()) item { MessageCard("No pitstops match the selected filters.", isError = false) }
                items(list, key = { it.candidate.id }) { rec ->
                    RecommendationCard(
                        rank = ui.recommendations.indexOf(rec) + 1,
                        rec = rec,
                        inItinerary = rec.candidate.id in ui.itineraryIds,
                        onToggle = { vm.toggleItinerary(rec) },
                        onDetails = { onOpenDetails(rec.candidate.id) },
                        modifier = Modifier.animateItem(fadeInSpec = spring(stiffness = Spring.StiffnessMediumLow), placementSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)),
                    )
                }
            }
        } }
    }
}

@Composable
private fun RecommendationCard(rank: Int, rec: Recommendation, inItinerary: Boolean, onToggle: () -> Unit, onDetails: () -> Unit, modifier: Modifier = Modifier) {
    PopCard(modifier.fillMaxWidth(), onClick = onDetails) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("#$rank", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                CategoryBadge(rec.candidate.category)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(rec.candidate.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2)
                    Text(
                        listOfNotNull(rec.candidate.category.label, CategoryClassifier.typeLabel(rec.candidate.tags)).distinct().joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${(rec.score.total * 100).roundToInt()}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("score", style = MaterialTheme.typography.labelSmall)
                }
            }
            val score by animateFloatAsState(rec.score.total.toFloat(), spring(stiffness = Spring.StiffnessLow), label = "score")
            LinearProgressIndicator(
                progress = { score },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(16.dp)),
                color = MaterialTheme.colorScheme.secondary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
            DetourPills(rec)
            AssistChip(
                onClick = {},
                label = { Text(if (rec.explanationSource == ExplanationSource.AI) "AI explanation · grounded in OSM data" else "Rule-based explanation") },
                leadingIcon = { Icon(if (rec.explanationSource == ExplanationSource.AI) Icons.Filled.AutoAwesome else Icons.Filled.Rule, null, Modifier.size(16.dp)) },
            )
            Text(rec.explanation, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = HorizontalGap) {
                FilledTonalButton(onClick = onToggle) {
                    AnimatedContent(inItinerary, transitionSpec = { (fadeIn() + scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy), initialScale = 0.85f)) togetherWith fadeOut() }, label = "inItinerary") { added ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (added) Icons.Filled.Check else Icons.Filled.Add, null, Modifier.size(18.dp))
                            Text(if (added) "  In itinerary" else "  Add to itinerary")
                        }
                    }
                }
                OutlinedButton(onClick = onDetails) { Text("Details") }
            }
        }
    }
}
