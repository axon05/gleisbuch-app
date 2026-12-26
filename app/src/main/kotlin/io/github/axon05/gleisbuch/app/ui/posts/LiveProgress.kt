package io.github.axon05.gleisbuch.app.ui.posts

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.ui.checkin.transportIcon
import io.github.axon05.gleisbuch.app.ui.components.progressSpring
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.TrwlStopover
import kotlinx.coroutines.delay
import kotlin.time.Clock
import kotlin.time.Instant

/*
 * Wo ist jemand gerade? Aus den Zeiten der Fahrt gerechnet, echte vor geplanten. Kein Standort der Person:
 * Das weiß Träwelling nicht, und es geht auch niemanden etwas an.
 */

/** Anteil der Strecke von [from] bis [to] zum Zeitpunkt [now]; null davor und danach. */
fun rideFraction(from: Instant?, to: Instant?, now: Instant): Float? {
    if (from == null || to == null || to <= from || now < from || now >= to) return null
    return ((now - from).inWholeMilliseconds.toDouble() / (to - from).inWholeMilliseconds).toFloat()
}

private val TrwlStatus.leaves: Instant? get() = checkin.origin.let { parseTime(it.departureReal ?: it.departurePlanned) }
private val TrwlStatus.arrives: Instant? get() = checkin.destination.let { parseTime(it.arrivalReal ?: it.arrivalPlanned) }

/** Wie weit die Fahrt ist, null, wenn niemand (mehr) unterwegs ist. */
fun TrwlStatus.fraction(now: Instant): Float? = rideFraction(leaves, arrives, now)

/** Minuten bis zur Ankunft, aufgerundet: "noch 0 min" glaubt einem keiner. */
fun TrwlStatus.minutesLeft(now: Instant): Int = arrives?.let { (((it - now).inWholeSeconds + 59) / 60).toInt() } ?: 0

private fun TrwlStopover.arrival() = parseTime(arrivalReal ?: arrivalPlanned ?: departureReal ?: departurePlanned)
private fun TrwlStopover.departure() = parseTime(departureReal ?: departurePlanned ?: arrivalReal ?: arrivalPlanned)

/**
 * Lage im Fahrtverlauf: 2.0 heißt am dritten Halt, 2.5 auf halbem Weg zum vierten. null vor der ersten Abfahrt,
 * nach der letzten Ankunft oder wenn Zeiten fehlen.
 */
fun stopPosition(stops: List<TrwlStopover>, now: Instant): Float? {
    if (stops.size < 2) return null
    val start = stops.first().departure() ?: return null
    val end = stops.last().arrival() ?: return null
    if (now < start || now >= end) return null
    val at = stops.indexOfLast { s -> s.arrival()?.let { it <= now } == true }.coerceAtLeast(0)
    if (at >= stops.lastIndex) return stops.lastIndex.toFloat()
    val leave = stops[at].departure() ?: return at.toFloat()
    if (now <= leave) return at.toFloat()
    val next = stops[at + 1].arrival() ?: return at.toFloat()
    return at + (rideFraction(leave, next, now) ?: 0f)
}

/** Die Uhr für laufende Fahrten, alle zehn Sekunden neu. Steht, wenn niemand unterwegs ist. */
@Composable
fun rememberNow(running: Boolean): Instant {
    var now by remember { mutableStateOf(Clock.System.now()) }
    LaunchedEffect(running) {
        while (running) {
            now = Clock.System.now()
            delay(10_000)
        }
    }
    return now
}

/** Das Fahrzeug auf der Linie: rund in Linienfarbe mit seinem Symbol. */
@Composable
fun Vehicle(category: String?, line: Color, modifier: Modifier = Modifier, size: Dp = 22.dp) {
    Box(
        modifier.size(size).background(line, CircleShape).border(2.dp, MaterialTheme.colorScheme.surfaceContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            transportIcon(category),
            contentDescription = null,
            modifier = Modifier.size(size * 0.58f),
            tint = Color(readableOn(0xFF000000 or ((line.value shr 32).toLong() and 0xFFFFFF))),
        )
    }
}

/** Folgt dem Ziel weich, damit das Fahrzeug fährt statt zu springen. */
@Composable
fun gliding(target: Float): Float {
    val value by animateFloatAsState(target, progressSpring(), label = "vehicle")
    return value
}
