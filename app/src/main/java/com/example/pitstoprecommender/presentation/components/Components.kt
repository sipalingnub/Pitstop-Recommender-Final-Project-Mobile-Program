package com.example.pitstoprecommender.presentation.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Attractions
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.LocalConvenienceStore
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.example.pitstoprecommender.domain.model.GeoPoint
import com.example.pitstoprecommender.domain.model.PitstopCategory
import com.example.pitstoprecommender.domain.model.TravelMode
import com.example.pitstoprecommender.presentation.theme.PaisleyAccent
import com.example.pitstoprecommender.presentation.theme.PaisleyLines
import com.example.pitstoprecommender.presentation.theme.PaisleyShadow
import com.example.pitstoprecommender.presentation.theme.PaisleyYellow
import java.util.Locale

val PitstopCategory.icon: ImageVector
    get() = when (this) {
        PitstopCategory.REST -> Icons.Filled.Weekend
        PitstopCategory.FOOD -> Icons.Filled.Restaurant
        PitstopCategory.SCENIC -> Icons.Filled.Landscape
        PitstopCategory.PHOTO -> Icons.Filled.PhotoCamera
        PitstopCategory.ATTRACTION -> Icons.Filled.Attractions
        PitstopCategory.FACILITY -> Icons.Filled.LocalGasStation
        PitstopCategory.MINIMARKET -> Icons.Filled.LocalConvenienceStore
    }

val PitstopCategory.color: Color get() = Color(colorHex.toColorInt())

/** Widest a text/form column gets; wider screens (landscape, tablets) centre it instead of stretching. */
val ReadableWidth = 640.dp

/** Full width, but the content is capped at [ReadableWidth] and centred. */
fun Modifier.readableWidth(): Modifier =
    fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = ReadableWidth)

@Composable
fun isLandscape(): Boolean = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

@Composable
fun CategoryChip(category: PitstopCategory, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val container by animateColorAsState(if (selected) category.color else MaterialTheme.colorScheme.surface, spring(stiffness = Spring.StiffnessMediumLow), label = "chipContainer")
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(category.label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
        leadingIcon = { Icon(category.icon, contentDescription = null, tint = if (selected) PaisleyLines else category.color, modifier = Modifier.size(18.dp)) },
        shape = RoundedCornerShape(16.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = container,
            selectedContainerColor = container,
            labelColor = MaterialTheme.colorScheme.onSurface,
            selectedLabelColor = PaisleyLines,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true, selected = selected,
            borderColor = PaisleyShadow.copy(alpha = 0.55f), selectedBorderColor = PaisleyShadow,
            borderWidth = 1.5.dp, selectedBorderWidth = 2.dp,
        ),
        elevation = FilterChipDefaults.filterChipElevation(elevation = 1.dp),
        modifier = modifier,
    )
}

@Composable
fun CategoryBadge(category: PitstopCategory) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .shadow(4.dp, CircleShape, ambientColor = PaisleyShadow, spotColor = PaisleyShadow)
            .clip(CircleShape)
            .background(category.color)
            .border(2.dp, PaisleyLines, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Icon(category.icon, contentDescription = category.label, tint = PaisleyLines, modifier = Modifier.size(20.dp)) }
}

@Composable
fun MetricPill(label: String, value: String, modifier: Modifier = Modifier, emphasize: Boolean = false) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (emphasize) PaisleyYellow else MaterialTheme.colorScheme.surfaceVariant)
            .border(1.5.dp, if (emphasize) PaisleyShadow else PaisleyShadow.copy(alpha = 0.35f), shape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        AnimatedContent(value, transitionSpec = { (fadeIn() + slideInVertically { it / 2 }) togetherWith fadeOut() }, label = "metric") { v ->
            Text(v, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = if (emphasize) Color(0xFF3A2E00) else MaterialTheme.colorScheme.onSurface)
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = if (emphasize) PaisleyShadow else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Card with the manga "pop" look: 16dp corners, a bold ink outline and a coloured drop shadow.
 * Content size changes animate with a spring.
 */
@Composable
fun PopCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val m = modifier
        .shadow(8.dp, shape, ambientColor = PaisleyAccent, spotColor = PaisleyShadow)
        .animateContentSize(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow))
    val colors = CardDefaults.cardColors(containerColor = containerColor)
    val border = BorderStroke(2.dp, PaisleyShadow)
    if (onClick != null) Card(onClick = onClick, modifier = m, shape = shape, colors = colors, border = border, content = content)
    else Card(modifier = m, shape = shape, colors = colors, border = border, content = content)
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
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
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
