package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Bus mit dicht beieinanderliegenden Halten: richtiger Einstieg, schneller Ausstieg, Leiste nach Standort. */
class ExitAndProgressTest {
    private val w = TestWorld()

    /** Halte an einer geraden Straße nach Norden, 300 m auseinander: A, B, C, D, E. */
    private val stops = (0..4).map { TestWorld.Station(100L + it, "Halt ${'A' + it}", LatLon(50.90 + it * 0.0027, 6.90)) }
        .also { w.stations += it }

    private val bus = w.run("bus", "NE 9", *stops.mapIndexed { i, s -> TestWorld.Call(s, if (i == 0) null else 10 + i, if (i == 4) null else 10 + i) }.toTypedArray())
        .let { run -> w.runs[w.runs.lastIndex] = run; run }

    private val trip = CandidateTrip(
        BoardDeparture("bus", "NE 9", w.at(10), product = "bus"), with(w) { bus.calls.map { it.stop() } }, 0, stops.map { it.at },
    )

    /** Bus heißt Bus: Die Testwelt kennt keine Verkehrsmittel, hier zählt es (Ampeln, Gehtempo). */
    private val timetable = object : Timetable by w.timetable {
        override suspend fun departures(station: StationArea, around: Instant) = w.timetable.departures(station, around).map { it.copy(product = "bus") }
        override suspend fun trip(station: StationArea, departure: BoardDeparture) = w.timetable.trip(station, departure)?.let { t -> if (t.departure.id == "bus") t.copy(route = stops.map { it.at }) else t }
    }

    /** Spur aus Stücken: (Ziel, Dauer). Mit Geschwindigkeit wie vom GPS. */
    private fun track(start: LatLon, at: Instant, vararg legs: Pair<LatLon, Duration>): List<Fix> {
        val synth = TrackSynth(start, at)
        legs.forEach { (to, d) -> synth.moveTo(to, d) }
        val raw = synth.build()
        return raw.mapIndexed { i, f -> f.copy(speedMs = (raw.getOrNull(i - 1)?.let { Geo.speedMs(it, f) } ?: 0.0).toFloat()) }
    }

    private fun north(from: LatLon, m: Double) = LatLon(from.lat + m / 111_195, from.lon)

    /** Wie [run], mit Schritten vom Sensor alle 5 s, solange [walking] gilt. */
    private fun runWithSteps(track: List<Fix>, walking: (Instant) -> Boolean): Pair<Autopilot, List<Pair<Instant, JourneyState>>> = runBlocking {
        val pilot = Autopilot(timetable, w.t0, modelDecides = true)
        pilot to track.map { f ->
            if (walking(f.time)) pilot.handle(AutopilotInput.Steps(f.time))
            if (pilot.handle(AutopilotInput.Position(f)).any { it is AutopilotEffect.CheckIn }) pilot.handle(AutopilotInput.CheckedIn(f.time, "bus", 7))
            f.time to pilot.state
        }
    }

    private fun checkIns(steps: List<Triple<Instant, JourneyState, List<AutopilotEffect>>>) = steps.flatMap { it.third }.filterIsInstance<AutopilotEffect.CheckIn>()

    private fun run(track: List<Fix>): Pair<Autopilot, List<Triple<Instant, JourneyState, List<AutopilotEffect>>>> = runBlocking {
        val pilot = Autopilot(timetable, w.t0, modelDecides = true)
        pilot to track.map { f ->
            val e = pilot.handle(AutopilotInput.Position(f)).toMutableList()
            if (e.any { it is AutopilotEffect.CheckIn }) e += pilot.handle(AutopilotInput.CheckedIn(f.time, "bus", 7))
            Triple(f.time, pilot.state, e)
        }
    }

    // ------------------------------------------------------------------ Einstieg

