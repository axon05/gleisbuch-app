package io.github.axon05.gleisbuch.app.autopilot

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Wo auf der Strecke die Fahrt um [at] wirklich war: zwischen [prev] und [next] (Positionen in [CandidateTrip.stops]),
 * [fraction] des Wegs. [delay] ist der Abstand zum Fahrplan, gemessen am Standort: positiv heißt später als die API sagt.
 * [remainingM]: Meter bis zum nächsten Halt.
 */
data class RideProgress(
    val prev: Int, val next: Int, val fraction: Float, val remainingM: Double, val delay: Duration, val moving: Boolean, val at: Instant,
) {
    companion object {
        /** So lange zählt eine Ortung für die Leiste, danach übernimmt der Fahrplan. */
        val FRESH = 90.seconds
    }
}

/** Was die Leiste gerade zeigt. [estimated]: nur aus dem Fahrplan geschätzt, weil keine frische Ortung da ist. */
data class ProgressView(val prev: Int, val next: Int, val fraction: Float, val arrival: Instant?, val estimated: Boolean)

/**
 * Die Leiste um [now]: Der Standort sagt, wo wir sind, der Fahrplan, wie schnell es weitergeht. Zwischen zwei Ortungen
 * läuft sie im Fahrplantempo, steht der Bus, steht sie auch. Ohne frische Ortung (Tunnel) nach der Uhr, um die
 * zuletzt gemessene Verspätung verschoben. Vorher galt nur die Uhr, und die Leiste war am Halt, wenn der Bus noch an der Ampel stand.
 */
fun CandidateTrip.progressAt(progress: RideProgress?, now: Instant): ProgressView {
    val delay = progress?.delay ?: Duration.ZERO
    if (progress != null && now - progress.at <= RideProgress.FRESH) {
        val a = stops[progress.prev]
        val b = stops[progress.next]
        val planned = run { (b.arrival ?: return@run null) - (a.departure ?: return@run null) }
        val pace = maxOf(planned ?: 60.seconds, 30.seconds)
        val ahead = if (progress.moving) ((now - progress.at) / pace).toFloat().coerceAtLeast(0f) else 0f
        // Nie von selbst ankommen: Am Halt ist die Leiste erst, wenn der Standort es sagt.
        val f = maxOf(progress.fraction, minOf(progress.fraction + ahead, 0.97f))
        return ProgressView(progress.prev, progress.next, f, b.arrival?.let { maxOf(it + delay, now) }, estimated = false)
    }
    val t = now - delay
    val first = progress?.prev ?: boardIndex
    val last = (stops.lastIndex - 1).coerceAtLeast(first)
    val prev = (first..last).lastOrNull { i -> stops[i].departure?.let { it <= t } == true } ?: first
    val next = (prev + 1).coerceAtMost(stops.lastIndex)
    val from = stops[prev].departure
    val to = stops[next].arrival
    val byClock = if (from != null && to != null && to > from) ((t - from) / (to - from)).toFloat().coerceIn(0f, 1f) else 0f
    val f = if (progress != null && prev == progress.prev) maxOf(byClock, progress.fraction) else byClock
    return ProgressView(prev, next, f, to?.let { it + delay }, estimated = true)
}

/** Neue Zeiten aus der API in dieselbe Fahrt eintragen. Passen die Halte nicht mehr zusammen, bleibt alles, wie es war. */
fun CandidateTrip.withTimes(fresh: List<TripStop>): CandidateTrip {
    if (fresh.size != stops.size || fresh.indices.any { fresh[it].stationId != stops[it].stationId }) return this
    return copy(stops = stops.mapIndexed { i, s ->
        val f = fresh[i]
        s.copy(
            arrivalPlanned = f.arrivalPlanned ?: s.arrivalPlanned, arrivalReal = f.arrivalReal ?: s.arrivalReal,
            departurePlanned = f.departurePlanned ?: s.departurePlanned, departureReal = f.departureReal ?: s.departureReal,
            platform = f.platform ?: s.platform, cancelled = f.cancelled,
        )
    })
}

