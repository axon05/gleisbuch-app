package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Einzelregeln des Autopiloten, jede für sich. */
class AutopilotRulesTest {
    private val w = TestWorld()

    // ------------------------------------------------------------------ Bewegung und Ortungsplan

    @Test
    fun `motion from speed`() {
        val m = MotionClassifier()
        val walk = TrackSynth(w.hbf.at, w.t0).moveTo(LatLon(50.9430, 6.9620), 3.minutes).build() // ~240 m in 3 min
        assertEquals(Motion.Walking, walk.map { m.onFix(it) }.last())
        m.clear()
        val still = TrackSynth(w.hbf.at, w.t0).stay(1.minutes).build()
        assertEquals(Motion.Still, still.map { m.onFix(it) }.last())
        m.clear()
        val train = TrackSynth(w.hbf.at, w.t0).moveTo(w.deutz.at, 1.minutes).build()
        assertEquals(Motion.InVehicle, train.map { m.onFix(it) }.last())
    }

    @Test
    fun `sampling is precise only where it matters`() {
        fun plan(near: Boolean = false, edge: Boolean = false, sep: Boolean = false, motion: Motion = Motion.InVehicle) =
            Sampling.plan(Sampling.Situation(near, edge, sep, motion))
        assertEquals(Sampling.PRECISE, plan(near = true))
        assertEquals(Sampling.PRECISE, plan(edge = true))
        assertEquals(Sampling.NORMAL, plan(sep = true))
        // Auch zwischen den Halten dicht genug, um die Fahrt dauernd nachzurechnen.
        assertEquals(Sampling.NORMAL, plan())
        assertEquals(Sampling.SAVING, plan(motion = Motion.Still))
        assertFalse(Sampling.SAVING.highAccuracy)
    }

    @Test
    fun `speed over a window ignores standing jitter`() {
        val speeds = SpeedWindow()
        // 15 m hin und her alle 5 s: von Ortung zu Ortung ~11 km/h, im Fenster fast null.
        val jitter = (0..12).map { i -> Fix(LatLon(50.9430, 6.9586 + if (i % 2 == 0) 0.0 else 0.0002), w.at(0, i * 5), 10f) }
        val last = jitter.map { speeds.add(it) }.last()
        assertTrue(last < 5.kmh, "got ${last * 3.6} km/h")
    }

    // ------------------------------------------------------------------ Verfolgen (193–195)

    private fun trip(id: String, vararg calls: TestWorld.Call): CandidateTrip = with(w) {
        val run = run(id, id, *calls)
        CandidateTrip(BoardDeparture(id, id, at(calls[0].dep!!)), run.calls.map { it.stop() }, 0)
    }

    @Test
    fun `off route for three good fixes rules out`() = with(w) {
        // Ohne Zwischenhalt, damit hier nur die Strecke entscheidet und nicht das Haltemuster.
        val east = trip("east", TestWorld.Call(hbf, null, 12), TestWorld.Call(muelheim, 18, null))
        val west = trip("west", TestWorld.Call(hbf, null, 12), TestWorld.Call(ehrenfeld, 15, 16), TestWorld.Call(sued, 22, null))
        val follow = Follow(listOf(east to 1.0, west to 1.0))
        // Ohne Linienverlauf ist der Spielraum groß (40 % des Abschnitts): erst weiter draußen ist "daneben" sicher.
        TrackSynth(hbf.at, at(12)).moveTo(deutz.at, 2.minutes).moveTo(muelheim.at, 4.minutes).build().forEach { follow.onFix(it) }
        assertEquals(listOf("east"), follow.alive.map { it.trip.departure.id })
        assertTrue(follow.ranked().first { it.trip.departure.id == "west" }.ruledOut!!.startsWith("off route"))
    }

    @Test
    fun `stopping where the candidate passes rules it out`() = with(w) {
        val s = trip("s", TestWorld.Call(muelheim, null, 20), TestWorld.Call(stammheim, 23, 24), TestWorld.Call(leverkusen, 30, null))
        val re = trip("re", TestWorld.Call(muelheim, null, 20), TestWorld.Call(leverkusen, 27, null))
        val follow = Follow(listOf(s to 1.0, re to 1.0))
        TrackSynth(muelheim.at, at(20)).moveTo(stammheim.at, 3.minutes).stay(1.minutes).build().forEach { follow.onFix(it) }
        assertEquals(listOf("s"), follow.alive.map { it.trip.departure.id })
    }

    @Test
    fun `rolling through a stop rules out the train that stops there`() = with(w) {
        val s = trip("s", TestWorld.Call(muelheim, null, 20), TestWorld.Call(stammheim, 23, 24), TestWorld.Call(leverkusen, 30, null))
        val re = trip("re", TestWorld.Call(muelheim, null, 20), TestWorld.Call(leverkusen, 26, null))
        val follow = Follow(listOf(s to 1.0, re to 1.0))
        TrackSynth(muelheim.at, at(20)).moveTo(leverkusen.at, 6.minutes).build().forEach { follow.onFix(it) }
        assertEquals(listOf("re"), follow.alive.map { it.trip.departure.id })
        assertTrue(follow.ranked().first { it.trip.departure.id == "s" }.ruledOut!!.startsWith("rolled through"))
    }

