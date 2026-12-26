package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.data.OverloadPause
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class OverloadPauseTest {
    private var now = Instant.fromEpochSeconds(1_000)
    private val pause = OverloadPause { now }

    @Test
    fun `waits as long as the server says`() {
        assertNull(pause.remaining())
        assertEquals(30.seconds, pause.start("30"))
        now += 29.seconds
        assertEquals(1.seconds, pause.remaining())
        now += 1.seconds
        assertNull(pause.remaining())
    }

    @Test
    fun `waits a minute without a usable header`() {
        assertEquals(1.minutes, pause.start(null))
        now += 2.minutes
        assertEquals(1.minutes, pause.start("soon"))
    }

    @Test
    fun `a shorter pause does not cut a longer one`() {
        pause.start("120")
        assertEquals(120.seconds, pause.start("5"))
    }

    @Test
    fun `strange values stay within bounds`() {
        assertEquals(1.seconds, pause.start("-7"))
        assertEquals(15.minutes, pause.start("999999"))
    }
}
