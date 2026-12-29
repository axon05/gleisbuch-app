package io.github.axon05.gleisbuch.app.autopilot

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Der Blick zurück: Alle zehn Sekunden wird der ganze bisherige Weg gegen jede schon geladene Fahrt gerechnet. Nur
 * Rechnen, keine einzige Anfrage. Das [RideModel] urteilt vorwärts, Ortung für Ortung; verliert die richtige Fahrt früh
 * ihr Gewicht (Loch in der Ortung, ungenauer Bahnsteig), kommt sie dort nicht wieder. Hier zählt immer der Weg im Ganzen,
 * so wie man abends auf der Karte sieht, womit man gefahren sein muss.
 */
object LookBack {
    /** Eine Erklärung des Wegs: eingestiegen in [trip] (mit Einstieg), ausgestiegen an [exit] oder noch drin. */
    data class Match(val trip: CandidateTrip, val exit: TripStop?, val late: Duration, val p: Double, val fit: Double)

    private class Obs(val t: Double, val x: Double, val y: Double, val acc: Double, val v: Double, val stepped: Boolean, val rough: Boolean, val felt: Shake? = null, val rolls: Boolean = false) {
        /** Zu schnell zum Gehen. Ein geschätztes Tempo hinkt hinterher und zählt darum wenig. */
        val rush: Double get() = if (v <= 4) 0.0 else if (rough) 0.5 else AFOOT_FAST
    }
    private class Found(val trip: CandidateTrip, val exit: Int?, val late: Double, val score: Double, val fit: Double)

    /** Teurer wird eine einzelne Ortung nie: Ein Ausreißer wirft keine Fahrt aus dem Rennen. */
    private const val CAP = 8.0
    /** Ortungen kurz hintereinander irren gemeinsam, darum zählt jede nur zum Teil. */
    private const val TEMPER = 0.5
    /** Schnell unterwegs, aber angeblich zu Fuß: vor dem Einstieg oder nach dem Ausstieg. */
    private const val AFOOT_FAST = 5.0
    /** Im Gehtempo unterwegs, aber auf Rädern (Rütteln statt Schritte). */
    private const val ROLLS = 1.0
    /** Raster der Verspätung in Sekunden: von 45 s zu früh bis 20 min zu spät. */
    private const val STEP = 15.0
    private const val LATES = 84
    /** Preis je Rasterschritt, um den sich die Verspätung unterwegs ändert, und für einen Ausstieg vor dem Ende. */
    private const val DRIFT = 0.15
    private const val LEAVE = 1.4
    /** Gehtempo in der Fahrt: Ein Zug kriecht selten, und nie minutenlang. */
    private const val CREEP = 0.4
    /** Schritte, während man angeblich sitzt. Nur bei Bus und Tram: Im Zug läuft man herum. */
    private const val STEPPED = 0.4
    /** Preis je Ortung im Stehen zwischen zwei Halten, und für unscharfe Vorhersagen. */
    private const val HALT = 0.8
    private const val VAGUE = 0.1
    /** So gut (im Mittel je Ortung) muss eine Fahrt den Weg erklären, sonst ist es keine davon. */
    private const val NONE = 1.3

    /** Was das Handy ohne Ortung spürt: So viel zahlt „keine davon“ je Fenster von zehn Sekunden. */
    private const val NONE_FELT = 0.45
    /** Mit Tempo durch einen Halt, an dem diese Fahrt hält: Dann ist es eine andere. */
    private const val PASSED = 2.5
    /** Preis je Ortung, in der eine Bahn ihrem Fahrplan voraus wäre: An jedem Halt wartet sie die Abfahrt ab. */
    private const val EARLY = 0.08
    /** Höchstpreis je Ortung mitten auf einem langen Abschnitt, dessen Gleise niemand kennt. */
    private const val FAR_OUT = 1.0
    private const val DARK_NS = 40_000_000_000
    /** So viel teurer als die beste Fahrt heißt chancenlos: Ihr Anteil läge unter einem Billionstel. */
    private const val BEATEN = 60.0
    /** Bis zu diesem Mittelwert je Ortung zählt noch, dass eine Fahrt überhaupt zum Weg passt. */
    const val NO_FIT = 1.4

    /** Entfernung ohne die Sorgfalt von hypot für riesige Zahlen: Hier geht es um Meter, und das millionenfach. */
    private fun dist(dx: Double, dy: Double): Double = sqrt(dx * dx + dy * dy)

