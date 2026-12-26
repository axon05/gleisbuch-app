package io.github.axon05.gleisbuch.app.autopilot

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Halt in einer geplanten Verbindung: Plan- und Echtzeit, Gleis laut Plan und laut Echtzeit. */
data class PlanStop(
    val name: String,
    val stationId: Long? = null,
    val planned: Instant,
    val real: Instant? = null,
    val plannedTrack: String? = null,
    val track: String? = null,
    val cancelled: Boolean = false,
) {
    val time: Instant get() = real ?: planned
}

/** Ein Abschnitt einer Verbindung. [tripId] verbindet ihn mit der Abfahrtstafel (Hinweis für die Kandidaten). */
data class PlannedLeg(
    val line: String,
    val tripId: String?,
    val from: PlanStop,
    val to: PlanStop,
    val cancelled: Boolean = false,
    /** Störungsmeldungen der offenen Quellen zu diesem Abschnitt. */
    val alerts: List<String> = emptyList(),
)

data class Connection(val legs: List<PlannedLeg>) {
    val arrival: Instant get() = legs.last().to.time
    val departure: Instant get() = legs.first().from.time
}

/** Warum sich der Plan ändert (Tabelle in AUTOPILOT.md). */
sealed interface PlanChange {
    /** Geplanter Umstieg steht bevor: neuer Zug, Abfahrt, Gleis. */
    data class PlannedChange(val at: String, val next: PlannedLeg) : PlanChange

    /** Anschluss nicht erreichbar: Zubringer zu spät für die Mindestumstiegszeit. [alternative] ist der nächste Plan. */
    data class NotReachable(val missed: PlannedLeg, val delay: Duration, val alternative: Connection?) : PlanChange

    data class Cancelled(val leg: PlannedLeg, val alternative: Connection?) : PlanChange

    /** Der eigene Zug endet früher: umsteigen in [endsAt]. */
    data class EndsEarly(val leg: PlannedLeg, val endsAt: String) : PlanChange

    data class PlatformChange(val at: String, val leg: PlannedLeg, val track: String) : PlanChange

    data class Disruption(val leg: PlannedLeg, val text: String, val alternative: Connection?) : PlanChange

    /** Neue Verbindung ist mindestens 10 min früher da. */
    data class Faster(val alternative: Connection, val gain: Duration) : PlanChange

    /** Der Fahrgast sitzt in einem Zug, der nicht im Plan steht: ab hier neu planen. */
    data object LeftPlan : PlanChange
}

/**
 * Vergleicht den Plan mit der Echtzeit und sagt, was sich geändert hat und warum.
 *
 * [current]: Index des Abschnitts, in dem der Fahrgast gerade ist (oder auf den er wartet).
 * [riding]: tripId des Zuges, in dem er laut Autopilot sitzt, wenn bekannt.
 * [alternatives]: frische Verbindungen vom Server ab der aktuellen Lage, frühere Ankunft zuerst.
 * [minChange]: Mindestumstiegszeit an einem Bahnhof (aus GTFS `transfers.txt`, sonst geschätzt).
 */
object Replanner {
    /** Ohne Daten: 5 min, an großen Knoten 8 min. Große Knoten erkennt man (grob) am "Hbf". */
    fun defaultMinChange(station: String): Duration = if (station.contains("Hbf") || station.contains("Hauptbahnhof")) 8.minutes else 5.minutes

    fun check(
        plan: Connection,
        current: Int,
        now: Instant,
        riding: String? = null,
        alternatives: List<Connection> = emptyList(),
        minChange: (String) -> Duration = ::defaultMinChange,
    ): List<PlanChange> {
        val out = mutableListOf<PlanChange>()
        val leg = plan.legs.getOrNull(current) ?: return out
        val best = alternatives.minByOrNull { it.arrival }

        if (riding != null && plan.legs.none { it.tripId == riding }) {
            out += PlanChange.LeftPlan
            return out
        }
        if (leg.cancelled || leg.from.cancelled) out += PlanChange.Cancelled(leg, best)
        if (!leg.cancelled && leg.to.cancelled) out += PlanChange.EndsEarly(leg, leg.to.name)
        leg.alerts.firstOrNull()?.let { out += PlanChange.Disruption(leg, it, best) }

        val next = plan.legs.getOrNull(current + 1)
        if (next != null) {
            if (next.cancelled || next.from.cancelled) out += PlanChange.Cancelled(next, best)
            val buffer = next.from.time - leg.to.time
            val needed = minChange(leg.to.name)
            if (!next.cancelled && buffer < needed) {
                out += PlanChange.NotReachable(next, delay = leg.to.time - leg.to.planned, alternative = best)
            } else if (now >= leg.to.time - 10.minutes && now <= next.from.time) {
                out += PlanChange.PlannedChange(leg.to.name, next)
            }
            val track = next.from.track
            if (track != null && next.from.plannedTrack != null && track != next.from.plannedTrack) {
                out += PlanChange.PlatformChange(next.from.name, next, track)
            }
        }
        if (best != null && plan.arrival - best.arrival >= 10.minutes && out.none { it is PlanChange.NotReachable || it is PlanChange.Cancelled }) {
            out += PlanChange.Faster(best, plan.arrival - best.arrival)
        }
        return out
    }
}
