package com.example.pitstoprecommender.presentation.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Attractions
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Weekend
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.example.pitstoprecommender.domain.model.GeoPoint
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.TravelMode
import java.util.Locale

val PitstopCategory.icon: ImageVector
    get() = when (this) {
        PitstopCategory.REST -> Icons.Filled.Weekend
        PitstopCategory.FOOD -> Icons.Filled.Restaurant
        PitstopCategory.SCENIC -> Icons.Filled.Landscape
        PitstopCategory.PHOTO -> Icons.Filled.PhotoCamera
        PitstopCategory.ATTRACTION -> Icons.Filled.Attractions
        PitstopCategory.FACILITY -> Icons.Filled.LocalGasStation
    }

val PitstopCategory.color: Color get() = Color(colorHex.toColorInt())

@Composable
fun CategoryChip(category: PitstopCategory, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(category.label) },
        leadingIcon = { Icon(category.icon, contentDescription = null, tint = if (selected) Color.White else category.color, modifier = Modifier.size(18.dp)) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = category.color,
            selectedLabelColor = Color.White,
        ),
        modifier = modifier,
    )
}

@Composable
fun CategoryBadge(category: PitstopCategory) {
    Box(
        modifier = Modifier.size(36.dp).clip(CircleShape).background(category.color),
        contentAlignment = Alignment.Center,
    ) { Icon(category.icon, contentDescription = category.label, tint = Color.White, modifier = Modifier.size(20.dp)) }
}

@Composable
fun MetricPill(label: String, value: String, modifier: Modifier = Modifier, emphasize: Boolean = false) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (emphasize) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun MessageCard(
    message: String,
    modifier: Modifier = Modifier,
    isError: Boolean = true,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        ),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.ErrorOutline, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (actionLabel != null && onAction != null) TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = modifier.padding(vertical = 4.dp))
}

val HorizontalGap = Arrangement.spacedBy(8.dp)

/** External navigation helpers. No navigation is done inside the app itself (by design). */
object ExternalNav {
    private fun googleMode(mode: TravelMode) = when (mode) {
        TravelMode.CAR -> "driving"; TravelMode.BIKE -> "bicycling"; TravelMode.FOOT -> "walking"
    }

    private fun ll(p: GeoPoint) = String.format(Locale.US, "%.6f,%.6f", p.lat, p.lon)

    /** Opens any installed map app at the stop (geo: URI), falling back to Google Maps on the web. */
    fun navigateTo(context: Context, point: GeoPoint, name: String, mode: TravelMode = TravelMode.CAR) {
        val geo = Uri.parse("geo:${ll(point)}?q=${ll(point)}(${Uri.encode(name)})")
        val web = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${ll(point)}&travelmode=${googleMode(mode)}")
        open(context, geo) || open(context, web) || toast(context)
    }

    /** Opens the whole itinerary (origin → stops → destination) as a multi-stop route. */
    fun openItinerary(context: Context, origin: GeoPoint, destination: GeoPoint, stops: List<GeoPoint>, mode: TravelMode) {
        val wp = if (stops.isEmpty()) "" else "&waypoints=" + Uri.encode(stops.joinToString("|") { ll(it) })
        val uri = Uri.parse("https://www.google.com/maps/dir/?api=1&origin=${ll(origin)}&destination=${ll(destination)}$wp&travelmode=${googleMode(mode)}")
        open(context, uri) || toast(context)
    }

    private fun open(context: Context, uri: Uri): Boolean = try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (e: ActivityNotFoundException) { false }

    private fun toast(context: Context): Boolean {
        Toast.makeText(context, "No map or browser app found to open navigation.", Toast.LENGTH_LONG).show(); return false
    }
}
