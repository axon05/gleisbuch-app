package io.github.axon05.gleisbuch.app.autopilot

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class StopCounterTest {
    private val t0 = Instant.parse("2026-12-22T10:00:00Z")

    /** Baut eine Folge von Sekunden: (Dauer in s, Rütteln). */
    private fun run(vararg parts: Pair<Int, Double>): List<Pair<Instant, Instant>> {
        val counter = StopCounter()
        var t = t0
        val stops = mutableListOf<Pair<Instant, Instant>>()
        for ((secs, v) in parts) repeat(secs) {
            counter.onSample(MotionSample(t, v))?.let { stops += it }
            t += 1.seconds
        }
        return stops
    }

    @Test
    fun `ride, stand, ride is one stop with its times`() {
        val stops = run(60 to 0.4, 30 to 0.05, 10 to 0.4)
        assertEquals(1, stops.size)
        assertEquals(t0 + 60.seconds, stops[0].first)
        assertEquals(t0 + 90.seconds, stops[0].second)
    }

    @Test
    fun `three stations in a row are three stops`() {
        val stops = run(90 to 0.4, 25 to 0.06, 70 to 0.35, 30 to 0.05, 100 to 0.45, 20 to 0.07, 30 to 0.4)
        assertEquals(3, stops.size)
    }

    @Test
    fun `a short brake or walking away is no stop`() {
        assertTrue(run(60 to 0.4, 4 to 0.05, 30 to 0.4).isEmpty())
        assertTrue(run(60 to 0.4, 20 to 0.05, 30 to 1.6, 30 to 0.4).isEmpty())
    }

    @Test
    fun `a single jolt while riding or starting does not lose the stop`() {
        val stops = run(30 to 0.4, 1 to 1.4, 30 to 0.4, 15 to 0.07, 1 to 1.2, 40 to 0.45, 15 to 0.07, 1 to 1.3, 20 to 0.4)
        assertEquals(2, stops.size)
    }

    @Test
    fun `standing on the platform before the first ride is no stop`() {
        assertTrue(run(120 to 0.04, 60 to 0.4).isEmpty())
    }
}
