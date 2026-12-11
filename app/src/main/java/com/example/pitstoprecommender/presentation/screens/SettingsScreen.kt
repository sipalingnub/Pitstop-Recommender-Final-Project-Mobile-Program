package com.example.pitstoprecommender.presentation.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pitstoprecommender.BuildConfig
import com.example.pitstoprecommender.R
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.TravelMode
import com.example.pitstoprecommender.presentation.components.readableWidth
import com.example.pitstoprecommender.presentation.components.iconRes
import com.example.pitstoprecommender.presentation.components.pressable
import com.example.pitstoprecommender.presentation.components.pressableSelectable
import com.example.pitstoprecommender.presentation.theme.PitstopColor
import com.example.pitstoprecommender.presentation.viewmodel.AppViewModels
import com.example.pitstoprecommender.presentation.viewmodel.SettingsViewModel

@Composable
fun SettingsScreen(vm: SettingsViewModel = viewModel(factory = AppViewModels.settings)) {
    val prefs by vm.preferences.collectAsStateWithLifecycle()
    val p = prefs ?: return

    Column(
        Modifier
            .fillMaxSize()
            .background(PitstopColor.Background)
            .verticalScroll(rememberScrollState())
            .readableWidth()
            .padding(start = 24.dp, end = 24.dp, top = 48.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = PitstopColor.Navy)
        Spacer(Modifier.height(8.dp))

        SectionTitle("Plan")
        Text("Default Travel", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = PitstopColor.Navy)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TravelMode.entries.forEach { mode ->
                SettingsTile(
                    selected = p.travelMode == mode,
                    iconRes = mode.iconRes(),
                    label = mode.label,
                    iconSize = 48.dp,
                    onClick = { vm.setMode(mode) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Text("Default pitstop categories", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = PitstopColor.Navy)
        PitstopCategory.entries.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { c ->
                    SettingsTile(
                        selected = c in p.preferredCategories,
                        iconRes = c.iconRes(),
                        label = c.label,
                        iconSize = 44.dp,
                        onClick = { vm.toggleCategory(c) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }

        Spacer(Modifier.height(16.dp))
        SectionTitle("About")
        Text(
            "Pitstop Recommender ${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = PitstopColor.Navy,
        )
        Text(
            "Map © OpenFreeMap · © OpenMapTiles. Map data and places © OpenStreetMap contributors (ODbL). Routing: OSRM. Search: Nominatim.",
            style = MaterialTheme.typography.bodySmall,
            color = PitstopColor.Navy.copy(alpha = 0.7f),
        )
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PitstopColor.Navy)
}

/** Label on the left, then the two options with the toggle between them. The right option is active when checked. */
@Composable
private fun ToggleRow(label: String, leftText: String, rightText: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = PitstopColor.Navy, modifier = Modifier.weight(1f))
        Text(
            leftText,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (checked) FontWeight.Normal else FontWeight.Bold,
            color = PitstopColor.Navy,
            modifier = Modifier.pressable { onCheckedChange(false) },
        )
        Spacer(Modifier.width(12.dp))
        PitstopToggle(checked = checked, onCheckedChange = onCheckedChange)
        Spacer(Modifier.width(12.dp))
        Text(
            rightText,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (checked) FontWeight.Bold else FontWeight.Normal,
            color = PitstopColor.Navy,
            modifier = Modifier.pressable { onCheckedChange(true) },
        )
    }
}

@Composable
private fun PitstopToggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val knobX by animateDpAsState(targetValue = if (checked) 36.dp else 4.dp, label = "knob")
    val shape = RoundedCornerShape(20.dp)
    Box(
        Modifier
            .size(width = 72.dp, height = 40.dp)
            .clip(shape)
            .background(Color.White)
            .border(1.dp, PitstopColor.Navy.copy(alpha = 0.25f), shape)
            .pressable { onCheckedChange(!checked) },
    ) {
        Box(
            Modifier
                .offset(x = knobX, y = 4.dp)
                .size(32.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(PitstopColor.Sky, PitstopColor.Blue)), CircleShape),
        )
    }
}

@Composable
private fun SettingsTile(
    selected: Boolean,
    iconRes: Int,
    label: String,
    iconSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .clip(shape)
            .background(Color.White)
            .border(2.dp, if (selected) PitstopColor.Blue else Color.Transparent, shape)
            .pressableSelectable(selected = selected, onClick = onClick)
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

private fun TravelMode.iconRes(): Int = when (this) {
    TravelMode.CAR -> R.drawable.ic_mode_car
    TravelMode.BIKE -> R.drawable.ic_mode_bicycle
    TravelMode.FOOT -> R.drawable.ic_mode_walking
}
