package com.example.pitstoprecommender.core.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.pitstoprecommender.domain.model.GeoPoint
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import androidx.compose.runtime.getValue

/**
 * Full-size map that reports its centre once the camera settles.
 * Used to pick a point: the user pans under a fixed pin, then confirms.
 */
@Composable
fun LocationPickerMap(
    start: GeoPoint?,
    onCenterChanged: (GeoPoint) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val callback by rememberUpdatedState(onCenterChanged)
    val mapView = remember { MapView(context).apply { onCreate(null) } }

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
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { m ->
            val s = start
            m.cameraPosition = CameraPosition.Builder()
                .target(if (s != null) LatLng(s.lat, s.lon) else LatLng(-2.5, 118.0))
                .zoom(if (s != null) 13.0 else 4.5)
                .build()
            m.uiSettings.apply {
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
                isCompassEnabled = false
            }
            m.addOnCameraIdleListener {
                val t = m.cameraPosition.target
                if (t != null) callback(GeoPoint(t.latitude, t.longitude))
            }
            m.setStyle(Style.Builder().fromUri(STYLE_URL)) {
                val t = m.cameraPosition.target
                if (t != null) callback(GeoPoint(t.latitude, t.longitude))
            }
        }
    }

    AndroidView(factory = { mapView }, modifier = modifier)
}