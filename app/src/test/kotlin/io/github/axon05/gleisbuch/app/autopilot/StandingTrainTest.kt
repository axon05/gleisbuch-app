package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.runBlocking
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * Man sitzt im Zug, und der fährt nicht los: Laut Echtzeit ist er längst weg, daneben fahren Busse und S-Bahnen ab. Wer
 * sich nicht vom Fleck bewegt, wird nirgends eingecheckt, egal wie schlecht die Ortung im Waggon ist.
 */
class StandingTrainTest {
    private class Setup(val name: String, val accuracy: IntRange?, val shake: Double, val jump: Double = 0.0)

    private fun booked(setup: Setup, seed: Int): List<String> = runBlocking {
        val w = TestWorld().apply { stations.clear() }
        fun station(id: Long, name: String, lat: Double, lon: Double) = TestWorld.Station(id, name, LatLon(lat, lon)).also { w.stations += it }
        fun c(s: TestWorld.Station, arr: Int?, dep: Int?) = TestWorld.Call(s, arr, dep)
        val here = station(1, "Neckardorf", 48.7000, 9.4000)
        val hill = station(2, "Albhalt", 48.5500, 9.7600)
        val bridge = station(3, "Brückenstraße", 48.7090, 9.3860)
        val north = station(4, "Nordhausen", 48.7300, 9.3300)
        val south = station(5, "Südheim", 48.6700, 9.4400)
        w.run("RE", "RE", c(here, null, 11), c(hill, 25, null))
        w.run("X10", "X10", c(here, null, 14), c(bridge, 19, 19), c(north, 24, null))
        w.run("S1", "S1", c(here, null, 17), c(north, 23, null))
        w.run("151", "151", c(here, null, 16), c(bridge, 20, 20), c(south, 30, null))
        w.run("184", "184", c(here, null, 18), c(south, 26, null))
        w.run("MEX", "MEX", c(here, null, 21), c(north, 27, null))
        val rnd = Random(seed)
        val pilot = Autopilot(w.timetable, w.at(4), modelDecides = true)
        val windows = ShakeWindows()
        val out = mutableListOf<String>()
        var status = 1L
        for (s in 4 * 60..30 * 60) {
            val t = w.t0 + s.seconds
            val inputs = ArrayDeque<AutopilotInput>()
            windows.onSample(MotionSample(t, (setup.shake + rnd.nextDouble(-0.04, 0.04)).coerceAtLeast(0.0)))?.let { inputs += it }
            // Vor dem Zug steht man am Bahnsteig, mit gutem Empfang; ab Minute 9 sitzt man drin.
            val accuracy = if (s < 9 * 60) 5..14 else setup.accuracy
            if (accuracy != null && s % 5 == 0) {
                val acc = rnd.nextInt(accuracy.first, accuracy.last + 1).toFloat()
                val r = if (setup.jump > 0 && s >= 9 * 60 && s % 90 < 45) setup.jump else rnd.nextDouble(acc / 2.0)
                val a = rnd.nextDouble(2 * Math.PI)
                val at = LatLon(here.at.lat + r * Math.cos(a) / 111_195, here.at.lon + r * Math.sin(a) / 111_195 / Math.cos(Math.toRadians(here.at.lat)))
                inputs += AutopilotInput.Position(Fix(at, t, acc, if (acc <= 50) 0.1f else null))
            }
            if (s % 15 == 0) inputs += AutopilotInput.Tick(t)
            while (inputs.isNotEmpty()) for (e in pilot.handle(inputs.removeFirst())) if (e is AutopilotEffect.CheckIn) {
                out += "${e.trip.departure.line}@%d:%02d".format(s / 60, s % 60)
                inputs += AutopilotInput.CheckedIn(t, e.trip.departure.id, status++)
            }
        }
        out
    }

    private val setups = listOf(5..14, 30..60, 60..120, 120..250, null).flatMap { acc ->
        listOf("still" to 0.05, "unruhig" to 0.15, "in der Hand" to 0.30).map { (n, shake) -> Setup("${acc ?: "keine Ortung"} · $n", acc, shake) }
    } + Setup("60..120 · Sprünge 350 m · still", 60..120, 0.05, jump = 350.0) + Setup("60..120 · Sprünge 350 m · in der Hand", 60..120, 0.30, jump = 350.0) +
        Setup("20..45 · Sprünge 350 m · still", 20..45, 0.05, jump = 350.0)

    @Test
    fun `sitting in a train that does not move books nothing`() {
        val wrong = setups.filter { it.accuracy != null }.mapNotNull { setup ->
            val all = (1..3).map { booked(setup, it) }
            println("STEHT ${setup.name.padEnd(42)} $all")
            setup.name.takeIf { all.any { b -> b.isNotEmpty() } }
        }
        assertTrue(wrong.isEmpty(), "booked while standing: $wrong")
    }

    /**
     * Ganz ohne Ortung lässt sich ein Handy in der Hand nicht von einer Fahrt unterscheiden. Eingecheckt wird dann
     * höchstens die Fahrt, die laut Fahrplan dran war, und keine von denen, die später daneben abfahren.
     */
    @Test
    fun `without any position only the train that was due can be taken`() {
        for (setup in setups.filter { it.accuracy == null }) for (seed in 1..3) {
            val all = booked(setup, seed)
            println("STEHT ${setup.name.padEnd(42)} $all")
            assertTrue(all.size <= 1 && all.all { it.startsWith("RE@") }, "${setup.name}: $all")
            if (setup.shake < 0.18) assertTrue(all.isEmpty(), "${setup.name}: $all")
        }
    }
}
