package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.runBlocking
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Viele Linien, ein Tunnel: Nur das Rütteln sagt, in welcher Bahn man sitzt. */
class MotionFitTest {

    /** Fünf Bahnen in fünf Minuten, alle vom selben Halt zum selben nächsten. */
    private fun busy() = TestWorld().apply {
        listOf("a" to 6, "b" to 7, "c" to 8, "d" to 10, "e" to 12).forEach { (id, dep) ->
            run(id, "U$id", TestWorld.Call(hbf, null, dep), TestWorld.Call(deutz, dep + 2, dep + 2), TestWorld.Call(muelheim, dep + 6, null))
        }
    }

    /** Eine Ortung im U-Bahnhof: bis zu 30 m daneben, und das Handy behauptet, es seien nur zehn. */
    private fun shaky(p: LatLon, rnd: Random): LatLon {
        val r = rnd.nextDouble(30.0) / 111_195
        val a = rnd.nextDouble(2 * Math.PI)
        return LatLon(p.lat + r * Math.cos(a), p.lon + r * Math.sin(a) / Math.cos(Math.toRadians(p.lat)))
    }

    /** Warten bis zur Abfahrt der "d", [late] Sekunden verspätet, zwei Minuten Tunnel ohne Ortung, dann aussteigen. */
    private fun play(late: Int, sensor: Boolean = true, onWait: (RideModel) -> Unit = {}): Map<String, Double> = runBlocking {
        val w = busy()
        val model = RideModel(w.timetable)
        val rnd = Random(3)
        val windows = ShakeWindows()
        val off = w.at(10, late)
        val on = w.at(12, late)
        var t: Instant = w.at(3)
        while (t < on + 60.seconds) {
            val vibration = when {
                t < off -> 0.05
                t < on -> 0.35
                else -> 1.6
            } + rnd.nextDouble(-0.02, 0.02)
            if (sensor) windows.onSample(MotionSample(t, vibration))?.let { model.observe(it) }
            val s = (t - w.t0).inWholeSeconds
            if (s % 3 == 0L) {
                if (t < off) model.observe(AutopilotInput.Position(Fix(shaky(w.hbf.at, rnd), t, 4f + rnd.nextInt(10), 0.2f)))
                else if (t >= on) model.observe(AutopilotInput.Position(Fix(w.deutz.at, t, 10f, 1.2f)))
                else model.observe(AutopilotInput.Tick(t))
            }
            if (t == w.at(9, 50)) onWait(model)
            t += 1.seconds
        }
        val b = model.belief()
        println("late $late sensor $sensor: " + (b.current + b.finished).groupBy { it.first.trip.departure.id }.mapValues { (_, v) -> v.sumOf { it.second } })
        (b.current + b.finished).groupBy { it.first.trip.departure.id }.mapValues { (_, v) -> v.sumOf { it.second } }
    }

    @Test
    fun `the train that starts when the phone starts to shake wins`() {
        val p = play(late = 0)
        assertEquals("d", p.maxBy { it.value }.key, "$p")
        assertTrue(p.getValue("d") > 0.6, "$p")
    }

    @Test
    fun `a train that leaves 40 seconds late still wins`() {
        val p = play(late = 40)
        assertEquals("d", p.maxBy { it.value }.key, "$p")
    }

    @Test
    fun `a phone lying still at the platform is not on any of the trains that left`() {
        var still = 1.0
        var blind = 0.0
        play(late = 0) { still = it.belief().riding }
        play(late = 0, sensor = false) { blind = it.belief().riding }
        println("riding while waiting: sensor $still, blind $blind")
        assertTrue(still < 0.2, "with sensor $still, without $blind")
        assertTrue(still < blind / 2, "with sensor $still, without $blind")
    }

    @Test
    fun `windows are silent when unclear and name the majority otherwise`() {
        val w = TestWorld()
        fun feed(v: (Int) -> Double) = ShakeWindows().let { s -> (0..10).mapNotNull { s.onSample(MotionSample(w.t0 + it.seconds, v(it))) } }
        assertEquals(Shake.Still, feed { 0.05 }.single().shake)
        assertEquals(Shake.Rolling, feed { if (it == 4) 1.4 else 0.3 }.single().shake)
        assertEquals(Shake.Walking, feed { 1.6 }.single().shake)
        assertNull(feed { if (it % 2 == 0) 0.05 else 0.3 }.singleOrNull())
    }
}