    @Test
    fun `a bus that leaves early and stops again is boarded where I waited`() {
        // Der Bus fährt 25 s vor der Zeit los und hält gleich wieder: Vorher rutschte der Einstieg einen Halt weiter.
        val (_, steps) = run(track(stops[0].at, w.at(5), stops[0].at to 275.seconds, stops[1].at to 35.seconds, stops[1].at to 20.seconds,
            stops[2].at to 40.seconds, stops[2].at to 15.seconds, stops[3].at to 40.seconds))
        val checkIn = steps.flatMap { it.third }.filterIsInstance<AutopilotEffect.CheckIn>().single()
        assertEquals("Halt A", checkIn.trip.stops[checkIn.trip.boardIndex].name)
        val at = steps.first { (_, _, e) -> e.any { it is AutopilotEffect.CheckIn } }.first
        assertTrue(at <= w.at(10, 30), "checked in only at $at")
    }

    // ------------------------------------------------------------------ Ausstieg

    private val aboard = arrayOf(stops[0].at to 5.minutes, stops[1].at to 40.seconds, stops[1].at to 20.seconds, stops[2].at to 40.seconds)

    @Test
    fun `walking on along the bus route is an exit at the stop where the bus halted`() {
        // Aussteigen an C und die Straße entlang Richtung D laufen, genau auf der Strecke des Busses.
        val out = w.at(11, 40)
        val (pilot, steps) = run(track(stops[0].at, w.at(5), *aboard, stops[2].at to 5.seconds, north(stops[2].at, 250.0) to 210.seconds))
        val shown = steps.first { (it.second as? JourneyState.OnTrain)?.exitCheck?.visible == true && it.first >= out }
        assertTrue(shown.first - out <= 20.seconds, "check visible after ${shown.first - out}")
        val done = steps.first { it.second is JourneyState.Changing }
        assertTrue(done.first - out <= 60.seconds, "checked out after ${done.first - out}")
        assertEquals("Halt C", pilot.state.legs.single().exit?.name)
        assertEquals("Halt C", steps.flatMap { it.third }.filterIsInstance<AutopilotEffect.SetDestination>().last().stop.name)
        assertTrue(steps.none { it.second is JourneyState.WhichExit })
    }

    @Test
    fun `a long halt or a traffic jam at a stop is no exit`() {
        val (pilot, steps) = run(track(stops[0].at, w.at(5), *aboard, stops[2].at to 4.minutes, stops[3].at to 40.seconds, stops[3].at to 15.seconds))
        assertTrue(steps.none { it.second is JourneyState.Changing }, "checked out while the bus was standing")
        assertTrue(pilot.state is JourneyState.OnTrain, "after the jam: ${pilot.state}")
    }

    @Test
    fun `still on board ends the check at this stop`() {
        val watch = ExitWatch(onRoad = true)
        val t = track(stops[0].at, w.at(10), stops[2].at to 80.seconds, north(stops[2].at, 60.0) to 50.seconds)
        t.forEach { watch.onFix(trip, it) }
        assertNotNull(watch.check)
        watch.decline()
        track(t.last().at, t.last().time, north(t.last().at, 30.0) to 30.seconds).forEach { assertNull(watch.onFix(trip, it)) }
    }

    @Test
    fun `after tapping still on board nothing checks me out while the bus stands`() = declined(destination = null)

    @Test
    fun `not even at the destination I named`() = declined(destination = stops[2].id)

    private fun declined(destination: Long?) = runBlocking {
        val pilot = Autopilot(timetable, w.t0, destinationStationId = destination, modelDecides = true)
        var tapped = false
        for (f in track(stops[0].at, w.at(5), *aboard, stops[2].at to 6.minutes)) {
            if (pilot.handle(AutopilotInput.Position(f)).any { it is AutopilotEffect.CheckIn }) pilot.handle(AutopilotInput.CheckedIn(f.time, "bus", 7))
            if (!tapped && (pilot.state as? JourneyState.OnTrain)?.exitCheck?.visible == true) {
                tapped = true
                pilot.handle(AutopilotInput.StillOnBoard(f.time))
            }
            assertTrue(pilot.state !is JourneyState.Changing, "checked out at ${f.time} against the tap")
        }
        assertTrue(tapped)
    }

