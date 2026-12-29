package io.github.axon05.gleisbuch.app.autopilot

import kotlin.math.cos
import kotlin.math.sqrt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Ein Halt einer Fahrt mit Plan- und Echtzeit. [at] fehlt, wenn Träwelling die Lage nicht kennt. */
data class TripStop(
    val stationId: Long,
    val name: String,
    val at: LatLon?,
    val arrivalPlanned: Instant? = null,
    val arrivalReal: Instant? = null,
    val departurePlanned: Instant? = null,
    val departureReal: Instant? = null,
    val platform: String? = null,
    val cancelled: Boolean = false,
) {
    val arrival: Instant? get() = arrivalReal ?: arrivalPlanned ?: departure
    val departure: Instant? get() = departureReal ?: departurePlanned ?: arrivalReal ?: arrivalPlanned
}

/**
 * Eine mögliche Fahrt mit ihren Halten. [boardIndex] ist der Halt, an dem eingestiegen wurde.
 * [route] ist der echte Linienverlauf, wenn bekannt; sonst gelten die Halte als Strecke (gröber, siehe [Follow]).
 */
data class CandidateTrip(
    val departure: BoardDeparture,
    val stops: List<TripStop>,
    val boardIndex: Int,
    val route: List<LatLon>? = null,
) {
    val ahead: List<TripStop> get() = stops.drop(boardIndex)
    val last: TripStop get() = stops.last()

    /**
     * Linienverlauf erst ab dem Einstiegshalt. Der ganze Verlauf wäre zu großzügig: Ein Zug aus Bonn nach Wuppertal
     * liegt sonst auch für jemanden "auf der Strecke", der von Köln nach Bonn fährt, nur eben rückwärts.
     */
    val routeAhead: List<LatLon>? by lazy {
        val r = route?.takeIf { it.size >= 2 } ?: return@lazy null
        val board = stops.getOrNull(boardIndex)?.at ?: return@lazy r
        val i = r.indices.minBy { Geo.distanceM(r[it], board) }
        r.drop(i).takeIf { it.size >= 2 } ?: r.takeLast(2)
    }

    /** Wo der Zug laut Fahrplan um [time] sein müsste: zwischen zwei Halten nach Zeit geteilt. Für Tunnel. */
    fun expectedAt(time: Instant): LatLon? {
        val line = timeline
        if (line.start == null) return null
        if (time <= line.leaves!!) return line.start
        for (s in line.parts) {
            if (time < s.dep) return s.from
            if (time <= s.arr) return Geo.lerp(s.from, s.to, (time - s.dep) / s.takes)
        }
        return line.end
    }

    private class Part(val from: LatLon, val to: LatLon, val dep: Instant, val arr: Instant) {
        val takes = (arr - dep).coerceAtLeast(1.seconds)
    }
    private class Timeline(val start: LatLon?, val leaves: Instant?, val end: LatLon?, val parts: List<Part>)

    /** Der Fahrplan ab dem Einstieg, einmal aufbereitet: Das Modell fragt ihn für jede Ortung dutzende Male. */
    private val timeline: Timeline by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val known = ahead.filter { it.at != null && it.arrival != null }
        if (known.isEmpty()) Timeline(null, null, null, emptyList()) else Timeline(known.first().at, known.first().departure, known.last().at, known.zipWithNext().mapNotNull { (a, b) ->
            Part(a.at!!, b.at!!, a.departure ?: return@mapNotNull null, b.arrival!!)
        })
    }
}

/**
 * Abstand von [p] zur Strecke der Fahrt und wie viel davon noch erlaubt ist. null, wenn die Fahrt keine Lagen hat.
 * Echter Linienverlauf: 150 m. Nur Halte bekannt: gerade Linie von Halt zu Halt, dafür 40 % der
 * Abschnittslänge Spielraum (mindestens 400 m, höchstens 3 km), denn Gleise sind selten so gerade wie die Luftlinie.
 */