    @Test
    fun `sensor stops in a tunnel pick the train whose timetable fits`() = with(w) {
        val a = trip("a", TestWorld.Call(muelheim, null, 20), TestWorld.Call(stammheim, 23, 24), TestWorld.Call(leverkusen, 30, null))
        val b = trip("b", TestWorld.Call(muelheim, null, 25), TestWorld.Call(stammheim, 28, 29), TestWorld.Call(leverkusen, 35, null))
        val follow = Follow(listOf(a to 1.0, b to 1.0))
        // Kein GPS: nur der Sensor meldet Halte, um 10:23:10 und um 10:30. Nach zwei Halten ist es eindeutig.
        follow.onSensorStop(at(23, 10), at(23, 50))
        follow.onSensorStop(at(30, 0), at(30, 30))
        assertEquals("a", follow.certain()?.trip?.departure?.id)
    }

    @Test
    fun `the board portal's train number picks the candidate`() = with(w) {
        val ice = CandidateTrip(BoardDeparture("x", "ICE 1074", at(20)), trip("x", TestWorld.Call(muelheim, null, 20), TestWorld.Call(leverkusen, 30, null)).stops, 0)
        val re = trip("RE 1", TestWorld.Call(muelheim, null, 20), TestWorld.Call(leverkusen, 27, null))
        val follow = Follow(listOf(ice to 1.0, re to 1.0))
        follow.confirmTrain("1074")
        assertEquals("ICE 1074", follow.certain()?.trip?.departure?.line)
        assertTrue(sameTrainNumber("ICE1074", "01074"))
        assertTrue(!sameTrainNumber("ICE 107", "1074"))
    }

    @Test
    fun `the same train listed twice counts once`() = with(w) {
        val a = trip("u1", TestWorld.Call(muelheim, null, 20), TestWorld.Call(stammheim, 23, 24), TestWorld.Call(leverkusen, 30, null))
        val b = a.copy(departure = a.departure.copy(id = "u1-twin"))
        val follow = Follow(listOf(a to 1.0, b to 1.0))
        assertEquals(1, follow.alive.size)
    }

