package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Ein zu früh gebuchter Ausstieg wandert mit, solange das Handy im selben Fahrzeug weiterfährt. */
class ExitFollowsRideTest {
    private val w = TestWorld().apply {
        runs += TestWorld.Run("a", "RE 1", listOf(TestWorld.Call(ehrenfeld, null, 8), TestWorld.Call(hbf, 12, 13), TestWorld.Call(deutz, 15, 16), TestWorld.Call(muelheim, 20, null)))
    }

    /** Fährt ab Ehrenfeld bis [until] und geht dort zu Fuß weg. In Hbf wird der Ausstieg sofort gebucht, bei Deutz also zu früh. */
    private suspend fun ride(until: TestWorld.Station, byUser: Boolean = false): List<AutopilotEffect> {
        val pilot = Autopilot(CachingTimetable(w.timetable), w.at(3), modelDecides = true)
        val out = mutableListOf<AutopilotEffect>()
        val rides = TrackSynth(w.ehrenfeld.at, w.at(3)).stay(5.minutes).moveTo(w.hbf.at, 4.minutes).stay(40.seconds)
        if (until == w.deutz) rides.moveTo(w.deutz.at, 3.minutes).stay(20.seconds)
        val onFoot = rides.build().last().time
        val track = rides.moveTo(LatLon(until.at.lat + 0.004, until.at.lon + 0.004), 7.minutes).build()
            // Ein echtes Handy meldet sein Tempo mit; daran erkennt der Autopilot, dass es fährt und nicht geht.
            .zipWithNext { a, b -> b.copy(speedMs = (Geo.distanceM(a.at, b.at) / (b.time - a.time).inWholeSeconds).toFloat()) }
        var booked = false
        for (fix in track) {
            val walks = fix.time > onFoot
            val new = pilot.handle(AutopilotInput.Position(fix)).toMutableList()
            new += pilot.handle(AutopilotInput.Shaking(fix.time, if (walks) Shake.Walking else Shake.Still))
            if (walks) new += pilot.handle(AutopilotInput.Steps(fix.time))
            if (fix.time.epochSeconds % 10 == 0L) new += pilot.handle(AutopilotInput.Tick(fix.time))
            for (c in new.filterIsInstance<AutopilotEffect.CheckIn>()) pilot.handle(AutopilotInput.CheckedIn(fix.time, c.trip.departure.id, 7L))
            out += new
            if (!booked && fix.time >= w.at(12) + 20.seconds && pilot.state is JourneyState.OnTrain) {
                booked = true
                out += pilot.handle(AutopilotInput.ConfirmExit(fix.time, w.hbf.id))
                // Als hätte ihn die App selbst gebucht und nicht ein Tipp.
                if (!byUser) Autopilot::class.java.getDeclaredField("userLeft").apply { isAccessible = true }.set(pilot, null)
            }
        }
        assertTrue(booked, "Vorher eingecheckt sein")
        assertEquals("a", out.filterIsInstance<AutopilotEffect.CheckIn>().single().trip.departure.id, "Nur ein Check-in")
        return out
    }

    private fun exits(out: List<AutopilotEffect>) = out.filterIsInstance<AutopilotEffect.SetDestination>().map { it.stop.name }

    @Test fun `an exit booked too early moves on to the stop where the ride ended`() = runBlocking<Unit> {
        assertEquals(w.deutz.name, exits(ride(until = w.deutz)).last())
    }

    @Test fun `whoever got off and walked away keeps that exit`() = runBlocking<Unit> {
        assertEquals(w.hbf.name, exits(ride(until = w.hbf)).last())
    }

    @Test fun `riding on after an exit confirmed by hand never books the ride twice`() = runBlocking<Unit> {
        ride(until = w.deutz, byUser = true)
    }
}