    fun explain(all: Collection<CandidateTrip>, trail: List<Fix>, since: Instant, now: Instant, steps: List<Instant> = emptyList(), felt: List<Pair<Instant, Shake>> = emptyList(), first: String? = null): List<Match> {
        val used = ArrayList<Fix>()
        // Lange Fahrten gröber abtasten: Das Handy soll in Millisekunden fertig sein, auch nach zwei Stunden.
        val every = maxOf(8.seconds, (now - since) / 120)
        for (f in trail) if (f.time >= since && f.accuracyM <= 100f && (used.isEmpty() || f.time - used.last().time >= every)) used += f
        if (used.isEmpty()) return emptyList()
        val origin = used.first()
        val kx = 111_320.0 * cos(Math.toRadians(origin.at.lat))
        val ky = 110_540.0
        fun sec(t: Instant) = (t - origin.time).inWholeMilliseconds / 1000.0
        // Zeiten als bloße Zahlen: Verglichen wird tausendfach.
        fun ns(t: Instant) = t.epochSeconds * 1_000_000_000 + t.nanosecondsOfSecond
        val stepNs = LongArray(steps.size) { ns(steps[it]) }
        val rollNs = felt.filter { it.second == Shake.Rolling }.let { r -> LongArray(r.size) { ns(r[it].first) } }
        val usedNs = LongArray(used.size) { ns(used[it].time) }
        val fixes = used.mapIndexed { i, f ->
            val at = usedNs[i]
            // Ohne gemessenes Tempo: aus zwei Ortungen. Sind sie ungenau, weiter auseinander, sonst misst man nur das Zittern.
            val v = f.speedMs?.toDouble() ?: used.subList(0, i).lastOrNull { f.time - it.time >= (if (it.accuracyM + f.accuracyM > 60) 40 else 1).seconds }?.let {
                (Geo.distanceM(it.at, f.at) - (it.accuracyM + f.accuracyM) / 2).coerceAtLeast(0.0) / ((f.time - it.time).inWholeMilliseconds / 1000.0)
            } ?: 0.0
            Obs(sec(f.time), (f.at.lon - origin.at.lon) * kx, (f.at.lat - origin.at.lat) * ky, f.accuracyM.toDouble(), v, v < 3 && stepNs.any { it - at in -6_000_000_000..6_000_000_000 }, f.speedMs == null && f.accuracyM > 30,
                // Kommt voran, und das Handy spürt dabei Räder statt Schritte: Das ist kein Fußgänger, wie langsam es auch geht.
                rolls = v in 0.8..4.0 && rollNs.any { at - it in -10_000_000_000..2_000_000_000 })
        }
        // Ohne ein Stück Fahrt gibt es nichts zu erklären.
        // Wo die Ortung schweigt, spricht das Rütteln: Im Tunnel ist es der einzige Zeuge.
        val dark = felt.filter { (at, _) -> at >= since && at <= now && ns(at).let { n -> usedNs.none { it - n > -DARK_NS / 2 && it - n < DARK_NS / 2 } } }
        val thin = dark.size / 120 + 1
        val sensed = dark.filterIndexed { i, _ -> i % thin == 0 }.map { (at, s) -> Obs(sec(at) - 5, 0.0, 0.0, 0.0, 0.0, false, true, s) }
        val obs = (fixes + sensed).sortedBy { it.t }
        if (obs.size < 6) return emptyList()
        // Von Anfang an unter der Erde: Der Einstieg ist unbekannt, gerollt ist es trotzdem.
        val blind = origin.time - since >= 1.minutes && dark.count { it.first < origin.time && it.second == Shake.Rolling } >= 5
        val far = fixes.maxOf { dist(it.x, it.y) - it.acc }
        val fast = far >= 200 && (fixes.count { it.v > 4.0 } >= 2 || trail.count { it.time >= since && (it.speedMs ?: 0f) > 4 } >= 3)
        // Vor der Lücke hier, danach weit weg: dazwischen gefahren.
        val leapt = fixes.zipWithNext().any { (a, b) ->
            val d = dist(b.x - a.x, b.y - a.y) - a.acc - b.acc
            b.t - a.t >= 60 && d >= 400 && (d / (b.t - a.t) >= 2.5 || dark.count { it.second == Shake.Rolling && sec(it.first) in a.t..b.t } >= 3)
        }
        val trips = all.filter { t ->
            when {
                fast -> true
                // Eine Fähre ist kaum schneller als ein Fußgänger, nur eben auf dem Wasser.
                t.departure.product == "ferry" -> far >= 200
                else -> (blind || leapt) && !t.departure.onRoad
            }
        }
        if (trips.isEmpty()) return emptyList()
        val begin = obs.first().t
        // Eben noch am Ufer gestanden: Dann hat die Fähre dort abgelegt und nicht vorher drüben.
        fun afloat(i: Int, x: DoubleArray, y: DoubleArray) = far >= 200 && !fast && fixes.first().let { o -> dist(o.x - x[i], o.y - y[i]) > 200 + o.acc && dist(o.x - x[i + 1], o.y - y[i + 1]) > 200 + o.acc }
        val end = sec(now)
        // Schon in Fahrt gestartet: Den Einstieg hat das Handy nie gesehen, er liegt irgendwo davor.
        val aboard = fixes.take(4).count { it.v > 4.0 } >= 3
        // Die wahrscheinlichste Fahrt zuerst: An ihr müssen sich die anderen messen lassen und fallen früh heraus.
        var cheapest = Double.POSITIVE_INFINITY
        val found = trips.sortedByDescending { it.departure.id == first }.mapNotNull { trip ->
            val n = trip.stops.size
            val x = DoubleArray(n); val y = DoubleArray(n); val arr = DoubleArray(n); val dep = DoubleArray(n)
            for ((i, s) in trip.stops.withIndex()) {
                val at = s.at ?: return@mapNotNull null
                x[i] = (at.lon - origin.at.lon) * kx; y[i] = (at.lat - origin.at.lat) * ky
                arr[i] = sec(s.arrival ?: s.departure ?: return@mapNotNull null)
                dep[i] = sec(s.departure ?: s.arrival!!)
            }
            var own = Double.POSITIVE_INFINITY
            (0 until n - 1).filter { i ->
                trip.stops[i].departure != null && dep[i] < end + 60 && dep[i] > begin - 1_800 &&
                    (fixes.any { val reach = 300 + it.acc; abs(it.x - x[i]) <= reach && abs(it.y - y[i]) <= reach && dist(it.x - x[i], it.y - y[i]) <= reach } || (blind && arr[i + 1] >= begin - 60 && dep[i] <= 0) || ((aboard || afloat(i, x, y)) && dep[i] <= 0 && arr[i + 1] >= -1_200 && fixes.first().let { o ->
                        dist(o.x - x[i], o.y - y[i]) + dist(o.x - x[i + 1], o.y - y[i + 1]) <= 400 + 1.15 * dist(x[i + 1] - x[i], y[i + 1] - y[i])
                    }))
                // Der wahrscheinlichste Einstieg zuerst: der gebuchte, sonst der nächste am Anfang des Wegs. Wer weit hinter ihm liegt, bricht früh ab.
            }.sortedBy { i -> if (trip.departure.id == first && i == trip.boardIndex) -1.0 else dist(fixes[0].x - x[i], fixes[0].y - y[i]) }.map { i ->
                // Übers Wasser geht niemand zu Fuß: Wer die Abfahrt nicht am Anleger erlebte, muss schon draußen gewesen sein.
                val seenOff = trip.departure.product != "ferry" || blind || aboard || afloat(i, x, y) || fixes.first().let { dist(it.x - x[i], it.y - y[i]) <= minOf(300 + it.acc, dist(it.x - x[i + 1], it.y - y[i + 1])) }
                i to if (!seenOff && dep[i] <= begin) emptyList() else best(trip, i, x, y, arr, dep, obs, end, trip.stops[i].departureReal != null, fixes.last(),
                    minOf(own + BEATEN, if (trip.departure.id == first) Double.POSITIVE_INFINITY else maxOf(cheapest + BEATEN, NO_FIT * obs.size)))
                    .onEach { own = minOf(own, -it.score / TEMPER); cheapest = minOf(cheapest, own) }
            }.sortedBy { it.first }.flatMap { it.second }
        }.flatten()
        if (found.isEmpty()) return emptyList()
        val none = -TEMPER * (NONE * fixes.size + NONE_FELT * sensed.size)
        val top = maxOf(none, found.maxOf { it.score })
        val total = exp(none - top) + found.sumOf { exp(it.score - top) }
        return found.groupBy { it.trip.departure.id to it.exit }.map { (_, fs) ->
            val b = fs.maxBy { it.score }
            Match(b.trip, b.exit?.let { b.trip.stops[it] }, b.late.seconds, fs.sumOf { exp(it.score - top) } / total, b.fit)
        }.sortedByDescending { it.p }
    }

