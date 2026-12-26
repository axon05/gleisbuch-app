package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Das Modell der ganzen Fahrt und die Mitfahrer per Bluetooth (docs/DEVELOPERS.md). */
class RideModelTest {

    // ------------------------------------------------------------------ Kennung

    @Test
    fun `trip tag is the same on every phone and changes every 10 minutes`() {
        val w = TestWorld()
        val b = RideModel.bucket(w.t0)
        assertEquals(RideModel.tripTag("s6", b), RideModel.tripTag("s6", b))
        assertNotEquals(RideModel.tripTag("s6", b), RideModel.tripTag("s6", b + 1))
        assertNotEquals(RideModel.tripTag("s6", b), RideModel.tripTag("re5", b))
        assertEquals(b, RideModel.bucket(w.t0 + 9.minutes + 59.seconds))
    }

    // ------------------------------------------------------------------ Mitfahrer erkennen

    private fun ad(w: TestWorld, sec: Int, peer: Int = 7, confidence: Double = 0.95) =
        PeerAdvert(peer, tripTag = 42, confidence = confidence, at = w.t0 + sec.seconds)

    @Test
    fun `a phone that rides with us for 5 minutes counts as a co-rider`() {
        val w = TestWorld()
        val c = CoRiders()
        val said = (0..330 step 30).mapNotNull { c.onAdvert(ad(w, it), riding = true) }
        assertEquals(1, said.size)
        assertEquals(42, said.first().tripTag)
        assertTrue(said.first().time >= w.t0 + 5.minutes)
    }

    @Test
    fun `a phone waiting with us at the stop does not count`() {
        val w = TestWorld()
        val c = CoRiders()
        assertTrue((0..600 step 30).mapNotNull { c.onAdvert(ad(w, it), riding = false) }.isEmpty())
    }

    @Test
    fun `a gap longer than 90 seconds starts the count again`() {
        val w = TestWorld()
        val c = CoRiders()
        (0..240 step 30).forEach { assertNull(c.onAdvert(ad(w, it), riding = true)) }
        // 2 min nichts (anderer Wagen, oder ausgestiegen), dann wieder da: von vorn.
        (360..600 step 30).forEach { assertNull(c.onAdvert(ad(w, it), riding = true)) }
        assertNotNull(c.onAdvert(ad(w, 690), riding = true))
    }

    @Test
    fun `an unsure co-rider says nothing`() {
        val w = TestWorld()
        val c = CoRiders()
        assertTrue((0..600 step 30).mapNotNull { c.onAdvert(ad(w, it, confidence = 0.5), riding = true) }.isEmpty())
    }

    // ------------------------------------------------------------------ Modell

