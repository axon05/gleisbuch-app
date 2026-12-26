package io.github.axon05.gleisbuch.app.ui.ride

import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.TrwlStopover
import kotlin.math.roundToInt
import kotlin.time.Instant

/**
 * Alles, was sich aus einem Check-in ausrechnen lässt. Rein rechnerisch, ohne Android, damit es testbar bleibt.
 * Fehlt eine Zeit, ist der Wert null und die Seite lässt die Kachel weg, statt "0" zu behaupten.
 */
data class RideFacts(
    val distanceKm: Double,
    val plannedMinutes: Long?,
    val realMinutes: Long?,
    /** Durchschnitt über die echte Fahrzeit, sonst über die geplante. */
    val averageKmh: Int?,
    val departureDelay: Long?,
    val arrivalDelay: Long?,
    /** Positiv: unterwegs Zeit aufgeholt. Negativ: unterwegs Zeit verloren. */
    val recoveredMinutes: Long?,
    /** Größte Verspätung an einem Halt im eigenen Abschnitt, auch wenn sie bis zum Ziel wieder weg war. */
    val maxDelay: Long?,
    val points: Int,
    /** Halte zwischen Ein- und Ausstieg. */
    val stopsBetween: Int?,
    val cancelledStops: Int,
    /** Wie viele Halte der ganzen Fahrt man mitgefahren ist (inklusive Ein- und Ausstieg). */
    val stopsRidden: Int?,
    val stopsTotal: Int?,
    /** Fahrzeit der ganzen Fahrt, vom ersten bis zum letzten Halt. */
    val tripMinutes: Long?,
    /** Wie lange der Zug im eigenen Abschnitt insgesamt an Bahnhöfen stand. */
    val dwellMinutes: Long?,
    val pointsPerKm: Double?,
)

private fun time(value: String?): Instant? = value?.let { runCatching { Instant.parse(it) }.getOrNull() }

private fun minutesBetween(from: Instant?, to: Instant?): Long? =
    if (from != null && to != null) (to - from).inWholeMinutes else null

fun rideFacts(status: TrwlStatus, stops: List<TrwlStopover>): RideFacts {
    val ride = status.checkin
    val depPlanned = time(ride.origin.departurePlanned)
    val depReal = time(ride.origin.departureReal)
    val arrPlanned = time(ride.destination.arrivalPlanned)
    val arrReal = time(ride.destination.arrivalReal)

    val plannedMinutes = minutesBetween(depPlanned, arrPlanned)
    val realMinutes = minutesBetween(depReal ?: depPlanned, arrReal ?: arrPlanned).takeIf { depReal != null || arrReal != null }
    val minutes = (realMinutes ?: plannedMinutes ?: ride.duration.takeIf { it > 0 })?.takeIf { it > 0 }
    val km = ride.distance / 1000.0
    val departureDelay = minutesBetween(depPlanned, depReal)
    val arrivalDelay = minutesBetween(arrPlanned, arrReal)

    // Eigener Abschnitt im Fahrtverlauf: erst per Halt-Id, dann per Bahnhof.
    val from = stops.indexOfFirst { it.id != null && it.id == ride.origin.id }
        .takeIf { it >= 0 } ?: stops.indexOfFirst { it.station.id == ride.origin.station.id }
    val to = stops.indexOfLast { it.id != null && it.id == ride.destination.id }
        .takeIf { it >= 0 } ?: stops.indexOfLast { it.station.id == ride.destination.station.id }
    val segment = if (from >= 0 && to > from) stops.subList(from, to + 1) else null
    val between = segment?.drop(1)?.dropLast(1)
    val dwell = between?.filterNot { it.cancelled }?.mapNotNull { s ->
        minutesBetween(time(s.arrivalReal ?: s.arrivalPlanned), time(s.departureReal ?: s.departurePlanned))
    }?.sum()

    return RideFacts(
        distanceKm = km,
        plannedMinutes = plannedMinutes,
        realMinutes = realMinutes,
        averageKmh = minutes?.let { (km / (it / 60.0)).roundToInt() },
        departureDelay = departureDelay,
        arrivalDelay = arrivalDelay,
        maxDelay = segment?.filterNot { it.cancelled }?.mapNotNull { s ->
            listOfNotNull(
                minutesBetween(time(s.arrivalPlanned), time(s.arrivalReal)),
                minutesBetween(time(s.departurePlanned), time(s.departureReal)),
            ).maxOrNull()
        }?.maxOrNull(),
        recoveredMinutes = if (departureDelay != null && arrivalDelay != null) departureDelay - arrivalDelay else null,
        points = ride.points,
        stopsBetween = between?.count { !it.cancelled },
        cancelledStops = between?.count { it.cancelled } ?: 0,
        stopsRidden = segment?.size,
        stopsTotal = stops.size.takeIf { it > 0 },
        tripMinutes = minutesBetween(
            stops.firstOrNull()?.let { time(it.departureReal ?: it.departurePlanned) },
            stops.lastOrNull()?.let { time(it.arrivalReal ?: it.arrivalPlanned) },
        ),
        dwellMinutes = dwell,
        pointsPerKm = if (km > 0) ride.points / km else null,
    )
}
