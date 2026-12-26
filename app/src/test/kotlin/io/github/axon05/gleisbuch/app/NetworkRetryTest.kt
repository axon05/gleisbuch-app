package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.data.retryWhileOffline
import kotlinx.coroutines.runBlocking
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.milliseconds

class NetworkRetryTest {
    private var calls = 0

    @Test
    fun `succeeds once the network is back`() = runBlocking {
        val result = retryWhileOffline(tries = 4, pause = 1.milliseconds) { if (++calls < 3) throw UnknownHostException() else "ok" }
        assertEquals("ok", result)
        assertEquals(3, calls)
    }

    @Test
    fun `gives up after the last try`() {
        assertFailsWith<UnknownHostException> { runBlocking { retryWhileOffline(tries = 3, pause = 1.milliseconds) { calls++; throw UnknownHostException() } } }
        assertEquals(3, calls)
    }

    @Test
    fun `a refusal is not repeated`() {
        assertFailsWith<IllegalStateException> { runBlocking { retryWhileOffline(pause = 1.milliseconds) { calls++; error("400") } } }
        assertEquals(1, calls)
    }
}
