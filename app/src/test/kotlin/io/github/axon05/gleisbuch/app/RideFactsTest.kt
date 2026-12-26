package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.ui.ride.rideFacts
import io.github.axon05.gleisbuch.shared.TrwlLightUser
import io.github.axon05.gleisbuch.shared.TrwlStation
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.TrwlStopover
import io.github.axon05.gleisbuch.shared.TrwlTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RideFactsTest {
    private fun stop(id: Long, arr: String?, dep: String?, arrReal: String? = arr, depReal: String? = dep, cancelled: Boolean = false) =
        TrwlStopover(
            id = id, station = TrwlStation(id, "Halt $id"),
            arrivalPlanned = arr?.let { "2026-12-22T$it:00Z" }, arrivalReal = arrReal?.let { "2026-12-22T$it:00Z" },
            departurePlanned = dep?.let { "2026-12-22T$it:00Z" }, departureReal = depReal?.let { "2026-12-22T$it:00Z" },
            cancelled = cancelled,
        )

    private val stops = listOf(
        stop(1, null, "10:00"),
        stop(2, "10:10", "10:12", "10:15", "10:17"), // Einstieg, 5 min zu spät
        stop(3, "10:20", "10:22", "10:24", "10:26"),
        stop(4, "10:30", "10:31", cancelled = true),
        stop(5, "10:40", "10:42", "10:43", "10:45"), // Ausstieg, 3 min zu spät
        stop(6, "11:00", null),
    )

    private fun status(origin: TrwlStopover, destination: TrwlStopover) = TrwlStatus(
        id = 1, user = TrwlLightUser(1, "test", "Test"), createdAt = "2026-12-22T09:00:00Z",
        checkin = TrwlTransport(distance = 30_000, duration = 28, points = 12, origin = origin, destination = destination),
    )

    @Test
    fun `computes times, delays, speed and stops`() {
        val f = rideFacts(status(stops[1], stops[4]), stops)
        assertEquals(28, f.plannedMinutes)
        assertEquals(26, f.realMinutes)
        assertEquals(69, f.averageKmh) // 30 km in 26 min
        assertEquals(5, f.departureDelay)
        assertEquals(3, f.arrivalDelay)
        assertEquals(2, f.recoveredMinutes)
        assertEquals(5, f.maxDelay)
        assertEquals(1, f.stopsBetween)
        assertEquals(1, f.cancelledStops)
        assertEquals(4, f.stopsRidden)
        assertEquals(6, f.stopsTotal)
        assertEquals(60, f.tripMinutes)
        assertEquals(2, f.dwellMinutes) // nur Halt 3; am ausgefallenen Halt 4 stand der Zug nicht
        assertEquals(0.4, f.pointsPerKm)
    }

    @Test
    fun `missing times give no numbers instead of wrong ones`() {
        val bare = stop(10, null, null)
        val f = rideFacts(status(bare, stop(11, null, null)), emptyList())
        assertNull(f.plannedMinutes)
        assertNull(f.departureDelay)
        assertNull(f.stopsBetween)
        assertEquals(64, f.averageKmh) // fällt auf Träwellings Dauer zurück: 30 km in 28 min
    }
}
