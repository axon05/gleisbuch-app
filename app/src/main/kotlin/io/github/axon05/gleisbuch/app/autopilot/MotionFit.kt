package io.github.axon05.gleisbuch.app.autopilot

import kotlin.math.exp
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Was das Handy zehn Sekunden lang gespürt hat: liegt still, rollt mit, wird getragen. */
enum class Shake { Still, Rolling, Walking }

/**
 * Fasst das Rütteln jeder Sekunde zu Fenstern von zehn Sekunden zusammen. Ein Fenster, das weder das eine noch das
 * andere ist, wird verschwiegen: Kein Hinweis ist besser als ein falscher.
 */
class ShakeWindows(private val standBelow: Double = 0.12, private val rideAbove: Double = 0.18, private val walkAbove: Double = 1.0) {
    private var slot: Long? = null
    private val seen = IntArray(Shake.entries.size)

    /** Nimmt eine Sekunde Bewegung; meldet das vorige Fenster, sobald ein neues beginnt. */
    fun onSample(sample: MotionSample): AutopilotInput.Shaking? {
        val now = sample.time.epochSeconds / SECONDS
        val before = slot
        val done = if (before != null && now != before) {
            val best = seen.indices.maxBy { seen[it] }
            val clear = seen[best] >= 6
            seen.fill(0)
            if (clear) AutopilotInput.Shaking(Instant.fromEpochSeconds((before + 1) * SECONDS), Shake.entries[best]) else null
        } else null
        slot = now
        when {
            sample.strides(walkAbove) -> seen[Shake.Walking.ordinal]++
            // Stark, aber ohne Takt: Hand oder Ruckeln. Das sagt weder gehen noch fahren.
            sample.vibration >= walkAbove -> Unit
            sample.vibration > rideAbove -> seen[Shake.Rolling.ordinal]++
            sample.vibration < standBelow -> seen[Shake.Still.ordinal]++
        }
        return done
    }

    companion object {
        const val SECONDS = 10L
    }
}

/**
 * Passt das Rütteln zu einer Fahrt? Die Bahn fährt laut Plan los, das Handy liegt still: Dann sitzt man nicht drin. Es
 * rollt genau zur Abfahrt der U45 an: Dann ist es eher die U45 als die U47 davor. Im Tunnel, wo es kein GPS gibt, trennt
 * nur das die Linien, die denselben Weg fahren.
 *
 * Bahnen sind aber nicht auf die Sekunde pünktlich. Darum führt jede Möglichkeit eine Verteilung über Verspätungen mit
 * ([delays]): Eine Fahrt darf später losfahren, nur muss dann auch ihre Ankunft um dasselbe später sein. Der Körper lügt
 * nicht, die Anzeigetafel manchmal schon.
 */
class MotionFit private constructor(private var delays: DoubleArray) {
    /** [earlyS]: wie weit eine Abfahrt vor ihrer Zeit liegen darf. Ein Bus tut das, eine Bahn wartet meist auf die Minute. */
    constructor(sigmaS: Double, earlyS: Double = sigmaS) : this(prior(sigmaS, earlyS))

    fun copy() = MotionFit(delays.copyOf())

    /** Wie gut die Fahrt [leg] das Fenster bis [end] erklärt; die Verspätungen, die passen, gewinnen dabei Gewicht. */
    fun explain(leg: ModelLeg, end: Instant, shake: Shake, temper: Double): Double {
        val mid = end - (ShakeWindows.SECONDS / 2).seconds
        val next = DoubleArray(delays.size) { i -> delays[i] * Math.pow(chance(place(leg, mid - DELAYS[i] - leg.late)).at(shake), temper) }
        val sum = next.sum()
        if (sum <= 0.0) return 1.0
        delays = DoubleArray(next.size) { next[it] / sum }
        return sum
    }

    private enum class Place { Foot, Standing, Rolling, Either }

    /** Wo man um [t] wäre, wenn die Fahrt auf die Sekunde nach Plan führe. */
    private fun place(leg: ModelLeg, t: Instant): Place = placeOn(leg, t, HORIZON)

