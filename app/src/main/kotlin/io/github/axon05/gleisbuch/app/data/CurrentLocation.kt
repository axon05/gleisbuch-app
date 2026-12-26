package io.github.axon05.gleisbuch.app.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Ein Punkt in GPS-Koordinaten (WGS 84). */
data class GeoPoint(val latitude: Double, val longitude: Double)

/**
 * Holt einmal den aktuellen Standort über das Android-System, ohne Google Play Services.
 * null, wenn die Erlaubnis fehlt, der Standort aus ist oder nach 10 Sekunden nichts kam.
 */
suspend fun Context.currentLocation(): GeoPoint? {
    val granted = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        .any { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }
    if (!granted) return null
    val manager = getSystemService(LocationManager::class.java) ?: return null
    // Erst GPS, dann Netzwerk: Am Bahnsteig unter dem Dach ist das Netz oft schneller als der Himmel.
    val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        .firstOrNull { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) } ?: return null
    return withTimeoutOrNull(10_000) {
        suspendCancellableCoroutine { cont ->
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            try {
                LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(this@currentLocation)) { location ->
                    cont.resume(location?.let { GeoPoint(it.latitude, it.longitude) })
                }
            } catch (_: SecurityException) {
                cont.resume(null)
            }
        }
    }
}