    /**
     * Beste Erklärung je Ausstieg für einen Einstieg am Halt [i]. Die Verspätung ist keine feste Zahl: Pünktlich los und
     * acht Minuten zu spät an ist der Normalfall. Darum wird sie Ortung für Ortung mitgeführt und darf wachsen (der Zug
     * steht) oder langsam schrumpfen (er holt auf); jede Änderung kostet ein wenig.
     */
    private fun best(trip: CandidateTrip, i: Int, x: DoubleArray, y: DoubleArray, arr: DoubleArray, dep: DoubleArray, obs: List<Obs>, end: Double, live: Boolean, last: Obs, beaten: Double): List<Found> {
        val n = x.size
        val inf = Double.POSITIVE_INFINITY
        val hopeless = minOf(NONE * obs.size + 24, beaten)
        fun late(d: Int) = -45.0 + d * STEP
        // Kosten bis hierher: noch nicht eingestiegen (mit Abfahrt bei dieser Verspätung) oder schon in der Fahrt.
        // Zu früh fährt eine Bahn nicht ab, ein Bus schon mal. Und fünf Minuten zu spät, ohne dass es jemand meldet, ist selten.
        val road = trip.departure.onRoad
        val rail = !road
        var wait = DoubleArray(LATES) { d -> late(d).let { if (it < 0) it * it / (if (rail) 300 else 625) else it / (if (!live) (if (rail) 75.0 else 100.0) else if (road) 45.0 else 28.0) } }
        var ride = DoubleArray(LATES) { inf }
        var next = DoubleArray(LATES) { inf }
        // Nur von [lo] bis [hi] ist überhaupt eine Verspätung im Rennen, und unter [gone] ist die Abfahrt schon vorbei.
        var lo = LATES
        var hi = -1
        var gone = 0
        var many = 0
        val room = IntArray(n - i - 1)
        for (j in i + 1 until n) if (arr[j] - 45 <= end - 30 && (end - last.t > 60 || dist(last.x - x[j], last.y - y[j]) <= 400 + last.acc + 1.6 * (end - arr[j] + 45).coerceAtLeast(0.0))) room[many++] = j
        val exits = room.copyOf(many)
        val out = DoubleArray(exits.size) { inf }
        val offAt = DoubleArray(exits.size)
        var before = obs.first().t - 30
        for (f in obs) {
            // Einsteigen: wessen Abfahrt seit der letzten Ortung war.
            while (gone < LATES && dep[i] + late(gone) <= f.t) {
                if (wait[gone] < inf) {
                    if (wait[gone] < ride[gone]) ride[gone] = wait[gone]
                    wait[gone] = inf
                    lo = minOf(lo, gone)
                    hi = maxOf(hi, gone)
                }
                gone++
            }
            // Verspätung ändern.
            if (hi >= lo) {
                repeat(((f.t - before) / STEP).toInt().coerceIn(1, 8)) { r ->
                    val from = if (r == 0) maxOf(0, lo - 1) else lo
                    val to = minOf(LATES - 1, hi + 1)
                    for (d in from..to) {
                        var c = ride[d]
                        if (d > 0 && ride[d - 1] + DRIFT < c) c = ride[d - 1] + DRIFT
                        if (r == 0 && d < LATES - 1 && ride[d + 1] + DRIFT < c) c = ride[d + 1] + DRIFT
                        next[d] = c
                    }
                    val old = ride
                    ride = next
                    next = old
                    lo = from
                    hi = to
                }
                next.fill(inf)
            }
            // Aussteigen: Wer an diesem Halt eben ankam.
            for (e in exits.indices) {
                val j = exits[e]
                if (out[e] < inf) out[e] += afoot(f, x[j], y[j], 60 + 1.6 * (f.t - offAt[e]))
                // Nur Verspätungen, mit denen die Ankunft zwischen die letzte und diese Ortung fällt.
                var d = maxOf(lo, ((before - 20 - arr[j] + 45) / STEP).coerceIn(-9.0, LATES + 9.0).toInt() - 1)
                while (d <= hi) {
                    val off = arr[j] + late(d)
                    if (off + 20 > f.t) break
                    if (off + 20 > before && ride[d] != inf) {
                        val c = ride[d] + (if (j == n - 1) 0.0 else LEAVE) + afoot(f, x[j], y[j], 60 + 1.6 * (f.t - off).coerceAtLeast(0.0))
                        if (c < out[e]) { out[e] = c; offAt[e] = off }
                    }
                    d++
                }
            }
            var least = inf
            // Der Abstand zum Einstieg ist für jede Verspätung derselbe, nur wie weit man noch weg sein darf, wächst mit ihr.
            if (gone < LATES) {
                val away = if (f.felt == null) dist(f.x - x[i], f.y - y[i]) else 0.0
                val rush = f.rush
                val rolls = if (f.rolls) ROLLS else 0.0
                val felt = if (f.felt == null) 0.0 else afoot(f, x[i], y[i], 0.0)
                for (d in gone until LATES) {
                    var w = wait[d]
                    if (w == inf) continue
                    if (f.felt == null) {
                        val far = away - (40 + 1.5 * (dep[i] + late(d) - f.t)) - f.acc
                        val r = if (far > 0) far / 60 else 0.0
                        w += minOf(r * r / 2 + rush + rolls, CAP)
                    } else w += felt
                    if (w > hopeless) w = inf else if (w < least) least = w
                    wait[d] = w
                }
            }
            if (hi >= lo) {
                val rushed = f.felt == null && !road && !f.rough && passes(f, i, x, y)
                val base = if (rushed) PASSED else 0.0
                val creep = if (!f.rough && f.v in 0.7..2.2) CREEP else 0.0
                val stepped = if (f.stepped && road) STEPPED else 0.0
                // Je weniger Verspätung, desto weiter ist die Fahrt: Rückwärts gezählt geht es Halt für Halt nur vorwärts.
                var k = i
                var leg: Between? = null
                var halt = 0.0
                for (d in hi downTo lo) {
                    if (ride[d] == inf) continue
                    val l = late(d)
                    val t = f.t - l
                    while (k < n - 2 && t >= arr[k + 1] && t >= dep[k + 1]) k++
                    if (f.felt != null) ride[d] += shaken(f.felt, t, k, arr, dep)
                    else {
                        if (leg == null || leg.k != k) {
                            leg = Between(f, k, x, y, arr, dep, rail)
                            halt = if (!f.rough && f.v < 0.7 && between(f, k, x, y)) HALT else 0.0
                        }
                        ride[d] += minOf(base + leg.cost(t) + creep + stepped + halt, CAP)
                    }
                    if (rail && !live && l < -15) ride[d] += EARLY
                    if (ride[d] > hopeless) ride[d] = inf else least = minOf(least, ride[d])
                }
                while (lo <= hi && ride[lo] == inf) lo++
                while (hi >= lo && ride[hi] == inf) hi--
                if (lo > hi) { lo = LATES; hi = -1 }
            }
            for (e in out.indices) if (out[e] > hopeless) out[e] = inf else least = minOf(least, out[e])
            if (least == inf) return emptyList()
            before = f.t
        }
        val boarded = if (trip.boardIndex == i) trip else trip.copy(boardIndex = i)
        val found = ArrayList<Found>()
        // Noch drin, solange die Fahrt nicht am Ziel ist.
        var still = -1
        for (d in 0 until LATES) if (ride[d] < inf && arr[n - 1] + late(d) >= end - 60 && (still < 0 || ride[d] < ride[still])) still = d
        if (still >= 0) found += Found(boarded, null, late(still), -TEMPER * ride[still], ride[still] / obs.size)
        for (e in exits.indices) if (out[e] < inf && offAt[e] <= end - 30) { val j = exits[e]; found += Found(boarded, j, offAt[e] - arr[j], -TEMPER * out[e], out[e] / obs.size) }
        return found
    }

