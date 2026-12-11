package com.example.pitstoprecommender.presentation.screens

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pitstoprecommender.core.map.MapMarker
import com.example.pitstoprecommender.core.map.MarkerKind
import com.example.pitstoprecommender.core.map.PitstopMap
import com.example.pitstoprecommender.core.util.Format
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.Recommendation
import com.example.pitstoprecommender.domain.model.Route
import com.example.pitstoprecommender.presentation.components.CategoryBadge
import com.example.pitstoprecommender.presentation.components.DimButton
import com.example.pitstoprecommender.presentation.components.DimIconButton
import com.example.pitstoprecommender.presentation.components.DimOutlinedButton
import com.example.pitstoprecommender.presentation.components.LocalBottomBarInset
import com.example.pitstoprecommender.presentation.components.LocalSideBarInset
import com.example.pitstoprecommender.presentation.components.MessageCard
import com.example.pitstoprecommender.presentation.components.iconRes
import com.example.pitstoprecommender.presentation.components.pressable
import com.example.pitstoprecommender.presentation.components.pressableSelectable
import com.example.pitstoprecommender.presentation.components.whiteIconRes
import com.example.pitstoprecommender.presentation.state.PlanState
import com.example.pitstoprecommender.presentation.theme.PAISLEY_BLUE_HEX
import com.example.pitstoprecommender.presentation.theme.PitstopColor
import com.example.pitstoprecommender.presentation.viewmodel.TripViewModel
import kotlin.math.roundToInt

const val ORIGIN_COLOR = "#1B365D"       // navy
const val DESTINATION_COLOR = "#005A9C"  // blue