    @Test
    fun `the check uses refreshed times of its stop`() {
        val watch = ExitWatch(onRoad = true)
        val t = track(stops[0].at, w.at(10), stops[2].at to 80.seconds, stops[2].at to 20.seconds)
        t.forEach { watch.onFix(trip, it) }
        val late = trip.withTimes(trip.stops.map { s -> s.copy(departureReal = s.departurePlanned?.plus(5.minutes)) })
        assertTrue(late.stops.any { it === watch.onFix(late, t.last().copy(time = t.last().time + 5.seconds))?.stop })
    }

    @Test
    fun `steps make it sure faster`() {
        fun sureAfter(steps: Boolean): Instant {
            val watch = ExitWatch(onRoad = true)
            return track(stops[0].at, w.at(10), stops[2].at to 80.seconds, north(stops[2].at, 150.0) to 120.seconds).first { f ->
                watch.onFix(trip, f)
                if (steps) watch.onSteps()
                watch.confirmed(f.time)
            }.time
        }
        assertTrue(sureAfter(true) < sureAfter(false))
    }

    @Test
    fun `coming up far away ends the check at the stop before the tunnel`() {
        val watch = ExitWatch(onRoad = false)
        val stand = track(stops[0].at, w.at(10), stops[2].at to 80.seconds, stops[2].at to 20.seconds)
        stand.forEach { watch.onFix(trip, it) }
        assertNotNull(watch.check)
        val up = Fix(north(stops[4].at, 60.0), stand.last().time + 5.minutes, 10f, 1.3f)
        assertTrue(watch.onFix(trip, up)?.stop?.stationId != stops[2].id)
    }

    @Test
    fun `steps that arrive late still count for the walk before them`() {
        fun chance(proof: (Int, Int) -> Boolean): Double {
            val watch = ExitWatch(onRoad = true)
            val stand = track(stops[0].at, w.at(10), stops[2].at to 80.seconds)
            stand.forEach { watch.onFix(trip, it, afoot = false) }
            val walk = track(stops[2].at, stand.last().time, north(stops[2].at, 18.0) to 15.seconds).drop(1)
            walk.forEachIndexed { i, f -> watch.onFix(trip, f, afoot = proof(i, walk.lastIndex)) }
            return watch.check!!.probability
        }
        val never = chance { _, _ -> false }
        val late = chance { i, last -> i == last }
        val always = chance { _, _ -> true }
        assertTrue(late > never && always - late < 0.05, "never $never, late $late, always $always")
    }

    @Test
    fun `riding on right after the exit opens the ride again`() {
        // Der Bus kriecht 70 s im Gehtempo durch die Baustelle: Das sieht aus wie Gehen. Danach fährt er weiter.
        val creep = north(stops[2].at, 85.0)
        val (pilot, steps) = run(track(stops[0].at, w.at(5), *aboard, creep to 70.seconds, stops[4].at to 50.seconds))
        assertTrue(steps.any { it.second is JourneyState.Changing }, "this test needs the wrong exit first")
        assertTrue(pilot.state is JourneyState.OnTrain && pilot.state.legs.isEmpty(), "not reopened: ${pilot.state}")
        assertEquals("Halt E", steps.flatMap { it.third }.filterIsInstance<AutopilotEffect.SetDestination>().last().stop.name)
    }

    // ------------------------------------------------------------------ Fälle aus der Praxis

    @Test
    fun `getting up early in the bus is no exit`() {
        // Schon 20 s vor C zur Tür gehen, dann steigt man doch erst an D aus. Schritte allein dürfen nicht reichen.
        val c = w.at(11, 40)
        val (pilot, steps) = runWithSteps(track(stops[0].at, w.at(5), *aboard, stops[2].at to 25.seconds, stops[3].at to 40.seconds, stops[3].at to 5.seconds,
            north(stops[3].at, 90.0) to 75.seconds)) { it in (c - 20.seconds)..(c + 25.seconds) }
        val out = steps.first { it.second is JourneyState.Changing }
        assertTrue(out.first >= w.at(12, 45), "checked out too early: ${out.first}")
        assertEquals("Halt D", pilot.state.legs.single().exit?.name)
    }

