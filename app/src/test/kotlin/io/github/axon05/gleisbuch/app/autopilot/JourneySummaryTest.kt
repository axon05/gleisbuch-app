package io.github.axon05.gleisbuch.app.autopilot

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class JourneySummaryTest {
    private val t0 = Instant.parse("2026-12-22T10:00:00Z")
    private fun stop(id: Long, name: String, min: Int, lat: Double) =
        TripStop(id, name, LatLon(lat, 7.0), arrivalPlanned = t0 + min.minutes, departurePlanned = t0 + min.minutes)

    private fun leg(id: Long?, vararg stops: TripStop, board: Int = 0, exit: TripStop? = stops.last()) =
        Leg(CandidateTrip(BoardDeparture("t$id", "S1", t0), stops.toList(), board), statusId = id, exit = exit)

    @Test
    fun `a change at the same stop is one point, a walk to another stop is two`() {
        val a = stop(1, "A", 0, 51.0); val b = stop(2, "B", 10, 51.1)
        val same = JourneySummary.of(listOf(leg(1, a, b), leg(2, stop(2, "B", 15, 51.1), stop(3, "C", 25, 51.2))), mapOf(1L to 5, 2L to 7))
        assertEquals(listOf("A", "B", "C"), same.stops.map { it.name })
        assertEquals(25.minutes, same.travelTime)
        assertEquals(12, same.points)
        assertTrue(same.km!! in 22.0..22.5, "${same.km}")
        val walk = JourneySummary.of(listOf(leg(1, a, b), leg(2, stop(4, "B West", 15, 51.1), stop(3, "C", 25, 51.2))), mapOf(1L to 5))
        assertEquals(listOf("A", "B", "B West", "C"), walk.stops.map { it.name })
        assertNull(walk.stops[1].next)
        // Punkte nur für einen von zwei Abschnitten bekannt: lieber keine Zahl als eine falsche.
        assertNull(walk.points)
    }

    @Test
    fun `only the ridden part counts, and no ride gives an empty summary`() {
        val s = listOf(stop(1, "A", 0, 51.0), stop(2, "B", 10, 51.1), stop(3, "C", 20, 51.2), stop(4, "D", 30, 51.3))
        val sum = JourneySummary.of(listOf(leg(1, *s.toTypedArray(), board = 1, exit = s[2])), emptyMap())
        assertEquals(listOf("B", "C"), sum.stops.map { it.name })
        assertEquals(10.minutes, sum.travelTime)
        assertTrue(sum.km!! in 11.0..11.3)
        val none = JourneySummary.of(emptyList(), emptyMap())
        assertEquals(JourneySummary(emptyList(), null, null, null), none)
    }
}
