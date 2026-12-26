package io.github.axon05.gleisbuch.app.autopilot

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlin.time.Instant

/**
 * Positionen vom Android-System, ohne Google Play Services. Erst "fused", sonst GPS.
 *
 * [plan] bestimmt Takt und Genauigkeit und darf sich während der Fahrt ändern: Dann wird die
 * Anfrage neu gestellt. Die Berechtigung prüft der Aufrufer (der Vordergrund-Dienst startet nur mit ihr).
 */
class SystemLocationSource(
    private val context: Context,
    private val plan: StateFlow<SamplingRequest>,
    /** Zeitraffer des Simulators: der Takt in echter Zeit wird um so viel kürzer. 1 im echten Leben. */
    private val timeScale: StateFlow<Double> = kotlinx.coroutines.flow.MutableStateFlow(1.0),
) : LocationSource {

    /** Neuer Plan oder neues Tempo im Simulator: Ortung neu anfordern. */
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun fixes(): Flow<Fix> = kotlinx.coroutines.flow.combine(plan, timeScale) { r, k -> r to k }
        .flatMapLatest { (request, scale) -> updates(request, scale) }

    @SuppressLint("MissingPermission")
    private fun updates(request: SamplingRequest, timeScale: Double): Flow<Fix> = callbackFlow {
        val manager = context.getSystemService(LocationManager::class.java)
        val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
        if (manager == null || provider == null) {
            close()
            return@callbackFlow
        }
        val listener = LocationListenerCompat { location -> trySend(location.toFix()) }
        val every = (request.interval.inWholeMilliseconds / timeScale).toLong().coerceAtLeast(100)
        val compat = LocationRequestCompat.Builder(every)
            .setQuality(if (request.highAccuracy) LocationRequestCompat.QUALITY_HIGH_ACCURACY else LocationRequestCompat.QUALITY_BALANCED_POWER_ACCURACY)
            .setMinUpdateIntervalMillis(every / 2)
            .build()
        LocationManagerCompat.requestLocationUpdates(manager, provider, compat, listener, Looper.getMainLooper())
        awaitClose { LocationManagerCompat.removeUpdates(manager, listener) }
    }
}

/** Android-Ortung in die Sprache des Autopiloten; Geschwindigkeit nur, wenn das GPS sie liefert. */
fun Location.toFix() = Fix(
    at = LatLon(latitude, longitude),
    time = Instant.fromEpochMilliseconds(time),
    accuracyM = if (hasAccuracy()) accuracy else 999f,
    speedMs = if (hasSpeed()) speed else null,
)
