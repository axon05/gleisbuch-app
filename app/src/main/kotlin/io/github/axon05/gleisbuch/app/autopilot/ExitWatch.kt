package io.github.axon05.gleisbuch.app.autopilot

import kotlin.math.exp
import kotlin.math.ln
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Warum der Autopilot glaubt, dass man ausgestiegen ist (für die Anzeige). */
enum class ExitReason { Walking, Steps, OffRoute, VehicleLeft }

/** Laufende Prüfung "ausgestiegen?" am Halt [stop], seit [since]. [probability]: 0..1, der Rest ist "noch an Bord". */
data class ExitCheck(val stop: TripStop, val probability: Double, val since: Instant, val at: Instant, val reasons: Set<ExitReason>) {
    /** Zeigen erst, wenn etwas dafür spricht oder der Halt länger dauert: Sonst blitzte die Karte an jeder Haltestelle auf, auch wenn der Bus nur langsam durchrollt. */
    val visible: Boolean get() = (probability >= 0.35 && at - since >= 12.seconds) || (probability >= 0.15 && at - since >= 25.seconds)
}

/**
 * Merkt das Aussteigen am Verhalten, nicht an der Uhr. Wird das Handy an einem Halt der Fahrt langsam, beginnt eine
 * Prüfung; jede Ortung verschiebt dann die Wahrscheinlichkeit:
 *
 * - Gehtempo spricht dafür (ein Bus fährt nicht eine halbe Minute lang 4 km/h), Schritte laut Sensor auch.
 * - Neben der Strecke spricht dafür, ebenso, dass das Fahrzeug längst weg sein müsste.
 * - Fahrtempo spricht stark dagegen und beendet die Prüfung.
 * - Bloßes Stehen reicht allein nie: Das kann auch ein Stau sein.
 *
 * Gerechnet wird in Logit (0 = 50 zu 50), damit sich Hinweise einfach addieren. Der Halt ist der, an dem das Fahren
 * aufhörte. Wer danach die Straße entlang zum nächsten Halt läuft, ist trotzdem am ersten ausgestiegen.
 */
class ExitWatch(private val onRoad: Boolean) {
    private class Open(var stop: TripStop, val since: Instant, var logit: Double, val last: Boolean) {
        val reasons = linkedSetOf<ExitReason>()
        var standing = 0.0
        var offRoute = 0.0
        var steps = 0.0
        var sureSince: Instant? = null
        /** Gehtempo, zu dem noch die Schritte fehlen: Der Sensor meldet sie ein paar Sekunden später, dann zählt es nach. */
        var unproven = 0.0
        /** Wo das Fahrzeug hielt: Wer aussteigt, geht von dort weg. */
        var stood: Fix? = null
    }

    private val speed = SpeedWindow()
    private var open: Open? = null
    private var lastFix: Fix? = null
    /** Letzte Ortung in voller Fahrt: Danach irgendwo ist man ausgestiegen. */
    private var lastFast: Fix? = null
    /** Erste Ortung nach der Fahrt: von hier aus zählt, ob man weggeht. */
    private var slowAt: Fix? = null
    private var fastRun = 0
    private var walkedFor = 0.0
    /** "Noch an Bord" getippt: an diesem Halt nicht noch einmal prüfen. */
    private var muted: Long? = null

    /** Letzte Ortung in Fahrt und erste danach: Dazwischen ist man ausgestiegen (siehe [ExitReview]). */
    val between: Pair<Fix?, Fix?> get() = lastFast to slowAt

    val check: ExitCheck? get() = open?.let { o -> ExitCheck(o.stop, p(o.logit), o.since, lastFix?.time ?: o.since, o.reasons.toSet()) }

    /** Ab [SURE], und das [HOLD] lang: ausgestiegen. */
    fun confirmed(now: Instant): Boolean = open?.sureSince?.let { now - it >= HOLD } == true

    /** Hier wurde "noch an Bord" getippt, und seither ist das Fahrzeug nicht weitergefahren. */
    fun declinedAt(stationId: Long): Boolean = muted == stationId

    /** Der Umstieg an diesem Halt war ein Irrtum: dort nicht gleich wieder prüfen. */
    fun mute(stationId: Long) {
        muted = stationId
    }

