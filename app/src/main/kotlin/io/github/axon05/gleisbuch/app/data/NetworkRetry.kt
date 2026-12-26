package io.github.axon05.gleisbuch.app.data

import kotlinx.coroutines.delay
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Versucht [block] mehrmals, solange nur das Netz fehlt. Android sperrt Apps im Hintergrund das Internet und gibt es
 * erst kurz nach der Rückkehr wieder frei. Alle anderen Fehler gehen sofort weiter, ein Nein bleibt ein Nein.
 */
suspend fun <T> retryWhileOffline(tries: Int = 6, pause: Duration = 700.milliseconds, block: suspend () -> T): T {
    repeat(tries - 1) {
        try {
            return block()
        } catch (e: IOException) {
            DebugLog.w("net", "no connection, trying again: ${e.javaClass.simpleName}")
            delay(pause)
        }
    }
    return block()
}
