package io.github.axon05.gleisbuch.app.ui.autopilot

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RibbonTest {
    private val straight = floatArrayOf(0f, 0f, 0f, 1f, 100f, 0f)
    private val corner = floatArrayOf(0f, 0f, 0f, 0.5f, 100f, 0f, 1f, 100f, 100f)

    private fun Ribbon.x() = xy.filterIndexed { i, _ -> i % 2 == 0 }
    private fun Ribbon.y() = xy.filterIndexed { i, _ -> i % 2 == 1 }

    @Test
    fun `gerades Band ist so breit wie bestellt und hat runde Enden`() {
        val r = ribbon(straight, 0f, 1f, 10f, 1f)!!
        assertEquals(5.5f, r.y().max(), 0.01f)
        assertEquals(-5.5f, r.y().min(), 0.01f)
        assertEquals(-5.5f, r.x().min(), 0.01f)
        assertEquals(105.5f, r.x().max(), 0.01f)
    }

    @Test
    fun `ein Teilstueck beginnt und endet, wo es soll`() {
        val r = ribbon(straight, 0.25f, 0.75f, 10f, 0f)!!
        assertEquals(20f, r.x().min(), 0.01f)
        assertEquals(80f, r.x().max(), 0.01f)
        assertNull(ribbon(straight, 0.5f, 0.5f, 10f, 0f))
    }

    @Test
    fun `alle Dreiecke zeigen auf vorhandene Ecken, auch in der Kurve`() {
        for ((a, b) in listOf(0f to 1f, 0.1f to 0.5f, 0.5f to 0.9f, 0.4f to 0.6f)) {
            val r = ribbon(corner, a, b, 40f, 1f)
            assertNotNull(r)
            assertTrue(r!!.index.all { it >= 0 && it < r.alpha.size })
            assertTrue(r.xy.all { it.isFinite() && abs(it) < 200f })
        }
    }

    @Test
    fun `in einer engen Kurve faltet sich das Band nicht`() {
        // Viertelkreis mit Radius 10, Band 40 breit: Die Flächen der Dreiecke zeigen alle in dieselbe Richtung.
        val points = listOf(0f to 0f, 90f to 0f) + (1..5).map { val w = it * Math.PI / 10; (90 + 10 * kotlin.math.sin(w)).toFloat() to (10 - 10 * kotlin.math.cos(w)).toFloat() } + listOf(100f to 100f)
        val line = points.flatMapIndexed { i, (x, y) -> listOf(i / (points.size - 1f), x, y) }.toFloatArray()
        for (l in listOf(line, corner)) {
            val r = ribbon(l, 0f, 1f, 40f, 1f)!!
            val strip = r.index.toList().chunked(3).take(6 * (l.size / 3 - 1))
            val areas = strip.map { (a, b, c) ->
                fun x(i: Short) = r.xy[2 * i.toInt()]
                fun y(i: Short) = r.xy[2 * i.toInt() + 1]
                (x(b) - x(a)) * (y(c) - y(a)) - (x(c) - x(a)) * (y(b) - y(a))
            }
            assertTrue("$areas", areas.all { it >= -0.1f } || areas.all { it <= 0.1f })
        }
    }
}
