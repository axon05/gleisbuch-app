package io.github.axon05.gleisbuch.app.autopilot

/**
 * Sortiert Ortungen, bevor die Erkennung sie sieht.
 *
 * - Ungenauer als [maxAccuracyM]: zählt nur noch als "wir bewegen uns noch", nicht als Position.
 *   In Bahnhofshallen und unter Glasdächern springt GPS gern mal 100 m.
 * - Sprung schneller als [maxSpeedKmh] zur letzten guten Ortung: verworfen. Kein Zug in Deutschland fährt 300 km/h,
 *   auch wenn er pünktlich sein will.
 */
class FixFilter(private val maxAccuracyM: Float = 50f, private val maxSpeedKmh: Int = 300) {
    enum class Verdict { Good, MovementOnly, Dropped }

    private var lastGood: Fix? = null

    fun check(fix: Fix): Verdict {
        if (fix.accuracyM > maxAccuracyM) return Verdict.MovementOnly
        val previous = lastGood
        if (previous != null) {
            if (fix.time <= previous.time) return Verdict.Dropped
            val speed = Geo.speedMs(previous, fix)
            if (speed != null && speed > maxSpeedKmh.kmh) return Verdict.Dropped
        }
        lastGood = fix
        return Verdict.Good
    }
}
