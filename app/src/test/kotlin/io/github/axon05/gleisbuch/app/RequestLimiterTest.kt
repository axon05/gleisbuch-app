package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.data.RequestLimiter
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class RequestLimiterTest {
    private var now = Instant.parse("2026-12-20T10:00:00Z")
    private val limiter = RequestLimiter(perWindow = 6, reserved = 2, window = 5.minutes, now = { now })

    private suspend fun passes(background: Boolean) = withTimeoutOrNull(50) { limiter.acquire(background); true }

    @Test
    fun `a burst passes, background leaves room, and the window frees up`() = runBlocking {
        repeat(4) { assertNotNull(passes(background = true)) }
        assertNull(passes(background = true))
        repeat(2) { assertNotNull(passes(background = false)) }
        assertNull(passes(background = false))
        now += 5.minutes
        assertNotNull(passes(background = true))
        Unit
    }
}
