package io.github.axon05.gleisbuch.app.autopilot

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Baut künstliche Spuren für Tests und die Simulation: erst zu Fuß zum Bahnhof, warten,
 * dann mit dem Zug von Halt zu Halt. Viele Fälle schnell durchspielen, ohne selbst Regionalexpress fahren zu müssen.
 */
class TrackSynth(start: LatLon, startTime: Instant, private val every: Duration = 5.seconds, private val accuracyM: Float = 8f) {
    private val fixes = mutableListOf(Fix(start, startTime, accuracyM))
    private val last get() = fixes.last()

    /** Gleichmäßig von hier nach [to], Ankunft nach [duration]. */
    fun moveTo(to: LatLon, duration: Duration): TrackSynth {
        val from = last
        val steps = (duration / every).toInt().coerceAtLeast(1)
        for (i in 1..steps) {
            val f = i.toDouble() / steps
            fixes += Fix(Geo.lerp(from.at, to, f), from.time + duration * f, accuracyM)
        }
        return this
    }

    /** Stehen bleiben, z. B. am Bahnsteig oder beim Halt des Zuges. */
    fun stay(duration: Duration): TrackSynth = moveTo(last.at, duration)

    fun build(): List<Fix> = fixes.toList()
}
