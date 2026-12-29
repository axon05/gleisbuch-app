package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** Ein unruhiges Handy meldet im Zug dauernd "Schritte". Daraus darf kein Umstieg werden, aus echtem Gehen schon. */
class ShakyPhoneTest {
    private val w = TestWorld()

    init {
        with(w) {
            run("re", "RE 5", TestWorld.Call(ehrenfeld, null, 8), TestWorld.Call(hbf, 12, 13), TestWorld.Call(deutz, 15, 18), TestWorld.Call(muelheim, 22, 23), TestWorld.Call(leverkusen, 32, null))
            run("s6", "S6", TestWorld.Call(hbf, null, 14), TestWorld.Call(deutz, 17, 19), TestWorld.Call(muelheim, 24, 25), TestWorld.Call(stammheim, 28, 29), TestWorld.Call(leverkusen, 36, null))
        }
    }

    /** Spielt die Spur ab; [shaky] sagt, zu welcher Minute das Handy Schritte meldet. */
    private fun rides(track: List<Fix>, shaky: (Double) -> Boolean): List<String> = runBlocking {
        val pilot = Autopilot(w.timetable, w.t0, modelDecides = true)
        val out = mutableListOf<String>()
        var status = 500L
        // Ein echtes Handy misst sein Tempo mit, die Testspur nicht.
        val timed = track.zipWithNext { a, b -> b.copy(speedMs = (Geo.distanceM(a.at, b.at) * 1000 / (b.time - a.time).inWholeMilliseconds).toFloat()) }
        for (fix in timed) {
            val inputs = mutableListOf<AutopilotInput>(AutopilotInput.Position(fix))
            if (shaky((fix.time - w.t0).inWholeSeconds / 60.0)) {
                inputs += AutopilotInput.Steps(fix.time)
                inputs += AutopilotInput.Shaking(fix.time, Shake.Walking)
            }
            inputs += AutopilotInput.Tick(fix.time)
            for (input in inputs) for (c in pilot.handle(input).filterIsInstance<AutopilotEffect.CheckIn>()) {
                out += c.trip.departure.id
                pilot.handle(AutopilotInput.CheckedIn(fix.time, c.trip.departure.id, status++))
            }
        }
        out
    }

    private fun start() = TrackSynth(LatLon(w.ehrenfeld.at.lat, w.ehrenfeld.at.lon - 0.0003), w.at(1)).stay(7.minutes)

    @Test fun `false steps on the train are no change`() {
        val track = with(w) { start().moveTo(hbf.at, 4.minutes).stay(1.minutes).moveTo(deutz.at, 2.minutes).stay(3.minutes)
            .moveTo(muelheim.at, 4.minutes).stay(1.minutes).moveTo(leverkusen.at, 9.minutes).stay(1.minutes).build() }
        assertEquals(listOf("re"), rides(track) { it in 8.5..32.0 })
    }

    @Test fun `a real change is still found`() {
        val track = with(w) { start().moveTo(hbf.at, 4.minutes).stay(1.minutes).moveTo(deutz.at, 2.minutes).stay(4.minutes)
            .moveTo(muelheim.at, 5.minutes).stay(1.minutes).moveTo(stammheim.at, 3.minutes).stay(1.minutes).moveTo(leverkusen.at, 7.minutes).stay(1.minutes).build() }
        val r = rides(track) { it in 15.2..17.5 }
        assertEquals("re", r.first())
        assertTrue(r.last() == "s6", "$r")
    }
}
