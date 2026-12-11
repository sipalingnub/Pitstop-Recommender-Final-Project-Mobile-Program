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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TripOrigin
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pitstoprecommender.R
import com.example.pitstoprecommender.core.map.LocationPickerMap
import com.example.pitstoprecommender.domain.model.GeoPoint
import com.example.pitstoprecommender.domain.model.NamedLocation
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.TravelMode
import com.example.pitstoprecommender.presentation.components.DimIconButton
import com.example.pitstoprecommender.presentation.components.LocalHazeState
import com.example.pitstoprecommender.presentation.components.MessageCard
import com.example.pitstoprecommender.presentation.components.PitstopSlider
import com.example.pitstoprecommender.presentation.components.PopCard
import com.example.pitstoprecommender.presentation.components.iconRes
import com.example.pitstoprecommender.presentation.components.pressable
import com.example.pitstoprecommender.presentation.components.readableWidth
import com.example.pitstoprecommender.presentation.theme.PitstopColor
import com.example.pitstoprecommender.presentation.viewmodel.AppViewModels
import com.example.pitstoprecommender.presentation.viewmodel.FieldState
import com.example.pitstoprecommender.presentation.viewmodel.LocationField
import com.example.pitstoprecommender.presentation.viewmodel.LocationIssue
import com.example.pitstoprecommender.presentation.viewmodel.PlannerViewModel
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlannerScreen(onPlanned: () -> Unit, vm: PlannerViewModel = viewModel(factory = AppViewModels.planner)) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val hazeState = remember { HazeState() }
    var pickingField by remember { mutableStateOf<LocationField?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) vm.useCurrentLocation() else vm.onPermissionDenied()
    }
    val requestLocation = {
        if (vm.hasLocationPermission()) vm.useCurrentLocation()
        else permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    Box(Modifier.fillMaxSize()) {
        // Source layer: the glass thumbs blur whatever is drawn here.
        Box(Modifier.fillMaxSize().hazeSource(hazeState).background(PitstopColor.Background)) {

        }

        // Everything below can read the HazeState, so PitstopSlider's thumb can blur it.
        CompositionLocalProvider(LocalHazeState provides hazeState) {
            Column(Modifier.fillMaxSize()) {
                TopAppBar(
                    title = { Text("Plan a Trip", fontWeight = FontWeight.Bold) },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = PitstopColor.Background,
                        titleContentColor = PitstopColor.Navy,
                    ),
                )
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).readableWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    LocationInput(
                        label = "Origin", icon = Icons.Filled.TripOrigin, state = ui.origin,
                        onQuery = { vm.onQueryChange(LocationField.ORIGIN, it) },
                        onSearch = { focus.clearFocus(); vm.search(LocationField.ORIGIN) },
                        onPick = { focus.clearFocus(); vm.select(LocationField.ORIGIN, it) },
                        onPickOnMap = { focus.clearFocus(); pickingField = LocationField.ORIGIN },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = requestLocation,
                            enabled = !ui.locating,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PitstopColor.Blue),
                        ) {
                            if (ui.locating) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Filled.MyLocation, null, Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(if (ui.locating) "Getting GPS fix…" else "Use current location")
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = vm::swap) {
                            Icon(Icons.Filled.SwapVert, contentDescription = "Swap origin and destination", tint = PitstopColor.Blue)
                        }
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
                        onPick = { focus.clearFocus(); vm.select(LocationField.DESTINATION, it) },
                        onPickOnMap = { focus.clearFocus(); pickingField = LocationField.DESTINATION },
                    )

                    SectionHeader("Travel Mode")
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TravelMode.entries.forEach { mode ->
                            SelectableTile(
                                selected = ui.mode == mode,
                                iconRes = mode.iconRes(),
                                label = mode.label,
                                onClick = { vm.setMode(mode) },
                                iconSize = 48.dp,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    SectionHeader("Pitstop Categories", "You can use more than 1")
                    PitstopCategory.entries.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { c ->
                                SelectableTile(
                                    selected = c in ui.categories,
                                    iconRes = c.iconRes(),
                                    label = c.label,
                                    onClick = { vm.toggleCategory(c) },
                                    iconSize = 44.dp,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }

                    SectionHeader("Maximum Extra Distances")
                    LimitSlider(
                        title = "Maximum extra distance",
                        value = ui.maxKm.toFloat(),
                        valueRange = 0.5f..30f,
                        snap = { (it * 2).roundToInt() / 2f },
                        format = { "${String.format(Locale.US, "%.1f", it)} km" },
                        onCommit = { vm.setMaxKm(it.toDouble()) },
                    )
                    LimitSlider(
                        title = "Maximum extra time",
                        value = ui.maxMin.toFloat(),
                        valueRange = 2f..90f,
                        snap = { it.roundToInt().toFloat() },
                        format = { "${it.roundToInt()} min" },
                        onCommit = { vm.setMaxMin(it.roundToInt()) },
                    )

                    ui.validationError?.let { MessageCard(it) }
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(Brush.horizontalGradient(listOf(PitstopColor.Blue, PitstopColor.Sky)))
                            .clickable { focus.clearFocus(); if (vm.planTrip()) onPlanned() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Plan trip & find pitstops", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "Search: © OpenStreetMap contributors via Nominatim. Routes: OSRM.",
                        style = MaterialTheme.typography.labelSmall, color = PitstopColor.Navy.copy(alpha = 0.6f),
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }
        }

        // Map picker: covers the whole screen while a point is being chosen.
        pickingField?.let { field ->
            val isOrigin = field == LocationField.ORIGIN
            LocationPickerOverlay(
                title = if (isOrigin) "Pilih titik asal" else "Pilih titik tujuan",
                start = (if (isOrigin) ui.origin else ui.destination).selected?.point,
                onConfirm = { point ->
                    pickingField = null
                    vm.pickOnMap(field, point)
                },
                onCancel = { pickingField = null },
            )
        }
    }
}