    companion object {
        private val HORIZON: Duration = 6.minutes
        private val DELAYS = (-45..240 step 15).map { it.seconds }

        /** Meist wenige Sekunden daneben, selten auch Minuten: Glocke um den Fahrplan mit einem flachen Rest. */
        private fun prior(sigmaS: Double, earlyS: Double): DoubleArray {
            val raw = DELAYS.map { val d = it.inWholeSeconds.let { s -> s / (if (s < 0) earlyS else sigmaS) }; exp(-0.5 * d * d) }
            val sum = raw.sum()
            val late = DELAYS.count { it >= Duration.ZERO }
            return DoubleArray(raw.size) { 0.92 * raw[it] / sum + if (DELAYS[it] >= Duration.ZERO) 0.08 / late else 0.0 }
        }

        private class Chance(val still: Double, val rolling: Double, val walking: Double) {
            fun at(s: Shake) = when (s) { Shake.Still -> still; Shake.Rolling -> rolling; Shake.Walking -> walking }
        }

        // Bewusst weich: Am Bahnsteig hat man das Handy auch in der Hand, und in der Bahn läuft man zur Tür.
        private val FOOT = Chance(0.40, 0.20, 0.40)
        private val STANDING = Chance(0.55, 0.25, 0.20)
        private val ROLLING = Chance(0.12, 0.76, 0.12)
        private val EITHER = Chance(0.34, 0.46, 0.20)

        private fun chance(p: Place) = when (p) {
            Place.Foot -> FOOT
            Place.Standing -> STANDING
            Place.Rolling -> ROLLING
            Place.Either -> EITHER
        }

        /** Dasselbe Fenster, wenn man in keiner Fahrt sitzt: der Maßstab, an dem sich jede Fahrt messen lassen muss. */
        fun onFoot(shake: Shake, temper: Double): Double = Math.pow(FOOT.at(shake), temper)

        /** Ob die ersten Minuten von [leg] vorbei sind. */
        fun past(leg: ModelLeg, end: Instant): Boolean = leg.board.departure?.let { end > it + leg.late + HORIZON } == true

        /** Ob das Fenster bis [end] in die ersten Minuten der Fahrt fällt. Nur die bewertet auch [explain]. */
        fun early(leg: ModelLeg, end: Instant): Boolean {
            val departs = (leg.board.departure ?: return false) + leg.late
            // Mit großer geratener Verspätung wäre jede Fahrt „gerade erst abgefahren“.
            return leg.late <= 3.minutes && end - (ShakeWindows.SECONDS / 2).seconds in departs..departs + HORIZON
        }

        /** Wo man um [t] wäre, wenn [leg] auf die Sekunde nach Plan führe; ab [horizon] nach der Abfahrt gilt nichts mehr. */
        private fun placeOn(leg: ModelLeg, t: Instant, horizon: Duration): Place {
            val departs = leg.board.departure ?: return Place.Foot
            // Nur Einstieg und die ersten Halte zählen. Auf langer Strecke sagt die Ortung mehr, und ein ICE auf neuem Gleis
            // rüttelt weniger als ein Handy in unruhigen Händen.
            if (t < departs || t > departs + horizon) return Place.Foot
            val stops = leg.trip.stops
            for (k in leg.trip.boardIndex + 1..stops.lastIndex) {
                val arrives = stops[k].arrival ?: continue
                val out = k == (leg.exit ?: stops.lastIndex)
                if (t >= arrives && out) return Place.Foot
                if (out || t < arrives - 10.seconds) return Place.Rolling
                val leaves = stops[k].departure ?: arrives
                // Fahrpläne nennen Minuten: Steht im Plan keine Haltezeit, steht die Bahn trotzdem kurz.
                if (leaves - arrives >= 20.seconds && t >= arrives && t < leaves) return Place.Standing
                if (t < maxOf(leaves, arrives + 30.seconds) + 10.seconds) return Place.Either
            }
            return Place.Foot
        }

        /**
         * Wie gut eine ganze Geschichte aus Fahrten und Fußwegen zu allem passt, was das Handy gespürt hat, als Logarithmus.
         * Jede Fahrt darf für sich verspätet sein; dazwischen steht oder geht man.
         */
        fun story(legs: List<ModelLeg>, shakes: List<Pair<Instant, Shake>>, sigmaS: Double, earlyS: Double, temper: Double): Double {
            val turns = legs.zipWithNext { a, b ->
                val off = a.exitStop?.arrival
                val on = b.board.departure
                if (off == null || on == null) Instant.DISTANT_FUTURE else off + (on - off) / 2
            }
            return legs.indices.sumOf { i ->
                val mine = shakes.filter { (at, _) -> (i == 0 || at >= turns[i - 1]) && (i == legs.lastIndex || at < turns[i]) }
                val prior = prior(sigmaS, earlyS)
                val logs = DELAYS.indices.map { d ->
                    Math.log(prior[d]) + mine.sumOf { (at, shake) -> temper * Math.log(chance(placeOn(legs[i], at - (ShakeWindows.SECONDS / 2).seconds - DELAYS[d], Duration.INFINITE)).at(shake)) }
                }
                val top = logs.max()
                top + Math.log(logs.sumOf { exp(it - top) })
            }
        }

        /** Dasselbe Fenster in einem Fahrzeug, von dem niemand weiß, wann es hält. */
        fun inStranger(shake: Shake, temper: Double): Double = Math.pow(EITHER.at(shake), temper)
    }
}
