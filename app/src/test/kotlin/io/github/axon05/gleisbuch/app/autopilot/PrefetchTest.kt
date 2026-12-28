package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.runBlocking
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Am Bahnsteig gibt es noch Netz, unten am Umstieg nicht mehr: Was zählt, muss vorher da sein. */
class PrefetchTest {
    private val w = TestWorld().apply {
        run("u45", "U45", TestWorld.Call(hbf, null, 6), TestWorld.Call(deutz, 8, 8), TestWorld.Call(muelheim, 12, null))
        run("u44", "U44", TestWorld.Call(deutz, null, 11), TestWorld.Call(stammheim, 15, null))
    }

    /** Der Testfahrplan mit Stecker: [online] aus, und jede Frage scheitert. */
    private class Plug(val inner: Timetable) : Timetable {
        var online = true
        private fun check() { if (!online) throw IOException("no network") }
        override suspend fun stationsNear(p: LatLon, radiusM: Double) = check().let { inner.stationsNear(p, radiusM) }
        override suspend fun departures(station: StationArea, around: Instant) = check().let { inner.departures(station, around) }
        override suspend fun platforms(station: StationArea) = check().let { inner.platforms(station) }
        override suspend fun trip(station: StationArea, departure: BoardDeparture) = check().let { inner.trip(station, departure) }
    }

    @Test
    fun `the connection at the next stop is known without network`() = runBlocking {
        val plug = Plug(w.timetable)
        val memory = CachingTimetable.Memory()
        val main = CachingTimetable(plug, memory)
        val quiet = CachingTimetable(plug, memory)
        main.prefetch(w.hbf.area, w.at(4))
        quiet.prefetchTransfers(main.known(w.hbf.area, w.at(4)), w.at(4))
        plug.online = false

        val areas = quiet.stationsNear(w.deutz.at, 400.0)
        assertEquals(listOf(w.deutz.id), areas.map { it.id })
        val next = quiet.departures(w.deutz.area, w.at(8)).single { it.id == "u44" }
        val trip = assertNotNull(main.trip(w.deutz.area, next))
        assertEquals("Köln-Stammheim", trip.last.name)
    }

    @Test
    fun `a remembered trip boards where you stand, not where it was first seen`() = runBlocking {
        val plug = Plug(w.timetable)
        val main = CachingTimetable(plug)
        main.prefetch(w.hbf.area, w.at(4))
        val u45 = main.departures(w.hbf.area, w.at(6)).single { it.id == "u45" }
        plug.online = false
        val trip = assertNotNull(main.trip(w.deutz.area, u45))
        assertEquals(w.deutz.id, trip.stops[trip.boardIndex].stationId)
        assertTrue(trip.boardIndex == 1)
    }

    @Test
    fun `a trip is loaded again when the board shows a new time`() = runBlocking {
        var loads = 0
        val inner = object : Timetable by w.timetable {
            override suspend fun trip(station: StationArea, departure: BoardDeparture) = w.timetable.trip(station, departure).also { loads++ }
        }
        val main = CachingTimetable(inner)
        val first = main.departures(w.hbf.area, w.at(4)).first()
        repeat(2) { main.trip(w.hbf.area, first) }
        assertEquals(1, loads)
        val later = first.copy(real = first.time + 30.minutes)
        repeat(2) { main.trip(w.hbf.area, later) }
        assertEquals(2, loads)
    }
}
