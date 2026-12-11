package com.example.pitstoprecommender.core.map

import android.graphics.RectF
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.pitstoprecommender.domain.model.GeoPoint
import com.example.pitstoprecommender.presentation.theme.PAISLEY_ACCENT_HEX
import com.example.pitstoprecommender.presentation.theme.PAISLEY_BLUE_HEX
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

enum class MarkerKind { ORIGIN, DESTINATION, POI, STOP, USER }

data class MapMarker(
    val id: String,
    val point: GeoPoint,
    val kind: MarkerKind,
    val colorHex: String,
    val label: String? = null,
    val selected: Boolean = false,
)

/**
 * Interactive OpenStreetMap-based vector map (MapLibre Native + OpenFreeMap tiles).
 *
 * The route and markers are GeoJSON sources drawn with data-driven style layers (not bitmap
 * markers), so hundreds of points stay cheap and colours come from each feature's category.
 *
 * @param fitKey when it changes, the camera fits the route (or markers).
 * @param focus when non-null and changed, the camera eases to this point.
 * @param onMarkerClick called with the id of a tapped pitstop or endpoint marker.
 * @param onMapClick called with the coordinates of a tap on empty map (not on a pitstop).
 */
@Composable
fun PitstopMap(
    route: List<GeoPoint>,
    markers: List<MapMarker>,
    modifier: Modifier = Modifier,
    fitKey: Any? = null,
    focus: GeoPoint? = null,
    onMarkerClick: (String) -> Unit = {},
    onMapClick: (GeoPoint) -> Unit = {},
) {
    val context = LocalContext.current
    if (!remember { supportsMapRendering(context) }) {
        // MapLibre Native needs OpenGL ES 3.0; creating the MapView on an ES 2.0-only device
        // crashes natively (seen on the API 24 emulator image). Degrade instead of crashing:
        // the route summary and the pitstop list keep working without the map.
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant).padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                "Map display is not supported on this device (it needs OpenGL ES 3.0). Your route and pitstops are still listed below.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    PitstopMapImpl(route, markers, modifier, fitKey, focus, onMarkerClick, onMapClick)
}

/** True when the GPU reports OpenGL ES 3.0 or newer (MapLibre Native's minimum). */
fun supportsMapRendering(context: android.content.Context): Boolean {
    val am = context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager ?: return true
    return am.deviceConfigurationInfo.reqGlEsVersion >= 0x30000
}