    @Test
    fun `walking all the way to the next stop keeps the exit where I got off`() {
        val (pilot, steps) = run(track(stops[0].at, w.at(5), *aboard, stops[2].at to 5.seconds, stops[3].at to 240.seconds, stops[3].at to 120.seconds))
        assertEquals("Halt C", pilot.state.legs.single().exit?.name)
        assertEquals(listOf("Halt C"), steps.flatMap { it.third }.filterIsInstance<AutopilotEffect.SetDestination>().map { it.stop.name }.distinct())
        assertEquals(1, checkIns(steps).size)
    }

    @Test
    fun `a bus that leaves without me is never checked in`() {
        for (after in listOf(stops[0].at, north(stops[0].at, 700.0))) { // Stehen bleiben oder seine Strecke entlanglaufen.
            val (pilot, steps) = run(track(stops[0].at, w.at(5), stops[0].at to 7.minutes, after to 10.minutes))
            assertEquals(emptyList(), checkIns(steps).map { it.trip.departure.line })
            assertTrue(pilot.state.legs.isEmpty() && pilot.state !is JourneyState.OnTrain, "still riding: ${pilot.state}")
        }
    }

    @Test
    fun `changing at the same stop closes one ride and opens the next`() {
        val far = (1..3).map { TestWorld.Station(200L + it, "Ost $it", LatLon(stops[2].at.lat, stops[2].at.lon + it * 0.006)) }
        w.stations += far
        w.run("next", "NE 8", TestWorld.Call(stops[2], null, 13), TestWorld.Call(far[0], 14, 14), TestWorld.Call(far[1], 15, 15), TestWorld.Call(far[2], 16, null))
        val (pilot, steps) = run(track(stops[0].at, w.at(5), *aboard, north(stops[2].at, 15.0) to 15.seconds, stops[2].at to 15.seconds, stops[2].at to 50.seconds,
            far[0].at to 55.seconds, far[0].at to 5.seconds, far[1].at to 55.seconds, far[1].at to 5.seconds, far[2].at to 50.seconds))
        assertEquals(listOf("NE 9", "NE 8"), checkIns(steps).map { it.trip.departure.line })
        val offered = steps.mapNotNull { it.second as? JourneyState.Changing }.flatMap { it.prospects }.map { it.trip.departure.line }.toSet()
        assertEquals(setOf("NE 8"), offered) // Der verlassene Bus steht nicht mehr zur Wahl.
        val second = checkIns(steps).last().trip
        assertEquals("Halt C", second.stops[second.boardIndex].name)
        assertEquals("Halt C", pilot.state.legs.first().exit?.name)
    }

    @Test
    fun `a detour of 200 m neither ends the ride nor freezes the bar`() {
        fun east(p: LatLon) = LatLon(p.lat, p.lon + 200 / 70_200.0)
        val (_, steps) = run(track(stops[0].at, w.at(5), stops[0].at to 5.minutes, stops[1].at to 40.seconds, stops[1].at to 20.seconds, east(north(stops[1].at, 30.0)) to 20.seconds,
            east(stops[2].at) to 30.seconds, north(stops[2].at, 60.0) to 20.seconds, stops[3].at to 30.seconds, stops[3].at to 10.seconds, north(stops[3].at, 150.0) to 20.seconds))
        assertTrue(steps.none { it.second is JourneyState.Changing || it.second is JourneyState.Waiting && it.first > w.at(11) })
        val last = assertNotNull((steps.last().second as? JourneyState.OnTrain)?.progress)
        assertEquals("Halt D" to "Halt E", trip.stops[last.prev].name to trip.stops[last.next].name)
        assertEquals(0.5f, last.fraction, 0.1f)
    }

    @Test
    fun `the bar waits while far off the route and catches up again`() {
        val tracker = ProgressTracker()
        val before = tracker.onFix(trip, fix(150.0, w.at(10, 30), 8f))
        val off = LatLon(stops[1].at.lat, stops[1].at.lon + 0.01) // 700 m daneben
        assertEquals(before, tracker.onFix(trip, Fix(off, w.at(11), 6f, 8f)))
        assertEquals(3, tracker.onFix(trip, fix(750.0, w.at(12, 30), 8f))?.next)
    }

