package io.github.axon05.gleisbuch.app.autopilot

import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Instant

class RouteAheadTest {
    private val t = Instant.parse("2026-01-10T12:00:00Z")
    private val bonn = LatLon(50.7320, 7.0970)
    private val koeln = LatLon(50.9430, 6.9589)
    private val leverkusen = LatLon(51.0300, 6.9850)

    /** Gerade Linie mit Zwischenpunkten, damit "nächster Punkt zum Einstieg" etwas zu finden hat. */
    private fun line(a: LatLon, b: LatLon, n: Int = 20) = (0..n).map { Geo.lerp(a, b, it / n.toDouble()) }

    @Test
    fun `the part of the route before the boarding stop does not count`() {
        // Zug Bonn -> Köln -> Leverkusen, eingestiegen in Köln. Wer nach Süden Richtung Bonn fährt, sitzt nicht darin.
        val trip = CandidateTrip(
            departure = BoardDeparture("rb48", "RB 48", planned = t),
            stops = listOf(TripStop(1, "Bonn Hbf", bonn), TripStop(2, "Köln Hbf", koeln), TripStop(3, "Leverkusen", leverkusen)),
            boardIndex = 1,
            route = line(bonn, koeln) + line(koeln, leverkusen).drop(1),
        )
        val southOfKoeln = Geo.lerp(koeln, bonn, 0.5)
        val (d, allowed) = trip.routeDistance(southOfKoeln)!!
        assertTrue(d > allowed, "the stretch towards Bonn is behind the train: $d m")
        val northOfKoeln = Geo.lerp(koeln, leverkusen, 0.5)
        val (d2, allowed2) = trip.routeDistance(northOfKoeln)!!
        assertTrue(d2 <= allowed2, "the stretch towards Leverkusen is ahead: $d2 m")
    }
}