@Composable
private fun PitstopMapImpl(
    route: List<GeoPoint>,
    markers: List<MapMarker>,
    modifier: Modifier,
    fitKey: Any?,
    focus: GeoPoint?,
    onMarkerClick: (String) -> Unit,
    onMapClick: (GeoPoint) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val density = LocalDensity.current
    val paddingPx = with(density) { 56.dp.roundToPx() }
    val clickHandler by rememberUpdatedState(onMarkerClick)
    val mapClickHandler by rememberUpdatedState(onMapClick)

    val mapView = remember { MapView(context).apply { onCreate(null) } }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }

    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        // Bring a freshly created view up to the current lifecycle state.
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onPause(); mapView.onStop(); mapView.onDestroy()
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { m ->
            map = m
            m.cameraPosition = CameraPosition.Builder().target(LatLng(-2.5, 118.0)).zoom(3.5).build()
            m.uiSettings.apply {
                // Google-Maps-style interaction: two-finger rotate, two-finger vertical drag to tilt (3D),
                // pinch to zoom, drag to pan; the compass appears once the map is rotated/tilted and
                // tapping it resets north-up.
                isRotateGesturesEnabled = true
                isTiltGesturesEnabled = true
                isZoomGesturesEnabled = true
                isScrollGesturesEnabled = true
                isCompassEnabled = true
                setCompassFadeFacingNorth(true)
            }
            m.setStyle(Style.Builder().fromUri(mapStyleUrl())) { s ->
                installLayers(s)
                style = s
            }
            m.addOnMapClickListener { latLng ->
                val p = m.projection.toScreenLocation(latLng)
                val r = 28f
                val hits = m.queryRenderedFeatures(RectF(p.x - r, p.y - r, p.x + r, p.y + r), LAYER_POI, LAYER_ENDPOINTS)
                val id = hits.firstNotNullOfOrNull { f -> f.getStringProperty("id")?.takeIf { f.getStringProperty("kind") in CLICKABLE } }
                if (id != null) {
                    clickHandler(id)
                } else {
                    mapClickHandler(GeoPoint(latLng.latitude, latLng.longitude))
                }
                true
            }
        }
    }

    // Data updates. Route and markers are pushed separately, and only when their content actually
    // changed since the last push to this style: selecting a marker no longer re-uploads a route of
    // thousands of points, and a recomposition with equal data does no map work at all. GeoJSON is
    // built off the main thread so a long route doesn't drop frames.
    val applied = remember { AppliedData() }
    LaunchedEffect(style, route) {
        val s = style ?: return@LaunchedEffect
        if (applied.style === s && applied.route == route) return@LaunchedEffect
        val fc = withContext(Dispatchers.Default) {
            if (route.size >= 2) FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(route.map { Point.fromLngLat(it.lon, it.lat) })))
            else FeatureCollection.fromFeatures(emptyList())
        }
        s.getSourceAs<GeoJsonSource>(SRC_ROUTE)?.setGeoJson(fc)
        applied.bind(s); applied.route = route
    }
    LaunchedEffect(style, markers) {
        val s = style ?: return@LaunchedEffect
        if (applied.style === s && applied.markers == markers) return@LaunchedEffect
        val fc = withContext(Dispatchers.Default) { FeatureCollection.fromFeatures(markers.map { it.toFeature() }) }
        s.getSourceAs<GeoJsonSource>(SRC_MARKERS)?.setGeoJson(fc)
        applied.bind(s); applied.markers = markers
    }

    // Camera fit.
    LaunchedEffect(style, fitKey) {
        val m = map ?: return@LaunchedEffect
        if (style == null) return@LaunchedEffect
        val pts = route.ifEmpty { markers.filter { it.kind != MarkerKind.USER }.map { it.point } }
        mapView.post { fitCamera(m, pts, paddingPx) }
    }

    LaunchedEffect(map, focus) {
        val m = map ?: return@LaunchedEffect
        val f = focus ?: return@LaunchedEffect
        val t = m.cameraPosition.target
        if (t != null && t.latitude == f.lat && t.longitude == f.lon) return@LaunchedEffect // already there
        m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(f.lat, f.lon), maxOf(m.cameraPosition.zoom, 14.0)), 600)
    }

    Box(modifier) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
        // Visible attribution in addition to MapLibre's (i) button — required by the tile/data licences.
        Text(
            "© OpenFreeMap © OpenMapTiles · Data © OpenStreetMap contributors",
            fontSize = 9.sp,
            color = Color.Black,
            modifier = Modifier.align(Alignment.BottomEnd).background(Color.White.copy(alpha = 0.75f)).padding(horizontal = 4.dp, vertical = 1.dp),
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

/** What was last pushed to the map's sources (reset when the style is replaced). */
private class AppliedData {
    var style: Style? = null
    var route: List<GeoPoint>? = null
    var markers: List<MapMarker>? = null
    fun bind(s: Style) { if (style !== s) { style = s; route = null; markers = null } }
}

private fun fitCamera(m: MapLibreMap, pts: List<GeoPoint>, paddingPx: Int) {
    val distinct = pts.distinct()
    try {
        when {
            distinct.size >= 2 -> {
                val bounds = LatLngBounds.Builder().includes(distinct.map { LatLng(it.lat, it.lon) }).build()
                m.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, paddingPx), 700)
            }
            distinct.size == 1 -> m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(distinct[0].lat, distinct[0].lon), 13.0), 700)
        }
    } catch (_: Exception) {
        // View not laid out yet or degenerate bounds: keep the current camera.
    }
}

