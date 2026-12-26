package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.data.halfSteps
import io.github.axon05.gleisbuch.app.data.kmh
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SpeedTest {
    @Test
    fun `one value per second becomes two steps`() = runBlocking {
        val out = flow { emit(80); delay(1_000); emit(90); delay(1_000); emit(null) }.halfSteps().toList()
        assertEquals(listOf(80, 85, 90, null), out)
        val fast = flow { emit(80); delay(500); emit(84); delay(500); emit(88) }.halfSteps().toList()
        assertEquals(listOf<Int?>(80, 84, 88), fast)
    }

    @Test
    fun `speed in kmh, standing below walking pace, nothing from bad fixes`() {
        assertEquals(100, kmh(27.78f, 5f))
        assertEquals(0, kmh(0.6f, 5f))
        assertEquals(36, kmh(10f, null))
        assertNull(kmh(null, 5f))
        assertNull(kmh(20f, 200f))
        assertNull(kmh(Float.NaN, 5f))
    }
}