    private fun afoot(f: Obs, x: Double, y: Double, reach: Double): Double = when (f.felt) {
        null -> minOf(near(f, x, y, reach) + f.rush + (if (f.rolls) ROLLS else 0.0), CAP)
        Shake.Rolling -> 0.9
        Shake.Still -> 0.1
        Shake.Walking -> 0.0
    }

    /** Ohne Ortung in der Fahrt: Zwischen den Halten rollt es, am Halt steht es. */
    private fun shaken(s: Shake, t: Double, k: Int, arr: DoubleArray, dep: DoubleArray): Double {
        val standing = t < maxOf(dep[k], arr[k] + 25) + 5 || t > arr[k + 1] - 5
        return when (s) {
            Shake.Rolling -> if (standing) 0.4 else 0.0
            Shake.Still -> if (standing) 0.0 else 0.9
            Shake.Walking -> if (standing) 0.6 else 0.9
        }
    }

    /** So schnell so nah an einem Halt der Fahrt, dass kein Zug mehr zum Stehen käme. */
    private fun passes(f: Obs, i: Int, x: DoubleArray, y: DoubleArray): Boolean = f.v > 12 &&
        (i + 1 until x.size).any { j -> val d = dist(f.x - x[j], f.y - y[j]) + f.acc; d < 400 && f.v > 5 + sqrt(2.4 * d) }

