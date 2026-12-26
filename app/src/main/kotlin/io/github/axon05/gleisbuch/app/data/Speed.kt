package io.github.axon05.gleisbuch.app.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flowOf
import kotlin.math.roundToInt

/** Zweimal je Sekunde. Viele Chips liefern trotzdem nur jede Sekunde, dann hilft [halfSteps]. */
private const val EVERY_MS = 500L
private const val MAX_ACCURACY_M = 60f

/**
 * Tempo in km/h aus einer Ortung, null, wenn sie nichts taugt. Unter Schrittgeschwindigkeit gilt: Der Zug steht.
 * Das kommt vor.
 */
fun kmh(speedMs: Float?, accuracyM: Float?): Int? = when {
    speedMs == null || !speedMs.isFinite() || speedMs < 0f || (accuracyM ?: 0f) > MAX_ACCURACY_M -> null
    speedMs < 1f -> 0
    else -> (speedMs * 3.6f).roundToInt()
}

/**
 * Das eigene Tempo aus dem GPS, solange jemand zuhört. Nur zum Anzeigen: Es wird nichts gespeichert und nichts gesendet.
 * Ohne Erlaubnis für den genauen Standort kommt einfach null; gefragt wird hier nicht.
 */
fun Context.speedKmh(): Flow<Int?> = rawSpeed().halfSteps()

/**
 * Kommt nur jede Sekunde ein Wert, steht dazwischen erst die Mitte zum neuen und eine halbe Sekunde später er selbst.
 * Schnellere Werte gehen einfach durch.
 */
internal fun Flow<Int?>.halfSteps(clock: () -> Long = { System.nanoTime() / 1_000_000 }): Flow<Int?> = channelFlow {
    var last: Int? = null
    var at = 0L
    collectLatest { new ->
        val old = last
        val gap = clock() - at
        last = new
        at = clock()
        if (new != null && old != null && gap >= EVERY_MS * 3 / 2 && kotlin.math.abs(new - old) > 1) {
            send((old + new) / 2)
            delay(EVERY_MS)
        }
        send(new)
    }
}

private fun Context.rawSpeed(): Flow<Int?> {
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return flowOf(null)
    if (!LocationConsent.has(this, LocationPurpose.Speed)) return flowOf(null)
    val manager = getSystemService(LocationManager::class.java) ?: return flowOf(null)
    val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER)
        .firstOrNull { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) } ?: return flowOf(null)
    return callbackFlow {
        val listener = LocationListenerCompat { l -> trySend(kmh(l.speed.takeIf { l.hasSpeed() }, l.accuracy.takeIf { l.hasAccuracy() })) }
        val request = LocationRequestCompat.Builder(EVERY_MS).setMinUpdateIntervalMillis(EVERY_MS / 2).setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY).build()
        try {
            android.util.Log.i("Speed", "gps on: $provider")
            LocationManagerCompat.requestLocationUpdates(manager, provider, request, listener, Looper.getMainLooper())
        } catch (_: SecurityException) {
            trySend(null)
        }
        awaitClose { android.util.Log.i("Speed", "gps off"); manager.removeUpdates(listener) }
    }
}
