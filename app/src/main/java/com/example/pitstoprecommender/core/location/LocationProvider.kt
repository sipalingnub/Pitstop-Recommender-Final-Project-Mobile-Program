package com.example.pitstoprecommender.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import com.example.pitstoprecommender.domain.model.GeoPoint
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executors
import kotlin.coroutines.resume

sealed interface LocationOutcome {
    data class Success(val point: GeoPoint, val accuracyMeters: Float?) : LocationOutcome
    data object PermissionDenied : LocationOutcome
    data object ServicesDisabled : LocationOutcome
    data object Unavailable : LocationOutcome
}

/**
 * Foreground location only. Uses the Fused Location Provider when Google Play services are
 * available and falls back to the platform LocationManager otherwise (e.g. de-Googled devices).
 */
class LocationProvider(private val context: Context) {

    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    val usesPlayServices: Boolean by lazy {
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
    }

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun isLocationEnabled(): Boolean = LocationManagerCompat.isLocationEnabled(locationManager)

    @SuppressLint("MissingPermission") // checked by hasPermission()
    suspend fun currentLocation(timeoutMs: Long = 15_000): LocationOutcome {
        if (!hasPermission()) return LocationOutcome.PermissionDenied
        if (!isLocationEnabled()) return LocationOutcome.ServicesDisabled
        val loc: Location? = withTimeoutOrNull(timeoutMs) {
            if (usesPlayServices) fusedCurrent() else platformCurrent()
        } ?: lastKnown()
        return loc?.let { LocationOutcome.Success(GeoPoint(it.latitude, it.longitude), if (it.hasAccuracy()) it.accuracy else null) }
            ?: LocationOutcome.Unavailable
    }

    @SuppressLint("MissingPermission")
    private suspend fun fusedCurrent(): Location? {
        val client = LocationServices.getFusedLocationProviderClient(context)
        val cts = CancellationTokenSource()
        return try {
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token).await()
                ?: client.lastLocation.await()
        } catch (e: SecurityException) {
            null
        } finally {
            cts.cancel()
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun platformCurrent(): Location? {
        val provider = when {
            locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> return null
        }
        return suspendCancellableCoroutine { cont ->
            val signal = androidx.core.os.CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            LocationManagerCompat.getCurrentLocation(
                locationManager, provider, signal, Executors.newSingleThreadExecutor(),
            ) { loc -> if (cont.isActive) cont.resume(loc) }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun lastKnown(): Location? = try {
        if (usesPlayServices) LocationServices.getFusedLocationProviderClient(context).lastLocation.await()
        else listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { runCatching { locationManager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
    } catch (e: SecurityException) {
        null
    }

    /**
     * Continuous foreground updates while collected (the UI collects this only while the map is
     * visible, via lifecycle-aware collection). Emits nothing without permission.
     */
    @SuppressLint("MissingPermission")
    fun updates(intervalMs: Long = 10_000): Flow<GeoPoint> = callbackFlow {
        if (!hasPermission()) { close(); return@callbackFlow }
        if (usesPlayServices) {
            val client = LocationServices.getFusedLocationProviderClient(context)
            val request = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, intervalMs)
                .setMinUpdateDistanceMeters(15f).build()
            val cb = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    result.lastLocation?.let { trySend(GeoPoint(it.latitude, it.longitude)) }
                }
            }
            try {
                client.requestLocationUpdates(request, cb, Looper.getMainLooper())
            } catch (e: SecurityException) { close(e) }
            awaitClose { client.removeLocationUpdates(cb) }
        } else {
            val listener = LocationListenerCompat { trySend(GeoPoint(it.latitude, it.longitude)) }
            val provider = if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER
            try {
                LocationManagerCompat.requestLocationUpdates(
                    locationManager, provider,
                    LocationRequestCompat.Builder(intervalMs).setMinUpdateDistanceMeters(15f).build(),
                    listener, Looper.getMainLooper(),
                )
            } catch (e: Exception) { close(e) }
            awaitClose { LocationManagerCompat.removeUpdates(locationManager, listener) }
        }
    }
}