    private fun near(f: Obs, x: Double, y: Double, reach: Double): Double {
        val r = (dist(f.x - x, f.y - y) - reach - f.acc).coerceAtLeast(0.0) / 60
        return r * r / 2
    }

    /** Steht mitten zwischen zwei Halten dieser Fahrt: Signal, oder eben ein Halt, den nur eine andere hat. */
    private fun between(f: Obs, k: Int, x: DoubleArray, y: DoubleArray): Boolean =
        dist(f.x - x[k], f.y - y[k]) > 350 + f.acc && dist(f.x - x[k + 1], f.y - y[k + 1]) > 350 + f.acc

    /**
     * In der Fahrt zwischen Halt [k] und dem nächsten: quer zur Strecke streng, längs so weit, wie Fahrpläne eben lügen.
     * Was nur von der Ortung abhängt, steht einmal fest; je Verspätung ändert sich nur noch, wo die Fahrt gerade wäre.
     */
    private class Between(f: Obs, val k: Int, x: DoubleArray, y: DoubleArray, arr: DoubleArray, dep: DoubleArray, rail: Boolean) {
        private val acc = f.acc
        private val left = dep[k]
        private val time = (arr[k + 1] - dep[k]).coerceAtLeast(20.0)
        private val len: Double
        private val along: Double
        private val wideA: Double
        private val aside: Double
        private val vague: Double
        private val farOut: Boolean