private val OverlayMaxWidth = 300.dp     // landscape: header and filter column stay compact
private val PanelMaxWidth = 460.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouteMapScreen(
    vm: TripViewModel,
    onOpenList: () -> Unit, // kept for the NavHost signature; the list now opens as a panel here
    onOpenDetails: (String) -> Unit,
    onPlanTrip: () -> Unit,
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val user by vm.userLocation.collectAsStateWithLifecycle()
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var listOpen by rememberSaveable { mutableStateOf(false) }
    val request = ui.request
    val sideInset = LocalSideBarInset.current     // 0 in portrait
    val bottomInset = LocalBottomBarInset.current // 0 in landscape
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val route: Route? = when (val p = ui.plan) {
        is PlanState.Success -> p.result.route
        is PlanState.Running -> p.route
        is PlanState.Failed -> p.route
        PlanState.Idle -> null
    }
    val recs = ui.visibleRecommendations
    val success = ui.plan is PlanState.Success
    val failed = ui.plan as? PlanState.Failed
    val warning = (ui.plan as? PlanState.Success)?.result?.warnings?.firstOrNull()
    val markers = remember(request, recs, selectedId, user) {
        buildList {
            request?.let {
                add(MapMarker("origin", it.origin.point, MarkerKind.ORIGIN, ORIGIN_COLOR, "A"))
                add(MapMarker("destination", it.destination.point, MarkerKind.DESTINATION, DESTINATION_COLOR, "B"))
            }
            recs.forEach { r -> add(MapMarker(r.candidate.id, r.candidate.point, MarkerKind.POI, r.candidate.category.colorHex, selected = r.candidate.id == selectedId)) }
            user?.let { add(MapMarker("me", it, MarkerKind.USER, PAISLEY_BLUE_HEX)) }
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

        if (request == null) {
            MessageCard(
                "No trip planned yet.",
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 12.dp, end = 12.dp + sideInset, top = 12.dp, bottom = 12.dp),
                isError = false,
                actionLabel = "Plan trip",
                onAction = onPlanTrip,
            )
        } else {
            Column(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    // Landscape keeps a margin on both sides. Portrait spans the full width, so the filter row can scroll to the edge.
                    .padding(
                        start = if (isLandscape) 16.dp else 0.dp,
                        end = (if (isLandscape) 16.dp else 0.dp) + sideInset,
                        top = 8.dp,
                        bottom = 8.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TripHeader(
                    origin = request.origin.name,
                    destination = request.destination.name,
                    route = route,
                    plan = ui.plan,
                    modifier = if (isLandscape) Modifier.widthIn(max = OverlayMaxWidth) else Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
                FilterRow(
                    categories = request.categories,
                    visible = ui.visibleCategories,
                    onToggle = { vm.toggleCategory(it) },
                    vertical = isLandscape,
                )
                // Portrait: notices sit below the filters, full width.
                if (!isLandscape) {
                    AnimatedVisibility(failed != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                        failed?.let { MessageCard(it.error.userMessage, Modifier.padding(horizontal = 16.dp), actionLabel = "Retry", onAction = vm::retry) }
                    }
                    AnimatedVisibility(warning != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                        warning?.let { MessageCard(it, Modifier.padding(horizontal = 16.dp), isError = false) }
                    }
                }
            }
        }

        // Landscape: small notices in the top-right corner, clear of the side bar.
        if (isLandscape && request != null) {
            Column(
                Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 8.dp, end = 16.dp + sideInset),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AnimatedVisibility(failed != null, enter = fadeIn(), exit = fadeOut()) {
                    failed?.let { CompactNotice(it.error.userMessage, isError = true, actionLabel = "Retry", onAction = vm::retry) }
                }
                AnimatedVisibility(warning != null, enter = fadeIn(), exit = fadeOut()) {
                    warning?.let { CompactNotice(it, isError = false) }
                }
            }
        }

        // Ranked pitstops button. Portrait: above the centre nav button. Landscape: right side, before the navbar.
        AnimatedVisibility(
            visible = success && !listOpen,
            modifier = if (isLandscape) {
                Modifier.align(Alignment.BottomEnd).padding(end = sideInset + 16.dp, bottom = 16.dp)
            } else {
                Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset + 36.dp)
            },
            enter = fadeIn() + slideInVertically { it * 2 },
            exit = fadeOut() + slideOutVertically { it * 2 },
        ) {
            GradientPill(
                text = "Ranked pitstops (${recs.size})",
                modifier = if (isLandscape) {
                    Modifier.fillMaxWidth(0.5f).widthIn(max = 300.dp)
                } else {
                    Modifier.fillMaxWidth(0.8f).widthIn(max = 300.dp)
                },
                onClick = { listOpen = true },
            )
        }

        // Panel that slides up from the bottom, like a door opening upward. It runs down to the screen edge,
        // and its rows fade out exactly at the top of the navbar.
        AnimatedVisibility(
            visible = success && listOpen,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = PanelMaxWidth)
                .padding(end = sideInset)
                .fillMaxHeight(0.75f),
            enter = fadeIn() + slideInVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)) { it },
            exit = fadeOut() + slideOutVertically { it },
        ) {
            PitstopPanel(
                recs = recs,
                all = ui.recommendations,
                itineraryIds = ui.itineraryIds,
                bottomInset = bottomInset,
                onClose = { listOpen = false },
                onToggle = { vm.toggleItinerary(it) },
                onOpenDetails = onOpenDetails,
            )
        }
    }

    val selected = recs.firstOrNull { it.candidate.id == selectedId }
    if (selected != null) {
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val inItinerary = selected.candidate.id in ui.itineraryIds
        ModalBottomSheet(
            onDismissRequest = { selectedId = null },
            sheetState = sheet,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            containerColor = PitstopColor.Background,
        ) {
            Column(
                Modifier
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp)
                    .animateContentSize(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CategoryBadge(selected.candidate.category)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(selected.candidate.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PitstopColor.Navy)
                        Text(selected.candidate.category.label, color = PitstopColor.Navy.copy(alpha = 0.7f))
                    }
                }
                DetourPills(selected)
                Text(selected.explanation, style = MaterialTheme.typography.bodyMedium, color = PitstopColor.Navy)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DimButton(
                        onClick = { vm.toggleItinerary(selected) },
                        colors = ButtonDefaults.buttonColors(containerColor = PitstopColor.Blue, contentColor = Color.White),
                    ) {
                        AnimatedContent(inItinerary, transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.9f)) togetherWith fadeOut() }, label = "itineraryToggle") { added ->
                            Text(if (added) "Remove from itinerary" else "Add to itinerary")
                        }
                    }
                    DimOutlinedButton(
                        onClick = { val id = selected.candidate.id; selectedId = null; onOpenDetails(id) },
                        border = BorderStroke(1.dp, PitstopColor.Blue),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PitstopColor.Blue),
                    ) {
                        Text("Details")
                    }
                }
            }
        }
    }
}

