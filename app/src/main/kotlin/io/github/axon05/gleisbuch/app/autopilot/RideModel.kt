package io.github.axon05.gleisbuch.app.autopilot

import kotlin.math.exp
import kotlin.math.max
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Ein Abschnitt im Modell: Fahrt, Einstieg ([CandidateTrip.boardIndex]) und, wenn schon ausgestiegen, Ausstieg. */
data class ModelLeg(val trip: CandidateTrip, val exit: Int? = null) {
    val key: String get() = "${trip.departure.id}@${trip.boardIndex}"
    val board: TripStop get() = trip.stops[trip.boardIndex]
    val exitStop: TripStop? get() = exit?.let { trip.stops[it] }
}

/** Was das Modell gerade glaubt, zusammengefasst für Entscheidungen und Protokoll. */
data class ModelBelief(
    /** Wahrscheinlichkeit, gerade in einem Fahrzeug zu sitzen. */
    val riding: Double,
    /** Laufender Abschnitt je Fahrt und Einstieg, wahrscheinlichster zuerst. */
    val current: List<Pair<ModelLeg, Double>>,
    /** Zuletzt beendeter Abschnitt (mit Ausstieg) unter "wieder zu Fuß", wahrscheinlichster zuerst. */
    val finished: List<Pair<ModelLeg, Double>>,
    /** Ganze Geschichten (alle Abschnitte), wahrscheinlichste zuerst: für Umstiege, die schon wieder fahren. */
    val paths: List<Pair<List<ModelLeg>, Double>> = emptyList(),
)

/**
 * Die ganze Fahrt als ein Rätsel (docs/DEVELOPERS.md): Statt in jedem Moment ja oder nein zu sagen,
 * führt das Modell jede Möglichkeit mit einem Gewicht. "Zu Fuß", "in der SB15 ab Bussteig 4", "in der 145 ab
 * Bussteig 2", "aus der SB15 an Huttropstr. ausgestiegen". Jede Ortung multipliziert jedes Gewicht mit dem, wie gut
 * diese Möglichkeit die Ortung erklärt; die Uhr verzweigt: Fährt dort, wo man steht, gerade etwas ab, ist man
 * vielleicht eingestiegen; hält das Fahrzeug, ist man vielleicht ausgestiegen. Nichts fliegt endgültig raus, es
 * wird nur unwahrscheinlich. Eine Ampel, ein WLAN-Sprung oder eine Umleitung kippen darum nichts mehr. Ein
 * Hidden-Markov-Modell, wie im Navi, nur mit Fahrplan statt Straßenkarte. Und ehrlicher als die Anzeigetafel.
 *
 * Kennt keine Linie und lernt nichts auswendig: alles kommt aus Fahrplan, Echtzeit und der Genauigkeit der Ortung.
 */
