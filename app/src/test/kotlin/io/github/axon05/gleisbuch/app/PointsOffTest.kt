package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.data.pointsOff
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PointsOffTest {
    @Test
    fun `zero points read inactive unless the account never rode`() {
        assertTrue(pointsOff(enabled = true, points = 0, distance = 98_184_000))
        assertTrue(pointsOff(enabled = false, points = 0, distance = 0))
        assertFalse(pointsOff(enabled = true, points = 0, distance = 0))
        assertFalse(pointsOff(enabled = true, points = 40, distance = 5_000))
    }
}
