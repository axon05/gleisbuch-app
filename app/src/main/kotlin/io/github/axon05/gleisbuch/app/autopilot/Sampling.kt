package io.github.axon05.gleisbuch.app.autopilot

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Wie oft und wie genau das Handy orten soll. */
data class SamplingRequest(val interval: Duration, val highAccuracy: Boolean)

/**
 * Ortungsplan nach Lage: genau nur in den Momenten, auf die es ankommt.
 * Das GPS bleibt dabei durchgehend an: Einzelne grobe Ortungen dazwischen kosteten mehr falsche Fahrten als sie Akku sparten.
 */
object Sampling {
    data class Situation(
        /** Im oder nahe (bis 1 km) an einem Bahnhof. */
        val nearStation: Boolean,
        /** Erste oder letzte Minuten eines Abschnitts: Abfahrt oder Ausstieg stehen bevor. */
        val legEdge: Boolean,
        /** Mehrere Züge sind noch möglich und müssen getrennt werden. */
        val separating: Boolean,
        val motion: Motion,
    )

    val PRECISE = SamplingRequest(5.seconds, highAccuracy = true)
    val NORMAL = SamplingRequest(15.seconds, highAccuracy = true)
    val SAVING = SamplingRequest(45.seconds, highAccuracy = false)
    val RESTING = SamplingRequest(60.seconds, highAccuracy = false)

    fun plan(s: Situation): SamplingRequest = when {
        s.nearStation || s.legEdge -> PRECISE
        s.separating -> NORMAL
        s.motion == Motion.Still -> SAVING
        else -> NORMAL
    }

    /**
     * Plan aus dem Zustand der Fahrt. Am Bahnhof, bei der Frage nach dem Ausstieg und in den drei Minuten um
     * jeden Halt genau, ebenso solange noch nichts eingecheckt ist; sonst alle 15 Sekunden.
     */
    fun forState(state: JourneyState, now: Instant, motion: Motion = Motion.Unknown): SamplingRequest = when (state) {
        // Noch kein Bahnhof in der Nähe (auf dem Weg dorthin): normal reicht.
        is JourneyState.Waiting -> if (state.station == null) NORMAL else PRECISE
        is JourneyState.Changing, is JourneyState.WhichExit -> PRECISE
        // Noch nicht eingecheckt: Jetzt zählt jede Ortung. Auch wenn nur eine Fahrt übrig ist, denn das kann die falsche sein.
        is JourneyState.WhichTrain -> PRECISE
        is JourneyState.OnTrain -> {
            // Nach Standort oder nach Fahrplan nah am Halt: Bei Verspätung stimmt nur der Standort.
            val nearStop = state.exitCheck != null || state.progress?.let { it.remainingM <= 600 } == true || state.leg.trip.ahead.drop(1).any { s ->
                val arr = s.arrival ?: return@any false
                now >= arr - 3.minutes && now <= (s.departure ?: arr) + 3.minutes
            }
            plan(Situation(nearStation = false, legEdge = nearStop, separating = false, motion = motion))
        }
        is JourneyState.Finished -> RESTING
    }
}
