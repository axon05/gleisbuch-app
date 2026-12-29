package io.github.axon05.gleisbuch.app.autopilot

import kotlin.math.exp
import kotlin.math.max
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Ein Abschnitt im Modell: Fahrt, Einstieg ([CandidateTrip.boardIndex]) und, wenn schon ausgestiegen, Ausstieg. */
data class ModelLeg(
    val trip: CandidateTrip,
    val exit: Int? = null,
    /** So viel später als gemeldet ist sie unterwegs. Der Fahrplan weiß davon nichts, die Ortung schon. */
    val late: Duration = Duration.ZERO,
    /** Was die ungemeldete Abweichung beim Einsteigen gekostet hat. Bestätigen die Live-Zeiten sie, gibt es das zurück. */
    val toll: Double = 1.0,
) {
    val key: String get() = "${trip.departure.id}@${trip.boardIndex}"
    val board: TripStop get() = trip.stops[trip.boardIndex]
    val exitStop: TripStop? get() = exit?.let { trip.stops[it] }

    /** Wo die Fahrt um [time] ist, samt ihrer unbekannten Verspätung. */
    fun expectedAt(time: Instant): LatLon? = trip.expectedAt(time - late)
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
    private class Hyp(
        var legs: List<ModelLeg>, var w: Double, var anchor: Fix?, var fit: MotionFit? = null,
        /** Sitzt in etwas, das wir nicht kennen. Ohne diese Möglichkeit bekommt der am wenigsten falsche Zug 100 %. */
        val stranger: Boolean = false,
    ) {
        val riding: Boolean get() = stranger || legs.lastOrNull()?.let { it.exit == null } == true
        val current: ModelLeg? get() = legs.lastOrNull()?.takeIf { it.exit == null }
        val signature: String get() = legs.joinToString("|") { "${it.key}>${it.exit}" + if (it.late.absoluteValue >= 1.minutes || it.late > Duration.ZERO) "+${it.late.inWholeMinutes}" else "" } + if (stranger) "?" else if (riding) "~" else "."
    }

    /** Abfahrt in der Nähe, die man vielleicht nimmt: Fahrt wird erst geladen, wenn es so weit ist. */
    private data class Pending(
        val station: StationArea,
        val dep: BoardDeparture,
        /** War laut Tafel schon weg, als wir sie zum ersten Mal sahen: zählt nur, falls sie doch noch dasteht. */
        val gone: Boolean = false,
    )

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

    /** Wie sehr das Modell glaubt, dass es etwas Unbekanntes ist: ein Auto, ein Roller, ein Zug ohne Fahrplan. */
    fun strangers(): Double = hyps.filter { it.stranger }.sumOf { it.w } / (hyps.sumOf { it.w }.takeIf { it > 0 } ?: 1.0)

    /** Alle schon geladenen Fahrten, für den Blick zurück ([LookBack]). Lädt nichts nach. */
    fun loaded(): List<CandidateTrip> = tripCache.values.filterNotNull().filter { it.departure.id !in banned }.distinctBy { it.departure.id }
    private val loadedFor = HashMap<String, Instant>()
    private var lastTraced: String? = null
    /** Warum eine Fahrt zur letzten Ortung passt oder nicht: Abstand, Streuung, Bewegung, zurückgeblieben. */
    private val detail = HashMap<String, String>()
    private var lastTracedAt: Instant? = null

    /** Wie oft das Modell keine gute Erklärung hatte und rundherum suchen musste. */
    var rescues = 0
        private set

    /** Alles seit dem Start, solange noch nie ein Fahrplan da war. Danach leer und null. */
    private var unread: ArrayDeque<AutopilotInput>? = ArrayDeque()

    suspend fun observe(input: AutopilotInput) {
        take(input)
        val log = unread ?: return
        log.addLast(input)
        while (input.time - log.first().time > 10.minutes) log.removeFirst()
        if (online) {
            unread = null
            if (input.time - log.first().time >= 45.seconds) readAgain(log)
        }
    }

    private var online = false

    /**
     * Ohne Netz gestartet, im U-Bahnhof zum Beispiel: Gespürt hat das Handy alles, nur wusste es nicht, was dort
     * abfuhr. Jetzt ist der Fahrplan da, auch der von vorhin. Also noch einmal von vorn, diesmal mit Tafel.
     */
    private suspend fun readAgain(log: List<AutopilotInput>) {
        Trace.event("model.again", "from" to log.first().time.toString(), "inputs" to log.size)
        hyps.clear(); recent.clear(); shakes.clear(); halts.clear(); steppedOut.clear(); transfers.clear()
        lastTime = null; lastFixAt = null; lastLoad = null; lastLoadAt = null; lastRescue = null; lastStood = null; lateFor = null
        lastSlip = null; lastRejoin = null; drivenAt = null; steppedAt = null; countedAt = null; stilledAt = null; rolledAt = null
        for (input in log) take(input)
    }

    private suspend fun take(input: AutopilotInput) {
        val t = input.time
        advance(t)
        when (input) {
            is AutopilotInput.Position -> { onFix(input.fix); checkTransfers(input.fix.time) }
            is AutopilotInput.PeerSays -> onPeer(input)
            is AutopilotInput.Shaking -> onShake(input)
            is AutopilotInput.Steps -> {
                steppedAt = input.time
                countedAt = input.time
            }
            is AutopilotInput.VehicleStop -> feltStop(input.from, input.time)
            else -> Unit
        }
        if (input !is AutopilotInput.Position && recent.lastOrNull()?.let { t - it.time >= BLIND_AFTER } == true) checkTransfers(t, blind = true)
        trace(t)
    }

    /** Frische Zeiten in alle Geschichten und den Zwischenspeicher eintragen, sonst rechnet das Modell mit alten Verspätungen. */
    fun updateTimes(departureId: String, stops: List<TripStop>) {
        if (leaps(departureId, stops)) return
        for (h in hyps) if (h.legs.any { it.trip.departure.id == departureId }) {
            val before = h.current
            h.legs = h.legs.map { if (it.trip.departure.id == departureId) it.retimed(stops) else it }
            val after = h.current ?: continue
            if (before != null && after != before) h.w *= secondLook(before, after) * cancelledNow(before, after)
            // Die Tafel meldet jetzt selbst, was nur vermutet war: Der Abschlag dafür fällt weg.
            if (after.toll < 1.0 && after.late.absoluteValue < 30.seconds) {
                h.w /= after.toll
                h.legs = h.legs.dropLast(1) + after.copy(toll = 1.0)
            }
        }
        comeBack(departureId, stops)
        normalize()
        for ((k, t) in tripCache.entries.toList()) if (t?.departure?.id == departureId) tripCache[k] = t.withTimes(stops)
    }

    /** Unglaubliche Meldungen, die noch auf eine zweite warten: seit wann, und um wie viel sie springen. */
    private val doubted = HashMap<String, Pair<Instant, Duration>>()

    /**
     * Fünfzig Minuten Verspätung, und eine Meldung später fährt der Zug angeblich pünktlich: Dann ist meist die Tafel
     * kaputt, nicht der Zug. Sitzen wir laut Ortung gut in ihm, zählt so ein Sprung erst, wenn er sich eine Weile hält.
     */
    private fun leaps(id: String, stops: List<TripStop>): Boolean {
        val now = lastTime ?: return false
        val own = hyps.filter { it.current?.trip?.departure?.id == id }
        if (own.sumOf { it.w } < params.sure) { doubted.remove(id); return false }
        val leg = own.maxBy { it.w }.current!!
        val fresh = leg.trip.withTimes(stops).stops
        // Gemessen am nächsten Halt vor uns: Was schon vorbei ist, darf ruhig nachgetragen werden.
        val k = (leg.trip.boardIndex + 1..leg.trip.stops.lastIndex).firstOrNull { i -> leg.trip.stops[i].arrival?.let { it + leg.late > now } == true } ?: return false
        val jump = fresh[k].arrival?.let { it - leg.trip.stops[k].arrival!! } ?: return false
        if (jump.absoluteValue <= params.leapMin.minutes) { doubted.remove(id); return false }
        val since = doubted[id]?.takeIf { (it.second - jump).absoluteValue <= 2.minutes }?.first ?: now
        doubted[id] = since to jump
        if (now - since >= params.leapHoldS.seconds) return false
        Trace.event("model.leap", "line" to leg.trip.departure.line, "id" to id, "jump" to jump.inWholeSeconds)
        return true
    }

    /** Neue Zeiten. Was wir schon als unbekannte Verspätung geführt haben, steckt jetzt in ihnen und zählt nicht doppelt. */
    private fun ModelLeg.retimed(stops: List<TripStop>): ModelLeg {
        val fresh = trip.withTimes(stops)
        val was = board.departure
        val now = fresh.stops[trip.boardIndex].departure
        val moved = if (was != null && now != null) now - was else Duration.ZERO
        // Zu früh los (negativ) wird genauso eingeholt wie zu spät, aber nie ins Gegenteil verkehrt.
        val rest = (late - moved).let { if (late < Duration.ZERO) it.coerceIn(late, Duration.ZERO) else it.coerceIn(Duration.ZERO, late) }
        return copy(trip = fresh, late = rest)
    }

    /**
     * Frische Live-Zeiten gelten auch rückwärts: Meldet der Zug, dass er erst um 14:05 abfuhr, und das Handy war um
     * 14:03 schon einen Kilometer weit weg, saß man nicht drin. Die Ortungen seit dem Einstieg werden darum mit den
     * alten und den neuen Zeiten verglichen, das Verhältnis kommt aufs Gewicht. Wie ein Alibi, das nachträglich platzt.
     */
    private fun secondLook(before: ModelLeg, after: ModelLeg): Double {
        val dep = listOfNotNull(before.board.departure?.plus(before.late), after.board.departure?.plus(after.late)).minOrNull() ?: return 1.0
        val stops = halts.sumOf { h -> Math.log(haltFit(after, h)) - Math.log(haltFit(before, h)) }
        // Die Tafel meldet, was das Handy längst selbst gemessen hat: Das bestätigt die Fahrt und ist kein geplatztes Alibi.
        val was = before.board.departure?.plus(before.late)
        val confirmed = before.late >= 2.minutes && was != null && after.board.departure?.plus(after.late)?.let { (it - was).absoluteValue <= 90.seconds } == true
        val past = pastFit(after, dep) { Math.log(inPlace(before, it)) }.let { if (confirmed) max(it, 0.0) else it }
        Trace.event("model.second", "trip" to after.trip.departure.id, "late" to "${before.late.inWholeSeconds}>${after.late.inWholeSeconds}", "past" to past, "halts" to stops)
        return exp((past + stops).coerceIn(-14.0, 14.0))
    }

    /** Wie viel besser als [other] die Fahrt die Ortungen seit [from] erklärt (Logarithmus), 30 s zählen als ein Beweis. */
    private fun pastFit(leg: ModelLeg, from: Instant? = leg.board.departure?.plus(leg.late), other: (Fix) -> Double): Double {
        if (from == null) return 0.0
        var sum = 0.0
        var last: Instant? = null
        for (f in recent) {
            if (f.time < from || f.accuracyM > 100f) continue
            val share = last?.let { ((f.time - it).inWholeMilliseconds / (params.temperS * 1000.0)).coerceIn(0.0, 1.0) } ?: 0.0
            last = f.time
            if (share > 0.0) sum += share * (Math.log(inPlace(leg, f)) - other(f))
        }
        return sum
    }

    /** Ein Halt, wie ihn das Handy erlebt hat: wo (ohne GPS unbekannt), ab wann es stand und wann es wieder losging. */
    private data class Halt(val at: LatLon?, val arrived: Instant, val left: Instant? = null, val counted: Boolean = false)

    private val halts = ArrayDeque<Halt>()

    /** Wann das Rütteln zuletzt umschlug: Es merkt das Anfahren früher als eine Ortung alle paar Sekunden. */
    private var stilledAt: Instant? = null
    private var rolledAt: Instant? = null

    /**
     * Zwei Züge auf derselben Strecke unterscheiden sich fast nur daran, in welcher Minute sie wo halten. Aus der Lage
     * allein sieht man das nicht, ohne Linienverlauf hat sie kilometerweit Spielraum. Also wie der Fahrgast mit Blick
     * auf die Bahnhofsuhr: Wann standen wir, wann ging es weiter, und welcher Zug behauptet das auch von sich?
     */
    private fun watchHalt(fix: Fix) {
        val v = fix.speedMs ?: return
        if (fix.accuracyM > 100f) return
        val open = halts.lastOrNull()?.takeIf { it.left == null }
        when {
            v < 1f && open == null -> halts.addLast(Halt(fix.at, sooner(stilledAt, fix.time)))
            v < 1f && open != null && !open.counted && fix.time - open.arrived >= 15.seconds -> change(open, open.copy(counted = true))
            // Kurz gezuckt oder schon wieder unterwegs, bevor es als Halt zählte: vergessen.
            v > 4f && open != null && !open.counted -> halts.removeLast()
            v > 4f && open != null -> change(open, open.copy(left = sooner(rolledAt, fix.time)))
        }
        while (halts.size > 12) halts.removeFirst()
    }

    /** Das Rütteln gilt, wenn es kurz vor der Ortung umschlug; sonst gehört es zu etwas anderem. */
    private fun sooner(felt: Instant?, seen: Instant): Instant = felt?.takeIf { it <= seen && seen - it <= 20.seconds } ?: seen

    private fun feelTurn(input: AutopilotInput.Shaking) {
        val before = shakes.lastOrNull()?.shake
        val since = input.time - ShakeWindows.SECONDS.seconds
        if (input.shake == Shake.Still && before != Shake.Still) stilledAt = since
        if (input.shake == Shake.Rolling && before != Shake.Rolling) rolledAt = since
    }

    /**
     * Die Beschleunigung hat einen ganzen Halt gespürt (Bremsen, Stehen, Anfahren), genauer als jede Ortung. Sah ihn
     * auch das GPS, werden seine Zeiten damit nachgeschärft. Im Tunnel ist es der einzige Zeuge, dann eben ohne Ort.
     */
    private fun feltStop(from: Instant, to: Instant) {
        val seen = halts.lastOrNull { h -> (h.arrived - from).absoluteValue <= 30.seconds && h.left?.let { (it - to).absoluteValue <= 30.seconds } == true }
        val blind = recent.lastOrNull { it.accuracyM <= 100f }?.let { from - it.time > 20.seconds } != false
        when {
            seen != null -> change(seen, seen.copy(arrived = from, left = to))
            blind && to - from >= 15.seconds -> {
                val felt = Halt(null, from, to, counted = true)
                halts.addLast(felt)
                change(null, felt)
            }
        }
    }

    /** Ein Halt ist neu oder genauer bekannt: Alle Fahrten werden daran gemessen, im Vergleich zu der, die am besten passt. */
    private fun change(old: Halt?, new: Halt) {
        if (old != null) halts.indexOfFirst { it === old }.let { if (it >= 0) halts[it] = new }
        val fits = hyps.mapNotNull { h -> h.current?.let { leg -> h to haltFit(leg, new) / (old?.let { haltFit(leg, it) } ?: 1.0) } }
        val best = fits.maxOfOrNull { it.second } ?: return
        for ((h, fit) in fits) h.w *= fit / best
        if (new.left != null) Trace.event("model.halt", "arrived" to new.arrived.toString(), "left" to new.left.toString(), "gps" to (new.at != null))
        normalize()
    }

    /**
     * Passt der erlebte Halt zu den Zeiten der Fahrt? Gemeldet wird die angefangene Minute, die Abfahrt liegt also im
     * Schnitt eine halbe dahinter. Bus und Tram zählen viel weicher: An der Ampel halten sie ständig irgendwo.
     */
    private fun haltFit(leg: ModelLeg, halt: Halt): Double {
        if (!halt.counted) return 1.0
        val floor = if (leg.trip.departure.onRoad) params.haltFloorRoad else params.haltFloor
        val sigma = if (leg.trip.departure.onRoad) params.haltSigmaRoadS else params.haltSigmaS
        val stops = leg.trip.stops
        val all = leg.trip.boardIndex..stops.lastIndex
        val k = if (halt.at != null) all.firstOrNull { i -> stops[i].at?.let { Geo.distanceM(it, halt.at) <= (if (leg.trip.departure.onRoad) 60 else 400) } == true }
            else {
                // Ohne Ort sagt nur die Uhr, welcher Halt es war. Das Warten vor der Abfahrt gehört zum Einstieg, und was zu
                // keinem Halt passt, war ein Signal oder die Hosentasche.
                val leaves = leg.board.departure?.plus(leg.late)
                val boarded = leaves != null && halt.left?.let { (it - leaves).absoluteValue <= 2.minutes } == true
                if (boarded) leg.trip.boardIndex else all.drop(1).firstOrNull { i -> stops[i].arrival?.let { (it + leg.late - halt.arrived).absoluteValue <= 2.minutes } == true }
            }
        if (k == null) return if (halt.at != null && !leg.trip.departure.onRoad) params.haltElsewhere else 1.0
        fun fit(seen: Instant, told: Instant?, middle: Double): Double {
            val off = told?.let { (seen - it - leg.late).inWholeMilliseconds / 1000.0 - middle } ?: return 1.0
            return floor + (1 - floor) * exp(-0.5 * (off / sigma) * (off / sigma))
        }
        // Am Einstieg zählt nur, wann es losging: Wie lange man vorher dort stand, sagt nichts über den Zug.
        val came = if (k == leg.trip.boardIndex) 1.0 else fit(halt.arrived, stops[k].arrival, 15.0)
        return came * (halt.left?.let { fit(it, stops[k].departure, 30.0) } ?: 1.0)
    }

    // ---------------------------------------------------------------- Schattenplätze

    /** Was beim Losfahren auch hätte abfahren können. Bleibt bis zum Ausstieg im Blick, auch wenn es ausgeschieden ist. */
    private val shadows = LinkedHashMap<String, CandidateTrip>()

    private suspend fun watchOthers(at: Instant) {
        shadows.clear()
        val near = pending.values.filter { p ->
            p.dep.id !in banned && p.dep.planned <= at + 1.minutes && (p.dep.time - at).absoluteValue <= 10.minutes &&
                nearness(p.station, at) >= params.proxCut
        }.groupBy { it.dep.id }.values.map { it.first() }.sortedBy { (it.dep.time - at).absoluteValue }
        for (p in near) load(p)?.let { if (!it.departure.onRoad) shadows[it.departure.id] = it }
    }

    /** Fahrten auf unserem Weg, die gerade nicht im Rennen sind: Auch sie brauchen frische Live-Zeiten. */
    fun others(): List<CandidateTrip> {
        val lead = hyps.filter { it.riding && !it.stranger }.maxByOrNull { it.w }?.current ?: return emptyList()
        return shadows.values.filter { it.departure.id != lead.trip.departure.id && weightOf(it.departure.id) < OUT && sameWay(it, lead) }
    }

    private fun weightOf(id: String): Double = hyps.filter { it.current?.trip?.departure?.id == id }.sumOf { it.w }

    /** Fährt [trip] vom selben Einstieg aus auch den nächsten Halt an, an dem [lead] hält oder schon hielt? */
    private fun sameWay(trip: CandidateTrip, lead: ModelLeg): Boolean {
        val mine = lead.trip.stops.drop(lead.trip.boardIndex + 1).take(3).mapNotNull { it.at }
        return trip.stops.drop(trip.boardIndex + 1).any { s -> s.at?.let { a -> mine.any { Geo.distanceM(it, a) <= 400 } } == true } &&
            recent.lastOrNull()?.let { fix -> trip.routeDistance(fix.at)?.let { (d, allowed) -> d <= allowed } } == true
    }

    /**
     * Neue Live-Zeiten für einen Zug, der draußen war: Hätte er damit genauso gut gepasst wie der, in dem wir zu sitzen
     * glauben? Dann ist er wieder dabei, mit dem Gewicht, das ihm von Anfang an zugestanden hätte.
     */
    private fun comeBack(id: String, stops: List<TripStop>) {
        val trip = shadows[id]?.withTimes(stops) ?: return
        shadows[id] = trip
        if (weightOf(id) >= OUT) return
        val lead = hyps.filter { it.riding && !it.stranger }.maxByOrNull { it.w } ?: return
        val own = lead.current ?: return
        if (own.trip.departure.id == id || !sameWay(trip, own)) return
        val leg = ModelLeg(trip)
        val dep = listOfNotNull(leg.board.departure, own.board.departure?.plus(own.late)).minOrNull() ?: return
        val score = pastFit(leg, dep) { Math.log(inPlace(own, it)) } + halts.sumOf { Math.log(haltFit(leg, it)) - Math.log(haltFit(own, it)) }
        if (score < -3.0) return
        hyps.removeAll { it.current?.trip?.departure?.id == id }
        hyps += Hyp(lead.legs.dropLast(1) + leg, lead.w * exp(score.coerceAtMost(3.0)), null)
        Trace.event("model.back", "line" to trip.departure.line, "id" to id, "score" to score)
    }

    /** Nur die Lage: Passt [fix] dorthin, wo die Fahrt gerade ist? */
    private fun inPlace(leg: ModelLeg, fix: Fix): Double {
        val road = leg.trip.departure.onRoad
        val slack = (if (road) params.slackRoadS else params.slackRailS).seconds
        val best = (-3..3).mapNotNull { leg.expectedAt(fix.time + slack * it / 3)?.let { p -> Geo.distanceM(p, fix.at) } }.minOrNull() ?: return 0.5
        return params.detour + (1 - params.detour) * gauss(best, spread(leg, fix))
    }

    /** Wie weit daneben noch normal ist: Ortung, Strecke und, ohne Linienverlauf, die Luftlinie. */
    private fun spread(leg: ModelLeg, fix: Fix): Double {
        val (aside, straight) = leg.trip.routeDistance(fix.at) ?: (0.0 to 400.0)
        // Die Luftlinie stimmt an beiden Enden und irrt höchstens in der Mitte: Kurz hinter dem Halt fährt keine Bahn schon
        // einen Kilometer quer daneben, auch wenn der nächste Halt weit weg ist. Früher oder später auf der Strecke ist sie oft.
        // Nur in Fahrt: In der Bahnhofshalle springt die Ortung im Stehen hunderte Meter weit.
        val end = if (leg.trip.departure.onRoad || leg.trip.route != null || (fix.speedMs ?: 0f) < 4f) null else
            leg.trip.stops.drop(leg.trip.boardIndex).mapNotNull { it.at }.minOfOrNull { Geo.distanceM(it, fix.at) }
        val near = end?.let { max(ASIDE_M, it * ASIDE_SHARE) }
        val tolerance = if (near != null && aside > near) minOf(straight, near) else straight
        return max(fix.accuracyM.toDouble(), 15.0) + (if (leg.trip.departure.onRoad) params.sigmaRoadM else params.sigmaRailM) + if (tolerance > 150.0) tolerance else 0.0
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

    /**
     * Gegenstück zu [leave]: Der Umstieg war ein Irrtum, man sitzt noch in [trip]. Wer im Modell dort ausgestiegen ist,
     * steigt wieder ein. Ein kleiner Rest bleibt draußen, falls man doch umgestiegen ist, nur in etwas anderes.
     */
    fun resume(trip: CandidateTrip) {
        val id = trip.departure.id
        val add = mutableListOf<Hyp>()
        for (h in hyps) {
            val leg = h.legs.lastOrNull()?.takeIf { it.trip.departure.id == id && it.exit != null } ?: continue
            add += Hyp(h.legs.dropLast(1) + leg.copy(exit = null), h.w, recent.lastOrNull(), h.fit?.copy())
        }
        // Alle Geschichten mit dieser Fahrt können schon weggefallen sein: dann eine neue, ab dem bekannten Einstieg.
        if (add.isEmpty() && hyps.none { it.current?.trip?.departure?.id == id }) add += Hyp(listOf(ModelLeg(trip)), 1.0, recent.lastOrNull())
        hyps.addAll(add)
        val (aboard, rest) = hyps.partition { it.current?.trip?.departure?.id == id }
        val a = aboard.sumOf { it.w }
        val r = rest.sumOf { it.w }
        if (a > 0) aboard.forEach { it.w *= 0.95 / a } else aboard.forEach { it.w = 0.95 / aboard.size }
        if (r > 0) rest.forEach { it.w *= 0.05 / r }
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
        leaveStranger(from, t)
        merge()
        // Aufgeräumt wird sonst nur mit einer Ortung. Im Tunnel kommt keine, und die Möglichkeiten wüchsen ohne Ende.
        if (hyps.size > params.maxHyps) {
            hyps = hyps.sortedByDescending { it.w }.take(params.maxHyps).toMutableList()
            normalize()
        }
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
    private suspend fun checkTransfers(now: Instant, blind: Boolean = false) {
        if (transfers.isEmpty()) return
        val it = transfers.entries.iterator()
        val ready = mutableListOf<Pair<TripStop, Instant>>()
        while (it.hasNext()) {
            val (id, v) = it.next()
            val (stop, at) = v
            if (now - at > 15.minutes) { it.remove(); continue }
            if (now - at < 20.seconds) continue
            // Unter der Erde kommt keine Ortung, die den Ausstieg stützt. Dann müssen es Schritte sein, sonst fragte jeder Halt an.
            if (blind && steppedAt?.let { it >= at - 30.seconds } != true) continue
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
            board.filter { it.time >= at && it.time <= at + params.boardAheadMin.minutes && it.id !in banned }
                .forEach { pending.putIfAbsent(it.id + "@" + st.id, Pending(st, it)) }
        }
        Trace.event("model.transfers", "stop" to stop.name, "pending" to pending.size)
    }

    /**
     * Abfahrten zwischen [from] und [to] an Halten, an denen man da gerade war: Ein Teil des "zu Fuß" steigt ein.
     * Wie viel, sagt die Nähe zum Halt. Wer 600 m weg war, nimmt diesen Bus nicht, außer er ist sehr schnell.
     */
    private suspend fun board(from: Instant, to: Instant, seen: Instant? = null) {
        val due = pending.values.filter { it.dep.time > from && it.dep.time <= to }
        if (due.isEmpty()) return
        val feet = hyps.filter { !it.riding }
        if (feet.isEmpty()) return
        val last = recent.lastOrNull { it.accuracyM <= 150f }
        // Unter der Erde kommt keine Ortung mehr. Dann steht man noch dort, wo die letzte war, oder wo man seitdem ausstieg.
        // Nur mit lebendem Bewegungssensor: Er allein sagt später, ob man wirklich losgerollt ist.
        if (seen == null && last != null && felt.isNotEmpty() && to - last.time in BLIND_AFTER..BLIND_UP_TO) {
            feet.groupBy { h -> h.anchor?.takeIf { h.legs.isNotEmpty() && it.time > last.time } ?: last }.forEach { (where, group) ->
                boardFrom(group, due, from, to) { p -> gauss(max(0.0, Geo.distanceM(p.station.center, where.at) - p.station.radiusM), where.accuracyM + 50.0) }
            }
        } else boardFrom(feet, due, from, to) { p -> nearness(p.station, seen ?: p.dep.time) }
    }

    private suspend fun boardFrom(feet: List<Hyp>, due: List<Pending>, from: Instant, to: Instant, near: (Pending) -> Double) {
        val chances = due.mapNotNull { p ->
            val prox = near(p)
            if (prox < params.proxCut) null else p to prox * runs(p.dep)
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
                // Umsteigen ohne einen einzigen Schritt seit der Ankunft: Dann hielt nur der eigene Zug am Bahnsteig.
                if (left != null && satThrough(h.legs.last(), trip.departure.time)) continue
                // In den Zug dahinter umsteigen, der denselben Weg fährt, das macht kaum jemand. Kurz an der Tür gewesen ist öfter.
                hyps += Hyp(h.legs + ModelLeg(trip), base * share * prox / total * habit(h, trip), null,
                    MotionFit(params.delaySigmaS, if (trip.departure.onRoad) params.delaySigmaS else params.earlySigmaS))
            }
        }
    }

    /** Wie wahrscheinlich diese Abfahrt überhaupt fährt. */
    private fun runs(dep: BoardDeparture): Double = if (dep.cancelled) params.cancelledShare else 1.0

    /** Lässt die Fahrt den Halt [k] aus? Soll sie ganz ausfallen und wir sitzen drin, stimmt eben die Meldung nicht. */
    private fun skips(leg: ModelLeg, k: Int): Boolean =
        leg.trip.stops[k].cancelled && leg.trip.stops.drop(leg.trip.boardIndex + 1).any { !it.cancelled }

    /**
     * Unterwegs fällt der ganze Rest der Fahrt plötzlich aus (oder doch nicht mehr): Das spricht gegen (oder für) sie.
     * Lässt sie nur ein paar Halte aus, fährt sie ja weiter.
     */
    private fun cancelledNow(before: ModelLeg, after: ModelLeg): Double {
        val now = lastTime ?: return 1.0
        val k = (after.trip.boardIndex + 1..after.trip.stops.lastIndex).firstOrNull { i -> after.trip.stops[i].arrival?.let { it + after.late > now } == true } ?: return 1.0
        val was = before.trip.stops.drop(k).all { it.cancelled }
        val isNow = after.trip.stops.drop(k).all { it.cancelled }
        return if (isNow == was) 1.0 else if (isNow) params.cancelledRiding else 1.0 / params.cancelledRiding
    }

    private fun habit(h: Hyp, next: CandidateTrip): Double {
        val leg = h.legs.lastOrNull() ?: return 1.0
        return if (!leg.trip.departure.onRoad && !next.departure.onRoad && goesOn(leg, next)) params.sameWayShare else 1.0
    }

    /** Bringt einen [next] vom Ausstieg nur dorthin, wohin auch [leg] weiterfuhr? */
    private fun goesOn(leg: ModelLeg, next: CandidateTrip): Boolean {
        val k = leg.exit ?: return false
        val mine = leg.trip.stops.drop(k + 1).take(2).mapNotNull { it.at }
        return next.stops.drop(next.boardIndex + 1).take(3).any { s -> s.at?.let { a -> mine.any { Geo.distanceM(it, a) <= 400 } } == true }
    }

    /** Hält die Fahrt zwischen [from] und [to] an einem Halt, steigt ein Teil aus. Am Endhalt alle. */
    private fun alight(from: Instant, to: Instant) {
        val add = mutableListOf<Hyp>()
        for (h in hyps) {
            val leg = h.current ?: continue
            val stops = leg.trip.stops
            for (k in leg.trip.boardIndex + 1 until stops.size) {
                val s = stops[k]
                val arr = (s.arrival ?: continue) + leg.late
                val last = k == stops.lastIndex
                // Endhalt: Alle raus, aber erst, wenn man auch dort ist. Laut Uhr angekommen und laut Ortung noch im Stau
                // heißt: verspätet. Ohne frische Ortung (Tunnel) oder nach 10 min gilt wieder die Uhr.
                if (arr > to || (arr <= from && !last)) continue
                if (last && to - arr < 10.minutes && farFrom(leg, s, to)) continue
                // Aussteigen kann nur, wer mitgefahren ist: Lag das Handy die ganze Zeit still, war es eine fremde Bahn.
                if (!leg.trip.departure.onRoad && stayedPut(leg, to)) continue
                val p = when {
                    last -> 1.0
                    skips(leg, k) -> params.alightShare * params.cancelledShare
                    else -> params.alightShare
                }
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

    /** Aus dem Unbekannten steigt man irgendwann aus, nur weiß keiner, wo: jede halbe Minute im Stehen ein Teil. */
    private fun leaveStranger(from: Instant, to: Instant) {
        val f = recent.lastOrNull() ?: return
        if ((f.speedMs ?: 0f) > 1.5f) return
        val part = params.alightShare * ((to - from).inWholeMilliseconds / 30_000.0).coerceAtMost(1.0)
        val add = hyps.filter { it.stranger }.map { h -> Hyp(h.legs, h.w * part, f).also { h.w *= 1 - part } }
        hyps.addAll(add)
    }

    /** Sagt eine frische Ortung, dass man noch nicht an [stop] ist? */
    private fun farFrom(leg: ModelLeg, stop: TripStop, now: Instant): Boolean {
        val f = recent.lastOrNull()?.takeIf { now - it.time <= 90.seconds } ?: return false
        val at = stop.at ?: return false
        val away = Geo.distanceM(at, f.at)
        val v = f.speedMs ?: 0f
        // Eben noch in voller Fahrt vor dem Halt gesehen: Dann ist man nicht da, nur weil die Minute um ist.
        val rolling = now - f.time <= 20.seconds && (v > 6f || v > 4f && away > 60 + f.accuracyM)
        // Steht man deutlich näher an einem früheren Halt als am Endhalt, ist man noch nicht am Ziel.
        val earlier = away > 60 + f.accuracyM && leg.trip.stops.drop(leg.trip.boardIndex + 1).dropLast(1)
            .any { it.at != null && Geo.distanceM(it.at, at) > 60 && Geo.distanceM(it.at, f.at) + 30 < away }
        return rolling || earlier || away > (if (leg.trip.departure.onRoad) 200 else 500) + f.accuracyM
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
        // Aus 15 min Verspätung sind inzwischen 45 geworden: Mit den alten Zeiten wäre der Zug 40 km weiter vorn, und wer
        // gerade einsteigt, säße nicht drin. Geht das Neuladen schief, bleiben die alten, sie sind besser als nichts.
        val known = tripCache[key]
        if (key in tripCache && loadedFor[key]?.let { (it - p.dep.time).absoluteValue < 1.minutes } != false) return known
        val trip = runCatching { timetable.trip(p.station, p.dep) }.getOrNull() ?: known
        loadedFor[key] = p.dep.time
        tripCache[key] = trip
        return trip
    }

    /** Fähren, die hier eben ablegten: Auf dem Wasser ist man langsam wie zu Fuß, darum stiege im Modell niemand ein. Aus der Tafel, ohne neue Anfrage. */
    suspend fun loadFerries(fix: Fix) {
        pending.values.filter { it.dep.product == "ferry" && it.dep.time in fix.time - 90.minutes..fix.time + 1.minutes && it.dep.id + "@" + it.station.id !in tripCache }.take(4).forEach { load(it) }
    }

    private var passingAt: Fix? = null
    private var soughtRail = false

    /** Was das Handy gespürt hat, für den Blick zurück. */
    fun feltSince(since: Instant): List<Pair<Instant, Shake>> = felt.filter { it.first >= since }

    /**
     * Für den Blick zurück: die Bahnen laden, die eben hier hielten oder gleich weiterfahren, denn in einer davon kam man
     * an. Und nach einem Tunnel die, die in der Zwischenzeit dort abfuhren, wo es dunkel wurde. Höchstens alle zwei Minuten
     * oder an einem neuen Ort, und nur solange nichts eingecheckt ist; der Rest kommt aus dem Speicher.
     */
    suspend fun loadPassing(fix: Fix, before: Fix?) {
        if (passingAt?.let { fix.time - it.time < 2.minutes && Geo.distanceM(it.at, fix.at) < 500 || fix.time - it.time < 30.seconds } == true) return
        passingAt = fix
        suspend fun take(at: LatLon, around: Instant, radius: Double, from: Instant, to: Instant, most: Int, rail: Boolean = false): Int =
            runCatching { timetable.stationsNear(at, radius) }.getOrDefault(emptyList()).filter { !rail || it.rail }.take(4).flatMap { st ->
                runCatching { timetable.departures(st, around) }.getOrDefault(emptyList())
                    .filter { !it.onRoad && it.id !in banned && it.time in from..to }.map { Pending(st, it) }
            }.distinctBy { it.dep.id }.sortedBy { (it.dep.time - around).absoluteValue }.take(most).count { load(it) != null }
        val here = take(fix.at, fix.time, 500.0, fix.time - 8.minutes, fix.time + 10.minutes, 12)
        val there = before?.takeIf { fix.time - it.time >= 1.minutes }?.let { take(it.at, it.time + 3.minutes, 500.0, it.time - 1.minutes, fix.time, 16) } ?: 0
        val ends = loadEnding(fix)
        Trace.event("model.passing", "here" to here, "there" to there, "ending" to ends)
    }

    private val askedEnds = HashSet<Long>()

    /** Halte, an denen schon gezielt nach der nächsten Fahrt gesucht wurde. */
    private val askedChange = HashSet<Pair<Long, Long>>()

    /**
     * An [stop] stieg man wohl gegen [at] um, und keine geladene Fahrt passt: Was dort um diese Zeit abfuhr, wird geholt,
     * auch Busse. Je Halt nur einmal, und nur die zehn nächsten Abfahrten. true: Es kam etwas dazu.
     */
    suspend fun loadChange(stop: TripStop, at: Instant): Boolean {
        if (stop.at == null || !askedChange.add(stop.stationId to at.epochSeconds / 600)) return false
        // Der nächste Bus fährt oft gegenüber ab, an einem Steig mit eigener Nummer.
        val around = runCatching { timetable.stationsNear(stop.at, 250.0) }.getOrDefault(emptyList()).take(3).ifEmpty { listOf(StationArea(stop.stationId, stop.name, stop.at)) }
        val got = around.flatMap { st -> runCatching { timetable.departures(st, at) }.getOrDefault(emptyList()).map { Pending(st, it) } }
            .filter { it.dep.id !in banned && it.dep.time in at - 15.minutes..at + 6.minutes && !it.dep.cancelled }.distinctBy { it.dep.id }
            .sortedBy { (it.dep.time - at).absoluteValue }.take(10).count { load(it) != null }
        Trace.event("model.loadChange", "stop" to stop.name, "loaded" to got)
        return got > 0
    }

    /**
     * An der Endstation steht die Bahn, mit der man ankam, nicht auf der Tafel: Sie fährt ja nicht mehr ab. Wohl aber
     * steht sie am Halt davor. Den kennen wir aus den Fahrten, die hier beginnen: Es ist ihr zweiter. Je Halt einmal.
     */
    suspend fun loadEnding(fix: Fix, ferries: Boolean = false): Int {
        val back = if (ferries) 60.minutes else 14.minutes
        return loaded().filter { t -> (if (ferries) t.departure.product == "ferry" else !t.departure.onRoad) && t.stops.size >= 2 && t.stops[0].at?.let { Geo.distanceM(it, fix.at) <= 500 } == true }
            .map { it.stops[1] }.distinctBy { it.stationId }.filter { it.at != null && it.stationId !in askedEnds }.take(2).sumOf { s ->
                askedEnds += s.stationId
                val st = StationArea(s.stationId, s.name, s.at!!)
                runCatching { timetable.departures(st, fix.time - back / 2) }.getOrDefault(emptyList())
                    .filter { (if (ferries) it.product == "ferry" else !it.onRoad) && it.id !in banned && it.time in fix.time - back..fix.time }
                    .sortedByDescending { it.time }.take(5).count { load(Pending(st, it)) != null }
            }
    }

    /**
     * Erst in voller Fahrt gestartet: Der Bahnhof liegt schon ein paar Kilometer zurück, und rundherum stehen nur
     * Bushalte. Einmal je Reise die Bahnhöfe der Gegend fragen, was dort eben abfuhr.
     */
    suspend fun seekRail(fix: Fix) {
        if (soughtRail) return
        soughtRail = true
        val stations = runCatching { timetable.stationsNear(fix.at, 3_000.0) }.getOrDefault(emptyList()).filter { it.rail }.take(3)
        val gone = stations.flatMap { st ->
            runCatching { timetable.departures(st, fix.time) }.getOrDefault(emptyList())
                .filter { !it.onRoad && it.id !in banned && it.time in fix.time - 8.minutes..fix.time + 1.minutes }.map { Pending(st, it) }
        }.distinctBy { it.dep.id }.sortedByDescending { it.dep.time }.take(16).count { load(it) != null }
        Trace.event("model.seekRail", "stations" to stations.map { it.name }, "loaded" to gone)
    }

    // ---------------------------------------------------------------- Ortungen

    /** Zuletzt schneller unterwegs, als man läuft. */
    var drivenAt: Instant? = null
        private set

    /** Seit wann es in dieser Reise Ortungen gibt, und wann die erste davon schon Fahrt zeigte. */
    private var firstFixAt: Instant? = null
    private var firstDrivenAt: Instant? = null

    /** Schon bei der ersten Ortung in Fahrt: Den Einstieg hat niemand gesehen. */
    val startedRiding: Boolean get() = firstFixAt?.let { a -> firstDrivenAt?.let { it - a <= 1.minutes } } == true

    private suspend fun onFix(fix: Fix) {
        if (fix.accuracyM > 1_000f) return
        if (firstFixAt == null && fix.accuracyM <= 100f) firstFixAt = fix.time
        if (fix.accuracyM <= 100f && ((fix.speedMs ?: 0f) > 4f || recent.lastOrNull { fix.time - it.time >= 30.seconds }?.let { fix.time - it.time <= 2.minutes && Geo.distanceM(it.at, fix.at) > 250 + it.accuracyM + fix.accuracyM } == true)) {
            drivenAt = fix.time
            if (firstDrivenAt == null) firstDrivenAt = fix.time
        }
        recent.lastOrNull { it.accuracyM <= 100f }?.let { if (fix.accuracyM <= 100f && fix.time - it.time >= BLIND_AFTER) dark = it to fix.time }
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
        // Dasselbe bei der S-Bahn, deren gemeldete Abfahrt ein paar Sekunden zu spät liegt. Es reicht ein kleiner Rest
        // "zu Fuß": Sonst bekam die Gegenrichtung alles, nur weil sie eine Minute früher auf der Tafel stand.
        // Der Bus fährt vor seiner Zeit ab: Man ist schnell, die Abfahrt käme erst in bis zu zwei Minuten. Dann jetzt
        // einsteigen lassen, statt bis zur Fahrplanminute zu glauben, der Fahrgast renne mit 35 km/h die Straße entlang.
        val v = fix.speedMs
        if (v != null && v > 6f && fix.accuracyM <= 50f && hyps.filter { !it.riding }.sumOf { it.w } > EARLY_FEET) {
            board(fix.time, fix.time + 2.minutes, seen = fix.time)
            merge()
        }
        boardLate(fix)
        slip(fix)
        rejoin(fix)
        stepOut(fix)
        for (h in hyps) h.w *= max(likelihood(h, fix), FLOOR)
        watchHalt(fix)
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

    /** Der letzte Moment, in dem wir an einem Halt standen, und für welchen davon schon nachgesehen wurde. */
    private var lastStood: Fix? = null
    private var lateFor: Instant? = null

    /**
     * Es geht los, und zwar schneller, als man läuft. Dann sitzt man vielleicht in etwas, das laut Tafel längst weg war:
     * Der Zug stand noch da, nur wusste es niemand. Alle, die an diesem Halt zuletzt abfuhren, kommen mit der Verspätung
     * dazu, die sie dann hätten, je größer, desto unwahrscheinlicher. Und ein kleiner Teil sitzt in etwas ganz Unbekanntem.
     */
    private suspend fun boardLate(fix: Fix) {
        if (fix.accuracyM > 100f) return
        val feet = hyps.filter { !it.riding }
        if (feet.isEmpty()) return
        val stood = lastStood
        if (feet.maxOf { onFoot(it.anchor, fix) } > 0.2) {
            if ((fix.speedMs ?: 0f) < 2.5f) lastStood = fix
            return
        }
        if (stood == null || fix.time - stood.time > 5.minutes || stood.time == lateFor) return
        lateFor = stood.time
        watchOthers(stood.time)
        val mass = feet.sumOf { it.w }
        if (mass < 1e-6) return
        for (h in feet) hyps += Hyp(h.legs, h.w * params.strangerShare, fix, stranger = true)
        val chances = pending.values.filter { it.dep.id !in banned }.mapNotNull { p ->
            val late = stood.time - p.dep.time
            // Auch andersherum: Gemeldet ist er erst für gleich, gefahren ist er schon, weil er Verspätung aufgeholt hat.
            // Vor seiner planmäßigen Abfahrt fährt aber kein Zug.
            val caughtUp = late < Duration.ZERO && late >= -EARLY_MAX && p.dep.planned <= stood.time
            if (!caughtUp && (late < 1.minutes || late > params.lateMaxMin.minutes)) return@mapNotNull null
            val prox = nearness(p.station, stood.time)
            if (prox < params.proxCut) null else Triple(p, late, runs(p.dep) * prox * exp(-(late.absoluteValue.inWholeSeconds / 60.0) / params.lateTypicalMin))
        }.groupBy { it.first.dep.id }.values.map { same -> same.maxBy { it.third } }.sortedByDescending { it.third }.take(LATE_TRIPS)
        val total = max(1.0, chances.sumOf { it.third })
        val loaded = chances.mapNotNull { (p, late, prior) -> load(p)?.let { Triple(it, late, prior) } }
        // Wer schon im Rennen ist, tritt nicht noch einmal mit Verspätung an: Zwei Lose für den RE1 und eins für den RE11,
        // der genau daneben fuhr, und schon gewann der falsche.
        val racing = hyps.filter { it.w > 1e-4 }.mapNotNull { it.current?.trip?.departure?.id }.toSet()
        for (h in feet) {
            val left = h.legs.lastOrNull()?.trip?.departure?.id
            // Zuletzt gegangen, bevor die Bahn überhaupt stand: Dann ist auch niemand umgestiegen.
            if (left != null && (satStill(fix.time) || satThrough(h.legs.last(), fix.time))) continue
            for ((trip, late, prior) in loaded) if (trip.departure.id != left && trip.departure.id !in racing)
                hyps += Hyp(h.legs + ModelLeg(trip, late = late, toll = (prior / total).coerceIn(0.02, 1.0)), h.w * params.lateShare * prior / total * habit(h, trip), null, MotionFit(params.delaySigmaS))
        }
        Trace.event("model.late", "at" to stood.time.toString(), "trips" to loaded.map { (t, late, prior) -> "${t.departure.line} ${t.departure.id} +${late.inWholeMinutes} ${"%.3f".format(prior)}" })
        merge()
    }

    private var lastSlip: Instant? = null

    /**
     * Auf der richtigen Strecke, aber hinter der Zeit: Der Zug hat unterwegs Verspätung bekommen, die noch niemand
     * gemeldet hat. Die Fahrt darf mitgehen, kostet aber etwas, sonst passte jeder Zug zu jeder Zeit. Vor der Zeit
     * hilft nichts: Wer weiter ist als der Zug, sitzt nicht drin.
     */
    private fun slip(fix: Fix) {
        if (fix.accuracyM > 100f || lastSlip?.let { fix.time - it < 20.seconds } == true) return
        lastSlip = fix.time
        val add = mutableListOf<Hyp>()
        val stood = mutableListOf<Hyp>()
        for (h in hyps) {
            val leg = h.current ?: continue
            if (h.w < 1e-7) continue
            val sigma = spread(leg, fix)
            val now = leg.expectedAt(fix.time)?.let { Geo.distanceM(it, fix.at) } ?: continue
            val halted = leg.late < params.lateMaxMin.minutes && halted(leg, fix)
            if (halted) {
                // Er steht seit dem letzten Blick: genau so viel später kommt er überall an.
                add += Hyp(h.legs.dropLast(1) + leg.copy(late = leg.late + 20.seconds), h.w, h.anchor, h.fit?.copy())
                stood += h
                continue
            }
            if (now < 1.5 * sigma) continue
            val (off, allowed) = leg.trip.routeDistance(fix.at) ?: continue
            if (off > allowed) continue
            val more = (1..SLIP_STEPS).map { (it * 30).seconds }.firstOrNull { d -> leg.trip.expectedAt(fix.time - leg.late - d)?.let { Geo.distanceM(it, fix.at) < 0.7 * sigma } == true } ?: continue
            if (leg.late + more > params.lateMaxMin.minutes) continue
            // Muss schon weg vom Einstieg sein: Wer noch dort steht, ist nicht in einem verspäteten Zug unterwegs, er steht.
            if (leg.board.at?.let { Geo.distanceM(it, fix.at) < params.awayM } != false) continue
            val cost = 0.15 * exp(-(more.inWholeSeconds / 60.0) / params.lateTypicalMin)
            add += Hyp(h.legs.dropLast(1) + leg.copy(late = leg.late + more), h.w * cost, h.anchor, h.fit?.copy())
        }
        if (add.isEmpty()) return
        hyps.removeAll { h -> stood.any { it === h } }
        hyps.addAll(add)
        merge()
    }

    private var lastRejoin: Instant? = null

    /**
     * Nichts Bekanntes passt mehr, aber eine schon geladene Fahrt käme genau hier vorbei: Dann darf sie zurück ins
     * Rennen, auch wenn sie zwischendurch abgeschrieben war. Wie viel sie zählt, sagen die Ortungen seit ihrer Abfahrt.
     */
    private fun rejoin(fix: Fix) {
        val lost = hyps.filter { it.stranger }
        if (fix.accuracyM > 100f || lost.sumOf { it.w } < 0.3 || lastRejoin?.let { fix.time - it < 25.seconds } == true) return
        lastRejoin = fix.time
        val base = lost.maxBy { it.w }
        val past = base.legs.map { it.trip.departure.id }.toSet()
        val aboard = hyps.mapNotNull { it.current?.key }.toSet()
        val found = tripCache.values.filterNotNull().distinctBy { it.departure.id to it.boardIndex }.mapNotNull { trip ->
            val leg = ModelLeg(trip)
            if (trip.departure.id in banned || trip.departure.id in past || leg.key in aboard) return@mapNotNull null
            if (trip.stops[trip.boardIndex].departure?.let { it > fix.time } != false) return@mapNotNull null
            if (trip.routeDistance(fix.at)?.let { (d, allowed) -> d > allowed } != false) return@mapNotNull null
            val late = (0..SLIP_STEPS).map { (it * 30).seconds }.firstOrNull { late ->
                trip.expectedAt(fix.time - late)?.let { Geo.distanceM(it, fix.at) < 0.7 * spread(leg, fix) } == true
            } ?: return@mapNotNull null
            val there = leg.copy(late = late)
            val score = pastFit(there) { Math.log(params.strangerFit) }
            if (score < -4.0) null else there to exp(score.coerceAtMost(4.0) - (late.inWholeSeconds / 60.0) / params.lateTypicalMin)
        }.sortedByDescending { it.second }.take(LATE_TRIPS)
        if (found.isEmpty()) return
        val mass = lost.sumOf { it.w }
        val total = max(1.0, found.sumOf { it.second })
        for ((leg, s) in found) hyps += Hyp(base.legs + leg, mass * 0.2 * s / total, null)
        Trace.event("model.rejoin", "trips" to found.map { (l, s) -> "${l.trip.departure.line} ${l.trip.departure.id} +${l.late.inWholeMinutes} ${"%.3f".format(s)}" })
        merge()
    }

    private fun likelihood(h: Hyp, fix: Fix): Double {
        if (h.stranger) return Math.pow(params.strangerFit, weight)
        val leg = h.current ?: return onFoot(h.anchor, fix) * Math.pow(if (stillAboard(h, fix.time) || glided(h, fix)) params.seatedFit else 1.0, weight)
        return aboard(leg, fix) * Math.pow(if (neverChanged(h, fix.time)) params.seatedFit else 1.0, weight)
    }

    /**
     * Laut dieser Möglichkeit umgestiegen, aber zwischen Ankunft und Abfahrt kein gezählter Schritt: Dann sitzt man noch in
     * der ersten Bahn. Beim Einsteigen selbst lässt sich das nicht prüfen, da steht das Aussteigen oft erst bevor.
     */
    private fun neverChanged(h: Hyp, now: Instant): Boolean {
        val next = h.legs.lastOrNull() ?: return false
        // An der Endstation, auch einer vorgezogenen, fährt dasselbe Fahrzeug manchmal als andere Fahrt weiter. Da bleibt man sitzen und ist trotzdem umgestiegen.
        val before = h.legs.getOrNull(h.legs.lastIndex - 1)?.takeIf { l -> l.exit?.let { l.trip.stops.drop(it + 1).any { s -> !s.cancelled } } == true } ?: return false
        val came = before.exitStop?.arrival?.plus(before.late) ?: return false
        val left = next.board.departure?.plus(next.late) ?: return false
        return now >= left + 20.seconds && countedAt?.let { it < came - 1.minutes } == true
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
            leg.expectedAt(fix.time + o)?.let { best = minOf(best, Geo.distanceM(it, fix.at)) }
            o += step
        }
        if (best == Double.MAX_VALUE) return 0.5
        // Ohne Linienverlauf ist die Fahrt eine Luftlinie von Halt zu Halt. Ein Schnellbus ohne Halt bis Huttropstr.
        // fährt aber erst um die Ecke: Spielraum mit der Länge des Abschnitts, wie in [routeDistance]. Gerade Straßen
        // gibt es in Essen schließlich auch nur auf dem Stadtplan.
        val sigma = spread(leg, fix)
        val moves = moved(leg, fix, slack, step)
        // Lage gegen Luftlinie: schwach, 30 s sind ein Beweis. Bewegung gegen Fahrplan: stärker, 10 s sind einer.
        var l = params.detour + (1 - params.detour) * Math.pow(gauss(best, sigma), weight) * Math.pow(moves.let { if (halted(leg, fix)) max(it, params.haltedFit) else it }, minOf(1.0, 3 * weight))
        val v = fix.speedMs?.toDouble()
        val top = maxSpeed(leg.trip.departure.product)
        if (v != null && fix.accuracyM <= 50f && v > top) l *= exp(-(v - top) / params.topDecay)
        if (unmoved(leg, fix)) l *= Math.pow(params.unmovedFit, weight)
        l *= Math.pow(if (wrongWay(leg, fix)) (if (road) params.wrongWayRoad else params.wrongWayRail) else 1.0, weight)
        // Zurückgeblieben: Das Handy steht noch am Einstieg, die Bahn wäre selbst mit voller Verspätung (Spielraum)
        // schon weg. Dann sitzt man nicht drin. Ohne das sammelte jede abfahrende Bahn 60 % "eingestiegen" ein, und
        // nach drei Abfahrten am Bahnsteig war "zu Fuß" praktisch tot; die eigene Bahn hatte dann nichts mehr zum
        // Einsteigen. Stadtbahnen sind langsam, darum reicht der Vergleich über 90 s allein nicht.
        val board = leg.board.at
        if (board != null && fix.accuracyM <= 50f) {
            val late = leg.expectedAt(fix.time - slack)
            val gone = late?.let { Geo.distanceM(it, board) } ?: 0.0
            val here = Geo.distanceM(fix.at, board)
            if (gone > params.leftGoneM + fix.accuracyM && here < params.leftHereM + fix.accuracyM) {
                l *= Math.pow(params.leftFactor, weight)
                detail[leg.key + "!"] = "left behind: tram ${gone.toInt()} m on, me ${here.toInt()} m from board"
            }
        }
        detail[leg.key] = "d=${best.toInt()} sigma=${sigma.toInt()} late=${leg.late.inWholeSeconds} moved=${"%.3f".format(moves)}" +
            (v?.let { " v=${"%.1f".format(it)}/${top.toInt()}" } ?: "") + (detail[leg.key + "!"]?.let { " $it" } ?: "") + " l=${"%.2e".format(l)}"
        return l
    }

    /**
     * Steht der Zug auf freier Strecke? Seit 40 s kein Meter, auf dem Weg der Fahrt, aber an keinem ihrer Halte. Dann
     * hält ein Signal ihn auf, und die Tafel erfährt es als Letzte. Aussteigen kann hier niemand.
     */
    private fun halted(leg: ModelLeg, fix: Fix): Boolean {
        if (fix.accuracyM > 100f || (fix.speedMs ?: 0f) > 1.5f) return false
        // Auf der Strecke steht nur, wer schon losgefahren ist. Sonst bekäme jede verpasste Bahn unbegrenzt Verspätung, solange man am Bahnhof wartet.
        if (leg.board.departure?.let { dep -> drivenAt?.let { it >= dep } } != true) return false
        val past = recent.lastOrNull { fix.time - it.time >= 40.seconds && fix.time - it.time <= 2.minutes } ?: return false
        if (Geo.distanceM(past.at, fix.at) > 60 + fix.accuracyM) return false
        // Am Halt steht jeder Zug. Bleibt er dort über seine Zeit, ohne dass jemand einen Schritt macht, hält ihn auch dort etwas auf.
        fun near(s: TripStop) = s.at?.let { Geo.distanceM(it, fix.at) < 300 + fix.accuracyM } == true
        if (leg.trip.stops.withIndex().any { (i, s) -> near(s) && (i <= leg.trip.boardIndex || leg.trip.departure.onRoad || !satStill(fix.time) || s.departure?.let { it + leg.late + params.standAfterS.seconds > fix.time } != false) }) return false
        return leg.trip.routeDistance(fix.at)?.let { (d, allowed) -> d <= allowed } == true
    }

    private fun atStop(leg: ModelLeg, at: LatLon): Boolean =
        (leg.trip.boardIndex + 1..leg.trip.stops.lastIndex).any { k -> leg.trip.stops[k].at?.let { Geo.distanceM(it, at) <= 400 } == true }

    /**
     * Seit der angeblichen Abfahrt keinen Meter weiter und nie schneller als zu Fuß: Diese Fahrt hat niemand gemacht.
     * Sonst sammelt, wer am Hauptbahnhof wartet, die Straßenbahn vom Halt um die Ecke ein, die gerade dort ankommt.
     */
    private fun unmoved(leg: ModelLeg, fix: Fix): Boolean {
        val dep = leg.board.departure?.plus(leg.late) ?: return false
        // Unter der Erde bleibt die letzte Ortung einfach stehen, während die Bahn längst fährt. Das Rütteln merkt es.
        if (leg.trip.departure.product == "subway" || rolledIn((fix.time - dep).coerceIn(Duration.ZERO, 3.minutes), fix.time) >= 20.seconds) return false
        // Anderthalb Minuten darf jede Bahn später losfahren als gemeldet, erst danach ist Stehen ein Beweis.
        if (fix.time - dep < 100.seconds || fix.accuracyM > 100f) return false
        val since = recent.filter { it.time >= dep && it.accuracyM <= 100f }
        val first = since.firstOrNull() ?: return false
        return fix.time - first.time >= 25.seconds && first.time - dep <= 1.minutes &&
            since.none { (it.speedMs ?: 0f) > 3f || Geo.distanceM(it.at, first.at) > 120 + it.accuracyM }
    }

    /** Von der Abfahrt bis [to] immer am selben Fleck, mit gutem GPS und ohne zu rollen? */
    private fun stayedPut(leg: ModelLeg, to: Instant): Boolean {
        val dep = leg.board.departure?.plus(leg.late) ?: return false
        if (leg.trip.departure.product == "subway" || rolledIn((to - dep).coerceIn(Duration.ZERO, 3.minutes), to) >= 20.seconds) return false
        val since = recent.filter { it.time >= dep && it.accuracyM <= 50f }
        // Am Einstieg eingefroren heißt nur: Tunnel. Fern vom Einstieg heißt: nie dort gewesen.
        if (since.isNotEmpty() && leg.board.at?.let { Geo.distanceM(it, since.first().at) > 200 } != true) return false
        if (since.size < 3 || since.last().time - since.first().time < 45.seconds || to - since.last().time > 30.seconds) return false
        return since.none { (it.speedMs ?: 0f) > 3f || Geo.distanceM(it.at, since.first().at) > 120 }
    }

    private val steppedOut = HashMap<String, Instant>()

    /**
     * Man geht, und zwar an einem Halt der eigenen Bahn: Dann steigt man vielleicht gerade aus, egal was die Uhr sagt.
     * [alight] teilt nur einmal, zur gemeldeten Ankunft. Rollt der Zug da noch, ist diese Möglichkeit eine Ortung später
     * tot, und wer zwanzig Sekunden danach wirklich ausstieg, saß für das Modell bis zum Endhalt drin.
     */
    private fun stepOut(fix: Fix) {
        if (fix.accuracyM > 100f || (fix.speedMs ?: 0f) > 2.5f || steppedAt?.let { fix.time - it <= 20.seconds } != true) return
        val add = mutableListOf<Hyp>()
        for (h in hyps) {
            val leg = h.current ?: continue
            // Bushaltestellen liegen dicht beieinander: Dort zählt nur der Halt, an dem man wirklich steht.
            val near = if (leg.trip.departure.onRoad) params.stepOutRoadM else 300.0
            val k = (leg.trip.boardIndex + 1..leg.trip.stops.lastIndex).mapNotNull { i -> leg.trip.stops[i].at?.let { i to Geo.distanceM(it, fix.at) } }.filter { it.second <= near }
                .let { all -> if (leg.trip.departure.onRoad) all.minByOrNull { it.second } else all.firstOrNull() }?.first ?: continue
            val stop = leg.trip.stops[k]
            if (skips(leg, k) || steppedOut["${leg.key}>$k"]?.let { fix.time - it in 1.seconds..45.seconds } == true) continue
            steppedOut["${leg.key}>$k"] = fix.time
            add += Hyp(h.legs.dropLast(1) + leg.copy(exit = k), h.w * params.stepOutShare, fix, h.fit?.copy())
            h.w *= 1 - params.stepOutShare
            transfers.putIfAbsent(stop.stationId, stop to fix.time)
        }
        if (add.isEmpty()) return
        hyps.addAll(add)
        merge()
    }

    /** Laut dieser Möglichkeit ausgestiegen, aber seither kein Schritt, obwohl das Handy Bewegung meldet: Dann steht nur die Bahn. */
    private fun stillAboard(h: Hyp, now: Instant): Boolean {
        val leg = h.legs.lastOrNull()?.takeIf { !it.trip.departure.onRoad && it.exit != null && it.exit != it.trip.stops.lastIndex } ?: return false
        val came = leg.exitStop?.arrival?.plus(leg.late) ?: return false
        return now - came >= 45.seconds && satThrough(leg, now)
    }

    /** Kein Schritt, kein Gehen, obwohl das Handy Bewegung meldet: Dann ist auch niemand umgestiegen. */
    private fun satStill(now: Instant): Boolean =
        shakes.lastOrNull()?.let { now - it.time <= 1.minutes } == true && shakes.none { it.shake == Shake.Walking } &&
            steppedAt?.let { now - it <= 3.minutes } != true

    private var steppedAt: Instant? = null

    /** Der letzte vom Schrittzähler gezählte Schritt. Anders als [steppedAt] täuscht ihn keine unruhige Hand. */
    private var countedAt: Instant? = null

    /**
     * Laut dieser Möglichkeit ausgestiegen und zu Fuß unterwegs, aber seit der Ankunft kein Schritt und trotzdem weit gekommen:
     * So geht niemand, so kriecht eine Tram an der Baustelle. Gilt nur, wenn der Schrittzähler auf dieser Reise schon gezählt hat.
     */
    private fun glided(h: Hyp, fix: Fix): Boolean {
        val leg = h.legs.lastOrNull() ?: return false
        val came = leg.exitStop?.arrival?.plus(leg.late) ?: return false
        if (fix.accuracyM > 50f || countedAt?.let { fix.time - it > 1.minutes && it < came - 1.minutes } != true) return false
        // Nur der Weg nach dem Ausstieg zählt. Die Meter davor ist man ja gefahren.
        val past = recent.lastOrNull { fix.time - it.time >= 1.minutes && it.time >= came + 20.seconds && fix.time - it.time <= 2.minutes && it.accuracyM <= 50f } ?: return false
        if (Geo.distanceM(past.at, fix.at) <= 60 + past.accuracyM + fix.accuracyM) return false
        Trace.event("model.glide", "at" to fix.time.toString(), "from" to "${leg.trip.departure.line}>${leg.exitStop?.name}", "w" to h.w, "came" to came.toString(), "step" to countedAt.toString(), "v" to (fix.speedMs ?: -1f), "roll" to rolledIn(1.minutes, fix.time).inWholeSeconds)
        return true
    }

    /** Seit der Ankunft am Ausstieg von [leg] nur gesessen? Zählt das Handy Schritte, gilt nur der Zähler: Eine unruhige Hand rüttelt wie beim Gehen. */
    private fun satThrough(leg: ModelLeg, now: Instant): Boolean {
        val stop = leg.exitStop ?: return false
        val came = stop.arrival?.plus(leg.late) ?: return false
        return shakes.lastOrNull()?.let { (now - it.time).absoluteValue <= 1.minutes } == true && (countedAt ?: steppedAt)?.let { it >= (stoodAt(stop, came) ?: (came - 1.minutes)) } != true
    }

    /**
     * Ab wann man an [stop] überhaupt aussteigen konnte: seit das Handy dort stand. Wer vorher zur Tür ging und sich dann
     * doch wieder setzte, ist nicht ausgestiegen. Es zählt nur ein Stehen gleich nach der Fahrt: Auch wer schon draußen ist
     * und auf den Anschluss wartet, steht dort. Null, wenn niemand den Halt gesehen hat.
     */
    fun stoodAt(stop: TripStop, around: Instant): Instant? = halts.firstOrNull { h ->
        h.counted && recent.any { it.time <= h.arrived + 10.seconds && h.arrived - it.time <= 30.seconds && (it.speedMs ?: 0f) > 4f } && h.at != null && (h.arrived - around).absoluteValue <= 4.minutes && stop.at?.let { Geo.distanceM(it, h.at) <= 400 } == true
    }?.arrived

    /**
     * Zwei Züge einer Linie fahren zur selben Minute in entgegengesetzte Richtungen ab. Wer sich vom nächsten Halt
     * entfernt, sitzt im anderen. Nur bis zum ersten Halt und ohne Linienverlauf; mit Verlauf sagt das schon die Lage.
     * Kein Ausschluss: Manche Strecke beginnt mit einem Bogen.
     */
    private fun wrongWay(leg: ModelLeg, fix: Fix): Boolean {
        if (leg.trip.route != null || fix.accuracyM > 100f) return false
        val board = leg.board.at ?: return false
        val next = leg.trip.stops.drop(leg.trip.boardIndex + 1).let { ahead -> ahead.firstOrNull { !it.cancelled } ?: ahead.firstOrNull() } ?: return false
        val to = next.at ?: return false
        if (next.arrival?.let { fix.time > it + leg.late + 1.minutes } != false) return false
        return Geo.distanceM(to, fix.at) > Geo.distanceM(to, board) + 120 + 2 * fix.accuracyM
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
        // Gemeldet wird in ganzen Minuten: Am Halt und kurz danach darf der Zug eine gute Minute hinterher sein.
        val halt = halts.lastOrNull()?.takeIf { it.counted && it.left?.let { t -> fix.time - t <= window } != false }?.takeIf { it.at != null }
        var o = if (halt?.at != null && atStop(leg, halt.at)) -maxOf(slack, 75.seconds) else -slack
        while (o <= slack) {
            val a = leg.expectedAt(fix.time - window + o)
            val b = leg.expectedAt(fix.time + o)
            // Der Fahrplan kennt nur den Schnitt von Halt zu Halt. Dazwischen beschleunigt ein Zug aufs Anderthalbfache.
            if (a != null && b != null) Geo.distanceM(a, b).let { plan -> best = minOf(best, max(plan - mine, mine - 1.6 * plan)) }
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
        val stations = runCatching { timetable.stationsNear(fix.at, 400.0) }.onSuccess { if (it.isNotEmpty()) online = true }.getOrDefault(emptyList()).take(4)
        for (st in stations) {
            val board = runCatching { timetable.departures(st, fix.time) }.getOrDefault(emptyList())
            board.filter { it.time >= fix.time - params.lateMaxMin.minutes && it.time <= fix.time + 15.minutes }
                // Überschreiben, nicht nur ergänzen: Eine Abfahrt, die sich verspätet, fährt eben später.
                .forEach {
                    val key = it.id + "@" + st.id
                    pending[key] = Pending(st, it, gone = it.time < fix.time - 1.minutes && pending[key]?.gone != false)
                }
        }
        // Vergangenes erst spät vergessen: Laut Tafel längst weg heißt nicht, dass der Zug nicht noch dasteht.
        pending.values.removeAll { it.dep.time < fix.time - params.lateMaxMin.minutes }
    }

    /**
     * Man fährt (zu Fuß unmöglich), aber im Modell sitzt man in keiner Fahrt, die hierher passt: dann eingestiegen,
     * als wir nicht hingesehen haben (App spät gestartet, Abfahrt im Funkloch). Fahrten rundherum, die laut Fahrplan
     * jetzt genau hier sind, kommen dazu. Einstieg ist der Halt, an dem gesucht wurde: genauer weiß es keiner.
     */
    private suspend fun rescueIfLost(fix: Fix) {
        if (fix.accuracyM > 50f) return
        val fits = hyps.filter { it.current != null }.sumOf { it.w * aboard(it.current!!, fix) }
        val walking = hyps.filter { !it.riding }.sumOf { it.w * onFoot(it.anchor, fix) }
        if (fits > 0.01 || walking > 1e-3) return
        if (lastRescue?.let { fix.time - it < 1.minutes } == true) return
        lastRescue = fix.time
        if (comeUp(fix)) return
        val found = mutableListOf<CandidateTrip>()
        // Erst unterwegs gestartet, und jetzt läuft man in einen Bahnhof ein: Dann ist es eine Fahrt, die hier gleich
        // weiterfährt. Eingestiegen ist man an ihrem letzten Halt vor der ersten Ortung.
        val late = startedRiding && hyps.all { it.legs.isEmpty() || it.stranger }
        val begun = firstFixAt
        val stations = runCatching { timetable.stationsNear(fix.at, 1_500.0) }.onSuccess { if (it.isNotEmpty()) online = true }.getOrDefault(emptyList()).take(5)
        for (st in stations) {
            val board = runCatching { timetable.departures(st, fix.time - 8.minutes) }.getOrDefault(emptyList())
            if (late && begun != null) for (d in board.filter { it.time > fix.time && it.time <= fix.time + 12.minutes }.take(12)) {
                val trip = load(Pending(st, d)) ?: continue
                if (trip.departure.id in banned || found.any { it.departure.id == trip.departure.id }) continue
                val from = (0 until trip.boardIndex).lastOrNull { k -> trip.stops[k].departure?.let { it <= begun } == true } ?: continue
                val whole = trip.copy(boardIndex = from)
                if (whole.expectedAt(fix.time)?.let { Geo.distanceM(it, fix.at) <= 1_500 } == true && pastFit(ModelLeg(whole)) { Math.log(params.strangerFit) } > 1.0) found += whole
            }
            for (d in board.filter { it.time <= fix.time }.sortedBy { it.cancelled }.take(20)) {
                val trip = load(Pending(st, d)) ?: continue
                if (trip.departure.id in banned) continue
                val at = trip.expectedAt(fix.time) ?: continue
                if (Geo.distanceM(at, fix.at) <= 400 && found.none { it.departure.id == trip.departure.id }) found += trip
            }
        }
        Trace.event("model.rescue", "found" to found.map { it.departure.line + " " + it.departure.id })
        if (found.isEmpty()) return
        rescues++
        val base = hyps.filter { it.current == null }.maxByOrNull { it.w } ?: return
        for (trip in found) {
            val blind = blindChange(base, trip, fix)
            hyps += Hyp(base.legs + ModelLeg(trip), (if (blind.isEmpty()) 0.5 else 0.05) / found.size, null)
            for (legs in blind) hyps += Hyp(legs, 0.5 / found.size / blind.size, fix)
        }
        for (h in hyps) h.w *= max(likelihood(h, fix), FLOOR)
        normalize()
    }

    /** Die letzte Ortung vor der jüngsten Lücke, und wann es danach weiterging. */
    private var dark: Pair<Fix, Instant>? = null

    /**
     * Wieder aufgetaucht: Wo man verschwand und wo man herauskam, ist bekannt, und das Handy hat dazwischen jedes Rollen und
     * Stehen gespürt. Gesucht sind die Fahrten, die beides verbinden, direkt oder mit einem Umstieg. Je besser sie zum
     * Gespürten passen, desto mehr Gewicht. Findet sich eine, ist jede Fahrt, die erst hier beginnt, erfunden.
     */
    private suspend fun comeUp(fix: Fix): Boolean {
        val (down, up) = dark ?: return false
        if (fix.time - up > 3.minutes || Geo.distanceM(down.at, fix.at) < 300) return false
        val base = hyps.filter { !it.stranger }.maxByOrNull { h -> if (h.legs.all { l -> l.exitStop?.arrival?.let { it <= down.time + 1.minutes } == true }) h.w else -1.0 }
        val past = base?.legs?.takeWhile { l -> l.exitStop?.arrival?.let { it <= down.time + 1.minutes } == true }.orEmpty()
        // Schon im Zug, als es dunkel wurde? Dann beginnt der Weg in ihm.
        val aboard = hyps.filter { h -> h.legs.any { l -> l.board.departure?.let { it + l.late < down.time - 1.minutes } == true && (l.exitStop == null || l.exitStop!!.arrival?.let { it > down.time } == true) } }
            .maxByOrNull { it.w }?.takeIf { it.w > 0.2 }
        if (aboard != null) return false
        suspend fun trips(at: LatLon, around: Instant, radius: Double, fits: (BoardDeparture) -> Boolean, most: Int): List<CandidateTrip> =
            runCatching { timetable.stationsNear(at, radius) }.getOrDefault(emptyList()).take(3).flatMap { st ->
                runCatching { timetable.departures(st, around) }.getOrDefault(emptyList()).filter { it.id !in banned && fits(it) }.sortedBy { it.time }.take(most).mapNotNull { load(Pending(st, it)) }
            }.distinctBy { it.departure.id to it.boardIndex }
        val gone = past.map { it.trip.departure.id }.toSet()
        val first = trips(down.at, down.time + 5.minutes, 400.0, { it.time >= down.time - 1.minutes && it.time <= fix.time && it.id !in gone }, 20)
        if (first.isEmpty()) return false
        fun near(s: TripStop) = s.at?.let { Geo.distanceM(it, fix.at) <= 400 } == true
        val ways = mutableListOf<Pair<List<ModelLeg>, Double>>()
        // Hier ausgestiegen, oder noch drin und gerade hier.
        fun ends(leg: ModelLeg): List<ModelLeg> = buildList {
            (leg.trip.boardIndex + 1..leg.trip.stops.lastIndex).filter { near(leg.trip.stops[it]) }.mapNotNull { k -> leg.trip.stops[k].arrival?.takeIf { it <= fix.time + 1.minutes && it >= down.time }?.let { k } }.forEach { add(leg.copy(exit = it)) }
            if ((fix.speedMs ?: 0f) > 3f && leg.trip.expectedAt(fix.time)?.let { Geo.distanceM(it, fix.at) <= 800 } == true) add(leg)
        }
        for (t in first) ends(ModelLeg(t)).forEach { ways += listOf(it) to runs(t.departure) }
        val last = trips(fix.at, fix.time, 400.0, { it.time >= down.time + 1.minutes && it.time <= fix.time + 2.minutes }, 14)
        for (b in last) for (i in 0 until b.boardIndex) {
            val on = b.stops[i]
            val leaves = on.departure ?: continue
            for (a in first) {
                if (a.departure.id == b.departure.id) continue
                val j = (a.boardIndex + 1..a.stops.lastIndex).firstOrNull { k ->
                    a.stops[k].arrival?.let { leaves >= it && leaves - it <= 15.minutes } == true && a.stops[k].at?.let { p -> on.at?.let { Geo.distanceM(p, it) <= 400 } } == true
                } ?: continue
                val legA = ModelLeg(a, exit = j)
                // Umsteigen in den nächsten Zug derselben Strecke tut niemand.
                if (goesOn(legA, b.copy(boardIndex = i))) continue
                ends(ModelLeg(b.copy(boardIndex = i))).forEach { ways += listOf(legA, it) to CHANGE_COST * runs(a.departure) * runs(b.departure) }
            }
        }
        if (ways.isEmpty()) return false
        val lived = felt.filter { it.first > down.time && it.first <= up }
        val scored = ways.map { (legs, prior) -> legs to Math.log(prior) + if (lived.isEmpty()) 0.0 else MotionFit.story(legs, lived, params.delaySigmaS, params.earlySigmaS, params.shakeTemper) }
            .sortedByDescending { it.second }.take(24)
        val top = scored.first().second
        val sum = scored.sumOf { exp(it.second - top) }
        // Passt gar nichts zu dem, was das Handy spürte, war es etwas anderes.
        val idle = lived.sumOf { Math.log(MotionFit.onFoot(it.second, params.shakeTemper)) }
        Trace.event("model.up", "from" to down.time.toString(), "ways" to scored.take(4).map { (l, s) -> l.joinToString("|") { "${it.trip.departure.id}>${it.exitStop?.name}" } + " ${"%.1f".format(s - idle)}" })
        rescues++
        for (h in hyps) h.w *= 0.03
        for ((legs, s) in scored) hyps += Hyp(past + legs, 0.97 * exp(s - top) / sum, fix)
        merge()
        return true
    }

    /**
     * Lange ohne Ortung, und [trip] kommt gerade hier an: Dann ist man nicht hier eingestiegen, sondern im Tunnel aus der
     * letzten Fahrt in sie umgestiegen, dort, wo sich beide treffen. Ob man noch drin sitzt oder schon draußen steht,
     * sagen die nächsten Ortungen.
     */
    private fun blindChange(base: Hyp, trip: CandidateTrip, fix: Fix): List<List<ModelLeg>> {
        val last = base.legs.lastOrNull() ?: return emptyList()
        if (recent.any { it !== fix && it.accuracyM <= 100f && fix.time - it.time <= 2.minutes }) return emptyList()
        for (i in trip.boardIndex - 1 downTo 0) {
            val from = trip.stops[i]
            val leaves = from.departure ?: continue
            val j = (last.trip.boardIndex + 1..last.trip.stops.lastIndex).firstOrNull { k ->
                val s = last.trip.stops[k]
                s.arrival?.let { it <= leaves + 1.minutes } == true && s.at?.let { a -> from.at?.let { Geo.distanceM(a, it) <= 400 } } == true
            } ?: continue
            val before = base.legs.dropLast(1) + last.copy(exit = j)
            val leg = ModelLeg(trip.copy(boardIndex = i))
            val here = (i + 1..trip.stops.lastIndex).lastOrNull { k ->
                trip.stops[k].let { s -> s.arrival?.let { it <= fix.time + 1.minutes } == true && s.at?.let { Geo.distanceM(it, fix.at) <= 400 } == true }
            }
            return listOfNotNull(before + leg, here?.let { before + leg.copy(exit = it) })
        }
        return emptyList()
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
        val aboard = hyps.filter { it.current != null }.groupBy { it.current!!.trip.departure.id }.mapValues { (_, v) -> v.sumOf { it.w } }
        for (p in candidates) {
            val until = (p.dep.time - fix.time).inWholeSeconds / 60.0
            when {
                until > 15.0 || until < -6.0 -> Unit
                (aboard[p.dep.id] ?: 0.0) >= 0.05 && until < 0.5 -> live += Triple(p, 0.6 * fits(p), DEPARTING)
                // Erst nach drei Minuten und nur, wenn man noch dasteht: nicht genommen. Vorher hieß es nach 45 s
                // "verpasst", und die 302 fuhr mit zwei Minuten Verspätung samt Fahrgast ab. Ganz wie im echten Leben.
                until < -3.0 -> if (near(p) > 0.05 && !p.gone) missed += p
                until < 0.5 -> if (!p.gone) live += Triple(p, 0.6 * near(p) * fits(p), DEPARTING)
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

    /** Alles, was das Handy in der letzten Stunde gespürt hat: Unter der Erde ist es der einzige Zeuge. */
    private val felt = ArrayDeque<Pair<Instant, Shake>>()

    /** Die Fenster der letzten drei Minuten. */
    private val shakes = ArrayDeque<AutopilotInput.Shaking>()

    /** Seit wann ununterbrochen gegangen wird. */
    fun walkingFor(now: Instant): Duration = shakes.takeLastWhile { it.shake == Shake.Walking }.firstOrNull()
        ?.let { now - it.time + ShakeWindows.SECONDS.seconds } ?: Duration.ZERO

    /** Wie lange das Handy in den letzten [window] gerollt ist. */
    fun rolledIn(window: Duration, now: Instant): Duration =
        (shakes.count { it.shake == Shake.Rolling && now - it.time <= window } * ShakeWindows.SECONDS).seconds

    private var darkRolls = 0

    /** Jede Möglichkeit muss auch erklären, was das Handy gespürt hat (siehe [MotionFit]). */
    private fun onShake(input: AutopilotInput.Shaking) {
        feelTurn(input)
        if (input.shake == Shake.Walking) steppedAt = input.time
        shakes.addLast(input)
        felt.addLast(input.time to input.shake)
        while (input.time - felt.first().first > 60.minutes) felt.removeFirst()
        while (input.time - shakes.first().time > 3.minutes) shakes.removeFirst()
        if (hyps.isEmpty()) return
        val foot = MotionFit.onFoot(input.shake, params.shakeTemper)
        // Fährt man längst, sagt das Rollen nichts über eine Fahrt, deren Verspätung nur geraten ist. Sonst bekäme eine Fahrt mit geratener Verspätung noch
        // minutenlang Punkte fürs Anfahren, während die pünktliche schon leer ausgeht, und überholte sie allein dadurch.
        val rolling = hyps.maxBy { it.w }.let { h -> !h.stranger && h.current?.let { MotionFit.past(it, input.time) } == true }
        // Ohne Ortung sammelte „irgendetwas anderes“ im Tunnel mit jedem Rollen Punkte, die eigene Fahrt nach sechs Minuten keine mehr.
        val blind = recent.lastOrNull { it.accuracyM <= 150f }?.let { input.time - it.time >= BLIND_AFTER } == true
        // Es rollt, aber die Ortung schweigt: Das kennt man aus dem Tunnel, nicht aus dem Bus. Nur eine Weile, denn auch
        // ein Handy im Rucksack verliert mal den Empfang.
        val unseen = recent.lastOrNull { it.accuracyM <= 60f }?.let { input.time - it.time >= DARK_AFTER } == true
        if (!unseen) darkRolls = 0 else if (input.shake == Shake.Rolling) darkRolls++
        val dim = if (unseen && input.shake == Shake.Rolling && darkRolls <= DARK_ROLLS) params.darkRoad else 1.0
        for (h in hyps) {
            val leg = h.legs.lastOrNull()
            val fit = h.fit
            // Eine wiedergefundene Fahrt hat keinen Takt. Kurz nach der Abfahrt rollt sie trotzdem, wie das Unbekannte. Danach
            // zählt sie wie jede andere Fahrt, sonst gewänne ein Nachbarzug allein dadurch, dass er später gefunden wurde.
            val found = !rolling && h.riding && leg != null && fit == null && MotionFit.early(leg, input.time)
            h.w *= if (h.stranger && blind) foot else if (h.stranger || found) MotionFit.inStranger(input.shake, params.shakeTemper) else if (leg == null || fit == null || (rolling && h.riding && leg.late > 1.minutes)) foot else fit.explain(leg, input.time, input.shake, params.shakeTemper)
            if (h.riding && leg?.trip?.departure?.onRoad == true) h.w *= dim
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
        val current = hyps.filter { it.current != null }.groupBy { it.current!!.key }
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
        /** So lange ohne Ortung heißt unter der Erde, und so lange gilt die letzte noch als Standort. */
        private val BLIND_AFTER = 90.seconds
        private val DARK_AFTER = 40.seconds
        private const val DARK_ROLLS = 8
        private val BLIND_UP_TO = 20.minutes
        /** Ein Umstieg im Dunkeln ist seltener als eine Fahrt ohne. */
        private const val CHANGE_COST = 0.2
        /** So viele angeblich schon abgefahrene Züge werden höchstens geladen, wenn es losgeht. */
        /** Neue Verspätung unterwegs: höchstens 20 min auf einmal, in halben Minuten. */
        private const val SLIP_STEPS = 40
        private const val EARLY_FEET = 0.05


        /** Darunter ist eine Fahrt aus dem Rennen und lebt nur noch auf ihrem Schattenplatz. */
        private const val OUT = 0.01
        private const val LATE_TRIPS = 6
        /** So weit darf eine verspätete Fahrt ihrer gemeldeten Abfahrt voraus sein. */
        private val EARLY_MAX = 5.minutes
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

private const val ASIDE_M = 250.0
private const val ASIDE_SHARE = 0.6