        init {
            val dx = x[k + 1] - x[k]
            val dy = y[k + 1] - y[k]
            len = dist(dx, dy).coerceAtLeast(1.0)
            along = ((f.x - x[k]) * dx + (f.y - y[k]) * dy) / len
            val across = abs((f.x - x[k]) * dy - (f.y - y[k]) * dx) / len
            // Zwischen zwei weit entfernten Halten kennt niemand den Verlauf der Gleise: In der Mitte dürfen sie Kilometer abweichen.
            val s = (along / len).coerceIn(0.0, 1.0)
            val bend = (len - 5_000).coerceIn(0.0, 100_000.0) * 2 * sqrt(s * (1 - s))
            wideA = 60 + len / time * 25 + bend * 0.09
            val wideQ = 50 + minOf(len * 0.08, 400.0) + bend * 0.2
            val q = (across - f.acc).coerceAtLeast(0.0) / wideQ
            aside = q * q / 2
            // Wer kaum hält, passt mit seinem großen Spielraum zu allem. Dafür zahlt er: Genaues Passen ist mehr wert.
            vague = VAGUE * (ln(wideA / 60) + ln(wideQ / 50))
            // Mitten auf einem langen Abschnitt der Bahn beweist die Luftlinie wenig: Dort entscheiden Abfahrt und Ankunft.
            // Nur in voller Fahrt, und nur so weit draußen, wie ein Gleis zwischen den beiden Bahnhöfen überhaupt liegen kann.
            farOut = rail && len >= 8_000 && f.v >= 12 && run {
                val from = dist(f.x - x[k], f.y - y[k])
                val to = dist(f.x - x[k + 1], f.y - y[k + 1])
                from > 1_500 && to > 1_500 && from + to <= 1.5 * len
            }
        }

        fun cost(t: Double): Double {
            val due = len * ((t - left) / time).coerceIn(0.0, 1.0)
            val a = (abs(along - due) - acc).coerceAtLeast(0.0) / wideA
            val cost = a * a / 2 + aside + vague
            return if (farOut && cost > FAR_OUT) FAR_OUT else cost
        }
    }
}