    fun decline() {
        muted = open?.stop?.stationId
        open = null
        walkedFor = 0.0
    }

    /** Schritte laut Bewegungssensor. Nur Zusatz: Im Zug zur Tür laufen ist auch Gehen. */
    fun onSteps() {
        val o = open ?: return
        if (o.steps >= 1.5) return
        o.steps += 0.5
        o.logit += 0.5
        o.reasons += ExitReason.Steps
    }

    fun onFix(trip: CandidateTrip, fix: Fix, plannedExit: Long? = null, afoot: Boolean? = null): ExitCheck? {
        if (fix.accuracyM > 50f) return check
        val dt = lastFix?.let { ((fix.time - it.time).inWholeMilliseconds / 1000.0).coerceIn(0.0, 10.0) } ?: 0.0
        // Nach einer langen Lücke ganz woanders aufgetaucht: Die Prüfung am alten Halt hat sich erledigt.
        if (lastFix?.let { fix.time - it.time >= 90.seconds } == true && open?.stop?.at?.let { Geo.distanceM(it, fix.at) > 400 + fix.accuracyM } == true) {
            open = null
            slowAt = null
            walkedFor = 0.0
        }
        val v = speed.add(fix)
        lastFix = fix
        if (v >= FAST) {
            lastFast = fix
            slowAt = null
            walkedFor = 0.0
            fastRun++
            open?.let { o ->
                o.logit -= 2.5
                o.sureSince = null
                val gone = o.stop.at?.let { Geo.distanceM(it, fix.at) > 150 } == true
                if (fastRun >= 2 || gone) open = null
            }
            if (open == null && muted != null) {
                val at = trip.stops.firstOrNull { it.stationId == muted }?.at
                if (at == null || Geo.distanceM(at, fix.at) > 200) muted = null
            }
            return check
        }
        fastRun = 0
        // Ohne GPS-Tempo ist "Gehen" nur aus Ortungen gerechnet, und die zittern im Stand genauso. Dann muss man auch weg sein.
        val moved = fix.speedMs != null || slowAt?.let { Geo.distanceM(it.at, fix.at) > 25 + 2 * fix.accuracyM } == true
        if (slowAt == null) slowAt = fix
        // Eine Tram an der Baustelle ist so langsam wie ein Fußgänger. Nur macht sie keine Schritte ([afoot]: null ohne Sensor).
        val pacing = v in 0.6..2.3 && moved
        val walking = pacing && afoot != false
        walkedFor = if (walking) walkedFor + dt else 0.0
        val fast = lastFast ?: return null // Noch gar nicht gefahren: Dann kann man auch nicht aussteigen.
        // Nach einem Halt noch einmal gefahren und nun an einem späteren Halt langsam: nicht am alten Halt hängen bleiben.
        open?.takeIf { fast.time > it.since && v <= SLOW }?.let { old ->
            val next = stopNear(trip, fix.at, if (onRoad) 120.0 else 250.0, fix.time)
            if (next != null && next.stationId != old.stop.stationId && trip.stops.indexOf(next) > trip.stops.indexOf(old.stop)) {
                val dOld = old.stop.at?.let { Geo.distanceM(it, fix.at) } ?: Double.MAX_VALUE
                val dNext = next.at?.let { Geo.distanceM(it, fix.at) } ?: Double.MAX_VALUE
                if (dNext < dOld) open = null
            }
        }
        if (open == null) {
            if (v <= SLOW) stopNear(trip, fix.at, if (onRoad) 120.0 else 250.0, fix.time)?.let { begin(trip, it, fix.time, plannedExit) }
            // Halt verpasst (GPS-Lücke), aber seit 20 s zu Fuß: der Halt, an dem zuletzt gefahren wurde.
            if (open == null && walkedFor >= 20) stopNear(trip, fast.at, 300.0, fast.time)?.let {
                begin(trip, it, fix.time, plannedExit)
                open?.logit = 0.0
            }
        }
        val o = open ?: return null
        // Zeiten können inzwischen aufgefrischt sein: derselbe Halt, aber mit der Abfahrt von jetzt.
        trip.stops.firstOrNull { it.stationId == o.stop.stationId && it.arrivalPlanned == o.stop.arrivalPlanned }?.let { o.stop = it }
        if (o.stood == null && v < 0.6) o.stood = fix
        val pace = if (onRoad) 0.12 else 0.06
        // Fahrplanabfahrt, frühestens aber 30 s nach der Ankunft hier: So zählt auch ein verspäteter Bus richtig.
        val leaves = maxOf(o.stop.departure ?: o.since, o.since + 30.seconds)
        val left = fix.time >= leaves + 30.seconds
        when {
            walking -> {
                o.logit += dt * pace + o.unproven
                o.unproven = 0.0
                if (walkedFor >= 8) o.reasons += ExitReason.Walking
            }
            pacing -> o.unproven = (o.unproven + dt * pace).coerceAtMost(15 * pace)
            v < 0.6 -> if (o.last || left) {
                val add = dt * if (o.last) 0.05 else 0.03
                if (o.last || (o.standing < 2.0 && o.logit < STANDING_CAP)) {
                    o.standing += add
                    o.logit += add
                }
            }
            else -> o.logit -= dt * 0.1
        }
        if (left && !o.last) o.reasons += ExitReason.VehicleLeft
        // Neben der Strecke, nur mit echtem Linienverlauf: Eine Luftlinie wüsste nicht, wo die Straße ist.
        val route = trip.routeAhead
        if (route != null && o.offRoute < 2.0 && Polyline.distanceM(route, fix.at).first > 40 + fix.accuracyM) {
            o.offRoute += dt * 0.08
            o.logit += dt * 0.08
            o.reasons += ExitReason.OffRoute
        }
        o.logit = o.logit.coerceIn(-3.0, 5.0)
        // Im Zug auf und ab gehen sind auch Schritte. Draußen ist erst, wer sich vom Fleck entfernt, an dem der Zug steht.
        val inside = !onRoad && !o.last && afoot != null && o.stop.stationId != plannedExit && o.stood?.let { Geo.distanceM(it.at, fix.at) < 20 + fix.accuracyM } == true
        if (p(o.logit) >= SURE && !inside) { if (o.sureSince == null) o.sureSince = fix.time } else o.sureSince = null
        return check
    }