    /** Zwei Fahrten, die sich von innen nicht unterscheiden: gleiche Halte, gleiche Zeiten. */
    private fun twins(): TestWorld = TestWorld().apply {
        run("a", "S 6", TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 14, 15), TestWorld.Call(muelheim, 19, null))
        run("b", "RE 5", TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 14, 15), TestWorld.Call(muelheim, 19, null))
    }

    private fun TestWorld.ride() = TrackSynth(LatLon(hbf.at.lat, hbf.at.lon - 0.0003), at(5)).stay(7.minutes)
        .moveTo(deutz.at, 2.minutes).stay(1.minutes).moveTo(muelheim.at, 4.minutes).stay(4.minutes).build()

    @Test
    fun `waiting on the platform while another train leaves is not a check-in`() = runBlocking {
        val w = TestWorld().apply {
            run("s6", "S 6", TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 14, 15), TestWorld.Call(muelheim, 19, null))
            run("re5", "RE 5", TestWorld.Call(hbf, null, 20), TestWorld.Call(deutz, 22, 23), TestWorld.Call(muelheim, 27, null))
        }
        val pilot = Autopilot(w.timetable, w.t0, modelDecides = true)
        val replay = Replay(w, pilot)
        // Am Bahnsteig von 10:05 bis 10:20: Die S 6 fährt um 10:12 ohne einen ab. Dann mit dem RE 5 weiter.
        replay.play(
            TrackSynth(LatLon(w.hbf.at.lat, w.hbf.at.lon - 0.0003), w.at(5)).stay(15.minutes)
                .moveTo(w.deutz.at, 2.minutes).stay(1.minutes).moveTo(w.muelheim.at, 4.minutes).stay(4.minutes).build(),
        )
        val ids = replay.checkIns.map { it.trip.departure.id }
        assertTrue("s6" !in ids, "checked into the S 6 while waiting on the platform: $ids")
        assertEquals(listOf("re5"), ids)
    }

    @Test
    fun `three trams leave while waiting, the fourth one is mine`() = runBlocking {
        val w = TestWorld().apply {
            for ((id, m) in listOf("t1" to 8, "t2" to 10, "t3" to 12, "t4" to 14)) {
                run(id, "Tram $id", TestWorld.Call(hbf, null, m), TestWorld.Call(deutz, m + 3, m + 4), TestWorld.Call(muelheim, m + 9, null))
            }
        }
        val pilot = Autopilot(w.timetable, w.t0, modelDecides = true)
        val replay = Replay(w, pilot)
        replay.play(
            TrackSynth(LatLon(w.hbf.at.lat, w.hbf.at.lon - 0.0002), w.at(5)).stay(9.minutes)
                .moveTo(w.deutz.at, 3.minutes).stay(1.minutes).moveTo(w.muelheim.at, 5.minutes).stay(4.minutes).build(),
        )
        assertEquals(listOf("t4"), replay.checkIns.map { it.trip.departure.id })
    }

    @Test
    fun `twins stay a tie for the model and it does not guess`() = runBlocking {
        val w = twins()
        val pilot = Autopilot(w.timetable, w.t0, modelDecides = true)
        val replay = Replay(w, pilot)
        replay.play(w.ride())
        val b = pilot.model.belief()
        val top = b.finished.take(2).map { it.second }
        assertEquals(2, top.size, "both twins should still be possible: ${b.finished}")
        assertTrue(top.all { it in 0.3..0.7 }, "tie: $top")
        assertTrue(replay.checkIns.none { it.trip.departure.id == "a" } || replay.checkIns.none { it.trip.departure.id == "b" })
    }

    @Test
    fun `a sure co-rider breaks the tie and the model checks in by itself`() = runBlocking {
        val w = twins()
        val pilot = Autopilot(w.timetable, w.t0, modelDecides = true)
        val effects = mutableListOf<AutopilotEffect>()
        for (fix in w.ride()) {
            effects += pilot.handle(AutopilotInput.Position(fix))
            effects += pilot.handle(AutopilotInput.Tick(fix.time))
            // Ab 10:13 sagt ein Mitfahrer jede Minute, er sitze im RE 5.
            val sec = (fix.time - w.t0).inWholeSeconds
            if (fix.time in w.at(13)..w.at(18) && sec % 60 == 0L) {
                effects += pilot.handle(AutopilotInput.PeerSays(fix.time, RideModel.tripTag("b", RideModel.bucket(fix.time)), 0.95))
            }
        }
        val checkIns = effects.filterIsInstance<AutopilotEffect.CheckIn>()
        assertEquals(listOf("b"), checkIns.map { it.trip.departure.id }.distinct())
    }

    @Test
    fun `an express bus that turns a corner before its first stop is not lost to a local bus`() = runBlocking {
        // Wie SB15 und 145 am Hbf: beide fahren gleichzeitig los, erst zusammen nach Süden. Der Schnellbus hält erst
        // weit im Osten, seine Luftlinie dorthin ist nicht die Straße. Der Stadtbus hält um die Ecke und biegt ab.
        val w = TestWorld()
        val corner = TestWorld.Station(8099002, "Köln Ecke", LatLon(w.hbf.at.lat - 0.006, w.hbf.at.lon))
        w.stations += corner
        w.run("express", "SB 50", TestWorld.Call(w.hbf, null, 12), TestWorld.Call(w.deutz, 19, 20), TestWorld.Call(w.muelheim, 26, null))
        w.run("local", "Bus 133", TestWorld.Call(w.hbf, null, 12), TestWorld.Call(corner, 14, 14), TestWorld.Call(w.sued, 20, null))
        val track = TrackSynth(LatLon(w.hbf.at.lat, w.hbf.at.lon - 0.0003), w.at(5)).stay(7.minutes)
            .moveTo(corner.at, 2.minutes).moveTo(w.deutz.at, 5.minutes).stay(1.minutes)
            .moveTo(w.muelheim.at, 6.minutes).stay(4.minutes).build()
        val pilot = Autopilot(w.timetable, w.t0, modelDecides = true)
        val replay = Replay(w, pilot)
        replay.play(track)
        // Früh einchecken, dann korrigieren ist erlaubt (der Fahrgast will Gewissheit, korrigieren geht immer). Am Ende
        // muss es der Schnellbus sein, und der Stadtbus darf nicht stehen bleiben.
        val ids = replay.checkIns.map { it.trip.departure.id }
        assertEquals("express", ids.last(), "last check-in: $ids")
        assertTrue(ids.count { it == "local" } <= 1, "local bus checked in more than once: $ids")
    }

    @Test
    fun `wrong departure deletes the check-in and the race goes on without that trip`() = runBlocking {
        val w = twins()
        val pilot = Autopilot(w.timetable, w.t0, modelDecides = true)
        val effects = mutableListOf<AutopilotEffect>()
        var rejected = false
        for (fix in w.ride()) {
            effects += pilot.handle(AutopilotInput.Position(fix))
            effects += pilot.handle(AutopilotInput.Tick(fix.time))
            val sec = (fix.time - w.t0).inWholeSeconds
            // Ein Mitfahrer behauptet RE 5 ("b"), bis der Autopilot dort eincheckt.
            if (!rejected && fix.time >= w.at(13) && sec % 60 == 0L) {
                effects += pilot.handle(AutopilotInput.PeerSays(fix.time, RideModel.tripTag("b", RideModel.bucket(fix.time)), 0.95))
            }
            val s = pilot.state
            if (!rejected && s is JourneyState.OnTrain && s.leg.trip.departure.id == "b") {
                effects += pilot.handle(AutopilotInput.CheckedIn(fix.time, "b", 777))
                effects += pilot.handle(AutopilotInput.WrongTrip(fix.time, "b"))
                rejected = true
                assertTrue(effects.any { it is AutopilotEffect.DeleteStatus && it.statusId == 777L }, "check-in not deleted")
                // Rennen weiter, oder gleich entschieden, wenn nur noch eine Fahrt übrig ist.
                val next = pilot.state
                assertTrue(next is JourneyState.WhichTrain || (next is JourneyState.OnTrain && next.leg.trip.departure.id == "a"), "after the rejection: $next")
            }
        }
        assertTrue(rejected, "never checked into b")
        val checkIns = effects.filterIsInstance<AutopilotEffect.CheckIn>().map { it.trip.departure.id }
        assertEquals(listOf("b", "a"), checkIns, "after the rejection only a, and b never again")
    }

    @Test
    fun `a co-rider alone cannot keep us on a trip that does not fit our track`() = runBlocking {
        val w = TestWorld().apply {
            run("s6", "S 6", TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 14, 15), TestWorld.Call(muelheim, 19, null))
            run("s12", "S 12", TestWorld.Call(hbf, null, 12), TestWorld.Call(ehrenfeld, 17, null))
        }
        val pilot = Autopilot(w.timetable, w.t0, modelDecides = true)
        val effects = mutableListOf<AutopilotEffect>()
        for (fix in w.ride()) {
            effects += pilot.handle(AutopilotInput.Position(fix))
            effects += pilot.handle(AutopilotInput.Tick(fix.time))
            // Jemand (oder etwas) behauptet hartnäckig S 12 nach Ehrenfeld. Wir fahren aber Richtung Mülheim.
            if ((fix.time - w.t0).inWholeSeconds % 60 == 0L && fix.time >= w.at(12)) {
                effects += pilot.handle(AutopilotInput.PeerSays(fix.time, RideModel.tripTag("s12", RideModel.bucket(fix.time)), 1.0))
            }
        }
        // Ein Zwischenstand auf der behaupteten S 12 ist erlaubt, wenn die Spur ihn korrigiert: Am Ende zählt die S 6.
        val checkIns = effects.filterIsInstance<AutopilotEffect.CheckIn>().map { it.trip.departure.id }
        assertEquals("s6", checkIns.lastOrNull(), "the track must win in the end: $checkIns")
    }

    @Test
    fun `passing two stops on time confirms the ride as recognized`() = runBlocking {
        // Zeit und Bewegung abgleichen: Deutz zur Minute 14, Mülheim zur Minute 19, genau wie die S 6. Danach ist die
        // Fahrt kein Vorbehalt mehr, sondern erkannt, mit den beiden Halten als Beleg.
        val w = TestWorld()
        val further = TestWorld.Station(8099003, "Köln Weiter", LatLon(w.muelheim.at.lat + 0.02, w.muelheim.at.lon + 0.02))
        w.stations += further
        w.run("s6", "S 6", TestWorld.Call(w.hbf, null, 12), TestWorld.Call(w.deutz, 14, 15), TestWorld.Call(w.muelheim, 19, 20),
            TestWorld.Call(further, 25, null))
        val track = TrackSynth(LatLon(w.hbf.at.lat, w.hbf.at.lon - 0.0003), w.at(5)).stay(7.minutes)
            .moveTo(w.deutz.at, 2.minutes).stay(1.minutes).moveTo(w.muelheim.at, 4.minutes).stay(1.minutes)
            .moveTo(further.at, 5.minutes).stay(4.minutes).build()
        val pilot = Autopilot(w.timetable, w.t0, modelDecides = true)
        val replay = Replay(w, pilot)
        replay.play(track)
        val riding = replay.states.filterIsInstance<JourneyState.OnTrain>()
        assertTrue(riding.any { "Köln Messe/Deutz" in it.passed }, "Deutz not matched: ${riding.lastOrNull()?.passed}")
        val confirmed = riding.firstOrNull { it.recognized && it.passed.size >= 2 }
        assertTrue(confirmed != null, "never confirmed: ${riding.map { "%.2f".format(it.confidence) + it.passed }.distinct()}")
    }
}