    @Test
    fun `at the terminus I am out soon and nobody claims the bus drove on`() {
        val (pilot, steps) = run(track(stops[0].at, w.at(5), *aboard, stops[2].at to 20.seconds, stops[3].at to 40.seconds, stops[3].at to 20.seconds, stops[4].at to 40.seconds,
            stops[4].at to 5.minutes))
        val out = steps.first { it.second is JourneyState.Changing || it.second is JourneyState.Finished }
        assertTrue(out.first - w.at(13, 40) in 0.seconds..100.seconds, "out at ${out.first}")
        assertEquals("Halt E", pilot.state.legs.single().exit?.name)
        assertTrue(steps.none { (it.second as? JourneyState.OnTrain)?.exitCheck?.reasons?.contains(ExitReason.VehicleLeft) == true && (it.second as JourneyState.OnTrain).exitCheck?.stop?.name == "Halt E" })
    }

    @Test
    fun `rolling slowly through a request stop shows no check`() {
        val (_, steps) = run(track(stops[0].at, w.at(5), stops[0].at to 5.minutes, north(stops[1].at, -10.0) to 40.seconds, north(stops[1].at, 10.0) to 10.seconds, stops[2].at to 35.seconds, stops[3].at to 35.seconds))
        assertTrue(steps.none { (it.second as? JourneyState.OnTrain)?.exitCheck?.visible == true })
        assertTrue(steps.last().second is JourneyState.OnTrain)
    }

    // ------------------------------------------------------------------ Leiste

    private fun fix(m: Double, at: Instant, v: Float) = Fix(north(stops[0].at, m), at, 6f, v)

    @Test
    fun `the bar follows the position, not the clock`() {
        // Laut Fahrplan wäre der Bus um 10:12 an C. Er steht aber erst auf halbem Weg nach B.
        val p = assertNotNull(ProgressTracker().onFix(trip, fix(150.0, w.at(12), 0f)))
        val v = trip.progressAt(p, w.at(12, 10))
        assertEquals("Halt A" to "Halt B", trip.stops[v.prev].name to trip.stops[v.next].name)
        assertEquals(0.5f, v.fraction, 0.03f) // Steht: läuft auch in den 10 s danach nicht weiter.
        assertEquals(90.0, p.delay.inWholeSeconds.toDouble(), 3.0)
        assertEquals(false, v.estimated)
    }

    @Test
    fun `between two fixes the bar moves on at timetable speed but never arrives by itself`() {
        val p = assertNotNull(ProgressTracker().onFix(trip, fix(60.0, w.at(10, 12), 8f)))
        val soon = trip.progressAt(p, w.at(10, 22)).fraction
        assertTrue(soon > p.fraction + 0.1f && soon < p.fraction + 0.25f, "$soon from ${p.fraction}")
        assertTrue(trip.progressAt(p, w.at(11, 30)).let { it.next == 1 && it.fraction < 1f })
    }

    @Test
    fun `without position the clock takes over with the measured delay`() {
        val tracker = ProgressTracker()
        tracker.onFix(trip, fix(150.0, w.at(12), 8f))
        val p = assertNotNull(tracker.onFix(trip, fix(150.0, w.at(12), 8f))) // 90 s zu spät
        val v = trip.progressAt(p, w.at(14))
        assertTrue(v.estimated)
        assertEquals("Halt C", trip.stops[v.prev].name) // 10:14 minus 90 s = 10:12:30
    }

    @Test
    fun `fresh times replace the old ones and keep the rest`() {
        val late = trip.stops.map { s -> s.copy(arrivalReal = s.arrivalPlanned?.plus(3.minutes), departureReal = s.departurePlanned?.plus(3.minutes)) }
        val fresh = trip.withTimes(late)
        assertEquals(w.at(14), fresh.stops[1].arrival)
        assertEquals(trip.boardIndex, fresh.boardIndex)
        assertEquals(trip, trip.withTimes(late.drop(1))) // Andere Halte: lieber nichts ändern.
    }