@Composable
private fun TripHeader(
    origin: String,
    destination: String,
    route: Route?,
    plan: PlanState,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    val running = plan as? PlanState.Running
    Column(
        modifier
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(PitstopColor.Blue, PitstopColor.Sky)))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "$origin > $destination",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (route != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatChip(Format.distance(route.distanceMeters), "Total distance", Modifier.weight(1f))
                StatChip(Format.duration(route.durationSeconds), "Total time", Modifier.weight(1f))
            }
        }
        if (running != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Color.White)
                Spacer(Modifier.width(6.dp))
                Text(running.stage.label, color = Color.White, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun StatChip(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.55f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = PitstopColor.Navy,
            maxLines = 1,
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = PitstopColor.Navy)
    }
}

/**
 * Portrait: one horizontal row that scrolls to the screen edges.
 * Landscape: one vertical column, so the filters stack as a list (scrolls if there are many).
 */
@Composable
private fun FilterRow(
    categories: Collection<PitstopCategory>,
    visible: Collection<PitstopCategory>,
    onToggle: (PitstopCategory) -> Unit,
    vertical: Boolean,
) {
    if (vertical) {
        Column(
            Modifier
                .widthIn(max = OverlayMaxWidth)
                .heightIn(max = 260.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            categories.forEach { c -> FilterPill(c, selected = c in visible, onClick = { onToggle(c) }) }
        }
    } else {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Spacer(Modifier.width(16.dp))
            categories.forEach { c -> FilterPill(c, selected = c in visible, onClick = { onToggle(c) }) }
            Spacer(Modifier.width(16.dp))
        }
    }
}

@Composable
private fun FilterPill(category: PitstopCategory, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier
            .clip(shape)
            .background(if (selected) PitstopColor.Blue else Color.White)
            .then(if (selected) Modifier else Modifier.border(1.dp, PitstopColor.Navy.copy(alpha = 0.5f), shape))
            .pressableSelectable(selected = selected, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(if (selected) category.whiteIconRes() else category.iconRes()),
            contentDescription = null,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            category.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) Color.White else PitstopColor.Navy,
        )
    }
}

/** Small notice for landscape: compact, top-right, with an optional action. */
@Composable
private fun CompactNotice(message: String, isError: Boolean, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .widthIn(max = 260.dp)
            .clip(shape)
            .background(if (isError) Color(0xFFF8D7DA) else PitstopColor.Ice)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            message,
            style = MaterialTheme.typography.labelMedium,
            color = PitstopColor.Navy,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                actionLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = PitstopColor.Blue,
                modifier = Modifier.pressable(onClick = onAction),
            )
        }
    }
}

