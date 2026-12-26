package io.github.axon05.gleisbuch.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import io.github.axon05.gleisbuch.app.ui.auth.askColor
import io.github.axon05.gleisbuch.app.ui.theme.*
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Linien laufen parallel, und Grün heißt überall dasselbe. */
class LinesTest {
    private val points = listOf(Offset(0.46f, -0.1f), Offset(0.46f, 0.08f), Offset(0.60f, 0.22f), Offset(0.76f, 0.22f), Offset(0.90f, 0.36f), Offset(0.90f, 0.9f))

    @Test
    fun `alle Linien eines Bündels biegen um denselben Mittelpunkt`() {
        val bend = 0.11f
        val dirs = points.zipWithNext { a, b -> (b - a) / (b - a).getDistance() }
        fun centers(shift: Float) = lane(points, shift, bend).turns.mapIndexed { i, t ->
            val a = dirs[i]
            val right = a.x * dirs[i + 1].y - a.y * dirs[i + 1].x > 0f
            t.from + Offset(-a.y, a.x) * (if (right) bend - shift else -(bend + shift))
        }
        val middle = centers(0f)
        for (shift in listOf(-0.0675f, -0.027f, 0.027f, 0.0675f)) centers(shift).forEachIndexed { i, c ->
            assertTrue((c - middle[i]).getDistance() < 1e-4f, "Kurve $i bei $shift")
        }
    }

    @Test
    fun `auf geraden Stücken bleibt der Abstand gleich`() {
        val a = lane(points, 0f, 0.11f)
        val b = lane(points, 0.027f, 0.11f)
        assertEquals(0.027f, abs(a.start.x - b.start.x), 1e-5f)
        assertEquals(0.027f, abs(a.end.x - b.end.x), 1e-5f)
    }

    @Test
    fun `bei der Sichtbarkeit ist links immer grün und rechts nie`() {
        val all = listOf(Nachtgleis, Morgenrot, Tageslicht, SchlichtHell, SchlichtDunkel, Pride, Fuehrerstand, Nachtzug, Salonwagen, Kirschbluete, Signal, Trans) + listOf(1, 4, 7, 10).map(::seasonalPalette)
        fun green(c: Color) = c.green > c.red * 1.12f && c.green > c.blue * 1.08f
        for (p in all) for (i in 0..3) {
            assertEquals(pilotGreen(), askColor(p.rail, pilotGreen(), i, right = false))
            assertTrue(!green(askColor(p.rail, pilotGreen(), i, right = true)), "${p.motif} an Halt $i")
        }
    }
}
