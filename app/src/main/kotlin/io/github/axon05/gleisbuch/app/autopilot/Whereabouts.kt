package io.github.axon05.gleisbuch.app.autopilot

import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Bin ich noch am Einstieg oder wirklich schon weg? Sitzt man in einem Zug, der nicht losfährt, springt die Ortung gern
 * ein paar hundert Meter. Darum zählt "weg" erst, wenn mehrere Ortungen es zusammen sagen, "noch da" dagegen sofort.
 */
class Whereabouts(private val awayM: Double) {
    enum class At { Board, Unclear, Away, Unknown }

    private val fixes = ArrayDeque<Fix>()

    /** Auch ungenaue Ortungen: ±200 m am Bahnhof heißen immer noch "am Bahnhof". */
    fun onFix(fix: Fix) {
        if (fix.accuracyM > 300f) return
        fixes.addLast(fix)
        while (fix.time - fixes.first().time > KEEP) fixes.removeFirst()
    }

    /** Unknown: seit [FRESH] keine Ortung, also Tunnel oder kein Empfang. */
    fun at(board: LatLon, now: Instant): At {
        val last = fixes.lastOrNull()?.takeIf { now - it.time < FRESH } ?: return At.Unknown
        if (Geo.distanceM(last.at, board) < awayM) return At.Board
        val run = fixes.takeLastWhile { Geo.distanceM(it.at, board) >= awayM }
        // Fahrtempo misst das GPS selbst, ein Sprung hat keins: Zweimal hintereinander reicht.
        if (run.size >= 2 && run.takeLast(2).all { it.accuracyM <= 50f && (it.speedMs ?: 0f) >= RIDING_MS }) return At.Away
        if (run.size < 3) return At.Unclear
        // Sprünge streuen um den Einstieg herum, eine Fahrt führt von ihm weg: Dann liegt auch die Mitte weit weg.
        val middle = LatLon(run.sumOf { it.at.lat } / run.size, run.sumOf { it.at.lon } / run.size)
        if (Geo.distanceM(middle, board) < awayM) return At.Unclear
        val lasted = last.time - run.first().time
        if (lasted >= SETTLED || rolledOut(board, run.size)) return At.Away
        // Früher nur, wenn es wirklich vorangeht: Der Weg führt überwiegend in eine Richtung statt kreuz und quer.
        val net = Geo.distanceM(run.first().at, last.at)
        val walked = run.zipWithNext { a, b -> Geo.distanceM(a.at, b.at) }.sum()
        // Guter Empfang springt nicht, da reicht die Hälfte der Zeit.
        val patience = if (run.all { it.accuracyM <= 20f }) MOVING / 2 else MOVING
        return if (lasted >= patience && net >= 100.0 + last.accuracyM.coerceAtMost(100f) && net >= 0.6 * walked) At.Away else At.Unclear
    }

    /** Kam man Stück für Stück hierher? Ein Sprung hat keine Zwischenstation, eine Abfahrt schon. */
    private fun rolledOut(board: LatLon, run: Int): Boolean {
        val before = fixes.dropLast(run).takeLast(2).map { Geo.distanceM(it.at, board) to 60 + it.accuracyM }
        return before.size == 2 && before.all { (d, least) -> d >= least } && before[1].first > before[0].first
    }

    private companion object {
        val KEEP = 120.seconds
        const val RIDING_MS = 5f
        val FRESH = 30.seconds
        val MOVING = 20.seconds
        val SETTLED = 60.seconds
    }
}
