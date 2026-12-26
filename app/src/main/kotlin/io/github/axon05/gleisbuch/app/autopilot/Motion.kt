package io.github.axon05.gleisbuch.app.autopilot

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Wie sich das Handy gerade bewegt. */
enum class Motion { Unknown, Still, Walking, InVehicle }

/**
 * Bewegungsart aus der Geschwindigkeit.
 *
 * Android erkennt "im Fahrzeug" eigentlich über die Activity Recognition der Google Play Services. Gleisbuch kommt
 * ohne Play Services aus (wie schon beim Standort), deshalb gilt hier immer der Weg über die Geschwindigkeit:
 * Mittel über die letzten [window], dazu die Spitze, damit ein kurzes Halten am Signal nicht gleich "steht" heißt.
 */
class MotionClassifier(private val window: Duration = 30.seconds) {
    private val fixes = ArrayDeque<Fix>()

    fun onFix(fix: Fix): Motion {
        fixes.addLast(fix)
        while (fixes.size > 2 && fix.time - fixes.first().time > window) fixes.removeFirst()
        return current()
    }

    fun current(): Motion {
        if (fixes.size < 2) return Motion.Unknown
        val first = fixes.first()
        val last = fixes.last()
        val seconds = (last.time - first.time).inWholeMilliseconds / 1000.0
        if (seconds <= 0) return Motion.Unknown
        val average = Geo.distanceM(first.at, last.at) / seconds
        // Spitze nur aus GPS-Geschwindigkeit: aus zwei zitternden Ortungen gerechnet wäre sie im Stand schon "fahrend".
        val peak = fixes.maxOf { it.speedMs?.toDouble() ?: 0.0 }
        return when {
            average >= 25.kmh || peak >= 40.kmh -> Motion.InVehicle
            // Stadtbus und Tram: Schnitt um 15 km/h mit Ampeln, aber Spitzen, die kein Fußgänger schafft.
            average >= 12.kmh && peak >= 22.kmh -> Motion.InVehicle
            average < 1.5.kmh -> Motion.Still
            average < 8.kmh -> Motion.Walking
            // Zwischen 8 und 25 km/h: Rad, Bus im Stau, Zug beim Anfahren. Ohne Spitze lieber nichts behaupten.
            else -> Motion.Unknown
        }
    }

    fun clear() = fixes.clear()
}