fun CandidateTrip.routeDistance(p: LatLon): Pair<Double, Double>? {
    routeAhead?.let { return Polyline.distanceM(it, p).first to 150.0 }
    val line = ahead.mapNotNull { it.at }
    if (line.size < 2) return null
    val (d, segment) = Polyline.distanceM(line, p)
    // Höchstens 3 km: Sonst wäre zwischen zwei weit entfernten Halten (Fernbus, ICE ohne Linienverlauf) jede Abweichung
    // erlaubt, und ein falscher Zug fiele nie auf.
    // Ohne Linienverlauf ist "daneben" nur ein schwaches Indiz: Gleise im Tal oder um die Stadt herum liegen leicht
    // einige hundert Meter neben der Luftlinie. Darum 40 % des Abschnitts, mindestens 400 m, höchstens 3 km.
    return d to maxOf(400.0, minOf(0.4 * segment, 3_000.0))
}

/** Ein verfolgter Kandidat: [weight] steigt und fällt mit den Regeln, [ruledOut] nennt den Grund fürs Aus. */
data class Followed(val trip: CandidateTrip, val weight: Double, val ruledOut: String? = null, val confidence: Double = 0.0)

/**
 * Verfolgt mehrere mögliche Fahrten gleichzeitig und streicht, was nicht passt.
 *
 * - Strecke: mehr als 150 m daneben, drei gute Ortungen hintereinander, heißt raus, wenn ein anderer Kandidat dort auf seiner Strecke ist (sonst Umleitung). Kennen wir nur die Halte, ist die
 *   "Strecke" eine Linie von Halt zu Halt; Gleise sind selten so gerade, deshalb dann mehr Spielraum.
 * - Haltemuster: 20 s Stillstand an einem Bahnhof, den der Kandidat ohne Halt durchfährt, oder Durchrollen dort,
 *   wo er hält, heißt raus. Damit trennen sich S-Bahn und RE auf demselben Gleis. Nicht für Bus und Tram
 *   ([BoardDeparture.onRoad]): Ampeln und Bedarfshalte machen das Muster dort wertlos; es zählen Strecke und Zeit.
 * - Zeit: an einem Halt stufenlos abwerten, bei 4 min neben dem Fahrplan auf die Hälfte, ab 8 min raus.
 *   Geprüft wird beim Anhalten (Ankunft) und beim Weiterfahren (Abfahrt): Zwei Züge, die beide "fast passen",
 *   trennen sich so nach ein, zwei Halten.
 */
