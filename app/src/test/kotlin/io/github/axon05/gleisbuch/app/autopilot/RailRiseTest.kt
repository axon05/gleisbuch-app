package io.github.axon05.gleisbuch.app.autopilot

import androidx.compose.ui.geometry.Offset
import io.github.axon05.gleisbuch.app.ui.autopilot.PlanView
import io.github.axon05.gleisbuch.app.ui.autopilot.nearStop
import io.github.axon05.gleisbuch.app.ui.autopilot.rideZoom
import io.github.axon05.gleisbuch.app.ui.autopilot.riseAt
import kotlin.test.Test
import kotlin.test.assertEquals

class RailRiseTest {
    @Test
    fun `the last stop is fully visible once the line has arrived`() {
        assertEquals(1f, riseAt(station = 500f, length = 500f, progress = 500f, softness = 100f))
        assertEquals(0f, riseAt(station = 500f, length = 500f, progress = 390f, softness = 100f))
    }

    @Test
    fun `a stop on the way appears while the line passes it`() {
        assertEquals(0f, riseAt(station = 300f, length = 500f, progress = 270f, softness = 100f))
        assertEquals(0.3f, riseAt(station = 300f, length = 500f, progress = 300f, softness = 100f), 0.001f)
        assertEquals(1f, riseAt(station = 300f, length = 500f, progress = 370f, softness = 100f))
    }

    @Test
    fun `a turned plan view maps back and forth`() {
        val view = PlanView(Offset(200f, 300f), Offset(10f, 20f), 2f, turn = -90f)
        // Osten liegt nach einer Vierteldrehung gegen den Uhrzeigersinn oben.
        assertEquals(Offset(200f, 280f), view.toScreen(Offset(20f, 20f)).let { Offset(kotlin.math.round(it.x), kotlin.math.round(it.y)) })
        val back = view.toPlan(view.toScreen(Offset(-7f, 33f)))
        assertEquals(-7f, back.x, 0.01f)
        assertEquals(33f, back.y, 0.01f)
    }

    @Test
    fun `the camera steps back at a stop and moves in between stops`() {
        assertEquals(0.85f, rideZoom(nearStop(0f)), 0.001f)
        assertEquals(1.45f, rideZoom(nearStop(3_000f)), 0.001f)
    }
}
