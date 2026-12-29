package io.github.axon05.gleisbuch.app.autopilot

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Gehen hat einen Takt, ein wackelndes Handy im Zug nicht. */
class StepRhythmTest {
    private val t0 = Instant.parse("2026-01-05T12:00:00Z")

    private fun score(strength: (Double) -> Double): Double {
        val rhythm = StepRhythm()
        for (i in 0 until 200) rhythm.add(i * 0.05, strength(i * 0.05))
        return rhythm.score()!!
    }

    @Test fun `walking is steady at every usual pace`() {
        val rnd = Random(1)
        for (perSecond in listOf(1.5, 1.8, 2.1, 2.5)) {
            val s = score { t -> 1.5 + 1.5 * sin(2 * PI * perSecond * t) + rnd.nextDouble(-0.6, 0.6) }
            assertTrue(s >= StepRhythm.STEADY, "$perSecond steps/s scored $s")
        }
    }

    @Test fun `a phone shaken in the hand is not`() {
        var steady = 0
        for (seed in 1..50) {
            val rnd = Random(seed)
            if (score { abs(rnd.nextDouble(-3.0, 3.0)) } >= StepRhythm.STEADY) steady++
        }
        assertTrue(steady <= 5, "$steady of 50 looked like steps")
    }

    @Test fun `slow rocking of a train is not walking`() {
        assertTrue(score { t -> 1.5 + 1.5 * sin(2 * PI * 0.4 * t) } < StepRhythm.STEADY)
    }

    @Test fun `no verdict before the window is full`() {
        val rhythm = StepRhythm()
        for (i in 0 until 20) rhythm.add(i * 0.05, 1.0)
        assertEquals(null, rhythm.score())
    }

    @Test fun `strong shaking counts as steps only with a rhythm`() {
        fun steps(rhythm: Double?) = StepSense().let { s -> (0..9).count { s.onSample(MotionSample(t0 + it.seconds, 2.0, rhythm)) } }
        assertTrue(steps(0.8) > 0)
        assertTrue(steps(null) > 0, "without a measurement the old rule holds")
        assertEquals(0, steps(0.1))
        val windows = ShakeWindows()
        assertFalse((0..20).mapNotNull { windows.onSample(MotionSample(t0 + it.seconds, 2.0, 0.1)) }.any { it.shake == Shake.Walking })
    }
}