    @Test
    fun `times are asked again when approaching and after leaving a stop`() {
        val (_, steps) = run(track(stops[0].at, w.at(5), *aboard, stops[2].at to 15.seconds, stops[3].at to 40.seconds, stops[3].at to 15.seconds, stops[4].at to 40.seconds))
        val asked = steps.filter { s -> s.third.any { it is AutopilotEffect.RefreshTrip } }.map { it.first }
        assertTrue(asked.size >= 3, "asked at $asked")
        assertTrue(asked.zipWithNext().all { (a, b) -> b - a >= 30.seconds }, "too often: $asked")
    }

    @Test
    fun `close stops do not keep ExitWatch stuck on the previous stop after one fast fix`() {
        // Zwei Halte 170 m auseinander: Nach einer schnellen Ortung dazwischen muss ExitWatch auf den neuen Halt wechseln.
        val nearStops = listOf(
            TestWorld.Station(200L, "Halt 1", LatLon(50.90, 6.90)),
            TestWorld.Station(201L, "Halt 2", north(LatLon(50.90, 6.90), 500.0)),
            TestWorld.Station(202L, "Halt 3", north(LatLon(50.90, 6.90), 670.0)),
            TestWorld.Station(203L, "Halt 4", north(LatLon(50.90, 6.90), 1100.0)),
        )
        val nearTrip = CandidateTrip(
            BoardDeparture("near", "812", w.at(10), product = "bus"),
            nearStops.mapIndexed { i, s -> TripStop(s.id, s.name, s.at, arrivalPlanned = if (i == 0) null else w.at(10 + i), departurePlanned = if (i == 3) null else w.at(10 + i)) },
            0, nearStops.map { it.at },
        )
        val watch = ExitWatch(onRoad = true)
        watch.onFix(nearTrip, Fix(north(nearStops[0].at, 200.0), w.at(10, 30), 10f, 8f))
        watch.onFix(nearTrip, Fix(nearStops[1].at, w.at(11, 0), 10f, 0f))
        // Einzige schnelle Ortung zwischen Halt 2 und Halt 3, noch unter 150 m von Halt 2 entfernt.
        watch.onFix(nearTrip, Fix(north(nearStops[1].at, 75.0), w.at(11, 18), 10f, 5.2f))
        // Langsam an Halt 3 angekommen und dort weggegangen.
        watch.onFix(nearTrip, Fix(nearStops[2].at, w.at(11, 36), 10f, 1.5f), afoot = true)
        val check = watch.onFix(nearTrip, Fix(north(nearStops[2].at, 20.0), w.at(11, 52), 10f, 1.3f), afoot = true)
        assertEquals("Halt 3", check?.stop?.name)
    }

    @Test
    fun `steppedOffAt does not jump back to the previous stop when the bus slowed without a standstill fix`() = runBlocking {
        // An Halt B kurz gestanden (v=0), dann schnell nach Halt C gefahren, dort bei v=1,4 m/s ausgestiegen und losgegangen.
        val pilot = Autopilot(timetable, w.t0, modelDecides = true)
        val rideFixes = track(stops[0].at, w.at(5), stops[0].at to 5.minutes, stops[1].at to 40.seconds, stops[1].at to 20.seconds) + listOf(
            Fix(north(stops[1].at, 160.0), w.at(11, 20), 9f, 7.5f),
            Fix(stops[2].at, w.at(11, 40), 9f, 1.4f),
            Fix(north(stops[2].at, 12.0), w.at(11, 55), 9f, 1.1f),
            Fix(north(stops[2].at, 32.0), w.at(12, 10), 9f, 1.4f),
            Fix(north(stops[2].at, 55.0), w.at(12, 25), 9f, 1.3f),
            Fix(north(stops[2].at, 78.0), w.at(12, 40), 9f, 1.3f),
        )
        val walkFrom = w.at(11, 58)
        for (f in rideFixes) {
            val walking = f.time >= walkFrom
            pilot.handle(AutopilotInput.Shaking(f.time, if (walking) Shake.Walking else Shake.Rolling))
            if (walking) {
                pilot.handle(AutopilotInput.Steps(f.time - 5.seconds))
                pilot.handle(AutopilotInput.Steps(f.time))
            }
            if (pilot.handle(AutopilotInput.Position(f)).any { it is AutopilotEffect.CheckIn }) {
                pilot.handle(AutopilotInput.CheckedIn(f.time, "bus", 7))
            }
        }
        assertEquals("Halt C", pilot.state.legs.single().exit?.name)
    }