private fun MapMarker.toFeature(): Feature = Feature.fromGeometry(Point.fromLngLat(point.lon, point.lat)).apply {
    addStringProperty("id", id)
    addStringProperty("kind", kind.name)
    addStringProperty("color", colorHex)
    addBooleanProperty("selected", selected)
    label?.let { addStringProperty("label", it) }
}

private fun installLayers(s: Style) {
    s.addSource(GeoJsonSource(SRC_ROUTE))
    s.addSource(GeoJsonSource(SRC_MARKERS))
    s.addLayer(
        LineLayer("route-casing", SRC_ROUTE).withProperties(
            PropertyFactory.lineColor("#FFFFFF"), PropertyFactory.lineWidth(9f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ),
    )
    s.addLayer(
        LineLayer("route-line", SRC_ROUTE).withProperties(
            PropertyFactory.lineColor(PAISLEY_ACCENT_HEX), PropertyFactory.lineWidth(6f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ),
    )
    val kind = Expression.get("kind")
    s.addLayer(
        CircleLayer(LAYER_POI, SRC_MARKERS).withProperties(
            PropertyFactory.circleColor(Expression.toColor(Expression.get("color"))),
            PropertyFactory.circleRadius(Expression.switchCase(Expression.get("selected"), Expression.literal(11f), Expression.literal(7f))),
            PropertyFactory.circleStrokeColor("#FFFFFF"),
            PropertyFactory.circleStrokeWidth(Expression.switchCase(Expression.get("selected"), Expression.literal(3.5f), Expression.literal(1.5f))),
        ).withFilter(Expression.eq(kind, Expression.literal(MarkerKind.POI.name))),
    )
    s.addLayer(
        CircleLayer(LAYER_USER, SRC_MARKERS).withProperties(
            PropertyFactory.circleColor(PAISLEY_BLUE_HEX), PropertyFactory.circleRadius(8f),
            PropertyFactory.circleStrokeColor("#FFFFFF"), PropertyFactory.circleStrokeWidth(3f),
        ).withFilter(Expression.eq(kind, Expression.literal(MarkerKind.USER.name))),
    )
    s.addLayer(
        CircleLayer(LAYER_ENDPOINTS, SRC_MARKERS).withProperties(
            PropertyFactory.circleColor(Expression.toColor(Expression.get("color"))),
            PropertyFactory.circleRadius(15f),
            PropertyFactory.circleStrokeColor("#FFFFFF"), PropertyFactory.circleStrokeWidth(3.5f),
        ).withFilter(Expression.any(
            Expression.eq(kind, Expression.literal(MarkerKind.ORIGIN.name)),
            Expression.eq(kind, Expression.literal(MarkerKind.DESTINATION.name)),
            Expression.eq(kind, Expression.literal(MarkerKind.STOP.name)),
        )),
    )
    s.addLayer(
        SymbolLayer("marker-labels", SRC_MARKERS).withProperties(
            PropertyFactory.textField(Expression.get("label")),
            PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
            PropertyFactory.textSize(15f),
            PropertyFactory.textColor("#FFFFFF"),
            PropertyFactory.textHaloColor("#1B365D"),
            PropertyFactory.textHaloWidth(0.6f),
            PropertyFactory.textAllowOverlap(true),
            PropertyFactory.textIgnorePlacement(true),
        ).withFilter(Expression.has("label")),
    )
}

const val STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
const val STYLE_URL_DARK = "https://tiles.openfreemap.org/styles/dark"

/** Light or dark basemap, following the app's dark-mode setting. */
fun mapStyleUrl(): String =
    if (com.example.pitstoprecommender.presentation.theme.PitstopColor.dark) STYLE_URL_DARK else STYLE_URL

private const val SRC_ROUTE = "pitstop-route"
private const val SRC_MARKERS = "pitstop-markers"
private const val LAYER_POI = "pitstop-poi"
private const val LAYER_USER = "pitstop-user"
private const val LAYER_ENDPOINTS = "pitstop-endpoints"
private val CLICKABLE = setOf(MarkerKind.POI.name, MarkerKind.STOP.name)