    private fun begin(trip: CandidateTrip, stop: TripStop, at: Instant, plannedExit: Long?) {
        if (stop.stationId == muted) return
        val last = stop.stationId == trip.last.stationId
        // Startwert: an jedem Halt steigt etwa jeder Fünfte aus, am selbst genannten Ziel eher, am Endhalt fast jeder.
        val start = if (last) 1.0 else if (stop.stationId == plannedExit) 0.4 else -1.4
        open = Open(stop, at, start, last)
    }

    private fun stopNear(trip: CandidateTrip, p: LatLon, radiusM: Double, at: Instant): TripStop? {
        // Soll die ganze Fahrt ausfallen und wir sitzen drin, stimmt die Meldung nicht: Dann zählen alle Halte.
        val fake = trip.ahead.drop(1).all { it.cancelled }
        val near = trip.ahead.drop(1).mapNotNull { s -> s.at?.takeIf { fake || !s.cancelled }?.let { s to Geo.distanceM(it, p) } }.filter { it.second <= radiusM }
        val best = near.minByOrNull { it.second } ?: return null
        // Zweimal derselbe Bahnhof (Kopfmachen, Schleife): der Halt, dessen Ankunft am nächsten an jetzt liegt.
        return near.filter { it.first.stationId == best.first.stationId }
            .minBy { (s, _) -> s.arrival?.let { (it - at).absoluteValue } ?: Duration.INFINITE }.first
    }

    private fun p(logit: Double) = 1 / (1 + exp(-logit))

    companion object {
        /**
         * Ab hier checkt der Autopilot selbst aus, wenn es [HOLD] lang so bleibt. Probewert, noch nicht endgültig: Nach
         * echten Fahrten anhand der Protokollzeilen "exit.check" und "exit.reopened" nachstellen.
         */
        const val SURE = 0.9
        val HOLD: Duration = 15.seconds
        /** m/s: schneller ist Fahren (16 km/h), langsamer als [SLOW] ist Anhalten. */
        const val FAST = 4.5
        private const val SLOW = 2.5
        /** Stehen allein kommt höchstens auf 85 %. */
        private val STANDING_CAP = ln(0.85 / 0.15)
    }
}
