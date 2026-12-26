package io.github.axon05.gleisbuch.app.autopilot

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Ein Punkt auf der Erde, in Grad. */
data class LatLon(val lat: Double, val lon: Double)

/**
 * Eine Ortung vom Handy: Position, Zeit und wie genau sie laut System ist ([accuracyM], Radius in Metern).
 * [speedMs] kommt vom GPS, wenn es eine Geschwindigkeit liefert; sonst rechnen wir sie aus zwei Ortungen.
 */
data class Fix(val at: LatLon, val time: Instant, val accuracyM: Float, val speedMs: Float? = null)

object Geo {
    private const val EARTH_M = 6_371_000.0

    /** Entfernung in Metern (Haversine: reicht für alles unter ein paar hundert Kilometern völlig). */
    fun distanceM(a: LatLon, b: LatLon): Double {
        val dLat = (b.lat - a.lat).rad
        val dLon = (b.lon - a.lon).rad
        val h = sin(dLat / 2).let { it * it } + cos(a.lat.rad) * cos(b.lat.rad) * sin(dLon / 2).let { it * it }
        return 2 * EARTH_M * asin(sqrt(h))
    }

    /** Richtung von [a] nach [b] in Grad, 0 = Norden, im Uhrzeigersinn. */
    fun bearingDeg(a: LatLon, b: LatLon): Double {
        val y = sin((b.lon - a.lon).rad) * cos(b.lat.rad)
        val x = cos(a.lat.rad) * sin(b.lat.rad) - sin(a.lat.rad) * cos(b.lat.rad) * cos((b.lon - a.lon).rad)
        return (atan2(y, x).deg + 360) % 360
    }

    /** Kleinster Winkel zwischen zwei Richtungen, 0–180°. */
    fun angleBetween(a: Double, b: Double): Double = abs(((a - b) % 360 + 540) % 360 - 180)

    /** Punkt auf der Strecke von [a] nach [b], [f] von 0 bis 1 (für kurze Strecken genau genug). */
    fun lerp(a: LatLon, b: LatLon, f: Double) = LatLon(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f)

    /** Geschwindigkeit zwischen zwei Ortungen in m/s; null, wenn keine Zeit dazwischen liegt. */
    fun speedMs(from: Fix, to: Fix): Double? {
        val s = (to.time - from.time).inWholeMilliseconds / 1000.0
        return if (s <= 0) null else distanceM(from.at, to.at) / s
    }

    private val Double.rad get() = this * PI / 180
    private val Double.deg get() = this * 180 / PI
}

/**
 * Geschwindigkeit über ein Zeitfenster statt von Ortung zu Ortung. GPS zittert im Stand gern 10–20 m; über 5 s sind
 * das scheinbar 15 km/h, über 20 s nur noch knapp 4. Liefert das GPS selbst eine Geschwindigkeit (Doppler), gilt die:
 * sie ist im Stand fast null.
 */
class SpeedWindow(private val window: Duration = 20.seconds) {
    private val fixes = ArrayDeque<Fix>()

    /** Neue Ortung rein, Geschwindigkeit in m/s raus. */
    fun add(fix: Fix): Double {
        fixes.addLast(fix)
        while (fixes.size > 2 && fix.time - fixes[1].time >= window) fixes.removeFirst()
        fix.speedMs?.let { return it.toDouble() }
        val first = fixes.first()
        return if (first === fix) 0.0 else Geo.speedMs(first, fix) ?: 0.0
    }

    fun clear() = fixes.clear()
}

/** km/h in m/s, damit die Regeln in den Einheiten stehen, in denen man sie denkt. */
val Int.kmh: Double get() = this / 3.6
val Double.kmh: Double get() = this / 3.6