@Composable
private fun GradientPill(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.horizontalGradient(listOf(PitstopColor.Blue, PitstopColor.Sky)))
            .pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PitstopPanel(
    recs: List<Recommendation>,
    all: List<Recommendation>,
    itineraryIds: Collection<String>,
    bottomInset: Dp,
    onClose: () -> Unit,
    onToggle: (Recommendation) -> Unit,
    onOpenDetails: (String) -> Unit,
) {
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    // The white navbar glass starts 28dp above bottomInset (see PitstopBottomBar).
    // The rows fade out exactly at that edge, so nothing is cut off by the bar.
    val glassTop = (bottomInset - 28.dp).coerceAtLeast(0.dp)
    Column(
        Modifier
            .fillMaxSize()
            .shadow(12.dp, shape)
            .clip(shape)
            .background(PitstopColor.Background)
            .padding(start = 16.dp, end = 16.dp, top = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        GradientPill(text = "Back to map", modifier = Modifier.fillMaxWidth(0.8f), onClick = onClose)
        LazyColumn(
            Modifier
                .fillMaxSize()
                .then(if (bottomInset > 0.dp) Modifier.fadeAboveBottom(clearBelow = glassTop, fadeLength = 40.dp) else Modifier),
            // The last row stops just above the fade, so it can be read fully when scrolled to the end.
            contentPadding = PaddingValues(bottom = bottomInset + 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(recs, key = { _, r -> r.candidate.id }) { _, rec ->
                PitstopRow(
                    rank = all.indexOf(rec) + 1,
                    rec = rec,
                    inItinerary = rec.candidate.id in itineraryIds,
                    onToggle = { onToggle(rec) },
                    onOpen = { onOpenDetails(rec.candidate.id) },
                )
            }
        }
    }
}

/**
 * Fades content out between [clearBelow] + [fadeLength] and [clearBelow], both measured from the bottom.
 * Above the fade the content stays fully visible; below it, nothing is drawn.
 */
private fun Modifier.fadeAboveBottom(clearBelow: Dp, fadeLength: Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val end = size.height - clearBelow.toPx()   // fully transparent at this line
        val start = end - fadeLength.toPx()          // fully opaque above this line
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Black, Color.Transparent),
                startY = start,
                endY = end,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

@Composable
private fun PitstopRow(rank: Int, rec: Recommendation, inItinerary: Boolean, onToggle: () -> Unit, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White)
            .border(1.dp, PitstopColor.Navy.copy(alpha = 0.4f), shape)
            .pressable(onClick = onOpen)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "$rank",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = PitstopColor.Navy,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(28.dp),
        )
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(
                rec.candidate.displayName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = PitstopColor.Navy,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${rec.candidate.category.label} · +${Format.extraDuration(rec.metrics.extraDurationSeconds)}",
                style = MaterialTheme.typography.bodySmall,
                color = PitstopColor.Navy.copy(alpha = 0.7f),
            )
        }
        Text(
            "${(rec.score.total * 100).roundToInt()}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = PitstopColor.Blue,
        )
        Spacer(Modifier.width(4.dp))
        DimIconButton(onClick = onToggle) {
            Icon(
                if (inItinerary) Icons.Filled.Check else Icons.Filled.Add,
                contentDescription = if (inItinerary) "In itinerary" else "Add to itinerary",
                tint = if (inItinerary) PitstopColor.Navy else PitstopColor.Blue,
            )
        }
    }
}

@Composable
fun DetourPills(rec: Recommendation) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DetourPill("extra distance", Format.extraDistance(rec.metrics.extraDistanceMeters), emphasize = true)
        DetourPill("extra time", Format.extraDuration(rec.metrics.extraDurationSeconds), emphasize = true)
        DetourPill("from route", Format.distance(rec.metrics.distanceToRouteMeters))
        DetourPill("into trip", Format.percent(rec.metrics.routeFraction))
    }
}

@Composable
private fun DetourPill(label: String, value: String, emphasize: Boolean = false) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .clip(shape)
            .background(if (emphasize) PitstopColor.Sky else PitstopColor.Ice.copy(alpha = 0.6f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = PitstopColor.Navy,
            maxLines = 1,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = PitstopColor.Navy.copy(alpha = 0.8f),
            maxLines = 1,
        )
    }
}