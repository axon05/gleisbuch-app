package io.github.axon05.gleisbuch.app.autopilot

import kotlin.time.Duration
import kotlin.time.Instant

/** Das Fazit einer Autopilot-Reise für die Abschlussseite. */
data class JourneySummary(
    val stops: List<Stop>,
    val travelTime: Duration?,
    /** Luftlinie von Halt zu Halt, also etwas weniger als die echte Strecke. null ohne Koordinaten. */
    val km: Double?,
    /** Träwelling-Punkte; null, wenn nicht für jeden Abschnitt bekannt (z. B. nach einem App-Neustart). */
    val points: Int?,
) {
    /** Ein Halt der Reise. [via]: Nummer des Abschnitts, der hierher führte; null am Start und nach einem Fußweg. */
    data class Stop(val name: String, val arrival: Instant?, val departure: Instant?, val via: Int?, val next: Int?)

    companion object {
        fun of(legs: List<Leg>, points: Map<Long, Int>): JourneySummary {
            val stops = mutableListOf<Stop>()
            var meters = 0.0
            var located = legs.isNotEmpty()
            legs.forEachIndexed { i, leg ->
                val board = leg.trip.stops[leg.trip.boardIndex]
                val exit = leg.end
                val before = stops.lastOrNull()
                // Umstieg am selben Halt: ein Punkt auf der Linie, nicht zwei.
                if (before != null && before.name == board.name) {
                    stops[stops.lastIndex] = before.copy(departure = board.departure, next = i)
                } else {
                    stops += Stop(board.name, null, board.departure, null, i)
                }
                stops += Stop(exit.name, exit.arrival, null, i, null)
                val last = leg.trip.stops.indexOfLast { it.stationId == exit.stationId }.takeIf { it > leg.trip.boardIndex } ?: leg.trip.stops.lastIndex
                val at = leg.trip.stops.subList(leg.trip.boardIndex, last + 1).mapNotNull { it.at }
                if (at.size < 2) located = false
                meters += at.zipWithNext { a, b -> Geo.distanceM(a, b) }.sum()
            }
            val start = stops.firstOrNull()?.departure
            val end = stops.lastOrNull()?.arrival
            val known = legs.map { leg -> leg.statusId?.let { points[it] } }
            return JourneySummary(
                stops,
                if (start != null && end != null && end > start) end - start else null,
                if (located) meters / 1000 else null,
                if (known.isNotEmpty() && known.none { it == null }) known.sumOf { it ?: 0 } else null,
            )
        }

        /** Wo der Abschnitt endete: bestätigter Ausstieg, sonst das geplante Ziel, sonst die Endhaltestelle. */
        private val Leg.end: TripStop get() = exit ?: plannedExit ?: trip.last
    }
}
