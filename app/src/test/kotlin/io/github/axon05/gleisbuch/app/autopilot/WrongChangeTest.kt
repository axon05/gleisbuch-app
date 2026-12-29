package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** "Falsch" nach einem Umstieg, den es nie gab: Die Fahrt davor geht weiter. */
class WrongChangeTest {
    /** Der RE hält unterwegs 5 min länger als gemeldet; der Bus fährt genau dann dort ab, dieselbe Strecke entlang. */
    private fun world() = TestWorld().apply {
        run("re", "RE 5", TestWorld.Call(ehrenfeld, null, 8), TestWorld.Call(hbf, 12, 13), TestWorld.Call(deutz, 15, 16), TestWorld.Call(muelheim, 20, 21), TestWorld.Call(leverkusen, 30, null))
        run("bus", "Bus 133", TestWorld.Call(deutz, null, 21), TestWorld.Call(muelheim, 25, 26), TestWorld.Call(stammheim, 29, null))
    }

    private fun TestWorld.track() = TrackSynth(LatLon(ehrenfeld.at.lat, ehrenfeld.at.lon - 0.0003), at(1)).stay(7.minutes)
        .moveTo(hbf.at, 4.minutes).stay(1.minutes).moveTo(deutz.at, 2.minutes).stay(6.minutes).moveTo(muelheim.at, 4.minutes).stay(1.minutes).moveTo(leverkusen.at, 9.minutes).stay(1.minutes).build()

    private class Result(val pilot: Autopilot, val effects: List<AutopilotEffect>, val afterWrong: List<AutopilotEffect>, val stateAfterWrong: JourneyState?, val changed: JourneyState.OnTrain?)

    private fun drive(params: ModelParams = ModelParams(sameWayShare = 1.0, keepFitting = false), before: suspend (Autopilot, Fix) -> Unit = { _, _ -> }): Result = runBlocking {
        val w = world()
        // Von selbst macht das Modell diesen Fehler nicht mehr (siehe unten). Die Reparatur braucht ihn aber.
        val pilot = Autopilot(w.timetable, w.t0, modelDecides = true, params = params)
        val all = mutableListOf<AutopilotEffect>()
        var after = emptyList<AutopilotEffect>()
        var stateAfter: JourneyState? = null
        var changed: JourneyState.OnTrain? = null
        val ids = mapOf("re" to 501L, "bus" to 502L)
        for (fix in w.track()) {
            for (input in listOf(AutopilotInput.Position(fix), AutopilotInput.Tick(fix.time))) {
                val out = pilot.handle(input)
                all += out
                for (c in out.filterIsInstance<AutopilotEffect.CheckIn>()) {
                    all += pilot.handle(AutopilotInput.CheckedIn(fix.time, c.trip.departure.id, ids.getValue(c.trip.departure.id)))
                }
            }
            val s = pilot.state
            if (stateAfter == null && s is JourneyState.OnTrain && s.leg.trip.departure.id == "bus") {
                changed = s
                before(pilot, fix)
                after = pilot.handle(AutopilotInput.WrongTrip(fix.time, "bus"))
                all += after
                stateAfter = pilot.state
            }
        }
        Result(pilot, all, after, stateAfter, changed)
    }

    @Test
    fun `nobody changes into a ride that only goes where the own one goes`() {
        val r = drive(ModelParams())
        assertEquals(listOf("re"), r.effects.filterIsInstance<AutopilotEffect.CheckIn>().map { it.trip.departure.id })
        assertTrue(r.effects.none { it is AutopilotEffect.DeleteStatus })
    }

    @Test
    fun `wrong after an automatic change goes back to the ride before`() {
        val r = drive()
        val changed = assertIs<JourneyState.OnTrain>(r.changed, "the model never changed to the bus: ${r.pilot.state}")
        assertEquals("re", changed.legs.single().trip.departure.id)
        val s = assertIs<JourneyState.OnTrain>(r.stateAfterWrong)
        assertEquals("re", s.leg.trip.departure.id)
        assertEquals(null, s.leg.exit)
        assertEquals(501L, s.leg.statusId)
        assertTrue(s.legs.isEmpty())
        // Erst den falschen Check-in löschen, dann die Fahrt davor wieder bis zu ihrem alten Ziel verlängern.
        assertEquals(AutopilotEffect.DeleteStatus(502), r.afterWrong[0])
        val back = assertIs<AutopilotEffect.SetDestination>(r.afterWrong[1])
        assertEquals(501L, back.statusId)
        assertEquals("Leverkusen Mitte", back.stop.name)
    }

    @Test
    fun `after going back the ride goes on to its end without a second check-in`() {
        val r = drive()
        assertEquals(listOf("re", "bus"), r.effects.filterIsInstance<AutopilotEffect.CheckIn>().map { it.trip.departure.id })
        val end = r.pilot.state
        val leg = (end as? JourneyState.OnTrain)?.leg ?: end.legs.single()
        assertEquals("re", leg.trip.departure.id)
        assertTrue(leg.exit == null || leg.exit.name == "Leverkusen Mitte", "got off at ${leg.exit?.name}")
    }

    @Test
    fun `wrong on the first ride still asks for another one`() = runBlocking {
        val w = world()
        val pilot = Autopilot(w.timetable, w.t0, modelDecides = true)
        for (fix in w.track()) {
            pilot.handle(AutopilotInput.Position(fix))
            pilot.handle(AutopilotInput.Tick(fix.time))
            if ((pilot.state as? JourneyState.OnTrain)?.leg?.trip?.departure?.id == "re") {
                pilot.handle(AutopilotInput.CheckedIn(fix.time, "re", 501))
                assertEquals(listOf<AutopilotEffect>(AutopilotEffect.DeleteStatus(501)), pilot.handle(AutopilotInput.WrongTrip(fix.time, "re")).take(1))
                assertIs<JourneyState.WhichTrain>(pilot.state)
                return@runBlocking
            }
        }
        error("never checked in")
    }

    @Test
    fun `an exit the rider set stays, even when the next ride was wrong`() {
        val r = drive { pilot, fix ->
            val w = TestWorld()
            pilot.handle(AutopilotInput.CorrectExit(fix.time, "re", w.deutz.id))
        }
        assertIs<JourneyState.WhichTrain>(r.stateAfterWrong)
        assertEquals("Köln Messe/Deutz", r.stateAfterWrong.legs.single().exit?.name)
        assertTrue(r.afterWrong.none { it is AutopilotEffect.SetDestination })
    }
}
