package io.github.axon05.gleisbuch.app.data

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Pause nach "429, zu viele Anfragen". Träwelling nennt die Wartezeit in `Retry-After`; fehlt sie, warten wir eine
 * Minute. Die Pause gilt für alle Anfragen zusammen, sonst fragt der Feed weiter, während der Autopilot wartet.
 */
class OverloadPause(private val now: () -> Instant = { Clock.System.now() }) {
    private var until: Instant? = null

    /** Beginnt die Pause und sagt, wie lange sie dauert. Eine längere, die schon läuft, wird nicht verkürzt. */
    @Synchronized
    fun start(retryAfter: String?): Duration {
        val wait = (retryAfter?.trim()?.toLongOrNull()?.seconds ?: 1.minutes).coerceIn(1.seconds, 15.minutes)
        val end = maxOf(now() + wait, until ?: Instant.DISTANT_PAST)
        until = end
        return end - now()
    }

    /** Wie lange noch, oder null, wenn wieder gefragt werden darf. */
    @Synchronized
    fun remaining(): Duration? = until?.let { it - now() }?.takeIf { it.isPositive() }
}
