package io.github.axon05.gleisbuch.app.live

import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Instant

/** Ein Halt der laufenden Fahrt. [real] ist die Prognose, sonst gilt der Plan. */
@Serializable
data class LiveStop(val name: String, val planned: Instant, val real: Instant? = null, val platform: String? = null, val plannedPlatform: String? = null) {
    /** Anderes Gleis als im Plan. */
    val moved: Boolean get() = platform != null && plannedPlatform != null && platform != plannedPlatform

    val time: Instant get() = real ?: planned
    val delayMinutes: Int get() = real?.let { ((it - planned).inWholeSeconds / 60).toInt() } ?: 0
}

/** Die laufende Fahrt, wie sie die Live-Benachrichtigung braucht. */
@Serializable
data class LiveRide(
    val line: String,
    val category: String?,
    /** Linienfarbe als ARGB, null für die App-Farbe. */
    val lineColor: Int?,
    val stops: List<LiveStop>,
    val operator: String? = null,
    /** Farbe von Träwelling als Hex, fürs Linienschild. */
    val color: String? = null,
    /** Der Autopilot verfolgt diese Fahrt (statt eines Check-ins von Hand). */
    val autopilot: Boolean = false,
    /** Träwelling-Punkte und Strecke, wenn bekannt. */
    val points: Int? = null,
    val distanceKm: Double? = null,
    /** Der Autopilot fährt mit, und niemand hat gesagt, bis wohin: Das letzte Ziel ist dann nur die Endstation, nicht der Ausstieg. */
    val openEnd: Boolean = false,
) {
    val origin: LiveStop get() = stops.first()
    val destination: LiveStop get() = stops.last()

    /** Index des nächsten Halts zum Zeitpunkt [now]; stops.size, wenn angekommen. */
    fun nextIndex(now: Instant): Int = stops.indexOfFirst { it.time > now }.let { if (it < 0) stops.size else it }

    /** Wohin die Minuten zählen: zum Ausstieg, und wenn den keiner kennt, zum nächsten Halt. */
    fun target(now: Instant): LiveStop = if (openEnd) stops[nextIndex(now).coerceIn(1, stops.lastIndex)] else destination

    fun arrived(now: Instant): Boolean = now >= destination.time

    fun remaining(now: Instant): Duration = destination.time - now
}

/**
 * Fortschritt in Minuten-Einheiten: jeder Abschnitt so lang wie seine Fahrzeit nach Plan.
 * Innerhalb des Abschnitts zählt die echte Zeit, damit der Zug bei Verspätung nicht vorauseilt.
 */
fun LiveRide.sectionLengths(): List<Int> = stops.zipWithNext { a, b -> ((b.planned - a.planned).inWholeMinutes).toInt().coerceAtLeast(1) }

fun LiveRide.progressUnits(now: Instant): Int {
    val lengths = sectionLengths()
    val next = nextIndex(now)
    if (next == 0) return 0
    if (next >= stops.size) return lengths.sum()
    val from = stops[next - 1].time
    val to = stops[next].time
    val part = ((now - from).inWholeSeconds.toDouble() / (to - from).inWholeSeconds.coerceAtLeast(1)).coerceIn(0.0, 1.0)
    return lengths.take(next - 1).sum() + (lengths[next - 1] * part).toInt()
}