    @Test
    fun `started underground with only wifi or cell fixes the station is found and the ride counts`() = runBlocking {
        with(w) {
            // Kein GPS: nur Ortungen mit 150 m Ungenauigkeit, 120 m neben dem Hbf. Dann eine Station mit der Bahn,
            // oben wieder GPS und zu Fuß weiter.
            val tram = run("u1", "U 1", TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 14, 15), TestWorld.Call(muelheim, 19, null))
            val nearHbf = LatLon(hbf.at.lat + 0.0011, hbf.at.lon)
            val coarse = (0 until 20).map { i -> Fix(nearHbf, at(6) + (i * 20).toLong().let { kotlin.time.Duration.parse("${it}s") }, 150f, null) }
            val out = TrackSynth(deutz.at, at(15)).moveTo(LatLon(deutz.at.lat - 0.002, deutz.at.lon), 4.minutes).stay(5.minutes).build()
                .map { it.copy(speedMs = 1.4f) }
            val replay = Replay(this, Autopilot(timetable, t0))
            replay.play(coarse + out)
            val waiting = replay.states.filterIsInstance<JourneyState.Waiting>()
            assertTrue(waiting.any { it.station?.id == hbf.id }, "never at Hbf: ${waiting.map { it.station?.name }.distinct()}")
            assertEquals(listOf("u1"), replay.checkIns.map { it.trip.departure.id })
        }
    }

    @Test
    fun `a single wifi fix that jumps toward the next station does not move you there`() = runBlocking {
        with(w) {
            // Unter der Erde am Hbf, nur WLAN-Ortungen. Eine einzelne landet fast an der nächsten Station, wie in
            // einer Innenstadt voller Router. Man steht trotzdem am Hbf, nicht eine Station weiter.
            run("u1", "U 1", TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 14, 15), TestWorld.Call(muelheim, 19, null))
            val nearHbf = LatLon(hbf.at.lat + 0.0011, hbf.at.lon)
            val atDeutz = LatLon(deutz.at.lat + 0.0005, deutz.at.lon)
            val coarse = (0 until 18).map { i ->
                Fix(if (i == 9) atDeutz else nearHbf, at(6) + kotlin.time.Duration.parse("${i * 20}s"), if (i == 9) 200f else 100f, null)
            }
            val replay = Replay(this, Autopilot(timetable, t0))
            replay.play(coarse)
            // Weder an Deutz wartend noch "von Hbf abgefahren": Man hat sich ja nicht bewegt.
            val seen = replay.states.map { s -> "${s::class.simpleName}:${(s as? JourneyState.Waiting)?.station?.name}" }.distinct()
            assertEquals(listOf("Waiting:null", "Waiting:${hbf.name}"), seen)
        }
    }

    @Test
    fun `a bus on a detour is not ruled out when no other bus fits either`() = runBlocking {
        with(w) {
            // Sperrung zwischen Hbf und Deutz: Beide Busse fahren dort laut Plan, der echte nimmt einen Umweg 1,7 km
            // daneben. Dann teilen sich die Linien: Bus 1 nach Mülheim, Bus 2 nach Süd. Gilt nur Bus 1 als gestrichen,
            // weil er neben der Linie war, bliebe am Ende keiner übrig.
            run("b1", "Bus 1", TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 15, 15), TestWorld.Call(muelheim, 20, null))
            run("b2", "Bus 2", TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 15, 15), TestWorld.Call(sued, 22, null))
            val detour = LatLon((hbf.at.lat + deutz.at.lat) / 2 + 0.015, (hbf.at.lon + deutz.at.lon) / 2)
            val track = TrackSynth(LatLon(hbf.at.lat, hbf.at.lon - 0.0003), at(5)).stay(7.minutes)
                .moveTo(detour, 90.seconds).moveTo(deutz.at, 90.seconds).stay(30.seconds)
                .moveTo(muelheim.at, 5.minutes).stay(3.minutes).build()
                .map { f -> f.copy(speedMs = null) }
            val replay = Replay(this, Autopilot(timetable, t0))
            replay.play(track)
            // Die Strecken trennen sich hinter Deutz (ab 10:15): Dann soll Bus 1 feststehen, nicht erst in Mülheim.
            val boarded = replay.states.indexOfFirst { it is JourneyState.OnTrain }
            assertTrue(boarded >= 0 && track[boarded].time < at(18) && replay.checkIns.firstOrNull()?.trip?.departure?.id == "b1",
                "check-ins: ${replay.checkIns.map { it.trip.departure.id }}, on board at ${track.getOrNull(boarded)?.time}")
        }
    }

    @Test
    fun `the next stop only 330 m away does not swallow the departure`() = runBlocking {
        // Wie Hbf und Aalto-Theater: Der Bus ist schon am nächsten Halt, bevor er 400 m vom ersten weg ist,
        // und die Minuten-Suche fällt genau dann. Die Abfahrt am Hbf muss trotzdem zählen.
        val w = TestWorld()
        val near = TestWorld.Station(8099001, "Köln Nahhalt", LatLon(w.hbf.at.lat - 0.00297, w.hbf.at.lon))
        w.stations += near
        val b1 = w.run("b1", "Bus 132", TestWorld.Call(w.hbf, null, 12), TestWorld.Call(near, 13, 13),
            TestWorld.Call(w.deutz, 17, 18), TestWorld.Call(w.muelheim, 22, null))
        val track = TrackSynth(LatLon(w.hbf.at.lat, w.hbf.at.lon - 0.0003), w.at(5)).stay(7.minutes)
            .moveTo(near.at, 45.seconds).stay(40.seconds).moveTo(w.deutz.at, 3.minutes).stay(1.minutes)
            .moveTo(w.muelheim.at, 4.minutes).stay(3.minutes).build()
        val pilot = Autopilot(w.timetable, w.t0)
        val replay = Replay(w, pilot)
        replay.play(track, pick = { s, _ -> s.options.firstOrNull { it.trip.departure.id == b1.id }?.trip?.departure?.id })
        val first = assertNotNull(replay.checkIns.firstOrNull(), "no check-in")
        assertEquals(w.hbf.id, first.trip.stops[first.trip.boardIndex].stationId, "boarded at ${first.trip.stops[first.trip.boardIndex].name}")
    }

    @Test
    fun `a bus that stands at the next stop has still left the first one`() = runBlocking {
        with(w) {
            // Wie am Busbahnhof: am Bussteig gewartet, eingestiegen, und bei jeder Ortung steht der Bus gerade an
            // einer Ampel oder Haltestelle. Das Handy meldet nie Fahrzeugtempo, aber 1,1 km in 90 s läuft niemand.
            run("b1", "Bus 1", TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 14, 15), TestWorld.Call(muelheim, 19, null))
            val full = TrackSynth(LatLon(hbf.at.lat, hbf.at.lon - 0.0003), at(5)).stay(7.minutes)
                .moveTo(deutz.at, kotlin.time.Duration.parse("90s")).stay(3.minutes).build()
            val track = full.map { if (it.time > at(12)) it.copy(speedMs = if (it.time < at(13, 30)) 2f else 0f) else it }
            val replay = Replay(this, Autopilot(timetable, t0))
            replay.play(track)
            val asked = replay.states.filterIsInstance<JourneyState.WhichTrain>()
                .any { s -> s.station.id == hbf.id && s.options.any { it.trip.departure.id == "b1" } }
            assertTrue(asked || replay.checkIns.any { it.trip.departure.id == "b1" },
                "states: ${replay.states.map { "${it::class.simpleName}:${(it as? JourneyState.Waiting)?.station?.name}" }.distinct()}")
        }
    }

    @Test
    fun `a short tunnel hop and walking out at the next stop is still a ride`() = runBlocking {
        with(w) {
            // Wie die 106 in Essen: am Hbf in den Tunnel, eine Station, dort aussteigen und zu Fuß nach oben.
            // Die erste Ortung danach ist langsam; früher hieß das "wartet an der nächsten Haltestelle".
            val tram = run("t106", "STR 106", TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 14, 15), TestWorld.Call(muelheim, 19, null))
            val full = TrackSynth(LatLon(hbf.at.lat, hbf.at.lon - 0.0003), at(5)).stay(7.minutes)
                .apply { with(this@with) { ride(tram, hbf, deutz) } }
                .moveTo(LatLon(deutz.at.lat - 0.002, deutz.at.lon), 4.minutes).stay(12.minutes).build()
            // Ein echtes Handy meldet beim Gehen Schritttempo, nicht "unbekannt".
            val track = full.filter { it.time < at(11, 30) || it.time > at(15) }
                .map { if (it.time > at(15)) it.copy(speedMs = 1.4f) else it }
            val replay = Replay(this, Autopilot(timetable, t0))
            replay.play(track)
            val asked = replay.states.filterIsInstance<JourneyState.WhichTrain>()
            assertTrue(asked.any { s -> s.options.any { it.trip.departure.id == "t106" && it.ruledOut == null } },
                "states: ${replay.states.map { it::class.simpleName }.distinct()}")
            // Einziger passender Zug: eingecheckt, und am Ende ausgestiegen, wo man auch wirklich ausgestiegen ist.
            assertEquals(listOf("t106"), replay.checkIns.map { it.trip.departure.id })
            // Ausstieg schon beim Einsteigen bekannt: Der Abschnitt endet an der Station, an der man aufgetaucht ist.
            val exits = replay.states.flatMap { it.legs }.mapNotNull { it.exit?.stationId }.distinct()
            assertEquals(listOf(deutz.id), exits)
        }
    }

    @Test
    fun `first fixes after a tunnel while leaving a stop are no rolling through`() = with(w) {
        val s = trip("s", TestWorld.Call(muelheim, null, 20), TestWorld.Call(stammheim, 23, 24), TestWorld.Call(leverkusen, 30, null))
        val follow = Follow(listOf(s to 1.0))
        // Tunnel bis kurz nach der Abfahrt in Stammheim: Die ersten Ortungen sind schon schnell und noch im Bahnhof.
        TrackSynth(muelheim.at, at(20)).moveTo(stammheim.at, 3.minutes).stay(1.minutes).moveTo(leverkusen.at, 6.minutes).build()
            .filter { it.time >= at(24, 5) }
            .forEach { follow.onFix(it) }
        assertEquals(listOf("s"), follow.alive.map { it.trip.departure.id })
    }

    @Test
    fun `timing weighs down at 4 and rules out at 8 minutes`() = with(w) {
        val onTime = trip("a", TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 14, 15), TestWorld.Call(muelheim, 19, null))
        val five = trip("b", TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 19, 20), TestWorld.Call(muelheim, 24, null))
        val ten = trip("c", TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 24, 25), TestWorld.Call(muelheim, 29, null))
        val follow = Follow(listOf(onTime to 1.0, five to 1.0, ten to 1.0))
        TrackSynth(hbf.at, at(12)).moveTo(deutz.at, 2.minutes).stay(1.minutes).moveTo(muelheim.at, 4.minutes).build().forEach { follow.onFix(it) }
        val r = follow.ranked().associateBy { it.trip.departure.id }
        assertEquals(null, r.getValue("a").ruledOut)
        assertEquals(null, r.getValue("b").ruledOut)
        assertTrue(r.getValue("b").weight <= 0.5 * r.getValue("a").weight)
        assertEquals("timing", r.getValue("c").ruledOut)
    }

    @Test
    fun `polyline decoding`() {
        val points = Polyline.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        assertEquals(3, points.size)
        assertEquals(38.5, points[0].lat, 1e-9)
        assertEquals(-120.2, points[0].lon, 1e-9)
        assertEquals(43.252, points[2].lat, 1e-9)
        assertEquals(-126.453, points[2].lon, 1e-9)
    }

    // ------------------------------------------------------------------ Fahrt (180, 197–207)

    /** Bis zur Frage "welcher Zug?" in Köln Hbf; danach entscheidet der Test. */
    private fun asked(): Pair<Autopilot, TestWorld.Run> = runBlocking {
        val s6 = w.run("s6", "S 6",
            TestWorld.Call(w.hbf, null, 12), TestWorld.Call(w.deutz, 14, 15), TestWorld.Call(w.muelheim, 19, 20),
            TestWorld.Call(w.leverkusen, 28, null))
        // Parallel eine RB auf derselben Strecke, eine Minute später: So bleibt die Frage offen, bis jemand antwortet.
        w.run("rb", "RB 25",
            TestWorld.Call(w.hbf, null, 13), TestWorld.Call(w.deutz, 15, 16), TestWorld.Call(w.muelheim, 20, 21),
            TestWorld.Call(w.leverkusen, 29, null))
        val pilot = Autopilot(w.timetable, w.t0)
        val track = TrackSynth(LatLon(w.hbf.at.lat, w.hbf.at.lon - 0.0086), w.t0)
            .moveTo(w.hbf.at, 8.minutes).stay(4.minutes).moveTo(w.deutz.at, 2.minutes).build()
        for (f in track) pilot.handle(AutopilotInput.Position(f))
        assertIs<JourneyState.WhichTrain>(pilot.state)
        pilot to s6
    }

    @Test
    fun `state machine from waiting to which train to on train`() = runBlocking<Unit> {
        val (pilot, _) = asked()
        val q = pilot.state as JourneyState.WhichTrain
        assertTrue(q.options.any { it.trip.departure.id == "s6" && it.ruledOut == null })
        val effects = pilot.handle(AutopilotInput.PickTrain(w.at(14), "s6"))
        val checkIn = assertIs<AutopilotEffect.CheckIn>(effects.single())
        assertEquals(w.leverkusen.id, checkIn.destination.stationId) // "noch nicht sicher" = Endhalt
        assertIs<JourneyState.OnTrain>(pilot.state)
    }

    @Test
    fun `other train opens the departure board`() = runBlocking<Unit> {
        val (pilot, _) = asked()
        assertIs<AutopilotEffect.OpenBoard>(pilot.handle(AutopilotInput.OtherTrain(w.at(14))).single())
    }

    @Test
    fun `picking an unknown train does nothing`() = runBlocking<Unit> {
        val (pilot, _) = asked()
        assertTrue(pilot.handle(AutopilotInput.PickTrain(w.at(14), "ice-from-nowhere")).isEmpty())
        assertIs<JourneyState.WhichTrain>(pilot.state)
    }

    @Test
    fun `confirmed exit sets the destination with the status id`() = runBlocking<Unit> {
        val (pilot, _) = asked()
        pilot.handle(AutopilotInput.PickTrain(w.at(14), "s6"))
        pilot.handle(AutopilotInput.CheckedIn(w.at(14), "s6", 4711))
        val effects = pilot.handle(AutopilotInput.ConfirmExit(w.at(20), w.muelheim.id))
        val put = assertIs<AutopilotEffect.SetDestination>(effects.single())
        assertEquals(4711, put.statusId)
        assertEquals(w.muelheim.id, put.stop.stationId)
        assertIs<JourneyState.Changing>(pilot.state)
    }

    @Test
    fun `not sure yet keeps the last stop and needs no update`() = runBlocking<Unit> {
        val (pilot, _) = asked()
        pilot.handle(AutopilotInput.PickTrain(w.at(14), "s6"))
        pilot.handle(AutopilotInput.CheckedIn(w.at(14), "s6", 4711))
        assertTrue(pilot.handle(AutopilotInput.ConfirmExit(w.at(29), null)).isEmpty())
        assertEquals(w.leverkusen.id, pilot.state.legs.single().exit?.stationId)
    }

    @Test
    fun `reminders after 5 minutes and before full points close`() = runBlocking<Unit> {
        val (pilot, _) = asked()
        val asked = (pilot.state as JourneyState.WhichTrain).askedAt
        assertTrue(pilot.handle(AutopilotInput.Tick(asked + 4.minutes)).isEmpty())
        assertEquals(listOf(AutopilotEffect.Remind(final = false)), pilot.handle(AutopilotInput.Tick(asked + 5.minutes)))
        assertTrue(asked + 5.minutes < w.at(17, 50))
        assertTrue(pilot.handle(AutopilotInput.Tick(w.at(17, 50))).isEmpty())
        // Ankunft in Leverkusen 10:28: zehn Minuten vorher die letzte Erinnerung.
        assertEquals(listOf(AutopilotEffect.Remind(final = true)), pilot.handle(AutopilotInput.Tick(w.at(18))))
        assertTrue(pilot.handle(AutopilotInput.Tick(w.at(19))).isEmpty())
    }

    @Test
    fun `stops by itself after 12 hours or 2 hours without movement`() = runBlocking<Unit> {
        val pilot = Autopilot(w.timetable, w.t0)
        pilot.handle(AutopilotInput.Position(Fix(w.hbf.at, w.t0, 10f)))
        assertTrue(pilot.handle(AutopilotInput.Tick(w.t0 + 1.hours)).isEmpty())
        assertEquals(listOf<AutopilotEffect>(AutopilotEffect.DeleteTrack), pilot.handle(AutopilotInput.Tick(w.t0 + 2.hours)))
        assertEquals(FinishReason.NoMovement, (pilot.state as JourneyState.Finished).reason)

        val long = Autopilot(w.timetable, w.t0)
        // Immer in Bewegung, aber 12 Stunden sind genug.
        long.handle(AutopilotInput.Position(Fix(w.hbf.at, w.t0 + 11.hours + 59.minutes, 10f)))
        long.handle(AutopilotInput.Tick(w.t0 + 12.hours))
        assertEquals(FinishReason.MaxDuration, (long.state as JourneyState.Finished).reason)
    }

    @Test
    fun `still on board withdraws the exit question for that stop`() = runBlocking<Unit> {
        val (pilot, s6) = asked()
        pilot.handle(AutopilotInput.PickTrain(w.at(14), "s6"))
        // In Mülheim stehen bleiben, über die Abfahrt hinaus.
        val track = with(w) { TrackSynth(deutz.at, at(15)).apply { ride(s6, deutz, muelheim) }.stay(3.minutes).build() }
        for (f in track) pilot.handle(AutopilotInput.Position(f))
        assertIs<JourneyState.WhichExit>(pilot.state)
        pilot.handle(AutopilotInput.StillOnBoard(w.at(22)))
        pilot.handle(AutopilotInput.Position(Fix(w.muelheim.at, w.at(22, 30), 8f)))
        assertIs<JourneyState.OnTrain>(pilot.state)
    }

    @Test
    fun `finish deletes the track and keeps the legs`() = runBlocking<Unit> {
        val (pilot, _) = asked()
        pilot.handle(AutopilotInput.PickTrain(w.at(14), "s6"))
        assertEquals(listOf<AutopilotEffect>(AutopilotEffect.DeleteTrack), pilot.handle(AutopilotInput.Finish(w.at(30))))
        assertEquals(1, pilot.state.legs.size)
    }

    // ------------------------------------------------------------------ Punkte sichern (Träwelling-Regeln)

    @Test
    fun `where to after the check-in sets the destination at once`() = runBlocking<Unit> {
        val (pilot, _) = asked()
        pilot.handle(AutopilotInput.PickTrain(w.at(14), "s6"))
        assertTrue((pilot.state as JourneyState.OnTrain).askWhereTo)
        pilot.handle(AutopilotInput.CheckedIn(w.at(14), "s6", 4711))
        val put = assertIs<AutopilotEffect.SetDestination>(pilot.handle(AutopilotInput.PickExit(w.at(16), w.muelheim.id)).single())
        assertEquals(w.muelheim.id, put.stop.stationId)
        assertFalse((pilot.state as JourneyState.OnTrain).askWhereTo)
    }

    @Test
    fun `where to before Träwelling answered is sent with the status id`() = runBlocking<Unit> {
        val (pilot, _) = asked()
        pilot.handle(AutopilotInput.PickTrain(w.at(14), "s6"))
        assertTrue(pilot.handle(AutopilotInput.PickExit(w.at(14), w.muelheim.id)).isEmpty())
        val put = assertIs<AutopilotEffect.SetDestination>(pilot.handle(AutopilotInput.CheckedIn(w.at(14), "s6", 4711)).single())
        assertEquals(4711, put.statusId)
        assertEquals(w.muelheim.id, put.stop.stationId)
    }

    @Test
    fun `at the named destination it gets off by itself`() = runBlocking<Unit> {
        val (pilot, s6) = asked()
        pilot.handle(AutopilotInput.PickTrain(w.at(14), "s6"))
        pilot.handle(AutopilotInput.CheckedIn(w.at(14), "s6", 4711))
        pilot.handle(AutopilotInput.PickExit(w.at(15), w.muelheim.id))
        val track = with(w) { TrackSynth(deutz.at, at(15)).apply { ride(s6, deutz, muelheim) }.stay(2.minutes).build() }
        val effects = track.flatMap { pilot.handle(AutopilotInput.Position(it)) }
        assertIs<JourneyState.Changing>(pilot.state)
        assertEquals(w.muelheim.id, pilot.state.legs.single().exit?.stationId)
        // Ziel war schon gesetzt: kein zweites PUT nötig, aber auch kein falsches.
        assertTrue(effects.filterIsInstance<AutopilotEffect.SetDestination>().all { it.stop.stationId == w.muelheim.id })
    }

    @Test
    fun `an unanswered exit question is decided 7 minutes after arrival, before points drop`() = runBlocking<Unit> {
        val (pilot, s6) = asked()
        pilot.handle(AutopilotInput.PickTrain(w.at(14), "s6"))
        pilot.handle(AutopilotInput.CheckedIn(w.at(14), "s6", 4711))
        val track = with(w) { TrackSynth(deutz.at, at(15)).apply { ride(s6, deutz, muelheim) }.stay(3.minutes).build() }
        for (f in track) pilot.handle(AutopilotInput.Position(f))
        val q = assertIs<JourneyState.WhichExit>(pilot.state)
        val arrival = assertNotNull(q.likely?.arrival)
        assertTrue(pilot.handle(AutopilotInput.Tick(arrival + 6.minutes)).none { it is AutopilotEffect.SetDestination })
        val put = assertIs<AutopilotEffect.SetDestination>(pilot.handle(AutopilotInput.Tick(arrival + 7.minutes)).single())
        assertEquals(q.likely!!.stationId, put.stop.stationId)
    }

    @Test
    fun `finishing while the exit question is open gets off there, not at the terminus`() = runBlocking<Unit> {
        val (pilot, s6) = asked()
        pilot.handle(AutopilotInput.PickTrain(w.at(14), "s6"))
        pilot.handle(AutopilotInput.CheckedIn(w.at(14), "s6", 4711))
        val track = with(w) { TrackSynth(deutz.at, at(15)).apply { ride(s6, deutz, muelheim) }.stay(3.minutes).build() }
        for (f in track) pilot.handle(AutopilotInput.Position(f))
        val q = assertIs<JourneyState.WhichExit>(pilot.state)
        val effects = pilot.handle(AutopilotInput.Finish(track.last().time))
        val put = assertIs<AutopilotEffect.SetDestination>(effects.single { it is AutopilotEffect.SetDestination })
        assertEquals(q.likely!!.stationId, put.stop.stationId)
        val done = assertIs<JourneyState.Finished>(pilot.state)
        assertEquals(q.likely!!.stationId, done.legs.single().exit?.stationId)
        assertTrue(effects.any { it is AutopilotEffect.DeleteTrack })
    }

    @Test
    fun `the only possible train is taken at once`() = runBlocking<Unit> {
        w.run("s6", "S 6",
            TestWorld.Call(w.hbf, null, 12), TestWorld.Call(w.deutz, 14, 15), TestWorld.Call(w.muelheim, 19, 20),
            TestWorld.Call(w.leverkusen, 28, null))
        val pilot = Autopilot(w.timetable, w.t0)
        val track = TrackSynth(LatLon(w.hbf.at.lat, w.hbf.at.lon - 0.0086), w.t0)
            .moveTo(w.hbf.at, 8.minutes).stay(4.minutes).moveTo(w.deutz.at, 2.minutes).build()
        val effects = track.flatMap { pilot.handle(AutopilotInput.Position(it)) }
        assertIs<JourneyState.OnTrain>(pilot.state)
        assertEquals("s6", assertIs<AutopilotEffect.CheckIn>(effects.single { it is AutopilotEffect.CheckIn }).trip.departure.id)
    }

    @Test
    fun `a wrong train is noticed on the way and corrected`() = runBlocking<Unit> {
        val s6 = w.run("s6", "S 6",
            TestWorld.Call(w.hbf, null, 12), TestWorld.Call(w.deutz, 14, 15), TestWorld.Call(w.muelheim, 19, 20),
            TestWorld.Call(w.leverkusen, 28, null))
        // Bis Mülheim dieselbe Strecke, dann nach Osten: Am Bahnsteig passt der falsche Zug genauso gut.
        val gladbach = TestWorld.Station(8001095, "Bergisch Gladbach", LatLon(50.9920, 7.1320))
        w.run("rb", "RB 25",
            TestWorld.Call(w.hbf, null, 12), TestWorld.Call(w.deutz, 14, 15), TestWorld.Call(w.muelheim, 19, 20),
            TestWorld.Call(gladbach, 30, null))
        val pilot = Autopilot(w.timetable, w.t0)
        val track = with(w) {
            TrackSynth(LatLon(hbf.at.lat, hbf.at.lon - 0.0086), t0).moveTo(hbf.at, 8.minutes).stay(4.minutes)
                .apply { ride(s6, hbf, leverkusen) }.build()
        }
        val effects = mutableListOf<AutopilotEffect>()
        var picked = false
        for (f in track) {
            effects += pilot.handle(AutopilotInput.Position(f))
            // Gleich bei der ersten Frage den falschen Zug wählen, wie ein verschlafener Fahrgast.
            if (!picked && pilot.state is JourneyState.WhichTrain) {
                picked = true
                effects += pilot.handle(AutopilotInput.PickTrain(f.time, "rb"))
                effects += pilot.handle(AutopilotInput.CheckedIn(f.time, "rb", 4711))
            }
        }
        assertTrue(picked)
        assertTrue(effects.any { it == AutopilotEffect.DeleteStatus(4711) }, "wrong check-in deleted: $effects")
        assertEquals(listOf("rb", "s6"), effects.filterIsInstance<AutopilotEffect.CheckIn>().map { it.trip.departure.id })
        assertTrue(pilot.state.legs.isEmpty() || pilot.state.legs.none { it.trip.departure.id == "rb" })
    }

    // ------------------------------------------------------------------ Fahrtenbuch (181, 207)

    @Test
    fun `journal restores the same state and is gone after delete`() = runBlocking<Unit> {
        val dir = Files.createTempDirectory("journey").toFile()
        val journal = Journal(dir)
        journal.start(Journal.Header(w.t0.toEpochMilliseconds()))
        val s6 = w.run("s6", "S 6",
            TestWorld.Call(w.hbf, null, 12), TestWorld.Call(w.deutz, 14, 15), TestWorld.Call(w.muelheim, 19, 20),
            TestWorld.Call(w.leverkusen, 28, null))
        val pilot = Autopilot(w.timetable, w.t0)
        val track = with(w) {
            TrackSynth(LatLon(hbf.at.lat, hbf.at.lon - 0.0086), t0).moveTo(hbf.at, 8.minutes).stay(4.minutes)
                .apply { ride(s6, hbf, muelheim) }.build()
        }
        suspend fun feed(input: AutopilotInput) {
            journal.append(input)
            pilot.handle(input)
        }
        track.forEachIndexed { i, f ->
            feed(AutopilotInput.Position(f))
            if (f.time == w.at(15)) {
                feed(AutopilotInput.PickTrain(f.time, "s6"))
                feed(AutopilotInput.CheckedIn(f.time, "s6", 99))
            }
            if (i % 12 == 0) feed(AutopilotInput.Tick(f.time))
        }
        // App wird beendet und neu gestartet.
        val header = assertNotNull(journal.header())
        val restored = Autopilot.restore(w.timetable, kotlin.time.Instant.fromEpochMilliseconds(header.started), header.planned, header.destination, journal.read())
        assertEquals(pilot.state, restored.state)
        assertEquals(99L, (restored.state as JourneyState.OnTrain).leg.statusId)

        journal.delete()
        assertFalse(journal.exists())
        assertFalse(dir.exists())
    }

    @Test
    fun `half written last line is skipped`() {
        val dir = Files.createTempDirectory("journey").toFile()
        val journal = Journal(dir)
        journal.start(Journal.Header(0))
        journal.append(AutopilotInput.Position(Fix(w.hbf.at, w.t0, 5f)))
        java.io.File(dir, "journal.jsonl").appendText("{\"type\":\"fix\",\"t\":12")
        assertEquals(1, journal.read().size)
        journal.delete()
    }

    // ------------------------------------------------------------------ Neuplanung (178)

    private fun stop(name: String, min: Int, delay: Int = 0, track: String? = null, real: String? = track, cancelled: Boolean = false) =
        PlanStop(name, planned = w.at(min), real = w.at(min) + delay.minutes, plannedTrack = track, track = real, cancelled = cancelled)

    private fun plan(feederDelay: Int = 0, nextTrack: String = "8", nextCancelled: Boolean = false, toCancelled: Boolean = false, alerts: List<String> = emptyList()) =
        Connection(listOf(
            PlannedLeg("RE 1", "re1", stop("Köln Hbf", 12), stop("Düsseldorf Hbf", 35, feederDelay, cancelled = toCancelled), alerts = alerts),
            PlannedLeg("ICE 541", "ice541", stop("Düsseldorf Hbf", 47, track = "8", real = nextTrack), stop("Hannover Hbf", 170), cancelled = nextCancelled),
        ))

    private fun later(arrival: Int) = Connection(listOf(PlannedLeg("ICE 845", "ice845", stop("Düsseldorf Hbf", 77), stop("Hannover Hbf", arrival))))

    @Test
    fun `replanning names its reason`() {
        // Geplanter Umstieg kurz vor Düsseldorf.
        assertIs<PlanChange.PlannedChange>(Replanner.check(plan(), 0, w.at(30)).single())
        // 12 min Verspätung: 0 min Puffer, 8 min nötig.
        val missed = Replanner.check(plan(feederDelay = 12), 0, w.at(20), alternatives = listOf(later(200)))
        val nr = assertIs<PlanChange.NotReachable>(missed.single())
        assertEquals(12.minutes, nr.delay)
        assertNotNull(nr.alternative)
        // Ausfall des Anschlusses.
        assertTrue(Replanner.check(plan(nextCancelled = true), 0, w.at(20)).any { it is PlanChange.Cancelled })
        // Eigener Zug endet früher.
        assertTrue(Replanner.check(plan(toCancelled = true), 0, w.at(20)).any { it is PlanChange.EndsEarly })
        // Gleiswechsel beim Anschluss.
        val pc = Replanner.check(plan(nextTrack = "11"), 0, w.at(20)).filterIsInstance<PlanChange.PlatformChange>().single()
        assertEquals("11", pc.track)
        // Störung.
        assertTrue(Replanner.check(plan(alerts = listOf("Strecke gesperrt")), 0, w.at(20)).any { it is PlanChange.Disruption })
        // Schnellere Verbindung (mindestens 10 min früher).
        val faster = Replanner.check(plan(), 0, w.at(20), alternatives = listOf(later(155)))
        assertEquals(15.minutes, faster.filterIsInstance<PlanChange.Faster>().single().gain)
        assertTrue(Replanner.check(plan(), 0, w.at(20), alternatives = listOf(later(165))).none { it is PlanChange.Faster })
        // Fahrgast sitzt in einem Zug, der nicht im Plan steht.
        assertEquals(listOf<PlanChange>(PlanChange.LeftPlan), Replanner.check(plan(), 0, w.at(20), riding = "s6"))
    }

    @Test
    fun `minimum change time is longer at big hubs`() {
        assertEquals(8.minutes, Replanner.defaultMinChange("Köln Hbf"))
        assertEquals(5.minutes, Replanner.defaultMinChange("Köln-Mülheim"))
    }
}