    @Test
    fun `delayed bus arriving at penultimate stop near terminus does not force terminus exit`() = runBlocking {
        // Vorletzter Halt liegt 175 m vor dem Endhalt. Bus kommt 1 min zu spät am vorletzten Halt an, Fahrgast steigt dort aus.
        val nearWorld = TestWorld()
        val s = listOf(
            TestWorld.Station(300L, "Start", LatLon(50.90, 6.90)),
            TestWorld.Station(301L, "Mitte", north(LatLon(50.90, 6.90), 500.0)),
            TestWorld.Station(302L, "Vorletzter", north(LatLon(50.90, 6.90), 900.0)),
            TestWorld.Station(303L, "Endhalt", north(LatLon(50.90, 6.90), 1075.0)),
        )
        nearWorld.stations += s
        nearWorld.run("b1", "561", TestWorld.Call(s[0], null, 10), TestWorld.Call(s[1], 11, 11), TestWorld.Call(s[2], 12, 12), TestWorld.Call(s[3], 13, null))
        val busTable = object : Timetable by nearWorld.timetable {
            override suspend fun departures(station: StationArea, around: Instant) = nearWorld.timetable.departures(station, around).map { it.copy(product = "bus") }
        }
        val pilot = Autopilot(busTable, nearWorld.t0, modelDecides = true)
        val fixes = track(s[0].at, nearWorld.at(5), s[0].at to 5.minutes, s[1].at to 90.seconds, s[1].at to 30.seconds, north(s[2].at, -30.0) to 60.seconds) + listOf(
            // Langsam an Vorletzter angekommen (13:05 -> Endhalt wäre laut Fahrplan schon da!), dann zu Fuß weg.
            Fix(north(s[2].at, -15.0), nearWorld.at(13, 5), 6f, 3.3f),
            Fix(s[2].at, nearWorld.at(13, 15), 6f, 0.5f),
            Fix(north(s[2].at, 15.0), nearWorld.at(13, 30), 6f, 1.3f),
            Fix(north(s[2].at, 35.0), nearWorld.at(13, 45), 6f, 1.3f),
            Fix(north(s[2].at, 55.0), nearWorld.at(14, 0), 6f, 1.3f),
            Fix(north(s[2].at, 75.0), nearWorld.at(14, 15), 6f, 1.3f),
        )
        for (f in fixes) {
            val walk = f.time >= nearWorld.at(13, 15)
            pilot.handle(AutopilotInput.Shaking(f.time, if (walk) Shake.Walking else Shake.Rolling))
            if (walk) {
                pilot.handle(AutopilotInput.Steps(f.time - 5.seconds))
                pilot.handle(AutopilotInput.Steps(f.time))
            }
            if (pilot.handle(AutopilotInput.Position(f)).any { it is AutopilotEffect.CheckIn }) {
                pilot.handle(AutopilotInput.CheckedIn(f.time, "b1", 1))
            }
        }
        assertEquals("Vorletzter", pilot.state.legs.single().exit?.name)
    }

