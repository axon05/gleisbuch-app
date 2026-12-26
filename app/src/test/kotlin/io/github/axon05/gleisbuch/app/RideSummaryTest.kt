package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.data.summarize
import io.github.axon05.gleisbuch.app.ui.checkin.nearbyStops
import io.github.axon05.gleisbuch.shared.TrwlLightUser
import io.github.axon05.gleisbuch.shared.TrwlStation
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.TrwlStopover
import io.github.axon05.gleisbuch.shared.TrwlTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Profilzahlen aus Träwelling-Fahrten und Haltestellen in der Nähe. */
class RideSummaryTest {
    private fun status(id: Long, likes: Int) = TrwlStatus(
        id = id,
        likes = likes,
        checkin = TrwlTransport(
            origin = TrwlStopover(station = TrwlStation(1, "A")),
            destination = TrwlStopover(station = TrwlStation(2, "B")),
        ),
        user = TrwlLightUser(1, "someone"),
        createdAt = "2026-12-22T10:00:00Z",
    )

    @Test
    fun `summary counts rides and likes`() {
        val statuses = listOf(status(1, 2), status(2, 0), status(3, 5), status(1, 2))
        val s = summarize(statuses, complete = true)
        assertEquals(3, s.rides)
        assertEquals(7, s.likes)
    }

    @Test
    fun `nearby stops are sorted by distance and duplicates merged`() {
        val stations = listOf(
            TrwlStation(1, "Köln Heumarkt", 50.9363, 6.9599),
            TrwlStation(2, "Heumarkt, Köln", 50.9364, 6.9601),
            TrwlStation(3, "Köln Hbf", 50.9430, 6.9586),
            TrwlStation(4, "Köln Dom/Hbf", 50.9418, 6.9580),
            TrwlStation(5, "No position"),
        )
        val stops = nearbyStops(stations, 50.9425, 6.9582)
        // Hbf liegt 60 m weg, Dom/Hbf 80 m; von den zwei Heumarkt-Einträgen bleibt der nähere.
        assertEquals(listOf(3L, 4L, 2L), stops.map { it.station.id })
        assertEquals(true, stops.first().meters < stops.last().meters)
    }
}
