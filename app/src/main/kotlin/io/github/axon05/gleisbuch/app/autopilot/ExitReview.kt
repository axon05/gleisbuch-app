package io.github.axon05.gleisbuch.app.autopilot

import kotlin.time.Duration.Companion.seconds

/**
 * War es eng, an welchem Halt man ausgestiegen ist? Dass man ausgestiegen ist, weiß der Autopilot, bevor er auscheckt.
 * Welcher Halt es war, kann aber knapp sein: zwei Bushalte dicht beieinander, ein GPS-Loch, ein Tunnel.
 * Nur dann bietet die App hinterher an, den Halt zu berichtigen. War es klar, fragt sie nicht.
 */
object ExitReview {
    /** So viel weiter weg darf der Nachbarhalt höchstens gewesen sein, damit er noch in Frage kommt. */
    private const val MARGIN_M = 150.0
    /** So lange ohne Ortung zwischen Fahren und Gehen: Dazwischen kann ein Halt gelegen haben. */
    private val GAP = 60.seconds

    /**
     * Die Halte zur Auswahl in Fahrtrichtung, [stop] eingeschlossen; leer, wenn es eindeutig war.
     * [lastRide]: letzte Ortung in Fahrt, [firstOff]: erste danach. [guessed]: Der Halt ist nur geschätzt.
     */
    fun options(trip: CandidateTrip, stop: TripStop, lastRide: Fix?, firstOff: Fix?, guessed: Boolean): List<TripStop> {
        val i = trip.stops.indexOfFirst { it.stationId == stop.stationId && it.arrivalPlanned == stop.arrivalPlanned }
            .takeIf { it > trip.boardIndex } ?: return emptyList()
        // Nachbarn auf der Strecke; am Einstieg selbst steigt niemand aus.
        val before = (i - 1 downTo trip.boardIndex + 1).firstOrNull { !trip.stops[it].cancelled }
        val after = (i + 1..trip.stops.lastIndex).firstOrNull { !trip.stops[it].cancelled }
        val hole = lastRide != null && firstOff != null && firstOff.time - lastRide.time >= GAP
        val here = stop.at
        fun close(k: Int): Boolean {
            if (guessed || hole) return true
            val off = firstOff ?: return false
            val there = trip.stops[k].at ?: return false
            return here != null && Geo.distanceM(there, off.at) - Geo.distanceM(here, off.at) < MARGIN_M
        }
        val others = listOfNotNull(before, after).filter(::close)
        return if (others.isEmpty()) emptyList() else (others + i).sorted().map { trip.stops[it] }
    }

    /** Beendet, während man noch fuhr: Den Ausstieg kennt niemand. Zur Auswahl stehen der letzte Halt, die nächsten beiden und die Endstation. */
    fun unknown(trip: CandidateTrip, next: Int): List<TripStop> =
        (next - 1..next + 1).filter { it > trip.boardIndex && it <= trip.stops.lastIndex && !trip.stops[it].cancelled }.map { trip.stops[it] }
            .let { near -> if (near.any { it.stationId == trip.last.stationId }) near else near + trip.last }
}