    @Test
    fun `transfer exit picks the boarding stop of the next leg rather than an earlier stop within 400 m`() = runBlocking {
        // Halt B liegt 250 m vor Halt C; die zweite Linie fährt an Halt C ab -> Ausstieg der ersten Linie muss Halt C sein, nicht Halt B.
        val tWorld = TestWorld()
        val a = TestWorld.Station(400L, "Halt A", LatLon(50.90, 6.90))
        val b = TestWorld.Station(401L, "Halt B", north(a.at, 500.0))
        val c = TestWorld.Station(402L, "Halt C", north(a.at, 750.0))
        val d = TestWorld.Station(403L, "Halt D", north(a.at, 1300.0))
        val e1 = TestWorld.Station(404L, "Ost 1", LatLon(c.at.lat, c.at.lon + 0.006))
        val e2 = TestWorld.Station(405L, "Ost 2", LatLon(c.at.lat, c.at.lon + 0.012))
        tWorld.stations += listOf(a, b, c, d, e1, e2)
        tWorld.run("leg1", "10", TestWorld.Call(a, null, 10), TestWorld.Call(b, 11, 11), TestWorld.Call(c, 12, 12), TestWorld.Call(d, 14, null))
        tWorld.run("leg2", "20", TestWorld.Call(c, null, 14), TestWorld.Call(e1, 15, 15), TestWorld.Call(e2, 16, null))
        val busTable = object : Timetable by tWorld.timetable {
            override suspend fun departures(station: StationArea, around: Instant) = tWorld.timetable.departures(station, around).map { it.copy(product = "bus") }
        }
        val pilot = Autopilot(busTable, tWorld.t0, modelDecides = true)
        val fixes = track(a.at, tWorld.at(5), a.at to 5.minutes, b.at to 50.seconds, b.at to 10.seconds, c.at to 50.seconds, c.at to 130.seconds, e1.at to 55.seconds, e1.at to 5.seconds, e2.at to 55.seconds, e2.at to 60.seconds)
        var status = 1L
        for (f in fixes) {
            val changing = f.time in tWorld.at(12)..tWorld.at(13, 50)
            pilot.handle(AutopilotInput.Shaking(f.time, if (changing) Shake.Walking else Shake.Rolling))
            if (changing) pilot.handle(AutopilotInput.Steps(f.time))
            for (eff in pilot.handle(AutopilotInput.Position(f))) {
                if (eff is AutopilotEffect.CheckIn) pilot.handle(AutopilotInput.CheckedIn(f.time, eff.trip.departure.id, status++))
            }
        }
        assertEquals("Halt C", pilot.state.legs.first().exit?.name)
    }

    @Test
    fun `provisional check-in is cancelled after driving far off-route without passing two stops`() = runBlocking {
        // Bus fährt nach Norden, Handy biegt nach Halt 1 (nur 1 Halt passiert) weit nach Osten ab (z. B. Auto): Check-in löschen.
        val cWorld = TestWorld()
        val s = (0..9).map { TestWorld.Station(500L + it, "Nord $it", north(LatLon(50.90, 6.90), it * 500.0)) }
        cWorld.stations += s
        cWorld.run("b1", "815", *s.mapIndexed { i, st -> TestWorld.Call(st, if (i == 0) null else 10 + i, if (i == 9) null else 10 + i) }.toTypedArray())
        val busTable = object : Timetable by cWorld.timetable {
            override suspend fun departures(station: StationArea, around: Instant) = cWorld.timetable.departures(station, around).map { it.copy(product = "bus") }
            override suspend fun trip(station: StationArea, departure: BoardDeparture) = cWorld.timetable.trip(station, departure)?.copy(route = s.map { it.at })
        }
        val pilot = Autopilot(busTable, cWorld.t0, modelDecides = true)
        fun east(p: LatLon, m: Double) = LatLon(p.lat, p.lon + m / 70_200.0)
        val turn = north(s[0].at, 750.0)
        val fixes = track(s[0].at, cWorld.at(5), s[0].at to 5.minutes, s[1].at to 55.seconds, s[1].at to 5.seconds, turn to 30.seconds,
            east(turn, 2_500.0) to 150.seconds, east(turn, 5_500.0) to 180.seconds)
        val deleted = mutableListOf<Long>()
        var checkedIn = false
        for (f in fixes) {
            for (eff in pilot.handle(AutopilotInput.Position(f))) {
                if (eff is AutopilotEffect.CheckIn) {
                    checkedIn = true
                    pilot.handle(AutopilotInput.CheckedIn(f.time, eff.trip.departure.id, 99L))
                }
                if (eff is AutopilotEffect.DeleteStatus) deleted += eff.statusId
            }
        }
        assertTrue(checkedIn, "expected provisional check-in before turning off-route")
        assertEquals(listOf(99L), deleted)
        assertTrue(pilot.state.legs.isEmpty())
    }
}