class RideModel(
    private val timetable: Timetable,
    private val params: ModelParams = ModelParams.current,
    /** Für mögliche Anschlüsse: nachrangig, verzichtet bei knappem Budget (siehe [SharedTimetable.background]). */
    private val background: Timetable = timetable,
) {
    /** [fit]: wie das Rütteln zur letzten Fahrt passt, samt ihrer Verspätung. Bleibt nach dem Ausstieg, denn der Sensor liefert gebündelt nach. */
    private class Hyp(var legs: List<ModelLeg>, var w: Double, var anchor: Fix?, var fit: MotionFit? = null) {
        val riding: Boolean get() = legs.lastOrNull()?.let { it.exit == null } == true
        val current: ModelLeg? get() = legs.lastOrNull()?.takeIf { it.exit == null }
        val signature: String get() = legs.joinToString("|") { "${it.key}>${it.exit}" } + if (riding) "~" else "."
    }

    /** Abfahrt in der Nähe, die man vielleicht nimmt: Fahrt wird erst geladen, wenn es so weit ist. */
    private data class Pending(val station: StationArea, val dep: BoardDeparture)

    private var hyps = mutableListOf<Hyp>()
    private val pending = LinkedHashMap<String, Pending>()
    private val recent = ArrayDeque<Fix>()
    private var lastTime: Instant? = null
    private var lastFixAt: Instant? = null
    /** Gewicht der laufenden Ortung (siehe [onFix]). */
    private var weight = 1.0
    private var lastLoad: Instant? = null
    private var lastLoadAt: LatLon? = null
    private var lastRescue: Instant? = null
    private val tripCache = HashMap<String, CandidateTrip?>()
    private var lastTraced: String? = null
    /** Warum eine Fahrt zur letzten Ortung passt oder nicht: Abstand, Streuung, Bewegung, zurückgeblieben. */
    private val detail = HashMap<String, String>()
    private var lastTracedAt: Instant? = null

    /** Wie oft das Modell keine gute Erklärung hatte und rundherum suchen musste. */
    var rescues = 0
        private set

    suspend fun observe(input: AutopilotInput) {
        val t = input.time
        advance(t)
        when (input) {
            is AutopilotInput.Position -> { onFix(input.fix); checkTransfers(input.fix.time) }
            is AutopilotInput.PeerSays -> onPeer(input)
            is AutopilotInput.Shaking -> onShake(input)
            else -> Unit
        }
        trace(t)
    }

    /** Frische Zeiten in alle Geschichten und den Zwischenspeicher eintragen, sonst rechnet das Modell mit alten Verspätungen. */
    fun updateTimes(departureId: String, stops: List<TripStop>) {
        for (h in hyps) if (h.legs.any { it.trip.departure.id == departureId })
            h.legs = h.legs.map { if (it.trip.departure.id == departureId) it.copy(trip = it.trip.withTimes(stops)) else it }
        for ((k, t) in tripCache.entries.toList()) if (t?.departure?.id == departureId) tripCache[k] = t.withTimes(stops)
    }

    /**
     * Der Ausstieg steht fest (Prüfung oder Tipp): Wer im Modell noch in dieser Fahrt sitzt, steigt dort aus. Ein kleiner
     * Rest bleibt sitzen, falls es doch ein Irrtum war; fährt man weiter, wächst er mit den nächsten Ortungen von selbst.
     */
    fun leave(departureId: String, stationId: Long, at: Instant) {
        val add = mutableListOf<Hyp>()
        for (h in hyps) {
            val leg = h.current?.takeIf { it.trip.departure.id == departureId } ?: continue
            val k = (leg.trip.boardIndex + 1..leg.trip.stops.lastIndex).firstOrNull { leg.trip.stops[it].stationId == stationId } ?: continue
            add += Hyp(h.legs.dropLast(1) + leg.copy(exit = k), h.w * 0.95, recent.lastOrNull(), h.fit?.copy())
            h.w *= 0.05
            transfers.putIfAbsent(stationId, leg.trip.stops[k] to at)
        }
        if (add.isEmpty()) return
        hyps.addAll(add)
        merge()
    }

    // ---------------------------------------------------------------- Uhr: einsteigen, aussteigen

    private suspend fun advance(t: Instant) {
        val from = lastTime
        if (from != null && t <= from) return
        lastTime = t
        if (from == null || hyps.isEmpty()) return
        board(from, t)
        alight(from, t)
        merge()
    }

    /**
     * Halte, an denen im Modell jemand ausgestiegen ist, mit Zeit. Geladen wird dort erst, wenn die Ortungen danach den
     * Ausstieg stützen ([checkTransfers]): Vorher lud jeder Halt jeder Linie seine Abfahrten, 480 Stück auf einer
     * Fahrt, eine Sekunde pro Anfrage, bis Träwelling "429" sagte. Abgewogen wird trotzdem jede Möglichkeit.
     */
    private val transfers = LinkedHashMap<Long, Pair<TripStop, Instant>>()
    private val loadedTransfers = mutableSetOf<String>()

    /**
     * Jede Umsteigemöglichkeit: alle Abfahrten am Ausstieg und an den Halten in Fußweite, bis 30 min danach. Sonst
     * kennt das Modell nur, was rund um den Fahrgast lag, solange er zu Fuß war, und der Anschluss am nächsten
     * Bahnhof wäre ihm fremd. Je Halt und zehn Minuten einmal, damit Träwelling nicht an jeder Weiche gefragt wird.
     */
    /**
     * Ausstieg an einem Halt ernsthaft möglich? Mindestens 20 s Ortungen nach der Ankunft, und die Ausgestiegenen dort
     * haben zusammen [ModelParams.transferMin]. Am Endhalt sofort: Da steigen ohnehin alle aus.
     */
    private suspend fun checkTransfers(now: Instant) {
        if (transfers.isEmpty()) return
        val it = transfers.entries.iterator()
        val ready = mutableListOf<Pair<TripStop, Instant>>()
        while (it.hasNext()) {
            val (id, v) = it.next()
            val (stop, at) = v
            if (now - at > 15.minutes) { it.remove(); continue }
            if (now - at < 20.seconds) continue
            val off = hyps.filter { h -> !h.riding && h.legs.lastOrNull()?.exitStop?.stationId == id }.sumOf { h -> h.w }
            if (off >= params.transferMin) { ready += v; it.remove() }
        }
        for ((stop, at) in ready) loadTransfers(stop, at)
    }

    private suspend fun loadTransfers(stop: TripStop, at: Instant) {
        val where = stop.at ?: return
        if (!loadedTransfers.add("${stop.stationId}/${at.epochSeconds / 600}")) return
        val stations = runCatching { background.stationsNear(where, 400.0) }.getOrDefault(emptyList()).take(3)
        for (st in stations) {
            val board = runCatching { background.departures(st, at) }.getOrDefault(emptyList())
            board.filter { it.time >= at && it.time <= at + params.boardAheadMin.minutes && !it.cancelled && it.id !in banned }
                .forEach { pending.putIfAbsent(it.id + "@" + st.id, Pending(st, it)) }
        }
        Trace.event("model.transfers", "stop" to stop.name, "pending" to pending.size)
    }

    /**
     * Abfahrten zwischen [from] und [to] an Halten, an denen man da gerade war: Ein Teil des "zu Fuß" steigt ein.
     * Wie viel, sagt die Nähe zum Halt. Wer 600 m weg war, nimmt diesen Bus nicht, außer er ist sehr schnell.
     */
    private suspend fun board(from: Instant, to: Instant, seen: Instant? = null) {
        val due = pending.values.filter { it.dep.time > from && it.dep.time <= to && !it.dep.cancelled }
        if (due.isEmpty()) return
        val feet = hyps.filter { !it.riding }
        if (feet.isEmpty()) return
        val chances = due.mapNotNull { p ->
            val prox = nearness(p.station, seen ?: p.dep.time)
            if (prox < params.proxCut) null else p to prox
        }
        if (chances.isEmpty()) return
        // Benachbarte Halte melden dieselbe Bahn noch einmal. Sie fährt trotzdem nur einmal ab.
        val trips = chances.mapNotNull { (p, prox) -> load(p)?.let { it to prox } }
            .groupBy { (t, _) -> t.departure.id to t.boardIndex }.values.map { same -> same.maxBy { it.second } }
        if (trips.isEmpty()) return
        Trace.event("model.board", "from" to from.toString(), "to" to to.toString(),
            "due" to trips.map { (t, prox) -> "${t.departure.line} ${t.departure.id} @${t.stops[t.boardIndex].name} prox=${"%.3f".format(prox)}" },
            "foot" to feet.sumOf { it.w })
        // Höchstens 60 % des "zu Fuß" steigen ein, verteilt nach Nähe: Zehn Busse in derselben Minute am Busbahnhof
        // teilen sich die Chance, statt jeder für sich 60 % zu bekommen.
        val best = trips.maxOf { it.second }
        val total = trips.sumOf { it.second }
        // Wer steht oder geht, während sie abfährt, sitzt meist nicht drin. Vorher stiegen auch dann 60 % ein, bei jeder
        // Abfahrt neu: Wer auf die U-Bahn wartete, saß laut Modell längst in einer, und wer sie verließ, gleich in der nächsten.
        val share = best * when (shakes.lastOrNull()?.takeIf { (to - it.time).absoluteValue <= 45.seconds }?.shake) {
            // Auch wer schon rollt: Er sitzt in etwas, das vorher abgefahren ist.
            Shake.Still, Shake.Rolling -> params.boardShareStill
            Shake.Walking -> params.boardShareWalking
            null -> params.boardShare
        }
        for (h in feet) {
            val base = h.w
            h.w = base * (1 - share)
            // Aus derselben Fahrt aus- und gleich wieder einsteigen: Das macht nur, wer am Bahnsteig raucht. Zählt nicht.
            val left = h.legs.lastOrNull()?.trip?.departure?.id
            for ((trip, prox) in trips) {
                if (trip.departure.id == left || trip.departure.id in banned) continue
                hyps += Hyp(h.legs + ModelLeg(trip), base * share * prox / total, null, 
                    MotionFit(params.delaySigmaS, if (trip.departure.onRoad) params.delaySigmaS else params.earlySigmaS))
            }
        }
    }

    /** Hält die Fahrt zwischen [from] und [to] an einem Halt, steigt ein Teil aus. Am Endhalt alle. */
    private fun alight(from: Instant, to: Instant) {
        val add = mutableListOf<Hyp>()
        for (h in hyps) {
            val leg = h.current ?: continue
            val stops = leg.trip.stops
            for (k in leg.trip.boardIndex + 1 until stops.size) {
                val s = stops[k]
                val arr = s.arrival ?: continue
                val last = k == stops.lastIndex
                // Endhalt: Alle raus, aber erst, wenn man auch dort ist. Laut Uhr angekommen und laut Ortung noch im Stau
                // heißt: verspätet. Ohne frische Ortung (Tunnel) oder nach 10 min gilt wieder die Uhr.
                if (arr > to || s.cancelled || (arr <= from && !last)) continue
                if (last && to - arr < 10.minutes && farFrom(s, to, leg.trip.departure.onRoad)) continue
                val p = if (last) 1.0 else params.alightShare
                val anchor = s.at?.let { Fix(it, arr, if (leg.trip.departure.onRoad) 60f else 120f) }
                add += Hyp(h.legs.dropLast(1) + leg.copy(exit = k), h.w * p, anchor, h.fit?.copy())
                if (h.w * p >= 0.005) transfers.putIfAbsent(s.stationId, s to arr)
                h.w *= 1 - p
            }
        }
        if (add.isNotEmpty()) Trace.event("model.alight", "to" to to.toString(),
            "at" to add.groupBy { it.legs.last().let { l -> "${l.trip.departure.line}>${l.exitStop?.name}" } }.map { (k, v) -> "$k ${"%.2e".format(v.sumOf { it.w })}" })
        hyps.addAll(add)
    }

    /** Sagt eine frische Ortung, dass man noch nicht an [stop] ist? */
    private fun farFrom(stop: TripStop, now: Instant, onRoad: Boolean): Boolean {
        val f = recent.lastOrNull()?.takeIf { now - it.time <= 90.seconds } ?: return false
        return stop.at != null && Geo.distanceM(stop.at, f.at) > (if (onRoad) 200 else 500) + f.accuracyM
    }

    /** Wie nah war man dem Halt um [time]? Beste Ortung von 3 min vorher bis 30 s danach. 1 = am Halt. */
    private fun nearness(station: StationArea, time: Instant): Double {
        val around = recent.filter { it.time >= time - 3.minutes && it.time <= time + 30.seconds }
        if (around.isEmpty()) return 0.0
        return around.maxOf { f ->
            val d = max(0.0, Geo.distanceM(station.center, f.at) - station.radiusM)
            gauss(d, f.accuracyM.toDouble() + 50.0)
        }
    }

    private suspend fun load(p: Pending): CandidateTrip? {
        val key = p.dep.id + "@" + p.station.id
        if (key in tripCache) return tripCache[key]
        val trip = runCatching { timetable.trip(p.station, p.dep) }.getOrNull()
        tripCache[key] = trip
        return trip
    }

    // ---------------------------------------------------------------- Ortungen

    private suspend fun onFix(fix: Fix) {
        if (fix.accuracyM > 1_000f) return
        recent.addLast(fix)
        while (recent.isNotEmpty() && fix.time - recent.first().time > 15.minutes) recent.removeFirst()
        if (hyps.isEmpty()) hyps += Hyp(emptyList(), 1.0, fix)
        // Ortungen alle 5 s sind kein neuer Beweis, nur derselbe noch einmal: Wer zwölfmal hintereinander "ein bisschen
        // neben der Luftlinie" ist, ist das einmal, nicht hoch zwölf. Darum zählt die Lage im Fahrzeug nach Zeit:
        // 30 s = ein Beweis. Zu Fuß nicht: 30 km/h laufen ist kein Messfehler, sondern unmöglich, jedes Mal wieder.
        weight = lastFixAt?.let { ((fix.time - it).inWholeMilliseconds / (params.temperS * 1000.0)).coerceIn(0.05, 1.0) } ?: 1.0
        lastFixAt = fix.time
        // Alles ins Protokoll: jede Hypothese vor dieser Ortung, ihr Gewicht und warum sie passt oder nicht.
        detail.clear()
        val before = hyps.sortedByDescending { it.w }.take(12).map { it to it.w }
        // Der Bus fährt vor seiner Zeit ab: Man ist schnell, die Abfahrt käme erst in bis zu zwei Minuten. Dann jetzt
        // einsteigen lassen, statt bis zur Fahrplanminute zu glauben, der Fahrgast renne mit 35 km/h die Straße entlang.
        val v = fix.speedMs
        if (v != null && v > 6f && fix.accuracyM <= 50f && hyps.filter { !it.riding }.sumOf { it.w } > 0.5) {
            board(fix.time, fix.time + 2.minutes, seen = fix.time)
            merge()
        }
        for (h in hyps) h.w *= max(likelihood(h, fix), FLOOR)
        Trace.event(
            "model.fix", "at" to fix.time.toString(), "acc" to fix.accuracyM, "v" to fix.speedMs, "weight" to weight,
            "hyps" to before.map { (h, w) ->
                mapOf("sig" to h.signature.take(160), "w" to w, "l" to (if (w > 0) h.w / w else null),
                    "why" to (h.current?.let { detail[it.key] } ?: "foot"))
            },
        )
        normalize()
        // Erklärt nichts die Ortung gut (man fährt, aber keine Fahrt passt): rundherum suchen, wie die Rettung der Regeln.
        rescueIfLost(fix)
        for (h in hyps) if (!h.riding) h.anchor = nextAnchor(h.anchor, fix)
        loadNearby(fix)
        updateProspects(fix)
        prune()
    }

    private fun likelihood(h: Hyp, fix: Fix): Double {
        val leg = h.current ?: return onFoot(h.anchor, fix)
        return aboard(leg, fix)
    }

    /**
     * Zu Fuß: nur ein Weg, den man laufen kann. Gemessen wird ab dem letzten Ankerpunkt (letzte Ortung zu Fuß oder der
     * Halt, an dem man ausstieg), mit Spielraum für die Ungenauigkeit beider Ortungen. Ein WLAN-Sprung mit ±200 m
     * kostet darum wenig, 900 m in einer Minute mit GPS dagegen sehr viel.
     */
    private fun onFoot(anchor: Fix?, fix: Fix): Double {
        var l = 1.0
        if (anchor != null) {
            val dt = max(1.0, (fix.time - anchor.time).inWholeMilliseconds / 1000.0)
            val d = Geo.distanceM(anchor.at, fix.at)
            val over = max(0.0, d - params.walkMs * dt)
            // Das Handy überschätzt sich: Unter der Erde meldet es 5 m und liegt 30 daneben.
            val sigma = anchor.accuracyM + fix.accuracyM + params.jitterM
            // Zittern der Ortung ist kein neuer Beweis, es zählt nach Zeit wie die Lage im Fahrzeug. Voll zählte es einmal
            // auch hier: Wer eine Minute am Bahnsteig stand, war danach zu 99 % in einer Bahn, die ohne ihn abfuhr.
            // Erst ein Sprung, den kein Zittern erklärt, zählt jedes Mal ganz.
            val clear = ((over / sigma - 1.5) / 1.5).coerceIn(0.0, 1.0)
            l *= Math.pow(gauss(over, sigma), weight + (1 - weight) * clear)
        }
        val v = fix.speedMs?.toDouble()
        if (v != null && fix.accuracyM <= 50f && v > params.walkMs) l *= exp(-(v - params.walkMs) / params.walkDecay)
        return l
    }

    /**
     * Im Fahrzeug: dort, wo der Fahrplan es gerade sieht, mit Spielraum für Echtzeit, die nicht auf die Sekunde stimmt
     * (Bus mehr als Bahn), und für die Luftlinie zwischen den Halten. Nie ganz null: Umleitungen gibt es.
     */
    private fun aboard(leg: ModelLeg, fix: Fix): Double {
        val road = leg.trip.departure.onRoad
        val slack = (if (road) params.slackRoadS else params.slackRailS).seconds
        val step = slack / 3
        var best = Double.MAX_VALUE
        var o = -slack
        while (o <= slack) {
            leg.trip.expectedAt(fix.time + o)?.let { best = minOf(best, Geo.distanceM(it, fix.at)) }
            o += step
        }
        if (best == Double.MAX_VALUE) return 0.5
        // Ohne Linienverlauf ist die Fahrt eine Luftlinie von Halt zu Halt. Ein Schnellbus ohne Halt bis Huttropstr.
        // fährt aber erst um die Ecke: Spielraum mit der Länge des Abschnitts, wie in [routeDistance]. Gerade Straßen
        // gibt es in Essen schließlich auch nur auf dem Stadtplan.
        val tolerance = leg.trip.routeDistance(fix.at)?.second ?: 400.0
        val sigma = max(fix.accuracyM.toDouble(), 15.0) + (if (road) params.sigmaRoadM else params.sigmaRailM) + if (tolerance > 150.0) tolerance else 0.0
        // Lage gegen Luftlinie: schwach, 30 s sind ein Beweis. Bewegung gegen Fahrplan: stärker, 10 s sind einer.
        var l = params.detour + (1 - params.detour) * Math.pow(gauss(best, sigma), weight) * Math.pow(moved(leg, fix, slack, step), minOf(1.0, 3 * weight))
        val v = fix.speedMs?.toDouble()
        val top = maxSpeed(leg.trip.departure.product)
        if (v != null && fix.accuracyM <= 50f && v > top) l *= exp(-(v - top) / params.topDecay)
        // Zurückgeblieben: Das Handy steht noch am Einstieg, die Bahn wäre selbst mit voller Verspätung (Spielraum)
        // schon weg. Dann sitzt man nicht drin. Ohne das sammelte jede abfahrende Bahn 60 % "eingestiegen" ein, und
        // nach drei Abfahrten am Bahnsteig war "zu Fuß" praktisch tot; die eigene Bahn hatte dann nichts mehr zum
        // Einsteigen. Stadtbahnen sind langsam, darum reicht der Vergleich über 90 s allein nicht.
        val board = leg.board.at
        if (board != null && fix.accuracyM <= 50f) {
            val late = leg.trip.expectedAt(fix.time - slack)
            val gone = late?.let { Geo.distanceM(it, board) } ?: 0.0
            val here = Geo.distanceM(fix.at, board)
            if (gone > params.leftGoneM + fix.accuracyM && here < params.leftHereM + fix.accuracyM) {
                l *= Math.pow(params.leftFactor, weight)
                detail[leg.key + "!"] = "left behind: tram ${gone.toInt()} m on, me ${here.toInt()} m from board"
            }
        }
        detail[leg.key] = "d=${best.toInt()} sigma=${sigma.toInt()} tol=${tolerance.toInt()} moved=${"%.3f".format(moved(leg, fix, slack, step))}" +
            (v?.let { " v=${"%.1f".format(it)}/${top.toInt()}" } ?: "") + (detail[leg.key + "!"]?.let { " $it" } ?: "") + " l=${"%.2e".format(l)}"
        return l
    }

    /**
     * Wie weit kam ich in den letzten 90 s, wie weit die Fahrt laut Fahrplan? Hängt nicht an der Luftlinie: Wer
     * am Bahnsteig steht, während die S-Bahn längst weiterfährt, sitzt nicht drin, egal wie krumm die Strecke ist.
     * Und wer fährt, während der Zug laut Fahrplan am Bahnhof steht, auch nicht. 200 m Spielraum für Kurven.
     */
    private fun moved(leg: ModelLeg, fix: Fix, slack: Duration, step: Duration): Double {
        val past = recent.lastOrNull { fix.time - it.time >= 90.seconds && fix.time - it.time <= 3.minutes } ?: return 1.0
        if (past.accuracyM > 100f || fix.accuracyM > 100f) return 1.0
        val window = fix.time - past.time
        val mine = Geo.distanceM(past.at, fix.at)
        var best = Double.MAX_VALUE
        var o = -slack
        while (o <= slack) {
            val a = leg.trip.expectedAt(fix.time - window + o)
            val b = leg.trip.expectedAt(fix.time + o)
            if (a != null && b != null) best = minOf(best, kotlin.math.abs(Geo.distanceM(a, b) - mine))
            o += step
        }
        if (best == Double.MAX_VALUE) return 1.0
        return gauss(max(0.0, best - 200.0), 300.0)
    }

    /** Der Anker zu Fuß folgt guten Ortungen; eine viel schlechtere ersetzt einen guten Anker nicht. */
    private fun nextAnchor(anchor: Fix?, fix: Fix): Fix {
        if (anchor == null) return fix
        val dt = (fix.time - anchor.time).inWholeMilliseconds / 1000.0
        return if (fix.accuracyM <= 2 * anchor.accuracyM + params.walkMs * dt) fix
        else anchor.copy(accuracyM = (anchor.accuracyM + params.walkMs * dt).toFloat(), time = fix.time)
    }

    /** Abfahrten der Halte rundherum vormerken, solange man (wahrscheinlich) zu Fuß ist. Höchstens jede Minute. */
    private suspend fun loadNearby(fix: Fix) {
        if (fix.accuracyM > 300f) return
        if (hyps.filter { !it.riding }.sumOf { it.w } < 0.02) return
        val moved = lastLoadAt?.let { Geo.distanceM(it, fix.at) > 150 } ?: true
        if (!moved && lastLoad?.let { fix.time - it < 1.minutes } == true) return
        lastLoad = fix.time
        lastLoadAt = fix.at
        val stations = runCatching { timetable.stationsNear(fix.at, 400.0) }.getOrDefault(emptyList()).take(4)
        for (st in stations) {
            val board = runCatching { timetable.departures(st, fix.time) }.getOrDefault(emptyList())
            board.filter { it.time >= fix.time - 1.minutes && it.time <= fix.time + 15.minutes }
                // Überschreiben, nicht nur ergänzen: Eine Abfahrt, die sich verspätet, fährt eben später.
                .forEach { pending[it.id + "@" + st.id] = Pending(st, it) }
        }
        // Vergangenes vergessen: Was vor zehn Minuten abgefahren ist, nimmt man nicht mehr.
        pending.values.removeAll { it.dep.time < fix.time - 10.minutes }
    }

    /**
     * Man fährt (zu Fuß unmöglich), aber im Modell sitzt man in keiner Fahrt, die hierher passt: dann eingestiegen,
     * als wir nicht hingesehen haben (App spät gestartet, Abfahrt im Funkloch). Fahrten rundherum, die laut Fahrplan
     * jetzt genau hier sind, kommen dazu. Einstieg ist der Halt, an dem gesucht wurde: genauer weiß es keiner.
     */
    private suspend fun rescueIfLost(fix: Fix) {
        if (fix.accuracyM > 50f) return
        val fits = hyps.filter { it.riding }.sumOf { it.w * aboard(it.current!!, fix) }
        val walking = hyps.filter { !it.riding }.sumOf { it.w * onFoot(it.anchor, fix) }
        if (fits > 0.01 || walking > 1e-3) return
        if (lastRescue?.let { fix.time - it < 1.minutes } == true) return
        lastRescue = fix.time
        val found = mutableListOf<CandidateTrip>()
        val stations = runCatching { timetable.stationsNear(fix.at, 1_500.0) }.getOrDefault(emptyList()).take(5)
        for (st in stations) {
            val board = runCatching { timetable.departures(st, fix.time - 8.minutes) }.getOrDefault(emptyList())
            for (d in board.filter { it.time <= fix.time && !it.cancelled }.take(20)) {
                val trip = load(Pending(st, d)) ?: continue
                if (trip.departure.id in banned) continue
                val at = trip.expectedAt(fix.time) ?: continue
                if (Geo.distanceM(at, fix.at) <= 400 && found.none { it.departure.id == trip.departure.id }) found += trip
            }
        }
        Trace.event("model.rescue", "found" to found.map { it.departure.line + " " + it.departure.id })
        if (found.isEmpty()) return
        rescues++
        val base = hyps.filter { !it.riding }.maxByOrNull { it.w } ?: return
        for (trip in found) hyps += Hyp(base.legs + ModelLeg(trip), 0.5 / found.size, null)
        for (h in hyps) h.w *= max(likelihood(h, fix), FLOOR)
        normalize()
    }

    /**
     * Vor dem Einsteigen: welche Abfahrt man wohl nehmen will. Je näher man an ihrem Halt steht und je eher sie
     * fährt, desto weiter vorn. Fährt eine ab und man steht noch da, fällt sie heraus und die nächste rückt auf.
     * Nur eine Vorschau fürs Auge, entschieden wird erst mit der Abfahrt. Wie die Anzeigetafel, nur ehrlicher.
     */
    private var lastProspectTrace: Instant? = null

    var prospects: List<Prospect> = emptyList()
        private set

    /** [status]: null = kommt noch, [DEPARTING] = fährt gerade ab (wird geprüft), [MISSED] = abgefahren, ohne einen. */
    data class Prospect(val trip: CandidateTrip, val share: Double, val status: String? = null)

    private suspend fun updateProspects(fix: Fix) {
        // Kein Tor auf "zu Fuß": Am Bahnsteig hält das Modell kurz jeden abfahrenden Zug für möglich, bis er weg ist.
        // Angezeigt wird das Rennen ohnehin nur im Wartezustand.
        if (fix.accuracyM > 150f) return
        val near = { p: Pending -> max(gauss(Geo.distanceM(p.station.center, fix.at), fix.accuracyM + 60.0), 1e-4) }
        val candidates = pending.values.filter { !it.dep.cancelled && it.dep.id !in banned }
            .groupBy { it.dep.id }.map { (_, v) -> v.maxBy(near) }
        // Steht man direkt an einem reinen Bushalt (Bussteig 4 statt Hbf), nimmt man eher keinen ICE. Der Hbf ist nur
        // 100 m weiter, aber vom Bussteig fährt ja auch keiner Richtung Berlin. Glaubt man zumindest.
        val closest = candidates.groupBy { it.station.id }.values
            .minByOrNull { Geo.distanceM(it.first().station.center, fix.at) }
        // Träwelling hängt an "Bussteig 4" gern die ganze Tafel des Hbf. Dann verrät es eben der Name.
        val busName = Regex("""bussteig|\bzob\b|busbahnhof|\bbstg\b""", RegexOption.IGNORE_CASE)
        val atBusStop = closest != null &&
            (closest.all { it.dep.onRoad } || busName.containsMatchIn(closest.first().station.name)) &&
            Geo.distanceM(closest.first().station.center, fix.at) <= 80.0 + fix.accuracyM
        val fits = { p: Pending -> if (atBusStop && !p.dep.onRoad) 0.2 else 1.0 }
        if (lastProspectTrace?.let { fix.time - it < 1.minutes } != true) {
            lastProspectTrace = fix.time
            Trace.event(
                "model.prospects", "at" to fix.time.toString(), "busStop" to atBusStop,
                "stations" to candidates.groupBy { it.station.name }.map { (n, v) ->
                    "$n ${Geo.distanceM(v.first().station.center, fix.at).toInt()} m, ${v.count { it.dep.onRoad }}/${v.size} road"
                },
            )
        }
        val live = mutableListOf<Triple<Pending, Double, String?>>()
        val missed = mutableListOf<Pending>()
        // Fahrten, in denen das Modell den Fahrgast schon sitzen sieht: die sind genommen, egal was die Uhr sagt.
        val aboard = hyps.filter { it.riding }.groupBy { it.current!!.trip.departure.id }.mapValues { (_, v) -> v.sumOf { it.w } }
        for (p in candidates) {
            val until = (p.dep.time - fix.time).inWholeSeconds / 60.0
            when {
                until > 15.0 || until < -6.0 -> Unit
                (aboard[p.dep.id] ?: 0.0) >= 0.05 && until < 0.5 -> live += Triple(p, 0.6 * fits(p), DEPARTING)
                // Erst nach drei Minuten und nur, wenn man noch dasteht: nicht genommen. Vorher hieß es nach 45 s
                // "verpasst", und die 302 fuhr mit zwei Minuten Verspätung samt Fahrgast ab. Ganz wie im echten Leben.
                until < -3.0 -> if (near(p) > 0.05) missed += p
                until < 0.5 -> live += Triple(p, 0.6 * near(p) * fits(p), DEPARTING)
                else -> live += Triple(p, exp(-until / 5.0) * near(p) * fits(p), null)
            }
        }
        val top = live.sortedByDescending { it.second }.take(5)
        val loaded = top.mapNotNull { (p, s, st) -> load(p)?.let { Triple(it, s, st) } }
        val total = loaded.sumOf { it.second }
        prospects = (if (total > 0) loaded.map { (t, s, st) -> Prospect(t, s / total, st) } else emptyList()) +
            missed.sortedByDescending { it.dep.time }.take(2).mapNotNull { p -> load(p)?.let { Prospect(it, 0.0, MISSED) } }
    }

    /** Vom Menschen gestrichen: Diese Fahrt gibt es für diese Reise nicht, auch nicht als frühere Geschichte. */
    private val banned = mutableSetOf<String>()

    fun exclude(departureId: String) {
        banned += departureId
        hyps.removeAll { h -> h.legs.any { it.trip.departure.id == departureId } }
        // Nichts mehr übrig: wieder zu Fuß am letzten Ort. Die Rettung sucht dann, worin man wirklich sitzt.
        if (hyps.isEmpty()) recent.lastOrNull()?.let { hyps += Hyp(emptyList(), 1.0, it) }
        lastRescue = null
        normalize()
    }

    // ---------------------------------------------------------------- Rütteln

    /** Die Fenster der letzten drei Minuten. */
    private val shakes = ArrayDeque<AutopilotInput.Shaking>()

    /** Seit wann ununterbrochen gegangen wird. */
    fun walkingFor(now: Instant): Duration = shakes.takeLastWhile { it.shake == Shake.Walking }.firstOrNull()
        ?.let { now - it.time + ShakeWindows.SECONDS.seconds } ?: Duration.ZERO

    /** Wie lange das Handy in den letzten [window] gerollt ist. */
    fun rolledIn(window: Duration, now: Instant): Duration =
        (shakes.count { it.shake == Shake.Rolling && now - it.time <= window } * ShakeWindows.SECONDS).seconds

    /** Jede Möglichkeit muss auch erklären, was das Handy gespürt hat (siehe [MotionFit]). */
    private fun onShake(input: AutopilotInput.Shaking) {
        shakes.addLast(input)
        while (input.time - shakes.first().time > 3.minutes) shakes.removeFirst()
        if (hyps.isEmpty()) return
        val foot = MotionFit.onFoot(input.shake, params.shakeTemper)
        for (h in hyps) {
            val leg = h.legs.lastOrNull()
            val fit = h.fit
            h.w *= if (leg == null || fit == null) foot else fit.explain(leg, input.time, input.shake, params.shakeTemper)
        }
        normalize()
        Trace.event("model.shake", "at" to input.time.toString(), "shake" to input.shake.name, "riding" to belief().riding)
    }

    // ---------------------------------------------------------------- Mitfahrer (Teil B)

    /**
     * Ein Handy neben uns, das seit einigen Halten mit uns fährt, ist sich über seine Fahrt sicher. Starker Hinweis,
     * aber gedeckelt: Ein gefälschtes Signal verschiebt Gewichte nur, es bucht nie allein.
     */
    private fun onPeer(input: AutopilotInput.PeerSays) {
        val factor = 1.0 + params.peerMax * input.confidence.coerceIn(0.0, 1.0)
        var hit = false
        for (h in hyps) {
            val leg = h.current ?: continue
            // Die Kennung wechselt alle 10 Minuten: die jetzige oder die eben abgelaufene.
            val id = leg.trip.departure.id
            if (input.tripTag == tripTag(id, bucket(input.time)) || input.tripTag == tripTag(id, bucket(input.time) - 1)) {
                h.w *= factor
                hit = true
            }
        }
        if (hit) normalize()
        Trace.event("model.peer", "tag" to input.tripTag, "confidence" to input.confidence, "matched" to hit)
    }

    // ---------------------------------------------------------------- Ergebnis

    fun belief(): ModelBelief {
        val total = hyps.sumOf { it.w }.takeIf { it > 0 } ?: 1.0
        val riding = hyps.filter { it.riding }.sumOf { it.w } / total
        val current = hyps.filter { it.riding }.groupBy { it.current!!.key }
            .map { (_, hs) -> hs.first().current!! to hs.sumOf { it.w } / total }
            .sortedByDescending { it.second }
        // Ausgestiegen: Es zählt, welche Fahrt bis wohin. Wo genau eingestiegen, entscheidet der wahrscheinlichste Einstieg.
        val finished = hyps.filter { !it.riding && it.legs.isNotEmpty() }.sortedByDescending { it.w }
            .groupBy { it.legs.last().let { l -> "${l.trip.departure.id}>${l.exitStop?.stationId}" } }
            .map { (_, hs) -> hs.first().legs.last() to hs.sumOf { it.w } / total }
            .sortedByDescending { it.second }
        val paths = hyps.sortedByDescending { it.w }
            .groupBy { h -> h.legs.joinToString("|") { "${it.trip.departure.id}>${it.exitStop?.stationId}" } }
            .map { (_, hs) -> hs.first().legs to hs.sumOf { it.w } / total }
            .sortedByDescending { it.second }.take(20)
        return ModelBelief(riding, current, finished, paths)
    }

    /** Kennung der wahrscheinlichsten Fahrt jetzt und wie sicher: das, was per Bluetooth an Mitfahrer geht. */
    fun leadingTag(now: Instant): Pair<Int, Double>? =
        belief().current.firstOrNull()?.let { (leg, p) -> tripTag(leg.trip.departure.id, bucket(now)) to p }

    // ---------------------------------------------------------------- Haushalt

    private fun normalize() {
        val total = hyps.sumOf { it.w }
        if (total <= 0.0 || total.isNaN()) {
            hyps.forEach { it.w = 1.0 / hyps.size }
            return
        }
        hyps.forEach { it.w /= total }
    }

    /** Gleiche Geschichte, gleiche Möglichkeit: zusammenlegen. Wer die Uhr zweimal teilt, darf nicht doppelt zählen. */
    private fun merge() {
        val byKey = LinkedHashMap<String, Hyp>()
        for (h in hyps) {
            val k = h.signature
            val have = byKey[k]
            if (have == null) byKey[k] = h else {
                if (h.w > have.w) { have.anchor = h.anchor ?: have.anchor; have.fit = h.fit ?: have.fit }
                have.w += h.w
            }
        }
        hyps = byKey.values.toMutableList()
        normalize()
    }

    private fun prune() {
        merge()
        val top = hyps.maxOfOrNull { it.w } ?: return
        val n = hyps.size
        hyps.removeAll { it.w < top * 1e-9 }
        if (hyps.size < n) Trace.event("model.prune", "removed" to n - hyps.size, "left" to hyps.size)
        if (hyps.size > params.maxHyps) hyps = hyps.sortedByDescending { it.w }.take(params.maxHyps).toMutableList()
        normalize()
    }

    private fun trace(t: Instant) {
        val b = belief()
        val top = b.current.take(3).joinToString { (l, p) -> "${l.trip.departure.line}@${l.board.name}:${"%.2f".format(p)}" }
        val done = b.finished.firstOrNull()?.let { (l, p) -> "${l.trip.departure.line}>${l.exitStop?.name}:${"%.2f".format(p)}" }
        val key = "${"%.1f".format(b.riding)}|$top|$done"
        lastTraced = key
        lastTracedAt = t
        // Jedes Mal, nicht nur bei Änderung: Zum Debuggen zählt jede Kleinigkeit.
        Trace.event("model.belief", "at" to t.toString(), "riding" to b.riding, "current" to top, "finished" to done, "hyps" to hyps.size,
            "all" to hyps.sortedByDescending { it.w }.take(12).map { "${"%.3e".format(it.w)} ${it.signature.take(160)}" },
            "paths" to b.paths.take(3).map { (p, w) -> "${"%.3f".format(w)} " + p.joinToString(" → ") { l -> "${l.trip.departure.line}@${l.board.name}>${l.exitStop?.name ?: "…"}" } })
    }

    companion object {
        /** Gehtempo mit Reserve (zügig, mit Rolltreppe), Meter pro Sekunde. */

        /** Untergrenze im Fahrzeug, weit neben der Strecke: Eine Umleitung ist unwahrscheinlich, aber nie unmöglich. */
        private const val FLOOR = 1e-12
        /** Ein sicherer Mitfahrer verfünffacht höchstens: genug, um Gleichstände zu lösen, zu wenig für allein. */

        const val DEPARTING = "departing"
        const val MISSED = "missed"

        private fun gauss(d: Double, sigma: Double) = exp(-0.5 * (d / sigma) * (d / sigma))

        private fun maxSpeed(product: String?): Double = when (product) {
            "bus", "tram", "ferry", "taxi" -> 25.0
            "subway" -> 30.0
            "suburban", "regional", "regionalExp" -> 50.0
            else -> 90.0
        }

        /** Zehn-Minuten-Fenster seit 1970: Darin bleibt die Kennung einer Fahrt gleich. */
        fun bucket(t: Instant): Long = t.epochSeconds / 600

        /**
         * Kennung einer Fahrt für Mitfahrer: die ersten 4 Byte von SHA-256 über Fahrt-ID und Zeitfenster. Gleich auf
         * jedem Handy, aber ohne die Fahrt zu nennen, und alle 10 Minuten eine andere. Wer daneben sitzt, könnte sie
         * mit dem Fahrplan erraten. Der sitzt dann allerdings ohnehin in derselben Bahn.
         */
        fun tripTag(id: String, bucket: Long): Int {
            val h = java.security.MessageDigest.getInstance("SHA-256").digest("$id|$bucket".toByteArray())
            return ((h[0].toInt() and 0xff) shl 24) or ((h[1].toInt() and 0xff) shl 16) or ((h[2].toInt() and 0xff) shl 8) or (h[3].toInt() and 0xff)
        }
    }
}