@Composable
private fun LocationPickerOverlay(
    title: String,
    start: GeoPoint?,
    onConfirm: (GeoPoint) -> Unit,
    onCancel: () -> Unit,
) {
    var center by remember { mutableStateOf(start) }
    Box(Modifier.fillMaxSize()) {
        LocationPickerMap(
            start = start,
            onCenterChanged = { center = it },
            modifier = Modifier.fillMaxSize(),
        )

        // Fixed pin at the centre of the screen. The picked point is wherever the map centre is.
        Icon(
            Icons.Filled.Place,
            contentDescription = null,
            tint = PitstopColor.Blue,
            modifier = Modifier.align(Alignment.Center).size(44.dp).offset(y = (-22).dp),
        )

        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .background(PitstopColor.Background.copy(alpha = 0.92f), RoundedCornerShape(16.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DimIconButton(onClick = onCancel) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Batal", tint = PitstopColor.Navy)
            }
            Spacer(Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = PitstopColor.Navy)
        }

        val picked = center
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 32.dp)
                .fillMaxWidth(0.8f)
                .height(52.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(Brush.horizontalGradient(listOf(PitstopColor.Blue, PitstopColor.Sky)))
                .pressable(enabled = picked != null) { picked?.let(onConfirm) },
            contentAlignment = Alignment.Center,
        ) {
            Text("Pilih titik ini", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String? = null) {
    Column(Modifier.padding(top = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PitstopColor.Navy)
        subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = PitstopColor.Navy.copy(alpha = 0.7f)) }
    }
}

@Composable
private fun SelectableTile(
    selected: Boolean,
    iconRes: Int,
    label: String,
    onClick: () -> Unit,
    iconSize: Dp,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .clip(shape)
            .background(Color.White)
            .border(2.dp, if (selected) PitstopColor.Blue else Color.Transparent, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Image(painter = painterResource(iconRes), contentDescription = null, modifier = Modifier.size(iconSize))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = PitstopColor.Navy,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Drag state lives here, not in the ViewModel: while dragging, only this composable recomposes,
 * so the thumb follows the finger smoothly. The value is committed when the drag ends.
 */
@Composable
private fun LimitSlider(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    snap: (Float) -> Float,
    format: (Float) -> String,
    onCommit: (Float) -> Unit,
) {
    var local by remember(value) { mutableFloatStateOf(value) }
    val commit by rememberUpdatedState(onCommit)
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = PitstopColor.Navy, modifier = Modifier.weight(1f))
            Text(format(local), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = PitstopColor.Navy)
        }
        PitstopSlider(
            value = local,
            onChange = { local = snap(it) },
            range = valueRange,
            onValueChangeFinished = { commit(local) },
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
    onPick: (NamedLocation) -> Unit,
    onPickOnMap: () -> Unit,
) {
    Column {
        OutlinedTextField(
            value = state.query,
            onValueChange = onQuery,
            label = { Text(label) },
            leadingIcon = { Icon(icon, null, tint = PitstopColor.Blue) },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onPickOnMap) {
                        Icon(Icons.Filled.Map, contentDescription = "Pick $label on map", tint = PitstopColor.Blue)
                    }
                    if (state.searching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = PitstopColor.Blue)
                    else IconButton(onClick = onSearch) {
                        Icon(Icons.Filled.Search, contentDescription = "Search $label", tint = PitstopColor.Blue)
                    }
                }
            },
            supportingText = {
                when {
                    state.error != null -> Text(state.error, color = MaterialTheme.colorScheme.error)
                    state.selected != null -> Text(
                        "✓ " + state.selected.detail.ifBlank { String.format(Locale.US, "%.5f, %.5f", state.selected.point.lat, state.selected.point.lon) },
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    else -> Text("Type a place name, or pick it on the map")
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White,
                focusedBorderColor = PitstopColor.Blue,
                unfocusedBorderColor = PitstopColor.Ice,
                focusedLabelColor = PitstopColor.Blue,
                unfocusedLabelColor = PitstopColor.Navy.copy(alpha = 0.7f),
                cursorColor = PitstopColor.Blue,
            ),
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
                        Icon(Icons.Filled.Place, null, tint = PitstopColor.Blue)
                        Column(Modifier.padding(start = 10.dp)) {
                            Text(r.name, fontWeight = FontWeight.SemiBold, color = PitstopColor.Navy)
                            Text(r.detail, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

private fun TravelMode.iconRes(): Int = when (this) {
    TravelMode.CAR -> R.drawable.ic_mode_car
    TravelMode.BIKE -> R.drawable.ic_mode_bicycle
    TravelMode.FOOT -> R.drawable.ic_mode_walking
}