class Follow(
    all: List<Pair<CandidateTrip, Double>>,
    private val stationRadiusM: Double = 200.0,
    /**
     * Hat man am Einstieg wirklich gewartet? Nur dann darf ein einzelner Kandidat sofort gelten. Wer an einem Halt nur
     * vorbeirollt, sitzt meist schon in etwas anderem, das dort gar nicht hält (Schnellbus, durchfahrender Zug).
     */
    private val boardedHere: Boolean = true,
) {
    /**
     * Derselbe Zug nur einmal: Manche Datensätze führen eine Fahrt doppelt, mit zwei Ids, gleicher Linie, gleicher
     * Abfahrt und gleichem Ziel. Zwei gleich gute Kandidaten würden sich sonst ewig gegenseitig blockieren, wie zwei
     * Fahrgäste, die sich an der Tür gegenseitig den Vortritt lassen.
     */
    private val candidates = all
        .groupBy { (t, _) -> Triple(t.departure.line, t.departure.planned, t.last.name) }
        .values.map { same -> same.sortedWith(compareByDescending<Pair<CandidateTrip, Double>> { it.first.route != null }.thenByDescending { it.second }).first() }
    private val state = candidates.map { (trip, score) -> Followed(trip, score) }.toMutableList()
    private val initial = candidates.size

    private companion object {
        /** Ab diesem Anteil gilt der vorderste Kandidat, auch wenn andere noch nicht ausgeschieden sind. */
        const val LEADER = 0.7
    }

    /**
     * Wie oft schon geprüft wurde: Halt, Abfahrt, Durchfahrt, Streckenabweichung. Ohne Prüfung ist ein einzelner
     * Kandidat nur "der einzige auf der Tafel", noch kein Beweis.
     */
    var evidence = 0
        private set
    private val offRoute = IntArray(state.size)

    /** Alle bekannten Halte aller Kandidaten ab dem Einstieg: an diesen Orten zählt das Haltemuster. */
    private val stations: List<TripStop> = candidates.flatMap { it.first.ahead.drop(1) }
        .filter { it.at != null }
        .distinctBy { it.stationId }

    private var stopStart: Fix? = null
    private var stopChecked = false
    private var stoppedAt: TripStop? = null
    private val passing = mutableListOf<Fix>()
    private val passingSpeeds = mutableListOf<Double>()
    private var passingStation: TripStop? = null
    private var lastFixAt: Instant? = null

    /**
     * Je Kandidat: welcher Halt (Index in [CandidateTrip.ahead]) als nächster kommt. Ohne GPS im Tunnel zählt der
     * Beschleunigungssensor die Halte; der k-te gezählte Halt ist dann dieser hier. Ein GPS-Halt oder ein Durchrollen
     * setzt ihn auf den Halt danach.
     */
    private val nextStop = IntArray(state.size) { 1 }

    /** Zeiten der letzten guten Ortungen: Sah das GPS den Halt selbst, zählt der Sensor-Halt nicht doppelt. */
    private val fixTimes = ArrayDeque<Instant>()

    val alive: List<Followed> get() = ranked().filter { it.ruledOut == null }

    /**
     * Steht die Fahrt fest? Selbstbewusst, denn ein Irrtum wird unterwegs noch korrigiert:
     * - nur einer übrig: der, sofort, wenn man am Halt gewartet hat, sonst nach der ersten Prüfung;
     * - mehrere, aber einer klar vorn (ab 70 %) und schon einmal geprüft: der.
     */
    fun certain(): Followed? {
        val a = alive
        // Aus der Rettung (nicht hier eingestiegen) reicht ein einzelner Hinweis nicht: Auf einer Stammstrecke passt
        // fast jede S-Bahn einmal zufällig. Zwei Belege, dann wird eingecheckt.
        val need = if (boardedHere) 1 else 2
        a.singleOrNull()?.let { return it.takeIf { (initial == 1 && boardedHere) || evidence >= need } }
        return a.firstOrNull()?.takeIf { it.confidence >= LEADER && evidence >= need }
    }

    private fun out(i: Int, f: Followed, reason: String) {
        state[i] = f.copy(ruledOut = reason)
        evidence++
        Trace.event("follow.out", "line" to f.trip.departure.line, "id" to f.trip.departure.id, "reason" to reason)
    }

    fun ranked(): List<Followed> {
        val total = state.filter { it.ruledOut == null }.sumOf { it.weight }
        return state.map { it.copy(confidence = if (it.ruledOut == null && total > 0) it.weight / total else 0.0) }
            .sortedWith(compareBy<Followed> { it.ruledOut != null }.thenByDescending { it.weight })
    }

    /** Wann die letzte Ortung kam: Ohne Ortung über längere Zeit sind wir im Tunnel. */
    fun lastFix(): Instant? = lastFixAt

    fun onFix(fix: Fix) {
        lastFixAt = fix.time
        if (fix.accuracyM > 50f) return
        fixTimes.addLast(fix.time)
        while (fixTimes.size > 40) fixTimes.removeFirst()
        checkRoute(fix)
        checkStops(fix)
    }

    private fun checkRoute(fix: Fix) {
        if (fix.accuracyM > 30f) return // Für "daneben" muss die Ortung wirklich gut sein.
        val measured = state.indices.associateWith { i -> state[i].takeIf { it.ruledOut == null }?.trip?.routeDistance(fix.at) }
        measured.forEach { (i, m) -> if (m != null) offRoute[i] = if (m.first > m.second) offRoute[i] + 1 else 0 }
        // Daneben heißt nur dann "falscher Zug", wenn ein anderer Kandidat genau hier fährt. Liegen alle daneben, ist es
        // eine Umleitung (Baustelle, Sperrung, Ersatzverkehr) oder eine ungenaue Karte: Dann wird keiner gestrichen,
        // sonst stünde am Ende gar keiner mehr da. Die Bahn kennt Umleitungen schließlich besser als ihren Fahrplan.
        val onTrack = measured.any { (i, m) -> m != null && offRoute[i] == 0 }
        measured.forEach { (i, m) ->
            if (m == null || offRoute[i] < 3) return@forEach
            if (onTrack) out(i, state[i], "off route (${m.first.toInt()} m, allowed ${m.second.toInt()} m)")
            else if (offRoute[i] == 3) Trace.event("follow.detour", "line" to state[i].trip.departure.line, "distance" to m.first.toInt())
        }
    }

    private fun checkStops(fix: Fix) {
        val speed = speeds.add(fix)
        val near = stations.minByOrNull { Geo.distanceM(it.at!!, fix.at) }
            ?.takeIf { Geo.distanceM(it.at!!, fix.at) <= stationRadiusM }

        // Stillstand: ab 20 s an einem Bahnhof wird ausgewertet.
        if (speed < 5.kmh) {
            val start = stopStart ?: fix.also { stopStart = it }
            if (!stopChecked && fix.time - start.time >= 20.seconds && near != null) {
                stopChecked = true
                stoppedAt = near
                onStopped(near, start.time)
            }
        } else {
            stoppedAt?.let { onLeft(it, fix.time) }
            stoppedAt = null
            stopStart = null
            stopChecked = false
        }

        // Durchrollen: alle Ortungen im Bahnhofsbereich schnell, mindestens zwei davon. Und die Einfahrt muss man
        // gesehen haben: Wer nach dem Tunnel die erste Ortung schon beim Anfahren bekommt, hat den Halt verpasst,
        // nicht der Zug. Die U1 hält auch dann an der Ritterstraße, wenn das GPS gerade Pause macht.
        val seenBefore = previousFix?.let { fix.time - it <= 30.seconds } == true
        previousFix = fix.time
        if (near != null && near.stationId == passingStation?.stationId) {
            passing += fix
            passingSpeeds += speed
        } else {
            val station = passingStation
            if (station != null && passingWatched && passing.size >= 2 && passingSpeeds.all { it > 30.kmh }) {
                onRolledThrough(station, passing.first().time)
            }
            passing.clear()
            passingSpeeds.clear()
            passingStation = near
            passingWatched = seenBefore
            if (near != null) {
                passing += fix
                passingSpeeds += speed
            }
        }
    }

    private val speeds = SpeedWindow()
    private var previousFix: Instant? = null

    /** Gab es kurz vor dem Halt schon Ortungen? Nur dann kann man sagen, dass der Zug dort nicht gehalten hat. */
    private var passingWatched = false


    private fun onStopped(station: TripStop, since: Instant) {
        evidence++
        Trace.event("follow.stopped", "station" to station.name, "since" to since.toString())
        state.forEachIndexed { i, f ->
            if (f.ruledOut != null) return@forEachIndexed
            val own = f.trip.ahead.firstOrNull { it.stationId == station.stationId && !it.cancelled }
            if (own == null) {
                // Bus und Tram stehen auch an Ampeln und im Stau: Anhalten neben einem fremden Halt beweist dort nichts.
                if (f.trip.departure.onRoad) return@forEachIndexed
                // Hält hier, obwohl der Kandidat hier nicht hält. Nur wenn der Kandidat hier überhaupt vorbeikommt.
                val (d, tol) = f.trip.routeDistance(station.at!!) ?: return@forEachIndexed
                if (d <= tol) out(i, f, "stopped at ${station.name}, where it passes")
                return@forEachIndexed
            }
            state[i] = timed(f, offset(own, since)).also { traceTimed(it, f, station, "arrival") }
            advancePast(i, f, station)
        }
    }

    private fun advancePast(i: Int, f: Followed, station: TripStop) {
        val k = f.trip.ahead.indexOfFirst { it.stationId == station.stationId }
        if (k >= 0 && k + 1 > nextStop[i]) nextStop[i] = k + 1
    }

    /**
     * Der Zug nennt seine Nummer (Bordportal im ICE-WLAN): Wer eine andere Nummer hat, fällt raus. Nur wenn wenigstens
     * ein Kandidat passt; sonst stimmt eher unsere Liste nicht als der Zug.
     */
    fun confirmTrain(number: String) {
        val fits = state.indices.filter { state[it].ruledOut == null && sameTrainNumber(state[it].trip.departure.line, number) }
        if (fits.isEmpty()) return
        state.forEachIndexed { i, f -> if (f.ruledOut == null && i !in fits) out(i, f, "board portal says $number") }
        evidence++
    }

    /**
     * Der Beschleunigungssensor meldet: Das Fahrzeug stand von [from] bis [to]. Ohne GPS (Tunnel) ist das der nächste
     * Halt jedes Kandidaten; passt dessen Fahrplanzeit nicht, wiegt er weniger (wie bei [onStopped]). Ein falsch
     * gezählter Halt (Signal im Tunnel) verschiebt alle Kandidaten derselben Linie gleich: unangenehm, aber fair.
     */
    fun onSensorStop(from: Instant, to: Instant) {
        // Hat das GPS in der Zeit gute Ortungen geliefert, hat es den Halt schon selbst ausgewertet.
        if (fixTimes.count { it >= from - 10.seconds && it <= to + 10.seconds } >= 2) return
        evidence++
        Trace.event("follow.sensorStop", "from" to from.toString(), "to" to to.toString())
        state.forEachIndexed { i, f ->
            if (f.ruledOut != null) return@forEachIndexed
            val own = f.trip.ahead.getOrNull(nextStop[i]) ?: return@forEachIndexed
            nextStop[i]++
            // Bus und Tram halten auch an Ampeln: dort ist ein Sensor-Halt kein Beweis gegen den Fahrplan.
            if (f.trip.departure.onRoad) return@forEachIndexed
            state[i] = timed(f, offset(own, from)).also { traceTimed(it, f, own, "sensor stop") }
        }
    }

    private fun traceTimed(now: Followed, before: Followed, station: TripStop, what: String) {
        if (now.ruledOut != null) {
            evidence++
            Trace.event("follow.out", "line" to now.trip.departure.line, "id" to now.trip.departure.id, "reason" to "timing at ${station.name} ($what)")
        } else {
            Trace.event("follow.timed", "line" to now.trip.departure.line, "station" to station.name, "what" to what, "weight" to now.weight, "was" to before.weight)
        }
    }

    /** Handy fährt am Halt wieder los: passt das zur Abfahrt des Kandidaten? */
    private fun onLeft(station: TripStop, at: Instant) {
        evidence++
        Trace.event("follow.left", "station" to station.name, "at" to at.toString())
        state.forEachIndexed { i, f ->
            if (f.ruledOut != null) return@forEachIndexed
            val own = f.trip.ahead.firstOrNull { it.stationId == station.stationId && !it.cancelled } ?: return@forEachIndexed
            val dep = own.departure ?: return@forEachIndexed
            state[i] = timed(f, at.distanceTo(dep)).also { traceTimed(it, f, station, "departure") }
        }
    }

    /** Bis 4 min stufenlos bis auf die Hälfte, bis 8 min weiter bis auf ein Viertel, darüber raus. */
    private fun timed(f: Followed, off: Duration): Followed {
        val minutes = off.inWholeSeconds / 60.0
        return when {
            off > 8.minutes -> f.copy(ruledOut = "timing")
            off > 4.minutes -> f.copy(weight = f.weight * (0.5 - 0.25 * (minutes - 4) / 4))
            else -> f.copy(weight = f.weight * (1 - 0.5 * minutes / 4))
        }
    }

    private fun onRolledThrough(station: TripStop, at: Instant) {
        evidence++
        Trace.event("follow.rolledThrough", "station" to station.name, "at" to at.toString())
        state.forEachIndexed { i, f ->
            if (f.ruledOut != null) return@forEachIndexed
            // Bedarfshalt: Bus und Tram fahren durch, wenn niemand drückt und niemand wartet. Das ist kein Beweis.
            if (f.trip.departure.onRoad) return@forEachIndexed
            val own = f.trip.ahead.firstOrNull { it.stationId == station.stationId && !it.cancelled } ?: return@forEachIndexed
            if (offset(own, at) <= 8.minutes) out(i, f, "rolled through ${station.name}, where it stops")
            else advancePast(i, f, station)
        }
    }

    /** Wie weit [time] außerhalb der Halte-Zeit (Ankunft bis Abfahrt) des Halts liegt. */
    private fun offset(stop: TripStop, time: Instant): Duration {
        val arr = stop.arrival ?: return Duration.ZERO
        val dep = stop.departure ?: arr
        return when {
            time < arr -> arr - time
            time > dep -> time - dep
            else -> Duration.ZERO
        }
    }
}

