package io.github.axon05.gleisbuch.app.ui.autopilot

import io.github.axon05.gleisbuch.app.autopilot.AutopilotHistory.Entry
import io.github.axon05.gleisbuch.app.autopilot.AutopilotHistory.Kind

/** Eine Fahrt im Logbuch: vom Einchecken bis zum Ausstieg, mit allem, was der Autopilot unterwegs berichtigt hat. */
data class LogRide(
    val line: String?, val start: Long, val percent: Int?, val simulated: Boolean,
    /** Linien, die er erst für richtig hielt. */
    val wrong: List<String> = emptyList(),
    val removed: Boolean = false, val doubt: Boolean = false,
    val target: String? = null, val exit: String? = null, val end: Long? = null, val reason: String? = null, val points: Int? = null,
) {
    /** Auf Anhieb richtig: nichts berichtigt, nichts entfernt. */
    val right: Boolean get() = wrong.isEmpty() && !removed
}

private const val MINUTE = 60_000L

/** Baut aus den einzelnen Einträgen Fahrten, die neueste zuerst. */
fun logbook(entries: List<Entry>): List<LogRide> {
    val rides = ArrayList<LogRide>()
    var last = 0L
    for (e in entries) {
        val open = rides.lastOrNull()?.takeIf { it.end == null && e.at - last in 0..12 * 60 * MINUTE && it.simulated == e.simulated }
        // Gleich nach dem Ausstieg kommen noch Punkte und das endgültige Ziel.
        val near = open ?: rides.lastOrNull()?.takeIf { it.simulated == e.simulated && it.end != null && e.at - it.end in 0..10 * MINUTE }
        fun change(ride: LogRide, to: LogRide) { rides[rides.lastIndexOf(ride)] = to }
        when (e.kind) {
            Kind.CheckIn -> {
                val again = open != null && e.at - last <= 5 * MINUTE && (open.removed || open.wrong.isNotEmpty())
                if (again) change(open, open.copy(line = e.line, wrong = (open.wrong + listOfNotNull(open.line)).filter { it != e.line }.distinct(), percent = e.percent ?: open.percent, target = e.station, points = e.points))
                else rides += LogRide(e.line, e.at, e.percent, e.simulated, target = e.station, points = e.points)
            }
            Kind.Corrected -> if (open != null) change(open, open.copy(line = e.line ?: open.line, wrong = (open.wrong + listOfNotNull(e.other ?: open.line)).filter { it != e.line }.distinct()))
                else rides += LogRide(e.line, e.at, null, e.simulated, wrong = listOfNotNull(e.other))
            Kind.Deleted -> if (open != null) change(open, open.copy(removed = true))
            Kind.Doubt -> if (open != null) change(open, open.copy(doubt = true))
            Kind.Destination -> if (near != null) change(near, if (near.end != null) near.copy(exit = e.station ?: near.exit, points = e.points ?: near.points) else near.copy(target = e.station, points = e.points ?: near.points))
            Kind.Exit -> if (near != null) change(near, near.copy(exit = e.station, end = near.end ?: e.at, reason = near.reason ?: e.other))
        }
        last = e.at
    }
    return rides.asReversed()
}
