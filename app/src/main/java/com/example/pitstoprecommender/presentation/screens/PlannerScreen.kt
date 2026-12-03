package com.example.pitstoprecommender.presentation.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TripOrigin
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.TravelMode
import com.example.pitstoprecommender.presentation.components.CategoryChip
import com.example.pitstoprecommender.presentation.components.MessageCard
import com.example.pitstoprecommender.presentation.components.PopCard
import com.example.pitstoprecommender.presentation.components.SectionTitle
import com.example.pitstoprecommender.presentation.viewmodel.AppViewModels
import com.example.pitstoprecommender.presentation.viewmodel.FieldState
import com.example.pitstoprecommender.presentation.viewmodel.LocationField
import com.example.pitstoprecommender.presentation.viewmodel.LocationIssue
import com.example.pitstoprecommender.presentation.viewmodel.PlannerViewModel
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlannerScreen(onPlanned: () -> Unit, vm: PlannerViewModel = viewModel(factory = AppViewModels.planner)) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val focus = LocalFocusManager.current

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) vm.useCurrentLocation() else vm.onPermissionDenied()
    }
    val requestLocation = {
        if (vm.hasLocationPermission()) vm.useCurrentLocation()
        else permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Plan a trip") })
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LocationInput(
                label = "Origin", icon = Icons.Filled.TripOrigin, state = ui.origin,
                onQuery = { vm.onQueryChange(LocationField.ORIGIN, it) },
                onSearch = { focus.clearFocus(); vm.search(LocationField.ORIGIN) },
                onPick = { focus.clearFocus(); vm.select(LocationField.ORIGIN, it) }, // also hides the keyboard
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = requestLocation, enabled = !ui.locating) {
                    if (ui.locating) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Filled.MyLocation, null, Modifier.size(18.dp))
                    Text(if (ui.locating) "  Getting GPS fix…" else "  Use current location")
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = vm::swap) { Icon(Icons.Filled.SwapVert, contentDescription = "Swap origin and destination") }
            }
            ui.locationIssue?.let { issue ->
                when (issue) {
                    LocationIssue.PERMISSION_DENIED -> MessageCard(
                        "Location permission denied. Search for your origin by name instead, or allow location in app settings.",
                        actionLabel = "Settings",
                        onAction = { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) },
                    )
                    LocationIssue.SERVICES_DISABLED -> MessageCard(
                        "Location services are turned off. Turn them on, or type your origin.",
                        actionLabel = "Turn on",
                        onAction = { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
                    )
                    LocationIssue.UNAVAILABLE -> MessageCard(
                        "Couldn't get a GPS fix. Move to an open area and retry, or type your origin.",
                        actionLabel = "Retry", onAction = requestLocation,
                    )
                }
            }
            LocationInput(
                label = "Destination", icon = Icons.Filled.Flag, state = ui.destination,
                onQuery = { vm.onQueryChange(LocationField.DESTINATION, it) },
                onSearch = { focus.clearFocus(); vm.search(LocationField.DESTINATION) },
                onPick = { focus.clearFocus(); vm.select(LocationField.DESTINATION, it) }, // also hides the keyboard
            )

            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            SectionTitle("Travel mode")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                TravelMode.entries.forEachIndexed { i, mode ->
                    SegmentedButton(
                        selected = ui.mode == mode, onClick = { vm.setMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(i, TravelMode.entries.size),
                    ) { Text(mode.label) }
                }
            }

            SectionTitle("Pitstop categories")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PitstopCategory.entries.forEach { c -> CategoryChip(c, c in ui.categories, onClick = { vm.toggleCategory(c) }) }
            }

            LimitSlider(
                value = ui.maxKm.toFloat(), valueRange = 0.5f..30f,
                snap = { (it * 2).roundToInt() / 2f },
                title = { "Maximum extra distance: ${String.format(Locale.US, "%.1f", it)} km" },
                onCommit = { vm.setMaxKm(it.toDouble()) },
            )
            LimitSlider(
                value = ui.maxMin.toFloat(), valueRange = 2f..90f,
                snap = { it.roundToInt().toFloat() },
                title = { "Maximum extra time: ${it.roundToInt()} min" },
                onCommit = { vm.setMaxMin(it.roundToInt()) },
            )

            ui.validationError?.let { MessageCard(it) }
            Button(
                onClick = { focus.clearFocus(); if (vm.planTrip()) onPlanned() },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Plan trip & find pitstops", fontWeight = FontWeight.SemiBold) }
            Text(
                "Search: © OpenStreetMap contributors via Nominatim. Routes: OSRM.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * A slider whose drag state lives here, not in the ViewModel: while dragging, only this small
 * composable recomposes (title + slider) instead of the whole Planner screen, so the thumb follows
 * the finger at full frame rate. The value is committed to the ViewModel when the drag ends (and
 * on taps, which also end with onValueChangeFinished).
 */
@Composable
private fun LimitSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    snap: (Float) -> Float,
    title: (Float) -> String,
    onCommit: (Float) -> Unit,
) {
    var local by remember(value) { mutableFloatStateOf(value) }
    val commit by rememberUpdatedState(onCommit)
    Column {
        SectionTitle(title(local))
        Slider(
            value = local,
            onValueChange = { local = snap(it) },
            onValueChangeFinished = { commit(local) },
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.secondary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
        )
    }
}

@Composable
private fun LocationInput(
    label: String,
    icon: ImageVector,
    state: FieldState,
    onQuery: (String) -> Unit,
    onSearch: () -> Unit,
    onPick: (com.example.pitstoprecommender.domain.model.NamedLocation) -> Unit,
) {
    Column {
        OutlinedTextField(
            value = state.query,
            onValueChange = onQuery,
            label = { Text(label) },
            leadingIcon = { Icon(icon, null) },
            trailingIcon = {
                if (state.searching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else IconButton(onClick = onSearch) { Icon(Icons.Filled.Search, contentDescription = "Search $label") }
            },
            supportingText = {
                when {
                    state.error != null -> Text(state.error, color = MaterialTheme.colorScheme.error)
                    state.selected != null -> Text("✓ " + state.selected.detail.ifBlank { String.format(Locale.US, "%.5f, %.5f", state.selected.point.lat, state.selected.point.lon) }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    else -> Text("Type a place name and press search")
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier = Modifier.fillMaxWidth(),
        )
        AnimatedVisibility(
            state.results.isNotEmpty(),
            enter = fadeIn() + expandVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)),
            exit = fadeOut() + shrinkVertically(),
        ) {
            PopCard(Modifier.fillMaxWidth()) {
                state.results.forEach { r ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(r) }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Place, null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.padding(start = 10.dp)) {
                            Text(r.name, fontWeight = FontWeight.SemiBold)
                            Text(r.detail, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