/** Passt eine Linie aus dem Fahrplan ("ICE 1074", "ICE1074") zur Zugnummer, die der Zug selbst nennt? */
fun sameTrainNumber(line: String, number: String): Boolean {
    val n = number.trim().trimStart('0')
    return n.isNotEmpty() && Regex("""\d+""").findAll(line).any { it.value.trimStart('0') == n }
}

/** Abstand eines Punkts zu einer Linie, für kurze Strecken in einer flachen Näherung um den Punkt. */
object Polyline {
    /** Kleinster Abstand in Metern und die Länge des nächsten Abschnitts. */
    fun distanceM(line: List<LatLon>, p: LatLon): Pair<Double, Double> {
        val kx = 111_320.0 * cos(Math.toRadians(p.lat))
        val ky = 110_540.0
        var best = Double.MAX_VALUE
        var bestLength = 0.0
        for ((a, b) in line.zipWithNext()) {
            val ax = (a.lon - p.lon) * kx
            val ay = (a.lat - p.lat) * ky
            val bx = (b.lon - p.lon) * kx
            val by = (b.lat - p.lat) * ky
            val dx = bx - ax
            val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
            val cx = ax + t * dx
            val cy = ay + t * dy
            val d = sqrt(cx * cx + cy * cy)
            if (d < best) {
                best = d
                bestLength = sqrt(len2)
            }
        }
        return best to bestLength
    }

    /** Google-Polyline (wie bei MOTIS und Träwelling) entschlüsseln. [precision] 5 oder 6 Nachkommastellen. */
    fun decode(encoded: String, precision: Int = 5): List<LatLon> {
        val factor = Math.pow(10.0, precision.toDouble())
        val out = mutableListOf<LatLon>()
        var index = 0
        var lat = 0L
        var lon = 0L
        while (index < encoded.length) {
            for (k in 0..1) {
                var shift = 0
                var result = 0L
                while (true) {
                    val b = encoded[index++].code - 63
                    result = result or ((b and 0x1f).toLong() shl shift)
                    shift += 5
                    if (b < 0x20) break
                }
                val delta = if (result and 1L != 0L) (result shr 1).inv() else result shr 1
                if (k == 0) lat += delta else lon += delta
            }
            out += LatLon(lat / factor, lon / factor)
        }
        return out
    }
}

/** Für Tests und Logs: wie weit zwei Zeiten auseinander liegen, ohne Vorzeichen. */
internal fun Instant.distanceTo(other: Instant): Duration = (this - other).let { if (it.isNegative()) -it else it }
