package io.github.axon05.gleisbuch.app.autopilot

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.axon05.gleisbuch.app.ui.autopilot.LabelRequest
import io.github.axon05.gleisbuch.app.ui.autopilot.LineLabelLayout
import io.github.axon05.gleisbuch.app.ui.autopilot.PlacedLabel
import io.github.axon05.gleisbuch.app.ui.autopilot.PlanView
import io.github.axon05.gleisbuch.app.ui.autopilot.distance
import io.github.axon05.gleisbuch.app.ui.autopilot.labelSpots
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Linienschilder auf dem Netzplan: nie übereinander, nie unter dem Profilbild, nie abgeschnitten. */
class LineLabelsTest {
    private val side = 1000f
    private val safe = Rect(70f, 70f, 930f, 930f)
    private val markerRadius = 60f

    private fun requests(lines: List<List<Offset>>) = labelSpots(lines, 60f, 2_500f).mapIndexed { i, spots ->
        LabelRequest("L$i", Size(70f + 25f * (i % 4), 48f), spots)
    }

    private fun LineLabelLayout.frame(requests: List<LabelRequest>, camera: Offset = Offset.Zero, me: Offset = camera): List<PlacedLabel> {
        val view = PlanView(Offset(side / 2, side / 2), camera, 0.5f)
        val marker = view.toScreen(me)
        val placed = place(requests, view, safe, marker, markerRadius, emptyList(), 6f, 0.1f)
        placed.forEachIndexed { i, a ->
            assertTrue(distance(a.rect, marker) >= markerRadius, "${a.key} liegt unter dem Profilbild")
            assertTrue(a.rect.left >= safe.left && a.rect.top >= safe.top && a.rect.right <= safe.right && a.rect.bottom <= safe.bottom, "${a.key} ist abgeschnitten")
            placed.drop(i + 1).forEach { b -> assertTrue(!a.rect.overlaps(b.rect), "${a.key} überdeckt ${b.key}") }
        }
        return placed
    }

    /** Zwölf Linien, die sich alle an einem Bahnhof treffen, genau dort, wo du stehst. */
    private val star = (0 until 12).map { i ->
        val a = i * PI / 12
        val d = Offset(cos(a).toFloat(), sin(a).toFloat()) * 5_000f
        listOf(-d, Offset.Zero, d)
    }

    @Test
    fun `every line of a busy hub gets a label`() = assertEquals(12, LineLabelLayout().frame(requests(star)).size)

    @Test
    fun `lines sharing the same track all get a label`() {
        val trunk = List(12) { listOf(Offset(-5_000f, 0f), Offset(5_000f, 0f)) }
        assertEquals(12, LineLabelLayout().frame(requests(trunk)).size)
    }

    @Test
    fun `short lines under the profile picture get a label next to it`() {
        val short = List(6) { listOf(Offset(-40f, 0f), Offset(40f, 0f)) }
        val placed = LineLabelLayout().frame(requests(short))
        assertEquals(6, placed.size)
        assertTrue(placed.any { it.leader })
    }

    @Test
    fun `nothing overlaps while riding through the plan`() {
        val layout = LineLabelLayout()
        val all = requests(star)
        // Die Kamera hinkt dem Profilbild hinterher, wie in der App.
        for (x in -1_500..1_500 step 5) layout.frame(all, Offset(x - 80f, x * 0.3f), Offset(x.toFloat(), x * 0.3f))
    }

    @Test
    fun `labels stay put while their place is free`() {
        val layout = LineLabelLayout()
        val all = requests(star)
        val before = layout.frame(all).associate { it.key to it.rect }
        layout.frame(all.reversed()).forEach { assertEquals(before[it.key], it.rect) }
    }

    @Test
    fun `lines outside the view get no label`() {
        val away = listOf(listOf(Offset(-2_000f, 2_000f), Offset(2_000f, 2_000f)))
        assertEquals(0, LineLabelLayout().frame(requests(away)).size)
    }
}
