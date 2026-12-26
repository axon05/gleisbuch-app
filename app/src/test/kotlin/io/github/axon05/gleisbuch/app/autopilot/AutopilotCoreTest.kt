package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class AutopilotCoreTest {
    // Öffentliche Bahnhofslagen.
    private val kolnHbf = LatLon(50.9430, 6.9586)
    private val deutz = LatLon(50.9406, 6.9746) // Osten
    private val ehrenfeld = LatLon(50.9515, 6.9175) // Westen
    private val area = StationArea(8000207, "Köln Hbf", kolnHbf)
    private val t0 = Instant.parse("2026-12-22T10:00:00Z")
    private fun at(min: Int, sec: Int = 0) = t0 + min.minutes + sec.seconds

    /** Läuft eine Spur durch Filter und Bahnhofsbeobachtung, wie es der Recorder später tut. */
    private fun watch(track: List<Fix>): List<StationEvent> {
        val filter = FixFilter()
        val station = StationWatch(area)
        return track.filter { filter.check(it) == FixFilter.Verdict.Good }.flatMap { station.onFix(it) }
    }

    /** Zu Fuß von Westen zum Bahnhof (8 min), 5 min warten, um 10:13 mit dem Zug nach Deutz (2 min). */
    private fun boardingTrack() = TrackSynth(LatLon(50.9430, 6.9500), t0)
        .moveTo(kolnHbf, 8.minutes)
        .stay(5.minutes)
        .moveTo(deutz, 2.minutes)
        .build()

    @Test
    fun `train departure is detected with interpolated time`() {
        val events = watch(boardingTrack())
        assertTrue(events.any { it is StationEvent.Entered })
        assertTrue(events.any { it is StationEvent.Dwelling })
        val departed = events.filterIsInstance<StationEvent.Departed>().single()
        // Wahrer Moment am 300-m-Rand: Anteil 300 m an der Strecke bis Deutz, ab 10:13.
        val share = area.radiusM / Geo.distanceM(kolnHbf, deutz)
        val truth = at(13) + 2.minutes * share
        assertTrue(abs((departed.at - truth).inWholeSeconds) <= 20, "error ${departed.at - truth}")
        assertTrue(departed.speedKmh > 20)
        assertTrue(Geo.angleBetween(departed.bearingDeg, Geo.bearingDeg(kolnHbf, deutz)) < 10)
    }

    @Test
    fun `walking out of the station is no departure`() {
        val track = TrackSynth(LatLon(50.9430, 6.9500), t0)
            .moveTo(kolnHbf, 8.minutes)
            .stay(1.minutes)
            .moveTo(LatLon(50.9430, 6.9680), 8.minutes) // ~650 m in 8 min, Fußgängertempo
            .build()
        val events = watch(track)
        assertTrue(events.any { it is StationEvent.WalkedOut })
        assertTrue(events.none { it is StationEvent.Departed })
    }

    @Test
    fun `a ferry leaving at 14 km per hour is a departure`() {
        val track = TrackSynth(LatLon(50.9430, 6.9500), t0)
            .moveTo(kolnHbf, 8.minutes)
            .stay(5.minutes)
            .moveTo(LatLon(50.9430, 7.0010), 13.minutes) // ~3 km in 13 min, Fährtempo
            .build()
        val events = watch(track)
        assertTrue(events.none { it is StationEvent.WalkedOut })
        val departed = events.filterIsInstance<StationEvent.Departed>().single()
        assertTrue(abs((departed.at - at(14)).inWholeSeconds) <= 60, "at ${departed.at}")
    }

    @Test
    fun `a departure is kept when the next stop takes over after one fix`() {
        val station = StationWatch(area)
        // Warten am Bahnsteig, dann eine einzige Ortung 700 m weiter mit 23 m/s, bevor der nächste Halt übernimmt.
        for (s in 0..60 step 5) station.onFix(Fix(kolnHbf, at(10, s), 8f, 0.2f))
        val far = Fix(LatLon(50.9430, 6.9686), at(11, 30), 8f, 23f)
        assertTrue(station.onFix(far).none { it is StationEvent.Departed })
        val departed = assertNotNull(station.leaving(far))
        assertTrue(departed.at <= at(11, 30) && departed.at >= at(11))
        // Wer nur zu Fuß gegangen ist, fährt beim Wechsel nicht ab.
        val walker = StationWatch(area)
        for (s in 0..60 step 5) walker.onFix(Fix(kolnHbf, at(10, s), 8f, 0.2f))
        assertNull(walker.leaving(Fix(LatLon(50.9430, 6.9686), at(18), 8f, 1.3f)))
    }

    @Test
    fun `jogging out of the station is no departure`() {
        val track = TrackSynth(LatLon(50.9430, 6.9500), t0)
            .moveTo(kolnHbf, 8.minutes)
            .stay(1.minutes)
            .moveTo(LatLon(50.9430, 6.9750), 8.minutes) // ~1,15 km in 8 min, ~9 km/h
            .build()
        val events = watch(track)
        assertTrue(events.any { it is StationEvent.WalkedOut })
        assertTrue(events.none { it is StationEvent.Departed })
    }

    @Test
    fun `passing through on a train without stopping is no boarding`() {
        val track = TrackSynth(ehrenfeld, t0).moveTo(deutz, 4.minutes).build()
        val events = watch(track)
        assertTrue(events.none { it is StationEvent.Dwelling })
        assertTrue(events.none { it is StationEvent.Departed })
    }

    @Test
    fun `filter drops inaccurate fixes and impossible jumps`() {
        val f = FixFilter()
        assertEquals(FixFilter.Verdict.Good, f.check(Fix(kolnHbf, at(0), 10f)))
        assertEquals(FixFilter.Verdict.MovementOnly, f.check(Fix(deutz, at(0, 5), 120f)))
        // 1,1 km in 5 s wären knapp 800 km/h.
        assertEquals(FixFilter.Verdict.Dropped, f.check(Fix(deutz, at(0, 10), 10f)))
        assertEquals(FixFilter.Verdict.Good, f.check(Fix(deutz, at(2), 10f)))
    }

    @Test
    fun `a far next stop in the other direction stays in, just weaker`() {
        // IC ohne Halt bis Bonn: Luftlinie nach Süden, der Zug fährt erst nach Nordwesten aus dem Bahnhof.
        val bonn = LatLon(50.7320, 7.0970)
        val far = listOf(
            BoardDeparture("ic", "IC 2040", planned = at(13), nextStop = bonn),
            BoardDeparture("re", "RE 5", planned = at(13), nextStop = deutz),
        )
        val west = StationEvent.Departed(area, at(13, 10), Geo.bearingDeg(kolnHbf, ehrenfeld), speedKmh = 45.0)
        val ranked = Candidates.rank(west, far)
        assertTrue(ranked.any { it.departure.id == "ic" }, "the IC must stay a candidate")
        assertTrue(ranked.none { it.departure.id == "re" }, "a near next stop in the other direction is still out")
    }

    private fun departedAt(time: Instant) =
        StationEvent.Departed(area, time, Geo.bearingDeg(kolnHbf, deutz), speedKmh = 45.0)

    private val board = listOf(
        BoardDeparture("re5", "RE 5", planned = at(12), real = at(13), nextStop = deutz),
        BoardDeparture("s19", "S 19", planned = at(13), nextStop = ehrenfeld), // Gegenrichtung
        BoardDeparture("rb25", "RB 25", planned = at(25), nextStop = deutz), // viel später
        BoardDeparture("ice", "ICE 10", planned = at(13), cancelled = true, nextStop = deutz),
        BoardDeparture("bus", "Bus 132", planned = at(12)), // Richtung unbekannt
    )

    @Test
    fun `right train is ranked first, wrong direction and cancelled are gone`() {
        val ranked = Candidates.rank(departedAt(at(13, 20)), board)
        assertEquals(listOf("re5", "bus"), ranked.map { it.departure.id })
        assertEquals("re5", assertNotNull(Candidates.likely(ranked)).departure.id)
        assertEquals(1.0, ranked.sumOf { it.confidence }, 1e-9)
    }

    @Test
    fun `stale data widens the time window`() {
        val late = departedAt(at(17))
        assertTrue(Candidates.rank(late, board, stale = true).any { it.departure.id == "re5" })
        // Ohne alte Daten nur, weil sonst gar nichts passt: dann als Notnagel, nie vor einem pünktlichen Zug.
        val normal = Candidates.rank(late, board)
        assertTrue(normal.none { it.departure.id == "re5" } || normal.all { it.score <= normal.first { c -> c.departure.id == "re5" }.score })
    }

    @Test
    fun `planned leg helps but does not decide alone`() {
        val two = listOf(
            BoardDeparture("a", "RE 1", planned = at(13), nextStop = deutz),
            BoardDeparture("b", "RE 9", planned = at(14), nextStop = deutz),
        )
        val departed = departedAt(at(13, 10))
        assertEquals("a", Candidates.rank(departed, two).first().departure.id)
        assertEquals("b", Candidates.rank(departed, two, planned = setOf("b")).first().departure.id)
        // Gegenrichtung bleibt draußen, auch wenn sie im Plan steht, solange es etwas Passendes gibt.
        val wrong = listOf(BoardDeparture("c", "S 19", planned = at(13), nextStop = ehrenfeld))
        assertTrue(Candidates.rank(departed, wrong + two, planned = setOf("c")).none { it.departure.id == "c" })
        // Gibt es sonst nichts, bleibt sie als schwacher Notnagel drin; die Prüfung unterwegs entscheidet.
        assertTrue(Candidates.rank(departed, wrong, planned = setOf("c")).all { it.score < 0.5 })
    }

    @Test
    fun `two close candidates are not called likely`() {
        val two = listOf(
            BoardDeparture("a", "RE 1", planned = at(13), nextStop = deutz),
            BoardDeparture("b", "RE 9", planned = at(13, 30), nextStop = deutz),
        )
        assertNull(Candidates.likely(Candidates.rank(departedAt(at(13, 15)), two)))
    }

    @Test
    fun `simulated source plays the track in order and scales the pauses`() = runBlocking {
        val track = boardingTrack()
        val pauses = mutableListOf<Duration>()
        val played = SimulatedLocationSource(track, speed = 10.0, pause = { pauses += it }).fixes().toList()
        assertEquals(track, played)
        assertEquals(track.size - 1, pauses.size)
        assertEquals(0.5.seconds, pauses.first()) // 5 s Abstand, zehnmal schneller
    }
}
