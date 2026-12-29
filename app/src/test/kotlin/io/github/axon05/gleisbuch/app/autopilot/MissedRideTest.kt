package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Zwei U-Bahnen zur selben Minute durch denselben Tunnel, ohne eine einzige Ortung: Danach wird leise gefragt. */
class MissedRideTest {
    private val w = TestWorld().apply {
        for (id in listOf("a", "b")) runs += TestWorld.Run(
            id, if (id == "a") "U1" else "U2", listOf(TestWorld.Call(ehrenfeld, null, 8), TestWorld.Call(hbf, 12, 13), TestWorld.Call(deutz, 15, 16), TestWorld.Call(muelheim, 20, null)), product = "subway",
        )
    }

    private suspend fun ride(pilot: Autopilot): List<AutopilotEffect> {
        val out = mutableListOf<AutopilotEffect>()
        val track = TrackSynth(w.ehrenfeld.at, w.at(3)).stay(5.minutes).moveTo(w.deutz.at, 7.minutes).stay(20.seconds)
            .moveTo(LatLon(w.deutz.at.lat, w.deutz.at.lon + 0.004), 5.minutes).build()
        for (fix in track) {
            val dark = fix.time > w.at(8) && fix.time < w.at(15) + 10.seconds
            if (!dark) out += pilot.handle(AutopilotInput.Position(fix))
            val walking = fix.time > w.at(15) + 30.seconds
            if (fix.time.epochSeconds % 5 == 0L) out += pilot.handle(AutopilotInput.Shaking(fix.time, if (dark) Shake.Rolling else if (walking) Shake.Walking else Shake.Still))
            if (walking && fix.time.epochSeconds % 2 == 0L) out += pilot.handle(AutopilotInput.Steps(fix.time))
            if (fix.time.epochSeconds % 10 == 0L) out += pilot.handle(AutopilotInput.Tick(fix.time))
        }
        return out
    }

    private fun pilot() = Autopilot(CachingTimetable(w.timetable), w.at(3), modelDecides = true)

    @Test fun `two lines in the same tunnel are asked about, not guessed`() = runBlocking<Unit> {
        val pilot = pilot()
        val out = ride(pilot)
        assertTrue(out.none { it is AutopilotEffect.CheckIn }, "$out")
        val m = assertNotNull(pilot.state.missed)
        assertEquals(setOf("a", "b"), m.options.map { it.trip.departure.id }.toSet())
        assertTrue(m.options.all { it.exit.stationId == w.deutz.id })
    }

    @Test fun `the answer checks in up to the stop where one got off`() = runBlocking<Unit> {
        val pilot = pilot()
        ride(pilot)
        val out = pilot.handle(AutopilotInput.PickTrain(w.at(21), "b"))
        val c = out.filterIsInstance<AutopilotEffect.CheckIn>().single()
        assertEquals("b", c.trip.departure.id)
        assertEquals(w.deutz.id, c.destination.stationId)
        assertNull(pilot.state.missed)
        assertEquals(listOf("b"), pilot.state.legs.map { it.trip.departure.id })
    }

    @Test fun `none of these closes the question for good`() = runBlocking<Unit> {
        val pilot = pilot()
        ride(pilot)
        pilot.handle(AutopilotInput.OtherTrain(w.at(21)))
        assertNull(pilot.state.missed)
        for (s in 10..240 step 10) assertTrue(pilot.handle(AutopilotInput.Tick(w.at(21) + s.seconds)).isEmpty())
        assertNull(pilot.state.missed)
        assertTrue(pilot.state.legs.isEmpty())
    }

    @Test fun `without an answer nothing is checked in and the question goes away`() = runBlocking<Unit> {
        val pilot = pilot()
        ride(pilot)
        val out = (1..20).flatMap { pilot.handle(AutopilotInput.Tick(w.at(20 + it))) }
        assertNull(pilot.state.missed)
        assertTrue(out.none { it is AutopilotEffect.CheckIn })
    }
}