/** Legt jede Ortung auf den Linienverlauf der Fahrt und macht daraus den Fortschritt zwischen zwei Halten. */
class ProgressTracker {
    /** Linienverlauf in Metern ab dem Einstieg: Punkte, Länge bis dorthin und wo die Halte liegen. */
    private class Track(trip: CandidateTrip) {
        val origin = trip.ahead.firstNotNullOf { it.at }
        private val kx = 111_320.0 * cos(Math.toRadians(origin.lat))
        private val line = (trip.routeAhead ?: trip.ahead.mapNotNull { it.at }).map(::flat)
        private val along = DoubleArray(line.size).also { a ->
            for (i in 1 until line.size) a[i] = a[i - 1] + hypot(line[i].first - line[i - 1].first, line[i].second - line[i - 1].second)
        }
        /** Halt-Position in der Fahrt → Meter ab Einstieg, immer aufsteigend. */
        val stops: List<Pair<Int, Double>> = buildList {
            var last = 0.0
            for (i in trip.boardIndex..trip.stops.lastIndex) {
                val at = trip.stops[i].at ?: continue
                if (i > trip.boardIndex) last = maxOf(last, locate(at, last, forwardOnly = true).first)
                add(i to last)
            }
        }

        private fun flat(p: LatLon) = (p.lon - origin.lon) * kx to (p.lat - origin.lat) * 110_540.0

        /**
         * Meter ab Einstieg und Abstand zur Linie. Weit weg vom letzten Ort kostet extra: Fährt die Linie dieselbe Straße
         * zweimal (Schleife, Kopfmachen), gilt das Stück, auf dem man gerade ist, nicht das von in zehn Minuten.
         */
        fun locate(p: LatLon, last: Double, forwardOnly: Boolean = false): Pair<Double, Double> {
            val (px, py) = flat(p)
            var best = last
            var bestD = Double.MAX_VALUE
            var bestCost = Double.MAX_VALUE
            for (i in 1 until line.size) {
                if (forwardOnly && along[i] < last) continue
                val (ax, ay) = line[i - 1]
                val dx = line[i].first - ax
                val dy = line[i].second - ay
                val len2 = dx * dx + dy * dy
                val t = if (len2 == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
                val d = hypot(ax + t * dx - px, ay + t * dy - py)
                val m = along[i - 1] + t * (along[i] - along[i - 1])
                val cost = d + 0.02 * kotlin.math.abs(m - last)
                if (cost < bestCost) { bestCost = cost; best = m; bestD = d }
            }
            return best to bestD
        }
    }

    private var key: String? = null
    private var track: Track? = null
    private var last = 0.0
    private var current: RideProgress? = null
    private val speed = SpeedWindow()

    fun onFix(trip: CandidateTrip, fix: Fix): RideProgress? {
        val k = "${trip.departure.id}@${trip.boardIndex}"
        if (k != key) {
            key = k
            last = 0.0
            current = null
            speed.clear()
            track = if (trip.ahead.count { it.at != null } >= 2) Track(trip) else null
        }
        val tr = track ?: return null
        if (fix.accuracyM > 100f) return current
        val v = speed.add(fix)
        val (m, d) = tr.locate(fix.at, last)
        // Neben der Strecke: Umleitung oder ausgestiegen. Dann sagt der Standort nichts über die Leiste.
        if (d > 300.0 + fix.accuracyM) return current
        // GPS zittert: ein paar Meter rückwärts sind keine. Erst ab 150 m glauben wir es.
        if (m > last || last - m > 150.0) last = m
        val i = tr.stops.indexOfLast { it.second <= last + AT_STOP_M }.coerceIn(0, tr.stops.size - 2)
        val (prev, from) = tr.stops[i]
        val (next, to) = tr.stops[i + 1]
        val f = if (to > from) ((last - from) / (to - from)).coerceIn(0.0, 1.0) else 1.0
        val moving = v >= 2.0
        val dep = trip.stops[prev].departure
        val arr = trip.stops[next].arrival
        val delay = if (dep == null || arr == null) current?.delay ?: Duration.ZERO else {
            val late = fix.time - (dep + (arr - dep).coerceAtLeast(Duration.ZERO) * f)
            // Am Halt vor der Abfahrt: nicht zu früh, nur pünktlich.
            if (last - from <= AT_STOP_M && !moving) maxOf(late, Duration.ZERO) else maxOf(late, (-90).seconds)
        }
        return RideProgress(prev, next, f.toFloat(), (to - last).coerceAtLeast(0.0), delay, moving, fix.time).also { current = it }
    }

    private companion object {
        /** So nah vor dem Halt gilt er als erreicht: Der Bus hält selten auf den Meter genau. */
        const val AT_STOP_M = 25.0
    }
}
