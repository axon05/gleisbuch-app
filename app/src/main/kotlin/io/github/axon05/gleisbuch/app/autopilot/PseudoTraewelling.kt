package io.github.axon05.gleisbuch.app.autopilot

import kotlin.math.ceil
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Träwelling zum Üben: Im Trockenlauf antwortet das hier statt des echten Kontos. Gleiche Punkteformel wie
 * Träwelling (PointsCalculationController, config/trwl.php), damit der Simulator prüfen kann, ob der Autopilot die
 * vollen Punkte holt. Echte Punkte gibt es dafür nicht, so wie bei der Bahn auch Verspätungen nicht echt sind,
 * nur gefühlt.
 */
class PseudoTraewelling {

    data class Result(
        val statusId: Long,
        val points: Int,
        val factor: Double,
        /** Wie bei Träwelling: 0 pünktlich (100 %), 1 noch gut (25 %), 2 zu spät (1 Punkt). */
        val reason: Int,
        val distanceKm: Double,
        val base: Int,
    )

    private data class Status(val trip: CandidateTrip, var destination: TripStop)

    private val statuses = mutableMapOf<Long, Status>()
    private var next = 9_000_001L

    fun checkIn(trip: CandidateTrip, destination: TripStop, now: Instant): Result {
        val id = next++
        statuses[id] = Status(trip, destination)
        return points(id, trip, destination, now)
    }

    /** Wie changeStopovers bei Träwelling: neues Ziel, Punkte neu, und zwar mit der Uhrzeit von jetzt. */
    fun updateDestination(statusId: Long, destination: TripStop, now: Instant): Result? {
        val s = statuses[statusId] ?: return null
        s.destination = destination
        return points(statusId, s.trip, destination, now)
    }

    fun delete(statusId: Long): Boolean = statuses.remove(statusId) != null

    private fun points(id: Long, trip: CandidateTrip, destination: TripStop, now: Instant): Result {
        val board = trip.stops[trip.boardIndex]
        val end = trip.stops.indexOfFirst { it.stationId == destination.stationId && it != board }
            .takeIf { it > trip.boardIndex } ?: trip.stops.lastIndex
        val meters = trip.stops.subList(trip.boardIndex, end + 1).mapNotNull { it.at }
            .zipWithNext { a, b -> Geo.distanceM(a, b) }.sum()
        val base = BASE[trip.departure.product] ?: 1
        val departure = board.departureReal ?: board.departurePlanned ?: trip.departure.time
        val arrival = trip.stops[end].let { it.arrivalReal ?: it.arrivalPlanned ?: it.departurePlanned } ?: departure
        val (factor, reason) = when {
            now >= departure - 20.minutes && now <= arrival + 10.minutes -> 1.0 to 0
            now >= departure - 60.minutes && now <= arrival + 60.minutes -> 0.25 to 1
            else -> 0.0 to 2
        }
        val points = if (reason == 2) 1 else ceil((base + ceil(meters / 10_000.0)) * factor).toInt()
        return Result(id, points, factor, reason, meters / 1000.0, base)
    }

    private companion object {
        val BASE = mapOf(
            "tram" to 2, "bus" to 2, "subway" to 2, "suburban" to 3, "ferry" to 3,
            "regional" to 6, "regionalExp" to 8, "national" to 8, "nationalExpress" to 10,
        )
    }
}
