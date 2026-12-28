package io.github.axon05.gleisbuch.app.autopilot

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll

/**
 * Was der Autopilot über Bahnhöfe und Fahrten wissen muss. In der App fragt das Träwelling und den Gleisbuch-Server,
 * in Tests eine feste Tabelle.
 */
interface Timetable {
    /** Bahnhöfe im Umkreis von [radiusM], nächster zuerst. */
    suspend fun stationsNear(p: LatLon, radiusM: Double = 400.0): List<StationArea>

    /** Abfahrten am Bahnhof rund um [around], ±10 min reicht. */
    suspend fun departures(station: StationArea, around: Instant): List<BoardDeparture>

    /** Die Fahrt hinter einer Abfahrt, mit Halten ab [station]. null, wenn Träwelling sie nicht liefert. */
    suspend fun trip(station: StationArea, departure: BoardDeparture): CandidateTrip?

    /** Bahnsteige des Bahnhofs (Gleis → Lage), leer wenn unbekannt. */
    suspend fun platforms(station: StationArea): Map<String, LatLon> = emptyMap()

    /** Halte von [trip] mit den Zeiten von jetzt, am Zwischenspeicher vorbei. null: keine neuen Zeiten. */
    suspend fun refresh(trip: CandidateTrip): List<TripStop>? = null
}

/**
 * Ein gefahrener Abschnitt. [statusId] gibt es erst nach dem Check-in, [exit] erst nach dem Ausstieg.
 * [plannedExit]: "Bis wohin?" beantwortet; dort steigt man laut eigener Aussage aus.
 * [review]: Der Ausstieg war knapp; diese Halte kommen in Frage, bis jemand einen bestätigt (siehe [ExitReview]).
 */
data class Leg(val trip: CandidateTrip, val statusId: Long? = null, val exit: TripStop? = null, val plannedExit: TripStop? = null, val review: List<TripStop> = emptyList())

/** Alles, was in den Autopiloten hineingeht. Die Liste dieser Eingaben ist das Fahrtenbuch für die Wiederherstellung. */
sealed interface AutopilotInput {
    val time: Instant

    data class Position(val fix: Fix) : AutopilotInput {
        override val time get() = fix.time
    }

    /** Die Uhr tickt (Erinnerungen, Tunnel, automatisches Ende). */
    data class Tick(override val time: Instant) : AutopilotInput

    /** Tipp auf einen Zug. Daneben checkt der Autopilot selbst ein, sobald die Fahrt feststeht. */
    data class PickTrain(override val time: Instant, val departureId: String) : AutopilotInput

    /** "Anderer Zug…": öffnet die Abfahrtstafel. */
    data class OtherTrain(override val time: Instant) : AutopilotInput

    /** Ausstieg bestätigt; [stationId] null = "noch nicht sicher", dann gilt der letzte Halt. */
    data class ConfirmExit(override val time: Instant, val stationId: Long?) : AutopilotInput

    /** Nach dem Ausstieg berichtigt oder bestätigt, wo man wirklich ausgestiegen ist ([Leg.review]). */
    data class CorrectExit(override val time: Instant, val departureId: String, val stationId: Long) : AutopilotInput

    /** "Bis wohin?" beantwortet: Ziel des laufenden Abschnitts. */
    data class PickExit(override val time: Instant, val stationId: Long) : AutopilotInput

    /** "Doch noch im Zug": die Ausstiegsfrage war falsch. */
    data class StillOnBoard(override val time: Instant) : AutopilotInput

    /** Die App hat eingecheckt und die Status-ID bekommen. */
    data class CheckedIn(override val time: Instant, val departureId: String, val statusId: Long) : AutopilotInput

    /** "Fahrt beendet". */
    data class Finish(override val time: Instant) : AutopilotInput

    /**
     * Der Beschleunigungssensor hat einen Halt gezählt: Das Fahrzeug stand von [from] bis [time] und fährt jetzt
     * wieder. Im Tunnel der einzige Hinweis, wo man ist.
     */
    data class VehicleStop(override val time: Instant, val from: Instant) : AutopilotInput

    /** Das Bordportal im ICE-WLAN nennt den Zug: [trainType] und [number], z. B. "ICE" und "1074". */
    data class TrainSays(override val time: Instant, val trainType: String, val number: String) : AutopilotInput

    /**
     * Ein Handy in der Nähe, das seit einigen Halten mit uns fährt, nennt seine wahrscheinlichste Fahrt
     * ([RideModel.tripTag]) und wie sicher es ist (docs/DEVELOPERS.md).
     */
    data class PeerSays(override val time: Instant, val tripTag: Int, val confidence: Double) : AutopilotInput

    /**
     * "Falsche Abfahrt": Der Autopilot hat eingecheckt, und das ist absolut falsch. Der einzige Eingriff, den der
     * Mensch hat, und erst nach der Entscheidung: Check-in weg, diese Fahrt nie wieder, Rennen mit den übrigen.
     */
    data class WrongTrip(override val time: Instant, val departureId: String) : AutopilotInput

    /** Der Bewegungssensor spürt seit einigen Sekunden Schritte. */
    data class Steps(override val time: Instant) : AutopilotInput

    /** Zehn Sekunden Rütteln bis [time], zusammengefasst ([ShakeWindows]). Nur fürs Modell: Rollt das Handy, wenn die Bahn rollt? */
    data class Shaking(override val time: Instant, val shake: Shake) : AutopilotInput

    /** Frische Zeiten zu einer Fahrt (Antwort auf [AutopilotEffect.RefreshTrip]). */
    data class TripTimes(override val time: Instant, val departureId: String, val stops: List<TripStop>) : AutopilotInput
}

/** Was der Autopilot von der App will. */
sealed interface AutopilotEffect {
    /** Einchecken, Ziel vorerst der Endhalt ("noch nicht sicher" heißt letzter Halt). */
    data class CheckIn(val trip: CandidateTrip, val destination: TripStop) : AutopilotEffect

    /** Ziel des Check-ins nachträglich setzen (`PUT /v1/status/{id}`). */
    data class SetDestination(val statusId: Long, val stop: TripStop) : AutopilotEffect

    data class OpenBoard(val station: StationArea) : AutopilotEffect

    /** Erinnern; [final]: das Fenster für volle Punkte schließt gleich. */
    data class Remind(val final: Boolean) : AutopilotEffect

    /** Falscher Zug erkannt und korrigiert: diesen Check-in bei Träwelling wieder löschen. */
    data class DeleteStatus(val statusId: Long) : AutopilotEffect

    /** Fahrt vorbei: Spur löschen. */
    data object DeleteTrack : AutopilotEffect

    /**
     * Man wartet an [station]: Abfahrten und Fahrten der nächsten Minuten jetzt laden, solange es Netz gibt. Unten im
     * Tunnel ist es dafür zu spät.
     */
    data class Prefetch(val station: StationArea, val at: Instant) : AutopilotEffect

    /** Zeiten dieser Fahrt neu laden; die Antwort kommt als [AutopilotInput.TripTimes]. Ortungen warten nicht aufs Netz. */
    data class RefreshTrip(val trip: CandidateTrip) : AutopilotEffect
}

/** Zustand für die Benachrichtigung. */
sealed interface JourneyState {
    val legs: List<Leg>

    data class Waiting(
        override val legs: List<Leg>,
        val station: StationArea?,
        /** Das Rennen vor der Abfahrt: was man wohl nehmen will (nur Anzeige). */
        val prospects: List<Followed> = emptyList(),
    ) : JourneyState

    data class WhichTrain(
        override val legs: List<Leg>,
        val station: StationArea,
        val departedAt: Instant,
        val options: List<Followed>,
        val askedAt: Instant,
        /** Im Tunnel eingestiegen: dann nie "wahrscheinlich", immer fragen. */
        val underground: Boolean = false,
        /**
         * Noch nicht fragen: Das Modell sammelt Beweise und entscheidet selbst. Die App zeigt "Erkennt deine Abfahrt"
         * statt Knöpfen. Gefragt wird erst, wenn auch das Modell es nicht auflösen kann.
         */
        val quiet: Boolean = false,
    ) : JourneyState {
        val likely: Followed? get() = if (underground) null else options.firstOrNull()?.takeIf { it.confidence >= Candidates.LIKELY }
    }

    /** [askWhereTo]: eingecheckt bis zum Endhalt, die Frage "Bis wohin?" ist offen. */
    data class OnTrain(
        override val legs: List<Leg>,
        val leg: Leg,
        val inTunnel: Boolean = false,
        val askWhereTo: Boolean = false,
        /**
         * Wie sicher das Modell diese Fahrt sieht. Ab [Autopilot.RECOGNIZED] ist es Fakt ("Erkannt") und bleibt es;
         * darunter ist der Check-in vorläufig: erstmal rein, korrigiert wird, falls nötig.
         */
        val confidence: Double = 1.0,
        /** Halte dieser Fahrt, an denen man zur Fahrplanzeit vorbeikam: der Abgleich von Zeit und Bewegung. */
        val passed: List<String> = emptyList(),
        /** Wo auf der Strecke man laut Standort ist; null, solange keine Ortung dazu passt. */
        val progress: RideProgress? = null,
        /** Prüft gerade, ob man ausgestiegen ist. */
        val exitCheck: ExitCheck? = null,
    ) : JourneyState {
        val recognized: Boolean get() = confidence >= Autopilot.RECOGNIZED
    }

    data class WhichExit(override val legs: List<Leg>, val leg: Leg, val options: List<TripStop>, val askedAt: Instant) : JourneyState {
        val likely: TripStop? get() = options.firstOrNull()
    }

    /** Ausgestiegen, aber das Ziel ist noch nicht erreicht: wartet auf den nächsten Zug. */
    data class Changing(override val legs: List<Leg>, val station: StationArea, val prospects: List<Followed> = emptyList()) : JourneyState

    data class Finished(override val legs: List<Leg>, val reason: FinishReason) : JourneyState
}

enum class FinishReason { Rider, MaxDuration, NoMovement }

/** Derselbe Zustand mit anderen Abschnitten. */
fun JourneyState.withLegs(legs: List<Leg>): JourneyState = when (this) {
    is JourneyState.Changing -> copy(legs = legs)
    is JourneyState.Finished -> copy(legs = legs)
    is JourneyState.Waiting -> copy(legs = legs)
    is JourneyState.WhichTrain -> copy(legs = legs)
    is JourneyState.OnTrain -> copy(legs = legs)
    is JourneyState.WhichExit -> copy(legs = legs)
}

/**
 * Den Ausstieg der Fahrt [departureId] auf [stationId] festlegen: die neuen Abschnitte und was bei Träwelling zu tun ist.
 * null, wenn es dazu nichts (mehr) zu berichtigen gibt. Auch nach dem Ende der Fahrt, deshalb ohne [Autopilot].
 */
fun correctExit(legs: List<Leg>, departureId: String, stationId: Long): Pair<List<Leg>, List<AutopilotEffect>>? {
    val i = legs.indexOfFirst { it.trip.departure.id == departureId && it.review.isNotEmpty() }
    val leg = legs.getOrNull(i) ?: return null
    val stop = leg.review.firstOrNull { it.stationId == stationId } ?: return null
    // Ohne bekannten Ausstieg ist man bis zum Endhalt eingecheckt.
    val same = (leg.exit ?: leg.trip.last).stationId == stationId
    Trace.event("exit.corrected", "from" to leg.exit?.name, "to" to stop.name, "changed" to !same)
    val put = leg.statusId?.takeIf { !same }?.let { AutopilotEffect.SetDestination(it, stop) }
    return legs.toMutableList().also { it[i] = leg.copy(exit = stop, review = emptyList()) } to listOfNotNull(put)
}

/**
 * Der Autopilot: Ortungen, Uhr und Tipps rein, Zustand und Wirkungen raus.
 *
 * Eingecheckt wird, sobald die Fahrt feststeht (Regeln oder, mit [modelDecides], das [RideModel]), sonst nach einem
 * Tipp. Gefragt wird so selten wie möglich: Es heißt Autopilot, nicht Beifahrer mit Fragebogen.
 *
 * [planned]: Abfahrts-IDs aus der gewählten Verbindung.
 */
class Autopilot(
    private val timetable: Timetable,
    startedAt: Instant,
    private val planned: Set<String> = emptySet(),
    private val destinationStationId: Long? = null,
    /** Darf das Modell selbst einchecken, aussteigen und Fragen zurückhalten? Sonst läuft es nur mit (Schatten). */
    private val modelDecides: Boolean = false,
    /** Stellschrauben (von Hand oder vom Trainer), siehe [ModelParams]. */
    private val params: ModelParams = ModelParams.current,
    /** Für Nebensachen (mögliche Anschlüsse): darf verzichten, wenn das Anfrage-Budget knapp wird. */
    background: Timetable? = null,
) {
    /** Die ganze Fahrt als Rätsel (docs/DEVELOPERS.md): läuft immer mit, entscheidet nur mit [modelDecides]. */
    val model = RideModel(timetable, params, background ?: timetable)

    /** Die Frage (nach [JourneyState.WhichTrain.askedAt]), die das Modell nicht auflösen konnte: die wird gestellt. */
    private var askFor: Instant? = null
    /** Leise gefragt, weil zwei Züge gleichauf liegen: Dann klingelt auch keine Erinnerung. */
    private var askSoftly: Instant? = null
    var state: JourneyState = JourneyState.Waiting(emptyList(), null)
        private set

    private val filter = FixFilter()
    private val motion = MotionClassifier()
    private var watch: StationWatch? = null
    private var watchArea: StationArea? = null
    private var follow: Follow? = null
    private var lastGood: Fix? = null
    /** Noch am Einstieg oder schon weg? Kennt auch die ungenauen Ortungen, die [lastGood] auslässt. */
    private val whereabouts = Whereabouts(params.awayM)
    /** Wann nach mindestens 30 s ohne Ortung wieder eine kam. */
    private var darkEnded: Instant? = null
    /**
     * Beginn der Reise. Kommt die erste Eingabe mit einer ganz anderen Uhrzeit (Simulation, Uhr umgestellt), zählt
     * sie: sonst sähe eine Reise am 12. Januar, gestartet am 23. Dezember, nach drei Wochen Fahrt aus. So lange
     * braucht nicht einmal die Bahn.
     */
    private var started: Instant = startedAt
    private var firstInput = true
    private var lastMoving: Instant = startedAt
    private var lastStationLookup: Instant? = null
    private var remindedFirst = false
    private var remindedFinal = false
    private var remindedExit = false

    // Ausstieg: Halt der Fahrt, an dem das Handy steht, seit wann.
    private var exitStop: TripStop? = null
    private var exitSince: Instant? = null
    private var exitDeclined: Long? = null

    /** Gute Ortungen in Folge neben der Strecke des eingecheckten Zugs: ab drei ist es der falsche. */
    private var offTrack = 0

    /** Abschnitt, der gerade korrigiert wird (falscher Zug): Sein Check-in wird beim richtigen Einsteigen gelöscht. */
    private var correcting: Leg? = null

    /**
     * Halt, an dem schon nach dem Ausstieg gefragt wurde, und wann wir dort wieder losfuhren. Geht es danach neben der
     * Strecke weiter, war das kein falscher Zug, sondern ein Umstieg dort (zwei Linien teilen sich oft ein Stück Gleis).
     */
    /** Zuletzt gestreifte Halte mit Uhrzeit: Abfahrten im Bus fallen nicht immer dort auf, wo man eingestiegen ist. */
    private val visited = ArrayDeque<Pair<StationArea, Instant>>()

    private var lastRescue: Instant? = null
    /** Halt und Zeit der letzten Ortung am gefragten Ausstieg. */
    private var lastAtStop: Pair<Long, Instant>? = null
    /** Abfahrten am Einstieg, die nicht unter die ersten 20 kamen: erste Wahl, wenn unterwegs alle rausfliegen. */
    private var reserve: Pair<StationArea, List<BoardDeparture>>? = null

    private var askedHalt: TripStop? = null
    private var askedHaltLeft: Instant? = null

    /** Fahrten, deren Check-in verworfen ist: kommt die Antwort von Träwelling noch, gleich wieder löschen. */
    private val discarded = mutableSetOf<String>()

    // Tunnel beim Einstieg: letzte Ortung im Bahnhof.
    private var lastInStation: Pair<StationArea, Fix>? = null

    suspend fun handle(input: AutopilotInput): List<AutopilotEffect> {
        if (firstInput) {
            firstInput = false
            if ((input.time - started).absoluteValue > 24.hours) {
                started = input.time
                lastMoving = input.time
            }
        }
        val before = state
        if (input !is AutopilotInput.Position && input !is AutopilotInput.Tick) {
            Trace.event("input", "type" to input::class.simpleName, "at" to input.time.toString(), "detail" to input.toString())
        }
        val effects = dispatch(input).toMutableList()
        model.observe(input)
        if (modelDecides) effects += decide(input.time)
        showProspects()
        // Das Rennen am Bahnsteig ändert den Zustand mit jeder Ortung; ins Protokoll kommt nur, was sich wirklich ändert.
        if (state.trace() != before.trace()) Trace.event("state", "at" to input.time.toString(), "value" to state.trace())
        effects.forEach { Trace.event("effect", "at" to input.time.toString(), "value" to it.trace()) }
        return effects
    }

    private suspend fun dispatch(input: AutopilotInput): List<AutopilotEffect> = when (input) {
        is AutopilotInput.Position -> {
            whereabouts.onFix(input.fix)
            onFix(input.fix)
        }
        is AutopilotInput.Tick -> onTick(input.time)
        is AutopilotInput.PickTrain -> onPick(input)
        is AutopilotInput.OtherTrain -> when (val s = state) {
            is JourneyState.WhichTrain -> listOf(AutopilotEffect.OpenBoard(s.station))
            else -> emptyList()
        }
        is AutopilotInput.ConfirmExit -> onExit(input, byUser = true)
        is AutopilotInput.CorrectExit -> onCorrectExit(input)
        is AutopilotInput.PickExit -> onPickExit(input)
        is AutopilotInput.StillOnBoard -> onStillOnBoard()
        is AutopilotInput.CheckedIn -> onCheckedIn(input)
        is AutopilotInput.Finish -> finish(FinishReason.Rider)
        is AutopilotInput.VehicleStop -> onVehicleStop(input)
        is AutopilotInput.TrainSays -> onTrainSays(input)
        is AutopilotInput.PeerSays -> emptyList() // Nur fürs Modell.
        is AutopilotInput.Shaking -> {
            feltAt = input.time
            if (feltFrom == null) feltFrom = input.time
            if (input.shake == Shake.Walking) walked(input.time)
            emptyList()
        }
        is AutopilotInput.WrongTrip -> onWrongTrip(input)
        is AutopilotInput.Steps -> {
            lastStep = input.time
            walked(input.time)
            exitWatch?.onSteps()
            emptyList()
        }
        is AutopilotInput.TripTimes -> onTripTimes(input)
    }

    private fun showProspects() {
        val list = model.prospects.map { Followed(it.trip, it.share, it.status, confidence = Math.round(it.share * 1000) / 1000.0) }
        when (val s = state) {
            is JourneyState.Waiting -> if (s.prospects != list) state = s.copy(prospects = list)
            is JourneyState.Changing -> {
                // Der Bus, aus dem man gerade ausgestiegen ist, ist keine nächste Abfahrt, auch wenn er noch am Halt steht.
                val left = s.legs.lastOrNull()?.trip?.departure?.id
                val next = list.filter { it.trip.departure.id != left }
                val total = next.sumOf { it.confidence }
                val shown = if (next.size == list.size || total <= 0) next else next.map { f ->
                    val share = Math.round(f.confidence / total * 1000) / 1000.0
                    f.copy(confidence = share)
                }
                if (s.prospects != shown) state = s.copy(prospects = shown)
            }
            else -> Unit
        }
    }

    /** Ausstieg, den das Modell allein entschieden hat, ohne dass jemand gelaufen ist: welche Fahrt, welcher Halt. */
    private data class AutoLeft(val id: String, val stationId: Long)

    private var autoLeft: AutoLeft? = null

    /** Hier hat ein "Falsch" den Ausstieg zurückgenommen: Das Modell allein beendet diese Fahrt dort nicht noch einmal. */
    private var stayed: AutoLeft? = null

    /** Danach ging es angeblich in [to] weiter. */
    private data class AutoChange(val from: String, val to: String, val stationId: Long)

    /** Der letzte solche Umstieg. War er falsch, geht es in der Fahrt davor weiter (siehe [backTo]). */
    private var autoChange: AutoChange? = null

    /** Das Modell sagt: an [stop] umgestiegen in [next]. */
    /** Letztes Gehen und letztes Rütteln überhaupt, für [gotOff]. */
    private val walks = ArrayDeque<Pair<Instant, LatLon?>>()

    /** Der letzte echte Schritt. Ein Handy in unruhiger Hand rüttelt wie beim Gehen, Schritte zählt es dabei keine. */
    private var lastStep: Instant? = null

    private fun walked(at: Instant) {
        walks.addLast(at to lastGood?.at)
        while (walks.size > 600) walks.removeFirst()
    }
    private var feltAt: Instant? = null

    /**
     * Umsteigen heißt laufen, wenigstens über den Bahnsteig. Fährt hinter der S9 die S1 auf demselben Gleis, passt sie
     * irgendwann besser zur Uhr, nur ist niemand umgestiegen. Ohne Schritte zählt der Wechsel erst, wenn man die Strecke
     * der alten Fahrt verlässt. Meldet das Handy gar keine Bewegung, bleibt es bei der Rechnung des Modells.
     */
    private fun gotOff(leg: Leg, stop: TripStop, now: Instant): Boolean {
        if (feltAt?.let { now - it <= 3.minutes } != true) return true
        val since = stop.arrival?.let { model.stoodAt(stop, it) } ?: ((stop.arrival ?: now) - 2.minutes)
        // Gelaufen, und zwar dort: Wer jetzt am Ziel über den Bahnsteig geht, ist nicht vorhin drei Halte früher umgestiegen.
        if (walks.any { (t, at) -> t >= since && (at == null || stop.at?.let { Geo.distanceM(it, at) <= 500 } != false) }) return true
        val fix = lastGood ?: return false
        return leg.trip.routeDistance(fix.at)?.let { (d, allowed) -> d > allowed } == true
    }

    /**
     * Fuhr [trip] schon ab, bevor man aus der letzten Fahrt ausstieg? Dann kann man danach nicht eingestiegen sein. Am
     * Ziel passte der Zug nebenan sonst noch eine Minute lang besser zur Uhr und bekam einen Check-in obendrauf.
     */
    private fun over(trip: CandidateTrip, legs: List<Leg>): Boolean {
        val off = legs.lastOrNull()?.exit?.arrival ?: return false
        val board = trip.stops[trip.boardIndex]
        if (board.departure?.let { it < off - 2.minutes } == true) return true
        // Fallen die Live-Zeiten auf den Plan zurück, liegt die Ankunft plötzlich weit in der Vergangenheit. Wer am selben
        // Bahnhof einstieg, muss nach dem erlebten Ausstieg erst wieder dorthin zurück: Der Zug nebenan war es nicht.
        val last = legs.last()
        val start = last.trip.stops[last.trip.boardIndex].at ?: return false
        if (board.at?.let { Geo.distanceM(it, start) <= 600 } != true) return false
        return leftFor[last.trip.departure.id]?.let { left -> board.departure?.let { it < left - 2.minutes } } == true
    }

    /** Gute Ortungen der letzten [TRAIL], um später zu wissen, ob man am Einstieg war. */
    private val fixTrail = ArrayDeque<Fix>()

    /**
     * Wer an keinem Halt von [trip] war, als sie dort abfuhr, sitzt nicht drin. Auf der Autobahn neben den Gleisen passt
     * der Zug sonst minutenlang perfekt zur Ortung. Gab es dort keine Ortung (Tunnel, Handy aus) oder begann die Reise
     * schon in Fahrt, weiß es niemand: Dann gilt diese Regel nicht.
     */
    private fun neverThere(trip: CandidateTrip, now: Instant): Boolean {
        if (legsSoFar() == 0 && model.startedRiding) return false
        // Liegt der Einstieg länger zurück als das Gedächtnis, weiß es auch niemand mehr.
        val boarded = trip.stops[trip.boardIndex].departure ?: return false
        if (fixTrail.firstOrNull()?.let { it.time > boarded - 2.minutes } != false) return false
        var nearest = Double.MAX_VALUE
        for (stop in trip.stops) {
            val dep = stop.departure ?: continue
            val at = stop.at ?: continue
            if (dep > now) break
            val around = fixTrail.filter { it.time >= dep - 4.minutes && it.time <= dep + THERE_LATE }
            // Eine Lücke von zweieinhalb Minuten rund um die Abfahrt reicht zum ungesehenen Einsteigen.
            val times = listOf(dep - 2.minutes) + around.map { it.time }.filter { it > dep - 2.minutes && it < minOf(now, dep + 2.minutes) } + minOf(now, dep + 2.minutes)
            if (stop === trip.stops[trip.boardIndex] && times.zipWithNext { a, b -> b - a }.max() >= 150.seconds) return false
            // Vorbeifahren ist nicht Einsteigen: Es zählt nur, wo man stand oder ging.
            nearest = minOf(nearest, around.filter { (it.speedMs ?: 0f) <= 3f }.minOfOrNull { Geo.distanceM(it.at, at) - it.accuracyM } ?: Double.MAX_VALUE)
        }
        if (nearest <= params.boardSeenM || nearest == Double.MAX_VALUE) return false
        Trace.event("model.wait", "line" to trip.departure.line, "where" to "never at a stop", "away" to nearest.toInt())
        return true
    }

    /**
     * Saß man nie in [own], sondern in einer anderen Fahrt vom selben Einstieg, und ist aus der schon in [id] umgestiegen?
     * Ist die richtige Fahrt vorbei, bevor sie sicher war, bliebe der falsche Check-in sonst für immer stehen: In die
     * nächste konnte man an seinem Einstieg ja wirklich nicht steigen.
     */
    private fun tookOther(own: Leg, legs: List<Leg>, id: String, b: ModelBelief, now: Instant): Boolean {
        val known = legs.map { it.trip.departure.id }.toSet()
        return b.paths.filter { (path, _) ->
            val open = path.filter { it.trip.departure.id !in known }
            open.size >= 2 && open.last().trip.departure.id == id && open.none { it.trip.departure.id == own.trip.departure.id } &&
                !neverThere(open.first().trip, now) && couldBoard(own, open.first().trip, now)
        }.sumOf { it.second } >= params.rivalSure
    }

    /**
     * Konnte man statt in [own] in [trip] gestiegen sein? Entweder am selben Bahnsteig, solange man noch dort war, oder
     * unterwegs, und dann mit Schritten an dem Halt. Sonst fuhr der Schnellbus ab, als man längst im anderen Bus saß.
     */
    private fun couldBoard(own: Leg, trip: CandidateTrip, now: Instant): Boolean {
        if (feltAt?.let { now - it <= 3.minutes } != true) return true
        val board = trip.stops[trip.boardIndex]
        val at = board.at ?: return true
        val dep = board.departure ?: return true
        val start = own.trip.stops[own.trip.boardIndex]
        val left = start.departure ?: return true
        if (start.at?.let { Geo.distanceM(it, at) <= 600 } != false) {
            // Gemeldete Zeiten der Bahn liegen auch mal Minuten daneben. Ein Bus fährt höchstens eine zu früh.
            val early = if (trip.departure.onRoad) 90.seconds else 5.minutes
            val gone = fixTrail.firstOrNull { it.time >= left - 3.minutes && (it.speedMs ?: 0f) > 4f && Geo.distanceM(it.at, at) > 200 + it.accuracyM } ?: return true
            return dep - early <= gone.time
        }
        return walks.any { (t, where) -> t >= dep - 5.minutes && (where == null || Geo.distanceM(where, at) <= 500) }
    }

    /** Seit wann der Bewegungssensor etwas meldet. */
    private var feltFrom: Instant? = null

    /**
     * An den Einstieg herangerollt und dort keinen Schritt gegangen: So kommt niemand in einen Zug. Das ist ein Auto an
     * der Schranke neben dem Bahnhof, das zufällig im Takt der Bahn hält.
     */
    private fun neverOnFoot(trip: CandidateTrip): Boolean {
        val board = trip.stops[trip.boardIndex]
        val at = board.at ?: return false
        val dep = board.departure ?: return false
        if (legsSoFar() > 0 || model.startedRiding) return false
        val first = fixTrail.firstOrNull() ?: return false
        // Fuhr sie schon, als der Autopilot begann, ist nur der Einstieg falsch geraten.
        if (trip.stops.first().departure?.let { it <= first.time } == true && trip.copy(boardIndex = 0).expectedAt(first.time)?.let { Geo.distanceM(it, first.at) < 1_000 } == true) return false
        // Das Heranrollen liegt vor dem Stehen am Einstieg. Ein Zug, der vor seiner Minute abfährt, rollt danach.
        val stood = fixTrail.lastOrNull { it.time <= dep + 1.minutes && Geo.distanceM(it.at, at) <= 150 + it.accuracyM } ?: return false
        val came = fixTrail.lastOrNull { it.time < stood.time && (it.speedMs ?: 0f) > 4f && Geo.distanceM(it.at, at) > 200 + it.accuracyM } ?: return false
        if (feltFrom?.let { it <= came.time } != true) return false
        if (walks.any { it.first >= came.time && it.first <= dep + 5.minutes }) return false
        // Zu Fuß an einem früheren Halt derselben Fahrt, als sie dort abfuhr: Man rollte in ihr hierher, nicht im Auto.
        val sooner = trip.stops.take(trip.boardIndex).any { s ->
            val left = s.departure
            val where = s.at
            left != null && where != null && walks.any { (t, p) -> p != null && t >= left - 5.minutes && t <= left + 2.minutes && Geo.distanceM(p, where) <= 200 }
        }
        if (sooner) return false
        Trace.event("model.wait", "line" to trip.departure.line, "where" to "rolled to the stop, no steps")
        return true
    }

    /** Seit wann es nach dem Ausstieg auf der Strecke derselben Fahrt weitergeht, genau dort, wo sie gerade ist. */
    private var onAgain: Pair<String, Instant>? = null

    /**
     * Kurz draußen gewesen, den Rucksack geholt und wieder eingestiegen: Man rollt genau dort, wo die alte Fahrt jetzt
     * ist. Der nächste Zug der Linie wäre Minuten weiter hinten.
     */
    private fun backAboard(legs: List<Leg>, b: ModelBelief, now: Instant): Leg? {
        val leg = legs.lastOrNull()?.takeIf { it.exit != null && it.trip.departure.id != userLeft && it.trip.departure.id !in rejected } ?: return null
        val id = leg.trip.departure.id
        val fix = lastGood
        // Wer noch am Halt stand, als sie längst weg war, sitzt in der nächsten.
        // Nach dem Ausstieg wird die alte Fahrt nicht mehr aufgefrischt; das Modell hat ihre neuesten Zeiten.
        val trip = b.current.firstOrNull { it.first.trip.departure.id == id }?.first?.trip ?: leg.trip
        val out = leg.exit?.let { e -> trip.stops.lastOrNull { it.name == e.name } ?: e }
        val gone = out?.let { it.departure ?: it.arrival }
        val stayed = out?.at?.let { p -> fixTrail.lastOrNull { Geo.distanceM(it.at, p) <= 200 + it.accuracyM } }
        val inTime = gone == null || stayed == null || stayed.time <= gone + 90.seconds
        val near = fix != null && inTime && stillRolling(leg, now) && listOf(-60, -30, 0, 30, 60).any { s -> trip.expectedAt(now + s.seconds)?.let { Geo.distanceM(it, fix.at) <= 800 } == true }
        if (!near || b.current.any { it.first.trip.departure.id != id && it.second >= 0.5 }) {
            if (fix != null && now - fix.time < 5.seconds) onAgain = null
            return leg.takeIf { heldUp(it, trip, b, now) }
        }
        val since = onAgain?.takeIf { it.first == id }?.second ?: now.also { onAgain = id to now }
        return leg.takeIf { now - since >= 45.seconds }
    }

    /** Bis zu diesem Halt saß man sicher in der Fahrt: Kennung und Halt. */
    private var rodeTo: Pair<String, TripStop>? = null

    /** Seit wann feststeht, dass man aus der Fahrt heraus ist, egal wo. */
    private var outSince: Pair<String, Instant>? = null

    /** Aus dieser Fahrt war man ganz sicher heraus, bevor der Ausstieg gebucht wurde. */
    private var surelyOut: String? = null

    /**
     * Sicher draußen, nur der Halt ist offen: Wer vom Bahnsteig gleich aufs Rad steigt, geht dem Modell nicht genug. Es
     * teilt sich dann auf "hier ausgestiegen" und "einen Halt früher, seither in etwas Unbekanntem", und kein Halt kommt
     * allein auf [ModelParams.sure]. Zusammen sind sie sicher. Es gilt der letzte Halt, bis zu dem man sicher mitfuhr, und
     * nur, wenn dort jemand gelaufen ist: Auch eine Umleitung sieht nach etwas Unbekanntem aus.
     */
    private fun outSomewhere(leg: Leg, b: ModelBelief, now: Instant): TripStop? {
        val id = leg.trip.departure.id
        val own = b.current.filter { it.first.trip.departure.id == id }.sumOf { it.second }
        val left = b.paths.filter { (p, _) -> p.lastOrNull()?.let { it.trip.departure.id == id && it.exitStop != null } == true }
        if (own >= STILL_IN || left.sumOf { it.second } < OUT_SURE) {
            outSince = null
            return null
        }
        val since = outSince?.takeIf { it.first == id }?.second ?: now.also { outSince = id to now }
        val stop = rodeTo?.takeIf { it.first == id }?.second ?: return null
        if (now - since < 1.minutes || left.filter { (p, _) -> p.last().exitStop?.stationId == stop.stationId }.sumOf { it.second } < OUT_HERE) return null
        val from = stop.arrival?.let { model.stoodAt(stop, it) } ?: ((stop.arrival ?: return null) - 1.minutes)
        return stop.takeIf { walks.any { (t, at) -> t >= from && at != null && stop.at?.let { Geo.distanceM(it, at) <= 500 } == true } }
    }

    /** Rollt auf der alten Strecke weiter, aber verspätet: Fahrt, seit wann, und wie weit hinter dem Fahrplan. */
    private var behind: Triple<String, Instant, Duration>? = null

    /**
     * Nothalt kurz vor dem Bahnhof, im Gang auf und ab gegangen: Das sah nach Ausstieg aus. Dann rollt derselbe Zug weiter,
     * Minuten hinter seinen gemeldeten Zeiten. Kennt das Modell keine andere Fahrt hier und bleibt der Abstand zum
     * Fahrplan eine Minute lang gleich, ist es noch immer die alte. Ein Gegenzug fiele dabei zwei Minuten zurück,
     * ein Fahrrad neben den Gleisen eine Dreiviertelminute. Stand der Ausstieg schon fest ([outSomewhere]), zählt es nicht.
     */
    private fun heldUp(leg: Leg, trip: CandidateTrip, b: ModelBelief, now: Instant): Boolean {
        val fix = lastGood ?: return false
        if (now - fix.time >= 5.seconds || surelyOut == trip.departure.id) return false
        val id = trip.departure.id
        val (late, away) = (0..32).map { (it * 15).seconds }.map { d -> d to (trip.expectedAt(fix.time - d)?.let { Geo.distanceM(it, fix.at) } ?: Double.MAX_VALUE) }.minBy { it.second }
        val alone = b.current.none { it.first.trip.departure.id != id && it.second >= 0.1 }
        if (!alone || away > 400 || !stillRolling(leg, now)) {
            behind = null
            return false
        }
        val (_, since, was) = behind?.takeIf { it.first == id } ?: Triple(id, now, late).also { behind = it }
        if ((late - was).absoluteValue > 30.seconds) {
            behind = Triple(id, now, late)
            return false
        }
        if (now - since < 1.minutes) return false
        Trace.event("model.heldUp", "line" to trip.departure.line, "late" to late.inWholeSeconds)
        behind = null
        return true
    }

    /** Aus dieser Fahrt hat sich der Fahrgast selbst ausgetragen. */
    private var userLeft: String? = null

    /** Diese Fahrt scheidet aus: nie an ihrem Halt gewesen, oder während einer Korrektur kein Einstieg möglich. */
    private fun unfit(trip: CandidateTrip, now: Instant): Boolean =
        neverThere(trip, now) || neverOnFoot(trip) || correcting?.let { it.trip.departure.id != trip.departure.id && !couldBoard(it, trip, now) } == true

    /** Wann die App den Ausstieg aus einer Fahrt bemerkt hat, unabhängig vom Fahrplan. */
    private val leftFor = HashMap<String, Instant>()

    /** Der Halt von [leg], an dem [next] erst danach abfuhr, wenn er nicht ihr eigener Einstieg ist. */
    private fun changedInto(leg: Leg, next: CandidateTrip): TripStop? {
        val board = next.stops[next.boardIndex]
        val at = board.at ?: return null
        val start = leg.trip.stops[leg.trip.boardIndex]
        if (start.at?.let { Geo.distanceM(it, at) <= 600 } != false) return null
        return leg.trip.stops.drop(leg.trip.boardIndex + 1).firstOrNull { s ->
            s.at?.let { Geo.distanceM(it, at) <= 400 } == true && s.arrival != null && board.departure?.let { it >= s.arrival!! - 1.minutes } == true
        }
    }

    /** Zuletzt länger gegangen als nur durch den Wagen. */
    private var walkedOffAt: Instant? = null

    /** Ist man nach dem Einstieg in [trip] zu Fuß gegangen und seither nicht wieder gefahren? */
    private fun offSince(trip: CandidateTrip): Boolean {
        val off = walkedOffAt ?: return false
        return model.drivenAt?.let { it > off } != true && trip.stops[trip.boardIndex].departure?.let { it < off } == true
    }

    private suspend fun changeBy(stop: TripStop, next: CandidateTrip, now: Instant): List<AutopilotEffect> {
        val out = leaveBy(stop, now)
        return if (state is JourneyState.Finished) out else out + board(state.legs, next)
    }

    /** Das Modell sagt: an [stop] ausgestiegen. Wer dabei gelaufen ist, ist wirklich draußen; Stehen kann auch der Zug. */
    private fun leaveBy(stop: TripStop, now: Instant): List<AutopilotEffect> {
        val leg = (state as? JourneyState.OnTrain)?.leg ?: (state as? JourneyState.WhichExit)?.leg
        val walked = model.walkingFor(now) > Duration.ZERO || exitWatch?.check?.reasons?.any { it == ExitReason.Walking || it == ExitReason.Steps } == true
        val out = onExit(AutopilotInput.ConfirmExit(now, stop.stationId))
        // Endete die Fahrt dort, kann man nicht darin sitzen geblieben sein.
        autoLeft = leg?.takeIf { !walked && stop.stationId != it.trip.last.stationId }?.let { AutoLeft(it.trip.departure.id, stop.stationId) }
        return out
    }

    /**
     * "Falsch" nach einem Umstieg, den das Modell sich nur ausgedacht hat: Man sitzt noch in der Fahrt davor. Sie geht
     * weiter, und ihr zu früh gesetzter Ausstieg wird zurückgenommen. Vorher blieb sie beendet, und die App stand mit
     * leeren Händen da. null: kein solcher Umstieg, oder das Handy ist längst neben ihrer Strecke.
     */
    private fun backTo(legs: List<Leg>, wrongId: String, now: Instant): List<AutopilotEffect>? {
        val change = autoChange?.takeIf { it.to == wrongId } ?: return null
        autoChange = null
        val ended = legs.lastOrNull()?.takeIf { it.trip.departure.id == change.from && it.exit?.stationId == change.stationId } ?: return null
        if (ended.trip.last.arrival?.let { now > it + 10.minutes } == true) return null
        val here = lastGood?.takeIf { now - it.time <= 2.minutes }
        if (here != null && ended.trip.routeDistance(here.at)?.let { (d, tolerance) -> d > tolerance } == true) return null
        val back = ended.copy(exit = null, review = emptyList())
        model.resume(back.trip)
        // An diesem Halt nicht noch einmal aussteigen lassen: Fährt der Zug später als gemeldet, käme das Modell sonst
        // Minuten danach wieder zu demselben Schluss.
        stayed = AutoLeft(change.from, change.stationId)
        exitWatch = ExitWatch(back.trip.departure.onRoad).also { it.mute(change.stationId) }
        exitWatchFor = back.trip.departure.id
        exitDeclined = change.stationId
        autoExited = null
        follow = null
        askFor = null
        watch = null
        watchArea = null
        offTrack = 0
        remindedExit = false
        val p = model.belief().current.filter { it.first.trip.departure.id == back.trip.departure.id }.sumOf { it.second }
        state = JourneyState.OnTrain(legs.dropLast(1), back, confidence = p)
        Trace.event("wrong.back", "line" to back.trip.departure.line, "id" to back.trip.departure.id)
        return listOfNotNull(back.statusId?.let { AutopilotEffect.SetDestination(it, back.plannedExit ?: back.trip.last) })
    }

    /** Vom Menschen gestrichene Fahrten: kommen in keinem Rennen dieser Reise wieder vor. */
    private val rejected = mutableSetOf<String>()

    private fun onWrongTrip(input: AutopilotInput.WrongTrip): List<AutopilotEffect> {
        val (legs, leg) = when (val s = state) {
            is JourneyState.OnTrain -> s.legs to s.leg
            is JourneyState.WhichExit -> s.legs to s.leg
            else -> return emptyList()
        }
        if (leg.trip.departure.id != input.departureId) return emptyList()
        rejected += input.departureId
        model.exclude(input.departureId)
        val effects = mutableListOf<AutopilotEffect>()
        // Schon bei Träwelling: löschen. Noch unterwegs: löschen, sobald die Antwort kommt (siehe onCheckedIn).
        leg.statusId?.let { effects += AutopilotEffect.DeleteStatus(it) } ?: discarded.add(input.departureId)
        Trace.event("wrong", "line" to leg.trip.departure.line, "id" to leg.trip.departure.id)
        exitStop = null
        exitSince = null
        backTo(legs, input.departureId, input.time)?.let { return effects + it }
        val board = leg.trip.stops[leg.trip.boardIndex]
        val station = StationArea(board.stationId, board.name, board.at ?: lastGood?.at ?: LatLon(0.0, 0.0))
        // Weiter mit dem, was das Modell sonst noch für möglich hält; die Regeln verfolgen dieselben Fahrten mit.
        val others = model.belief().current.filter { it.first.trip.departure.id !in rejected }
            .distinctBy { it.first.trip.departure.id }
        follow = Follow(others.map { it.first.trip to 1.0 }, boardedHere = true)
        remindedFirst = false
        remindedFinal = false
        state = JourneyState.WhichTrain(
            legs, station, board.departure ?: input.time,
            others.map { (l, p) -> Followed(l.trip, p, confidence = p) }, askedAt = input.time, quiet = modelDecides,
        )
        return effects
    }

    // ---------------------------------------------------------------- Modell entscheidet

    /**
     * Das Modell entscheidet, wo die Regeln zögern oder sich vertan haben (docs/DEVELOPERS.md, "Deciding"):
     * - ab 99 % für eine Fahrt: einchecken, auch wenn die Regeln die Abfahrt verpasst haben;
     * - schon wieder ausgestiegen, und es ist klar, womit: nachträglich einchecken, mit dem richtigen Einstieg;
     * - Ausstieg zu 99 % klar: eintragen, ohne zu fragen;
     * - sonst die Frage "Welche Abfahrt?" zurückhalten, bis es wirklich nicht anders geht.
     */
    private suspend fun decide(now: Instant): List<AutopilotEffect> {
        if (model.walkingFor(now) >= WALKED_OFF) walkedOffAt = now
        val b = model.belief()
        // Je Fahrt zusammenzählen: Ist die 133 zu 100 % sicher und nur der Einstieg zu je einem Drittel Neumarkt,
        // Heumarkt oder Rathaus, ist die Fahrt trotzdem sicher. Vorher zählte die beste Einzelkombination (38 %), und
        // die App checkte erst Halte später ein, mit falschem Einstieg.
        val ride = b.current.groupBy { it.first.trip.departure.id }.map { (_, xs) ->
            val best = xs.maxBy { it.second }.first
            best.copy(trip = boardedAt(best.trip, xs.map { it.first.trip.boardIndex }, now)) to xs.sumOf { it.second }
        }.maxByOrNull { it.second }
        // Genommen: sitzt noch drin oder ist gerade ausgestiegen. Fürs Einchecken ist das dasselbe. Getrennt gezählt fiel
        // eine Fahrt von zwei Minuten am Ziel unter die Schwelle, gerade als sie am sichersten war.
        val takenP = (b.current + b.finished).groupBy { it.first.trip.departure.id }.mapValues { (_, xs) -> xs.sumOf { it.second } }
        val taken = takenP.maxByOrNull { it.value }?.let { (id, p) ->
            if (ride?.first?.trip?.departure?.id == id) ride.first to p
            else (b.current + b.finished).filter { it.first.trip.departure.id == id }.let { xs ->
                val best = xs.maxBy { it.second }.first
                best.copy(trip = boardedAt(best.trip, xs.map { it.first.trip.boardIndex }, now)) to p
            }
        }
        sureSince.keys.removeAll { (takenP[it] ?: 0.0) < params.sure }
        settle(takenP, now)
        // Je Fahrt und Ausstieg gezählt. An einer Haltestelle fährt immer gerade etwas ab: Wer seit einer Minute geht, ist
        // ausgestiegen, auch wenn der Bus nebenan noch ein paar Prozent hat.
        val done = b.finished.firstOrNull()?.takeIf {
            b.riding < 0.01 || (it.second >= params.leftSure && model.walkingFor(now) >= params.leftWalkS.seconds)
        }
        Trace.event("decide", "at" to now.toString(), "state" to state::class.simpleName,
            "ride" to ride?.let { "${it.first.trip.departure.line}@${it.first.board.name} ${"%.4f".format(it.second)}" },
            "done" to b.finished.firstOrNull()?.let { "${it.first.trip.departure.line}>${it.first.exitStop?.name} ${"%.4f".format(it.second)}" },
            "riding" to b.riding, "correcting" to correcting?.trip?.departure?.line, "sure" to sureSince.mapValues { it.value.toString() })
        // Sicherheit der laufenden Fahrt für die Anzeige: vorläufig, bis das Modell sie für Fakt hält. Einmal erkannt,
        // bleibt erkannt; geht es doch schief, korrigieren die Regeln die Fahrt ohnehin.
        (state as? JourneyState.OnTrain)?.let { s ->
            if (!s.recognized) {
                val p = b.current.filter { it.first.trip.departure.id == s.leg.trip.departure.id }.sumOf { it.second }
                // Zwei Halte pünktlich passiert und das Modell bei [ModelParams.sure]: bestätigt.
                val q = if (s.passed.size >= 2 && p >= params.sure) 1.0 else p
                if (kotlin.math.abs(q - s.confidence) >= 0.01) state = s.copy(confidence = q)
            }
            val own = b.current.filter { it.first.trip.departure.id == s.leg.trip.departure.id }.sumOf { it.second }
            if (own >= params.leftSure) s.passed.lastOrNull()?.let { name ->
                s.leg.trip.stops.filter { it.name == name && it.arrival != null }.minByOrNull { (it.arrival!! - now).absoluteValue }?.let { rodeTo = s.leg.trip.departure.id to it }
            }
        }
        return when (val s = state) {
            is JourneyState.Waiting, is JourneyState.Changing, is JourneyState.WhichTrain -> {
                val known = s.legs.map { it.trip.departure.id }.toSet()
                // Die Regeln wollten korrigieren, das Modell sieht aber genau die alte Fahrt: Korrektur abblasen,
                // Check-in bleibt. Nichts löschen, nichts neu einchecken.
                val undo = correcting
                // Wer gerade geht, sitzt in keiner neuen Fahrt: Erst am Ziel wird aus dem halben Verdacht sonst ein Check-in.
                val onFoot = taken != null && offSince(taken.first.trip) && (ride?.takeIf { it.first.trip.departure.id == taken.first.trip.departure.id }?.second ?: 0.0) > taken.second / 2
                if (undo != null && ride != null && ride.second >= params.sure && ride.first.trip.departure.id == undo.trip.departure.id) {
                    correcting = null
                    follow = null
                    state = JourneyState.OnTrain(s.legs, undo)
                    Trace.event("model.undo", "line" to undo.trip.departure.line)
                    return emptyList()
                }
                // Die Regeln hielten es für den falschen Zug, das Modell kennt den Weg: bis zu einem Halt in der alten
                // Fahrt, dann umgestiegen. Also Ausstieg dort und weiter, statt den richtigen Check-in zu löschen.
                val path = b.paths.firstOrNull()?.takeIf { it.second >= params.sure }?.first
                val outAt = path?.takeIf { undo != null && ride != null && it.lastOrNull()?.trip?.departure?.id == ride.first.trip.departure.id }
                    ?.dropLast(1)?.lastOrNull { it.trip.departure.id == undo!!.trip.departure.id }?.exitStop
                if (undo != null && ride != null && outAt != null && proven(ride.first.trip, ride.second, now)) {
                    correcting = null
                    follow = null
                    state = JourneyState.OnTrain(s.legs, undo)
                    Trace.event("exit.auto", "station" to outAt.name, "reason" to "model: changed, not wrong (${ride.first.trip.departure.line})")
                    Trace.event("certain", "line" to ride.first.trip.departure.line, "id" to ride.first.trip.departure.id,
                        "confidence" to ride.second, "board" to ride.first.board.name, "by" to "model change after correction")
                    return changeBy(outAt, ride.first.trip, now)
                }
                val again = s.legs.lastOrNull()?.takeIf { l ->
                    undo == null && ride != null && ride.second >= params.sureEarly && ride.first.trip.departure.id == l.trip.departure.id && l.trip.departure.id !in rejected && stillRolling(l, now)
                } ?: backAboard(s.legs, b, now)?.takeIf { undo == null }
                when {
                    again != null -> resumeLast(s.legs, again.trip)
                    taken != null && taken.second >= params.sure && taken.first.trip.departure.id !in known && taken.first.trip.departure.id !in rejected &&
                        !over(taken.first.trip, s.legs) && !unfit(taken.first.trip, now) && !onFoot && proven(taken.first.trip, taken.second, now) -> {
                        Trace.event("certain", "line" to taken.first.trip.departure.line, "id" to taken.first.trip.departure.id,
                            "confidence" to taken.second, "board" to taken.first.board.name, "by" to "model")
                        val before = bookMissed(s.legs, taken.first.trip.departure.id, b, now)
                        before + board(state.legs, taken.first.trip)
                    }
                    // Zeiten abgleichen: Bevor die vollen Punkte verfallen, reicht der klare Favorit im Rennen.
                    ride != null && ride.second >= params.likely && ride.first.trip.departure.id !in known &&
                        ride.first.trip.departure.id !in rejected && !over(ride.first.trip, s.legs) && !unfit(ride.first.trip, now) && !offSince(ride.first.trip) && closing(ride.first.trip, now) && !atBoard(ride.first.trip, now) -> {
                        Trace.event("certain", "line" to ride.first.trip.departure.line, "id" to ride.first.trip.departure.id,
                            "confidence" to ride.second, "board" to ride.first.board.name, "by" to "model before points drop")
                        board(s.legs, ride.first.trip)
                    }
                    done != null && done.second >= params.sure && done.first.trip.departure.id !in known && done.first.exitStop != null && !over(done.first.trip, s.legs) && !unfit(done.first.trip, now) -> {
                        val exit = done.first.exitStop!!
                        Trace.event("certain", "line" to done.first.trip.departure.line, "id" to done.first.trip.departure.id,
                            "confidence" to done.second, "board" to done.first.board.name, "exit" to exit.name, "by" to "model after the ride")
                        val before = bookMissed(s.legs, done.first.trip.departure.id, b, now)
                        before + bookRidden(state.legs, done.first.trip, exit, now)
                    }
                    // "Im 133?" nicht fragen, sondern einsteigen: Ist eine Abfahrt wahrscheinlich, ist das die Antwort.
                    // Vorläufig eingecheckt, bestätigt oder korrigiert wird unterwegs.
                    // Nur statt der sichtbaren Frage; im stillen Rennen gelten 75 % und die halbe Minute.
                    s is JourneyState.WhichTrain && !s.quiet && s.likely != null && s.likely!!.trip.departure.id !in known &&
                        s.likely!!.trip.departure.id !in rejected && !over(s.likely!!.trip, s.legs) && !unfit(s.likely!!.trip, now) && !offSince(s.likely!!.trip) &&
                        // Gleich nach einem Umstieg stammen die Prozente noch von den Regeln. Das Modell muss sie auch für möglich halten.
                        (takenP[s.likely!!.trip.departure.id] ?: 0.0) >= params.noQuestion && !atBoard(s.likely!!.trip, now) -> {
                        val lead = s.likely!!
                        Trace.event("certain", "line" to lead.trip.departure.line, "id" to lead.trip.departure.id,
                            "confidence" to lead.confidence, "by" to "likely, no question")
                        board(s.legs, boardedAt(lead.trip, listOf(lead.trip.boardIndex), now))
                    }
                    s is JourneyState.WhichTrain -> {
                        hold(race(s, b), b, now)
                        // Noch offen: Gerade jetzt zählt jede neue Live-Zeit, sonst bleiben zwei Züge nebeneinander ewig gleichauf.
                        contest(null, now).orEmpty()
                    }
                    else -> emptyList()
                }
            }
            is JourneyState.OnTrain, is JourneyState.WhichExit -> {
                val leg = if (s is JourneyState.OnTrain) s.leg else (s as JourneyState.WhichExit).leg
                // Läuft die Prüfung an einem Halt, zählt dieser: Das Modell verwechselt sonst Halte, zwischen denen man geht.
                val check = exitWatch?.takeIf { exitWatchFor == leg.trip.departure.id }?.check
                val checking = check?.takeIf { it.visible }?.stop
                // Nur gestanden, keinen Schritt gegangen: Das ist im Stau genauso. Dem Fahrplan allein erst nach 5 min glauben.
                val onlyStanding = check != null && check.stop.stationId != leg.trip.last.stationId && check.at - check.since < 5.minutes &&
                    check.reasons.none { it != ExitReason.VehicleLeft }
                val exit = done?.takeIf { it.second >= params.sure && it.first.trip.departure.id == leg.trip.departure.id }?.first?.exitStop
                    ?.takeIf { exitWatch?.declinedAt(it.stationId) != true && stayed != AutoLeft(leg.trip.departure.id, it.stationId) && !onlyStanding && (checking == null || it.stationId == checking.stationId) }
                    // Eine Bahn steht auch mal zehn Minuten auf der Strecke, während die Tafel sie weiterfahren lässt. Hinaus kommt man nur zu Fuß.
                    ?.takeIf { leg.trip.departure.onRoad || it.stationId == leg.trip.last.stationId || gotOff(leg, it, now) }
                // Schon im nächsten Zug: Die Geschichte sagt, wo man aus diesem ausgestiegen ist und worin man jetzt sitzt.
                // Auf gemeinsamem Gleis merken die Regeln das nie, die S-Bahn und der RB sehen von innen gleich aus.
                // Alle Wege zusammen, die von dieser in dieselbe nächste Fahrt führen; was davor war, ist hier gleich.
                val onward = b.paths.filter { (p, _) -> p.dropLast(1).any { it.trip.departure.id == leg.trip.departure.id } }
                    .groupBy { (p, _) -> p.last().trip.departure.id }.values
                    .map { same -> same.first().first to same.sumOf { it.second } }.maxByOrNull { it.second }?.takeIf { it.second >= params.sure }
                val path = onward?.first
                val changed = path?.takeIf { it.size >= 2 && it.last().exit == null && it.last().trip.departure.id != leg.trip.departure.id }
                    ?.let { p -> p.dropLast(1).lastOrNull { it.trip.departure.id == leg.trip.departure.id }?.exitStop?.let { it to p.last() } }
                    // Ausgestiegen ist man dort, wo die nächste Fahrt abfuhr. Beginnt sie kilometerweit weg, fehlt etwas dazwischen.
                    ?.let { (stop, next) -> (changedInto(leg, next.trip) ?: stop) to next }
                    ?.takeIf { (stop, next) -> path.size > 2 && path[path.size - 2].trip.departure.id != leg.trip.departure.id || stop.at == null || next.board.at?.let { Geo.distanceM(it, stop.at) <= 1_500 } != false }
                    // Umstieg erst, wenn auch der neue Zug bewiesen ist; bis dahin bleibt der alte Check-in stehen.
                    ?.takeIf { (_, next) -> next.trip.departure.id !in rejected && !neverThere(next.trip, now) && proven(next.trip, onward.second, now) }
                    ?.takeIf { (stop, _) -> gotOff(leg, stop, now) }
                // Auch die nächste Fahrt ist schon wieder vorbei: beide Ausstiege stehen im Weg.
                val passed = path?.takeIf { it.size >= 2 && it.last().exitStop != null && done != null && done.second >= params.sure &&
                    done.first.trip.departure.id == it.last().trip.departure.id && it.last().trip.departure.id !in rejected && !neverThere(it.last().trip, now) }
                // Eingecheckt, aber inzwischen spricht fast alles für einen anderen Zug vom selben Bahnsteig: umbuchen.
                val rival = ride?.takeIf { s is JourneyState.OnTrain && changed == null }?.takeIf { (r, p) ->
                    val id = r.trip.departure.id
                    id != leg.trip.departure.id && id !in rejected && s.legs.none { it.trip.departure.id == id } && p >= params.rivalSure &&
                        (takenP[leg.trip.departure.id] ?: 0.0) <= params.rivalOwn && !neverThere(r.trip, now) && (couldBoard(leg, r.trip, now) || tookOther(leg, s.legs, id, b, now)) && proven(r.trip, p, now) &&
                        sureSince[id]?.let { now - it >= (if (settled(leg.trip)) params.settledRivalS else params.sureForS).seconds } == true &&
                        // Führt der Weg erst durch die eigene Fahrt, ist es ein Umstieg, und der braucht Schritte (gotOff).
                        b.paths.filter { (path, _) -> path.lastOrNull()?.trip?.departure?.id == id && path.any { it.trip.departure.id == leg.trip.departure.id } }.sumOf { it.second } < p / 2
                }?.first
                val outside = outSomewhere(leg, b, now)
                    ?.takeIf { exit == null && exitWatch?.declinedAt(it.stationId) != true && stayed != AutoLeft(leg.trip.departure.id, it.stationId) && (checking == null || it.stationId == checking.stationId) }
                // Fährt der andere erst später an einem Halt der eigenen Fahrt ab, war diese nicht falsch: Dort ist man umgestiegen.
                val between = rival?.let { r -> changedInto(leg, r.trip) }
                when {
                    rival != null && between != null && gotOff(leg, between, now) -> {
                        Trace.event("exit.auto", "station" to between.name, "reason" to "model: changed to ${rival.trip.departure.line}, not wrong")
                        Trace.event("certain", "line" to rival.trip.departure.line, "id" to rival.trip.departure.id,
                            "confidence" to ride.second, "board" to rival.board.name, "by" to "model change")
                        changeBy(between, rival.trip, now)
                    }
                    rival != null -> {
                        Trace.event("wrongTrain", "line" to leg.trip.departure.line, "id" to leg.trip.departure.id, "by" to "model")
                        Trace.event("certain", "line" to rival.trip.departure.line, "id" to rival.trip.departure.id,
                            "confidence" to ride.second, "board" to rival.board.name, "by" to "model, other train", "correction" to true)
                        correcting = leg
                        // Lag vor dem anderen Zug noch eine Fahrt, ersetzt sie den falschen Check-in, und der andere folgt.
                        val missed = bookMissed(s.legs, rival.trip.departure.id, b, now, instead = leg)
                        missed + board(if (missed.isEmpty()) s.legs else state.legs, rival.trip)
                    }
                    changed != null -> {
                        val (stop, next) = changed
                        Trace.event("exit.auto", "station" to stop.name, "reason" to "model: changed to ${next.trip.departure.line}")
                        Trace.event("certain", "line" to next.trip.departure.line, "id" to next.trip.departure.id,
                            "confidence" to onward.second, "board" to next.board.name, "by" to "model change")
                        changeBy(stop, next.trip, now)
                    }
                    passed != null && passed.first { it.trip.departure.id == leg.trip.departure.id }.exitStop != null -> {
                        val stop = passed.first { it.trip.departure.id == leg.trip.departure.id }.exitStop!!
                        val last = passed.last()
                        Trace.event("exit.auto", "station" to stop.name, "reason" to "model: changed to ${last.trip.departure.line}, already over")
                        val out = onExit(AutopilotInput.ConfirmExit(now, stop.stationId))
                        if (state is JourneyState.Finished) out else {
                            Trace.event("certain", "line" to last.trip.departure.line, "id" to last.trip.departure.id,
                                "confidence" to onward?.second, "board" to last.board.name, "exit" to last.exitStop?.name, "by" to "model change after the ride")
                            val between = bookMissed(state.legs, last.trip.departure.id, b, now)
                            out + between + bookRidden(state.legs, last.trip, last.exitStop!!, now)
                        }
                    }
                    outside != null -> {
                        Trace.event("exit.auto", "station" to outside.name, "reason" to "model: surely out, last sure stop")
                        surelyOut = leg.trip.departure.id
                        leaveBy(outside, now)
                    }
                    exit != null -> {
                        Trace.event("exit.auto", "station" to exit.name, "reason" to "model ${"%.3f".format(done.second)}")
                        leaveBy(exit, now)
                    }
                    s is JourneyState.WhichExit && ride != null && ride.second >= params.sure && ride.first.trip.departure.id == leg.trip.departure.id -> {
                        Trace.event("exit.declined", "station" to s.likely?.name, "reason" to "model: still aboard ${"%.3f".format(ride.second)}")
                        onStillOnBoard(byUser = false)
                    }
                    else -> emptyList()
                }
            }
            is JourneyState.Finished -> emptyList()
        }
    }

    /**
     * Die Fahrten vor [lastId], die niemand eingecheckt hat: Zwei Halte U-Bahn sind vorbei, ehe das Modell sicher genug
     * ist. Steht die nächste Fahrt fest, steht oft auch fest, womit man zu ihr gekommen ist. Jede muss für sich auf
     * [ModelParams.sure] kommen. Während einer Korrektur nicht: Dann ist noch offen, was überhaupt stimmt.
     */
    private suspend fun bookMissed(legs: List<Leg>, lastId: String, b: ModelBelief, now: Instant, instead: Leg? = null): List<AutopilotEffect> {
        if (correcting != null && instead == null) return emptyList()
        val path = b.paths.firstOrNull { (p, _) ->
            p.lastOrNull()?.trip?.departure?.id == lastId && (instead == null || p.none { it.trip.departure.id == instead.trip.departure.id })
        }?.first ?: return emptyList()
        val known = legs.map { it.trip.departure.id }.toSet()
        // Nur was nach der letzten bekannten Fahrt kam: Der Weg wird fortgesetzt, nicht umgeschrieben.
        val open = path.dropLast(1).takeLastWhile { it.trip.departure.id !in known }
        val out = mutableListOf<AutopilotEffect>()
        for (leg in open) {
            val id = leg.trip.departure.id
            val exit = leg.exitStop ?: continue
            val p = b.paths.filter { (x, _) -> x.dropLast(1).any { it.trip.departure.id == id } }.sumOf { it.second }
            if (p < params.sure || id in rejected) continue
            Trace.event("certain", "line" to leg.trip.departure.line, "id" to id, "confidence" to p, "board" to leg.board.name,
                "exit" to exit.name, "by" to "model, earlier ride")
            out += bookRidden(state.legs, leg.trip, exit, now)
        }
        return out
    }

    /**
     * Eine Fahrt, die schon vorbei ist: gleich bis zum echten Ausstieg einchecken. Bis zum Endhalt würde sie sich bei
     * Träwelling mit der nächsten Fahrt überschneiden, und die würde dann abgelehnt.
     */
    private suspend fun bookRidden(legs: List<Leg>, trip: CandidateTrip, exit: TripStop, now: Instant): List<AutopilotEffect> =
        board(legs, trip).map { if (it is AutopilotEffect.CheckIn) it.copy(destination = exit) else it } +
            onExit(AutopilotInput.ConfirmExit(now, exit.stationId))

    /**
     * Das Rennen: Jede Ortung gewichtet neu, der Wahrscheinlichste steht oben. Die Prozente kommen vom Modell, nicht
     * von den Regeln; was das Modell praktisch abgeschrieben hat, gilt als ausgeschieden. Wie die Anzeige am Bahnsteig,
     * nur dass sie hier tatsächlich stimmt.
     */
    private fun race(s: JourneyState.WhichTrain, b: ModelBelief): JourneyState.WhichTrain {
        if (b.current.isEmpty()) return s
        val p = b.current.groupBy { it.first.trip.departure.id }.mapValues { (_, v) -> v.sumOf { it.second } }
        val total = p.values.sum().takeIf { it > 0 } ?: return s
        val options = s.options.map { o ->
            val share = (p[o.trip.departure.id] ?: 0.0) / total
            o.copy(confidence = share, ruledOut = if (share < 0.001) (o.ruledOut ?: "model") else null)
        }.sortedWith(compareBy<Followed> { it.ruledOut != null }.thenByDescending { it.confidence })
        return s.copy(options = options).also { state = it }
    }

    /**
     * Die Regeln sind sich sicher, aber entscheidet das Modell, muss es zustimmen: dieselbe Fahrt zu mindestens 90 %. Die Streckenregel misst ohne Linienverlauf an der Luftlinie und streicht damit gern
     * den Schnellbus, der erst um die Ecke fährt. Dann lieber warten, bis das Modell es weiß.
     */
    private fun modelAgrees(trip: CandidateTrip): Boolean {
        if (trip.departure.id in rejected) return false
        if (!modelDecides) return true
        if (unfit(trip, lastGood?.time ?: started)) return false
        val p = model.belief().current.filter { it.first.trip.departure.id == trip.departure.id }.sumOf { it.second }
        if (p < 0.9) Trace.event("model.veto", "line" to trip.departure.line, "model" to p)
        // Auch die Regeln checken nur ein, was das Modell schon bewiesen hat: erst sicher, dann einloggen.
        return p >= 0.9 && proven(trip, p, lastGood?.time ?: started)
    }

    /** Volle Punkte gibt es bis zur Ankunft am Endhalt + 10 min; fünf Minuten davor wird es Zeit. */
    private fun closing(trip: CandidateTrip, now: Instant): Boolean {
        val end = trip.last.arrival ?: return false
        return now >= end + 10.minutes - 5.minutes
    }

    /** Fährt man nach dem Ausstieg aus [leg] auf ihrer Strecke weiter, jetzt gerade und weg vom Halt? */
    private fun stillRolling(leg: Leg, now: Instant): Boolean {
        val fix = lastGood?.takeIf { now - it.time <= 30.seconds && it.accuracyM <= 50f && (it.speedMs ?: 0f) > ExitWatch.FAST } ?: return false
        if (leg.exit?.at?.let { Geo.distanceM(it, fix.at) > 500 } != true || leg.trip.last.arrival?.let { now > it + 10.minutes } == true) return false
        return leg.trip.routeDistance(fix.at)?.let { (d, allowed) -> d <= allowed } == true
    }

    /** Seit wann das Modell eine Fahrt ohne Unterbrechung bei [SURE] sieht. */
    private val sureSince = HashMap<String, Instant>()

    /**
     * Wirklich sicher, nicht nur gerade vorn: mindestens [SURE_FOR] lang ununterbrochen bei 75 %, und das Handy ist
     * [AWAY_M] vom Einstieg weg. Wer am Bahnsteig auf den RE6 wartet, während die S1 abfährt, hat sich keinen Meter
     * bewegt; die S1 bekommt dann zwar Prozente im Rennen, aber keinen Check-in. Das gilt auch bei 99 %, siehe
     * [Whereabouts]. Ohne Ortung (Tunnel) reicht längeres Durchhalten: Dort fährt man ja, nur sieht man es nicht.
     */
    private fun proven(trip: CandidateTrip, p: Double, now: Instant): Boolean {
        val id = trip.departure.id
        if (p < params.sure) {
            sureSince.remove(id)
            return false
        }
        val since = sureSince.getOrPut(id) { now }
        val held = now - since
        val board = trip.stops.getOrNull(trip.boardIndex)?.at
        val fix = lastGood
        val where = if (board == null) Whereabouts.At.Away else whereabouts.at(board, now)
        val away = where == Whereabouts.At.Away
        val blind = fix == null || now - fix.time >= 2.minutes
        // Tunnel: gerade keine Ortung, oder eben erst wieder eine. Dann sagt das Rollen, dass man fährt.
        val tunnel = fix == null || now - fix.time >= 30.seconds || darkEnded?.let { now - it <= 1.minutes } == true
        val rolled = tunnel && model.rolledIn(3.minutes, now) >= params.rolledS.seconds
        // Ab 99 % ist es Fakt: nicht noch eine halbe Minute warten, das sah aus, als erwarte die App eine Eingabe.
        // 75 %: erst nach der halben Minute und weg vom Bahnsteig (vorläufig, wird weiter bestätigt oder korrigiert).
        // Zeigt die Ortung, dass man noch am Einstieg ist, hilft keine Prozentzahl: Der Zug kann einfach stehen, und ein
        // Handy in der Hand rüttelt wie eine Fahrt.
        // Beim Start schon in Fahrt: Den Einstieg hat niemand gesehen, und die erstbeste Fahrt sieht schnell sicher aus.
        val hurried = legsSoFar() == 0 && model.startedRiding
        val ok = if (hurried && held < params.hurryHoldS.seconds) false else when (where) {
            Whereabouts.At.Board, Whereabouts.At.Unclear -> false
            Whereabouts.At.Away -> p >= RECOGNIZED || held >= (if (p >= params.sureEarly) params.sureForS else params.sureEarlyS).seconds
            Whereabouts.At.Unknown -> (blind && held >= params.sureForS.seconds * 3) || (rolled && held >= params.sureForRolledS.seconds)
        }
        // Ein Zug wartet auf seine Minute. Vor der (echten) Abfahrt kann man sich in ihm noch nicht entfernt haben.
        if (ok && trip.stops[trip.boardIndex].departure?.let { now < it } == true) {
            Trace.event("model.wait", "line" to trip.departure.line, "where" to "before departure")
            return false
        }
        if (!ok) Trace.event("model.wait", "line" to trip.departure.line, "held" to held.inWholeSeconds, "where" to where.name,
            "away" to fix?.let { f -> board?.let { Geo.distanceM(f.at, it).toInt() } })
        return ok
    }

    /** Seit wann die eingecheckte Fahrt ununterbrochen vorn liegt, und die längste Strecke, die sie das schon tat. */
    private var settling: Pair<String, Instant>? = null
    private var settledFor: Pair<String, Duration>? = null

    private fun settle(takenP: Map<String, Double>, now: Instant) {
        val id = (state as? JourneyState.OnTrain)?.leg?.trip?.departure?.id ?: return
        if ((takenP[id] ?: 0.0) < params.sure) {
            if (settling?.first == id) settling = null
            return
        }
        val since = settling?.takeIf { it.first == id } ?: (id to now).also { settling = it }
        val longest = settledFor?.takeIf { it.first == id }?.second ?: Duration.ZERO
        settledFor = id to maxOf(longest, now - since.second)
    }

    /**
     * Lange sicher in dieser Fahrt gesessen? Dann wirft sie ein einzelner Sprung der Live-Zeiten nicht mehr um: Der Zug
     * nebenan muss sich deutlich länger beweisen. Korrigiert wird weiterhin, nur nicht im Affekt.
     */
    private fun settled(trip: CandidateTrip): Boolean =
        settledFor?.let { (id, d) -> id == trip.departure.id && d >= params.settledS.seconds } == true

    private fun legsSoFar(): Int = state.legs.size + if (state is JourneyState.OnTrain || state is JourneyState.WhichExit) 1 else 0

    /** Laut Ortung noch am Einstieg dieser Fahrt, oder nur ein Sprung weg davon? Dann wird sie auf keinem Weg eingecheckt. */
    private fun atBoard(trip: CandidateTrip, now: Instant): Boolean =
        trip.stops.getOrNull(trip.boardIndex)?.at?.let { whereabouts.at(it, now) in setOf(Whereabouts.At.Board, Whereabouts.At.Unclear) } == true

    /**
     * Zwei Busse, dieselbe Minute, dieselben nächsten Halte: Bis sich ihre Wege trennen, ist man oft schon ausgestiegen.
     * Busfahrten sind kurz, darum wird schon nach zwei Minuten gefragt, aber nur, wenn das Warten nichts mehr klärt.
     */
    private fun sameWay(one: CandidateTrip, two: CandidateTrip, now: Instant): Boolean {
        val dep = listOf(one, two).map { it.stops[it.boardIndex].departure ?: return false }
        if (dep.any { now - it < 2.minutes } || (dep[0] - dep[1]).absoluteValue > 1.minutes) return false
        val next = listOf(one, two).map { t -> t.stops.drop(t.boardIndex + 1).filter { s -> s.departure?.let { it > now } == true }.take(2).map { it.stationId } }
        return next[0].size == 2 && next[0] == next[1]
    }

    /** Zwei Bahnen seit drei Minuten gleichauf: Das klärt keine Ortung mehr, nur der Fahrgast. */
    private fun twins(b: ModelBelief, now: Instant): Boolean {
        val two = b.current.groupBy { it.first.trip.departure.id }.values.map { xs -> xs.first().first to xs.sumOf { it.second } }.sortedByDescending { it.second }.take(2)
        if (two.size < 2 || two[1].second < TWIN_EACH || two.sumOf { it.second } < TWIN_BOTH) return false
        if (two.any { (leg, _) -> leg.trip.departure.onRoad }) return sameWay(two[0].first.trip, two[1].first.trip, now)
        return two.all { (leg, _) -> leg.board.departure?.let { now - it >= 3.minutes } == true }
    }

    /**
     * Frage zurückhalten oder stellen. Gefragt wird nur, wenn man schon wieder ausgestiegen ist und zwei Fahrten den
     * ganzen Weg gleich gut erklären, oder wenn sonst die vollen Punkte verfallen würden.
     */
    private fun hold(s: JourneyState.WhichTrain, b: ModelBelief, now: Instant) {
        if (askFor == s.askedAt) {
            if (s.quiet) state = s.copy(quiet = false)
            return
        }
        // Volle Punkte bis Ankunft am Endhalt + 10 min: gemessen an der Fahrt, die das Modell vorn sieht, nicht an der
        // kürzesten aller Kandidaten. Sonst fragt der Kurzläufer 106 im Namen des SB15.
        // Eine schon eingecheckte Fahrt hat ihre Punkte sicher, und wer am Bahnsteig steht, verpasst keine: Für eine Bahn
        // mit fünf Prozent wird niemand gestört.
        val known = s.legs.map { it.trip.departure.id }.toSet()
        val open = b.current.filter { it.first.trip.departure.id !in known }
        val aboard = open.sumOf { it.second } >= 0.5 || open.firstOrNull()?.let { it.second >= 0.2 } == true
        val lead = if (b.current.isEmpty()) s.options.firstOrNull { it.ruledOut == null && it.trip.departure.id !in known }?.trip
            else open.firstOrNull()?.first?.trip?.takeIf { aboard }
        val closes = lead?.last?.arrival
        val tied = b.riding < 0.05 && b.finished.size >= 2 && b.finished[0].second < params.sure && b.finished[1].second > 0.2
        val late = closes != null && now >= closes - 10.minutes
        val twins = twins(b, now)
        if (tied || late || twins) {
            askFor = s.askedAt
            if (twins) askSoftly = s.askedAt
            Trace.event("model.ask", "reason" to if (tied) "two trips explain the whole ride" else if (late) "points window closes" else "two trains side by side",
                "top" to b.finished.take(2).map { "${it.first.trip.departure.line}:${"%.2f".format(it.second)}" })
            state = s.copy(quiet = false)
        } else if (!s.quiet) {
            state = s.copy(quiet = true)
        }
    }

    private suspend fun onTrainSays(input: AutopilotInput.TrainSays): List<AutopilotEffect> {
        when (val s = state) {
            is JourneyState.WhichTrain -> {
                val f = follow ?: return emptyList()
                f.confirmTrain(input.number)
                state = s.copy(options = f.ranked())
                val sure = f.certain() ?: return emptyList()
                Trace.event("certain", "line" to sure.trip.departure.line, "id" to sure.trip.departure.id, "evidence" to f.evidence,
                    "confidence" to sure.confidence, "alive" to f.alive.size, "by" to "board portal")
                return board(s.legs, sure.trip)
            }
            is JourneyState.OnTrain -> if (!sameTrainNumber(s.leg.trip.departure.line, input.number)) {
                // Eingecheckt in etwas anderes, als der Zug sagt: festhalten, die Strecke entscheidet über die Korrektur.
                Trace.event("portal.mismatch", "checkedIn" to s.leg.trip.departure.line, "train" to "${input.trainType} ${input.number}")
            }
            else -> Unit
        }
        return emptyList()
    }

    /** Vom Sensor gezählte Halte (von, bis), für Kandidaten, die erst nach dem Tunnel entstehen. */
    private val sensorStops = ArrayDeque<Pair<Instant, Instant>>()

    private suspend fun onVehicleStop(input: AutopilotInput.VehicleStop): List<AutopilotEffect> {
        sensorStops.addLast(input.from to input.time)
        while (sensorStops.size > 40) sensorStops.removeFirst()
        val s = state as? JourneyState.WhichTrain ?: return emptyList()
        val f = follow ?: return emptyList()
        f.onSensorStop(input.from, input.time)
        state = s.copy(options = f.ranked())
        val sure = f.certain()?.takeIf { modelAgrees(it.trip) } ?: return emptyList()
        Trace.event("certain", "line" to sure.trip.departure.line, "id" to sure.trip.departure.id, "evidence" to f.evidence,
            "confidence" to sure.confidence, "alive" to f.alive.size, "by" to "sensor")
        return board(s.legs, sure.trip)
    }

    // ---------------------------------------------------------------- Ortungen

    /** Der Ort, an dem man zuletzt ankam. */
    private var restAt: Fix? = null

    /** Bewegt hat sich nur, wer woanders ist. Im Wohnzimmer zittert die Ortung die ganze Nacht, das sah aus wie Gehen. */
    private fun noteMoving(fix: Fix) {
        if (restAt?.let { Geo.distanceM(it.at, fix.at) <= 150 + it.accuracyM + fix.accuracyM } == true) return
        restAt = fix
        lastMoving = fix.time
    }

    private suspend fun onFix(fix: Fix): List<AutopilotEffect> {
        if (state is JourneyState.Finished) return emptyList()
        val verdict = filter.check(fix)
        Trace.event(
            "fix", "at" to fix.time.toString(), "lat" to fix.at.lat, "lon" to fix.at.lon, "acc" to fix.accuracyM,
            "v" to fix.speedMs, "verdict" to verdict.name, "motion" to motion.current().name,
        )
        if (verdict == FixFilter.Verdict.Dropped) return emptyList()
        if (verdict == FixFilter.Verdict.MovementOnly) {
            // Ungenau, aber ein Lebenszeichen: zählt als Bewegung, entscheidet nichts.
            noteMoving(fix)
            // Außer unter der Erde: Dort gibt es nur WLAN und Funkzelle. Dann zählt der Bahnhof, in dem man sein muss.
            val snapped = coarseStation(fix) ?: return emptyList()
            return positionFix(snapped)
        }
        lastRealGps = fix.time
        return positionFix(fix)
    }

    /** Zuletzt im Fahrzeug laut Bewegung: für den Umzug an einen nahen Halt (siehe [StationWatch.leavingFor]). */
    private var lastInVehicle: Instant? = null

    /** Zeit der letzten echten, genauen Ortung. Fehlt sie länger, ist man wohl unter der Erde. */
    private var lastRealGps: Instant? = null
    private var lastCoarseLookup: Instant? = null

    /**
     * Unter der Erde gestartet (oder lange ohne GPS): Eine ungenaue Ortung über WLAN oder Funkzelle reicht, wenn ein
     * Bahnhof in ihrem Ungenauigkeitskreis liegt. Dann gilt man als dort, in der Mitte des Bahnhofs. Wer im Tunnel
     * auf die U-Bahn wartet, steht schließlich auch nicht 200 m daneben, sondern am Bahnsteig, nur das Handy weiß es nicht.
     */
    private suspend fun coarseStation(fix: Fix): Fix? {
        if (state !is JourneyState.Waiting && state !is JourneyState.Changing) return null
        if (fix.accuracyM > 300f) return null
        if (lastRealGps?.let { fix.time - it < 3.minutes } == true) return null
        // Schon an einem Bahnhof, und die Ortung passt dazu: dort bleiben, ohne neu zu suchen.
        watchArea?.takeIf { Geo.distanceM(it.center, fix.at) <= it.radiusM + fix.accuracyM }?.let {
            return Fix(it.center, fix.time, 20f, null)
        }
        if (lastCoarseLookup?.let { fix.time - it < 30.seconds } == true) return null
        lastCoarseLookup = fix.time
        val fits = timetable.stationsNear(fix.at).filter { Geo.distanceM(it.center, fix.at) <= it.radiusM + fix.accuracyM }
            .sortedBy { Geo.distanceM(it.center, fix.at) }
        val near = fits.firstOrNull()
        // Passen zwei Orte, die weit auseinanderliegen (Hbf und Philharmonie), weiß die Ortung es nicht. Dann lieber
        // gar nichts sagen als den falschen Bahnhof, wie eine Anzeigetafel, die nur "Bitte Ansage beachten" zeigt.
        // Mehrere Haltestellen desselben Bahnhofs (Hbf, Hbf Bussteig 3) zählen als ein Ort.
        val ambiguous = near != null && fits.any { Geo.distanceM(it.center, near.center) > SAME_PLACE_M }
        // Und erst glauben, wenn zwei Ortungen hintereinander denselben Ort nennen: Eine einzelne WLAN-Ortung
        // springt in der Innenstadt gern mal eine Station weiter.
        val confirmed = near != null && !ambiguous && coarseCandidate?.let { Geo.distanceM(it.center, near.center) <= SAME_PLACE_M } == true
        coarseCandidate = near.takeIf { !ambiguous }
        Trace.event("station.coarse", "found" to near?.name, "acc" to fix.accuracyM, "ambiguous" to ambiguous, "confirmed" to confirmed)
        return near?.takeIf { confirmed }?.let { Fix(it.center, fix.time, 20f, null) }
    }

    /**
     * Wahrscheinlichkeit mit Zeit und Bewegung abgleichen: Kommt man an einem Halt dieser Fahrt vorbei, und zwar dann,
     * wann sie dort sein soll (±3 min, mit Verspätung), zählt das als Beleg. Zwei Halte hintereinander und mindestens
     * [ModelParams.sure]: bestätigt, die Fahrt ist erkannt. Kein anderer Bus ist zur selben Minute an denselben zwei
     * Halten, außer im Pulk hinter einer Baustelle, und dann ist die Fahrt ohnehin dieselbe Misere.
     */
    private fun matchTimeAndPlace(fixes: List<Fix>) {
        // Auch nach dem Erkennen weiterzählen: Die passierten Halte bleiben als Beleg sichtbar.
        val s0 = state as? JourneyState.OnTrain ?: return
        val trip = s0.leg.trip
        val passed = s0.passed.toMutableList()
        for (fix in fixes) {
            if (fix.accuracyM > 60f) continue
            val hit = trip.stops.drop(trip.boardIndex + 1).firstOrNull { st ->
                val at = st.at ?: return@firstOrNull false
                val due = st.arrival ?: st.departure ?: return@firstOrNull false
                st.name !in passed && Geo.distanceM(fix.at, at) <= 120.0 && (fix.time - due).absoluteValue <= 3.minutes
            } ?: continue
            passed += hit.name
            Trace.event("model.passed", "line" to trip.departure.line, "stop" to hit.name, "count" to passed.size)
        }
        if (passed.size == s0.passed.size) return
        val confirmed = !s0.recognized && passed.size >= 2 && s0.confidence >= params.sure
        if (confirmed) Trace.event("model.confirmed", "line" to trip.departure.line, "by" to passed)
        state = s0.copy(passed = passed, confidence = if (confirmed) 1.0 else s0.confidence)
    }

    /** Zuletzt noch zu Fuß oder still: Dort, am nächsten Halt der Fahrt, ist man eingestiegen. */
    private var lastOnFoot: Fix? = null
    /** Seit wann es nach der letzten Fahrbewegung wieder wie zu Fuß aussieht; null = gerade gefahren. */
    private var footSince: Instant? = null
    private var footWalked = false
    private var rodeOnce = false

    /**
     * Merkt sich, wo man zuletzt wirklich zu Fuß war. "Unklar" zählt nicht, und nach dem Losfahren gilt es erst wieder,
     * wenn man 20 s geht oder 150 s steht. Vorher zählte jeder langsame Bus als Fußgänger: Einstieg in Holthausen,
     * der Bus hält kurz am nächsten Halt, und eingecheckt wurde ab dort.
     */
    private fun noteFoot(fix: Fix, m: Motion) {
        if (fix.accuracyM > 50f) return
        val v = fix.speedMs?.toDouble()
        if (m == Motion.InVehicle || (v != null && v > 2.5)) {
            rodeOnce = true
            footSince = null
            footWalked = false
            return
        }
        if (m != Motion.Still && m != Motion.Walking) return
        val since = footSince ?: fix.time.also { footSince = it }
        if (m == Motion.Walking && (v == null || v >= 0.6)) footWalked = true
        val real = fix.time - since >= if (footWalked && (v == null || v >= 0.6)) 20.seconds else 150.seconds
        if (!rodeOnce || real) {
            rodeOnce = false
            lastOnFoot = fix
        }
    }

    // ---------------------------------------------------------------- Ausstieg prüfen, Zeiten auffrischen

    private val progress = ProgressTracker()
    private var exitWatch: ExitWatch? = null
    private var exitWatchFor: String? = null

    private fun watchExit(leg: Leg, fix: Fix): ExitCheck? {
        val id = leg.trip.departure.id
        val w = exitWatch?.takeIf { exitWatchFor == id } ?: ExitWatch(leg.trip.departure.onRoad).also { exitWatch = it; exitWatchFor = id }
        val before = w.check
        // Drei Zeichen in 40 s: Ein einzelnes Wackeln ist kein Gang.
        val afoot = if (feltAt?.let { fix.time - it <= 1.minutes } == true) walks.count { it.first >= fix.time - 40.seconds } >= 3 && (lastStep == null || fix.time - lastStep!! <= 40.seconds) else null
        val check = w.onFix(leg.trip, fix, leg.plannedExit?.stationId, afoot)
        if (check != null || before != null) Trace.event("exit.check", "at" to fix.time.toString(), "station" to (check ?: before)?.stop?.name,
            "p" to check?.probability, "reasons" to check?.reasons?.map { it.name }, "ended" to (check == null))
        return check
    }

    /** Von selbst ausgestiegen: Abschnitt und Zeit, falls es ein Irrtum war (siehe [reopen]). */
    private var autoExited: Pair<Leg, Instant>? = null
    private var reopenRun = 0

    private fun autoExit(leg: Leg, check: ExitCheck, fix: Fix): List<AutopilotEffect> {
        Trace.event("exit.auto", "station" to check.stop.name, "reason" to "got off %.2f: %s".format(java.util.Locale.ROOT, check.probability, check.reasons.joinToString()))
        val out = onExit(AutopilotInput.ConfirmExit(fix.time, check.stop.stationId))
        autoExited = leg to fix.time
        reopenRun = 0
        return out
    }

    /**
     * Doch nicht ausgestiegen: Kurz nach dem Auschecken fährt das Handy auf derselben Strecke weiter. In 90 Sekunden ist
     * niemand umgestiegen und schon wieder in voller Fahrt; also Fahrt wieder öffnen, Ziel zurück auf vorher.
     */
    private fun reopen(fix: Fix): List<AutopilotEffect>? {
        val (leg, at) = autoExited ?: return null
        val s = state as? JourneyState.Changing
        if (s == null || fix.time - at > 90.seconds || s.legs.lastOrNull()?.trip?.departure?.id != leg.trip.departure.id) {
            autoExited = null
            return null
        }
        val (d, _) = leg.trip.routeDistance(fix.at) ?: return null
        reopenRun = if ((fix.speedMs ?: 0f) >= ExitWatch.FAST && fix.accuracyM <= 30f && d <= 60) reopenRun + 1 else 0
        if (reopenRun < 3) return null
        autoExited = null
        // Die Status-Nummer kann inzwischen erst da sein: die aus dem Zustand nehmen.
        val back = s.legs.last().copy(exit = null, review = emptyList())
        exitWatch = null
        watch = null
        watchArea = null
        state = JourneyState.OnTrain(s.legs.dropLast(1), back)
        Trace.event("exit.reopened", "line" to back.trip.departure.line)
        return listOfNotNull(back.statusId?.let { AutopilotEffect.SetDestination(it, back.plannedExit ?: back.trip.last) })
    }

    private var refreshedFor: String? = null
    private var refreshedAt: Instant? = null

    /** Beim Anfahren jedes Halts und nach jeder Abfahrt die Zeiten neu ziehen, höchstens alle 30 s. */
    private fun refreshDue(s: JourneyState.OnTrain, now: Instant): List<AutopilotEffect> {
        val p = s.progress ?: return emptyList()
        val soon = s.leg.trip.progressAt(p, now).arrival?.let { it - now <= 1.minutes } == true
        contest(s.leg, now)?.let { return it }
        val key = "${s.leg.trip.departure.id}/${p.next}/" + if (p.remainingM <= 400 || soon) "near" else "left"
        if (key == refreshedFor || refreshedAt?.let { now - it < 30.seconds } == true) return emptyList()
        refreshedFor = key
        refreshedAt = now
        return listOf(AutopilotEffect.RefreshTrip(s.leg.trip))
    }

    /** Wann welche Fahrt zuletzt neue Live-Zeiten bekam, solange noch mehrere im Rennen sind. */
    private val checkedAt = HashMap<String, Instant>()

    /**
     * Auch nach dem Einchecken ist eine Fahrt nur die wahrscheinlichste. Solange andere noch möglich sind, bekommen sie
     * alle frische Live-Zeiten, die eigene öfter: Der Zug, der laut Plan passt, kann noch am Bahnsteig stehen, während
     * man im verspäteten daneben schon fährt. Ist es eindeutig, reichen wieder die Halte.
     */
    private fun contest(leg: Leg?, now: Instant): List<AutopilotEffect>? {
        val since = leg?.trip?.stops?.get(leg.trip.boardIndex)?.departure
        // Noch nicht eingecheckt: Dann ist alles offen, auch was gerade abgeschlagen aussieht.
        val early = leg == null || since != null && now - since < 10.minutes
        val open = model.belief().current.groupBy { it.first.trip.departure.id }
            .map { (_, xs) -> xs.maxBy { it.second }.first.trip to xs.sumOf { it.second } }
            .filter { (t, p) -> t.departure.id !in rejected && p >= if (early) 1e-4 else 0.01 }.sortedByDescending { it.second }
        // Auch die, die schon draußen sind: Eine Minute mehr auf der Tafel, und der andere war der richtige.
        val others = model.others().filter { t -> t.departure.id !in rejected && open.none { it.first.departure.id == t.departure.id } }.take(RIVALS)
        if (open.size + others.size < 2) return null
        val due = (open.take(RIVALS + 1).map { it.first } + others).filter { t ->
            val every = if (t.departure.id == (leg?.trip ?: open.firstOrNull()?.first)?.departure?.id) 30.seconds else 60.seconds
            checkedAt[t.departure.id]?.let { now - it < every } != true
        }
        due.forEach { checkedAt[it.departure.id] = now }
        if (due.isEmpty()) return null
        Trace.event("contest", "open" to open.take(RIVALS + 1).map { (t, p) -> "${t.departure.line} ${t.departure.id} ${"%.4f".format(p)}" })
        return due.map { AutopilotEffect.RefreshTrip(it) }
    }

    private fun onTripTimes(input: AutopilotInput.TripTimes): List<AutopilotEffect> {
        model.updateTimes(input.departureId, input.stops)
        fun fresh(leg: Leg): Leg {
            if (leg.trip.departure.id != input.departureId) return leg
            val trip = leg.trip.withTimes(input.stops)
            return leg.copy(trip = trip, plannedExit = leg.plannedExit?.let { p -> trip.stops.firstOrNull { it.stationId == p.stationId } ?: p })
        }
        when (val s = state) {
            is JourneyState.OnTrain -> state = s.copy(leg = fresh(s.leg))
            is JourneyState.WhichExit -> state = s.copy(leg = fresh(s.leg))
            else -> Unit
        }
        return emptyList()
    }

    /**
     * Einstieg einer sicheren Fahrt: der Halt, der der letzten Ortung zu Fuß am nächsten liegt (bis 300 m), unter den
     * Halten bis kurz nach dem, was das Modell vermutet, und nur solchen, an denen die Fahrt schon war. Sonst der
     * Einstieg des Modells. Wer am Neumarkt wartet, steigt dort ein, auch wenn der Bus schon vorher an der eigenen
     * Haustür vorbeifuhr.
     */
    private fun boardedAt(trip: CandidateTrip, guesses: List<Int>, now: Instant): CandidateTrip {
        val foot = lastOnFoot ?: return trip
        // Zur Abfahrt am vermuteten Einstieg gestanden, danach woanders zu Fuß: Das war schon der Ausstieg.
        val board = trip.stops[trip.boardIndex]
        val left = board.departure
        if (left != null && board.at != null && foot.time > left &&
            trail.any { (it.time - left).absoluteValue <= 2.minutes && Geo.distanceM(it.at, board.at) <= 300 }) return trip
        val upTo = ((guesses.maxOrNull() ?: trip.boardIndex) + 3).coerceAtMost(trip.stops.lastIndex - 1)
        val best = (0..upTo).filter { i -> trip.stops[i].departure?.let { it <= now + 1.minutes } != false }
            .mapNotNull { i -> trip.stops[i].at?.let { i to Geo.distanceM(it, foot.at) } }
            .filter { it.second <= 300.0 }
            .minByOrNull { it.second }?.first ?: return trip
        return if (best == trip.boardIndex) trip else trip.copy(boardIndex = best)
    }

    /** Die Ortungen der letzten halben Stunde: Beim Check-in zählen auch Halte, die man schon davor passiert hat. */
    private val trail = ArrayDeque<Fix>()

    /** Die letzte ungenaue Ortung zeigte auf diesen Bahnhof; zählt erst, wenn die nächste es bestätigt. */
    private var coarseCandidate: StationArea? = null

    private suspend fun positionFix(fix: Fix): List<AutopilotEffect> {
        val previous = lastGood
        if (lastGood?.let { fix.time - it.time >= 30.seconds } == true) darkEnded = fix.time
        lastGood = fix
        fixTrail.addLast(fix)
        while (fix.time - fixTrail.first().time > TRAIL) fixTrail.removeFirst()
        trail.addLast(fix)
        while (trail.isNotEmpty() && fix.time - trail.first().time > 30.minutes) trail.removeFirst()
        matchTimeAndPlace(listOf(fix))
        val m = motion.onFix(fix)
        noteMoving(fix)
        if (m == Motion.InVehicle) lastInVehicle = fix.time
        noteFoot(fix, m)
        val gap = previous?.let { fix.time - it.time } ?: Duration.ZERO
        if (gap >= 40.seconds && previous?.time == bookedAfter && (state is JourneyState.OnTrain || state is JourneyState.WhichExit)) emerged = fix.time

        return when (val s = state) {
            is JourneyState.Waiting, is JourneyState.Changing -> reopen(fix) ?: watchStations(fix, gap, previous)
            is JourneyState.WhichTrain -> {
                follow?.onFix(fix)
                var options = follow?.ranked().orEmpty()
                // Kein Kandidat (mehr) übrig, aber man fährt: Fahrten der Halte rundherum suchen, die laut Fahrplan
                // jetzt genau hier sind. Höchstens jede Minute. Sonst hinge der Autopilot ewig bei "Welcher Zug?".
                if (options.none { it.ruledOut == null } && m == Motion.InVehicle && fix.accuracyM <= 50f &&
                    lastRescue?.let { fix.time - it < 1.minutes } != true
                ) {
                    lastRescue = fix.time
                    val found = fromReserve(fix).ifEmpty { aroundHere(fix, "") }
                    Trace.event("rescue", "station" to s.station.name, "found" to found.map { it.departure.line + " " + it.departure.id })
                    if (found.isNotEmpty()) {
                        follow = Follow(found.map { it to 1.0 }, boardedHere = false).also { it.onFix(fix) }
                        options = follow!!.ranked()
                    }
                }
                state = s.copy(options = options)
                // Steht die Fahrt fest, wird nicht mehr gefragt, sondern eingecheckt: Jede Minute Warten kostet
                // im schlimmsten Fall Punkte, und der Mensch hat schon genug damit zu tun, einen Sitzplatz zu finden.
                val sure = follow?.certain()?.takeIf { modelAgrees(it.trip) }
                if (sure != null) {
                    Trace.event("certain", "line" to sure.trip.departure.line, "id" to sure.trip.departure.id, "evidence" to follow?.evidence,
                        "confidence" to sure.confidence, "alive" to follow?.alive?.size)
                    board(s.legs, sure.trip)
                } else emptyList()
            }
            is JourneyState.OnTrain -> {
                val now = s.copy(progress = progress.onFix(s.leg.trip, fix), exitCheck = watchExit(s.leg, fix))
                state = now
                val refresh = refreshDue(now, fix.time)
                val check = now.exitCheck
                refresh + when {
                    modelDecides && exitWatch?.confirmed(fix.time) == true -> autoExit(now.leg, check!!, fix)
                    // Wer ausgestiegen ist und wegläuft, ist neben der Strecke, aber nicht im falschen Bus. Und solange die
                    // Prüfung läuft, wird nicht auch noch gefragt; erst wenn sie nach 90 s nicht weiterweiß.
                    modelDecides && check != null && check.at - check.since < 90.seconds -> emptyList()
                    else -> checkWrongTrain(now, fix, m) ?: onTrainFix(now, fix, m, gap)
                }
            }
            is JourneyState.WhichExit -> {
                val check = watchExit(s.leg, fix)
                if (modelDecides && check != null && exitWatch?.confirmed(fix.time) == true) autoExit(s.leg, check, fix)
                else onExitQuestionFix(s, fix, m)
            }
            is JourneyState.Finished -> emptyList()
        }
    }

    /** Warten auf einen Zug: Bahnhof in der Nähe beobachten, bei Abfahrt Kandidaten suchen. */
    private suspend fun watchStations(fix: Fix, gap: Duration, previous: Fix?): List<AutopilotEffect> {
        val area = watchArea
        // Nach einer Lücke anderswo wieder aufgetaucht: im Tunnel gefahren. Entscheidend ist nicht das
        // Tempo der ersten Ortung (wer an der nächsten Station aussteigt und die Treppe hochgeht, ist langsam), sondern
        // der Weg durch die Lücke: Wer in 2 Minuten einen Kilometer weiter ist, ist nicht gelaufen. Außer bei der Bahn
        // vielleicht, wenn der Aufzug wieder kaputt ist.
        val inStation = lastInStation
        // War im Dunkeln schon etwas gebucht, das hier nie vorbeikommt, ging die Lücke für dessen Ausstieg drauf.
        // Sie zählt trotzdem, einmal. Hält die gebuchte Bahn dagegen hier, war sie wohl die richtige.
        val dark = emerged?.let { fix.time - it <= 3.minutes } == true &&
            state.legs.lastOrNull()?.trip?.ahead?.drop(1)?.none { s -> s.at?.let { Geo.distanceM(it, fix.at) <= 600 } == true } == true
        emerged = null
        if (inStation != null && previous != null && (gap >= 40.seconds || dark) && !inStation.first.contains(fix.at)) {
            val away = Geo.distanceM(inStation.first.center, fix.at)
            val through = away / maxOf(1.0, (fix.time - inStation.second.time).inWholeMilliseconds / 1000.0)
            val fast = (fix.speedMs?.toDouble() ?: 0.0) > 20.kmh
            if (away > maxOf(inStation.first.radiusM + 150, 400.0) && (fast || through > 9.kmh)) {
                val effects = startUnderground(inStation.first, inStation.second, fix)
                if (effects != null) return effects
            }
        }

        // Langsam unterwegs oder wartend: jede Minute nachsehen, ob ein anderer Halt näher liegt. Wer am Offenbachplatz
        // losläuft und am Neumarkt wartet, stünde sonst am falschen Halt, an dem keine einzige Bahn abfährt.
        // Beim Losfahren (schnell) nie: Sonst ginge die Abfahrt am alten Halt verloren.
        val slow = (fix.speedMs?.toDouble() ?: 0.0) < 10.kmh
        if (area == null || !area.contains(fix.at) && Geo.distanceM(area.center, fix.at) > area.radiusM + 300 || slow) {
            // Neuen Bahnhof nur suchen, wenn es sich lohnt: höchstens jede Minute.
            if (lastStationLookup?.let { fix.time - it < 1.minutes } != true) {
                lastStationLookup = fix.time
                val near = timetable.stationsNear(fix.at).firstOrNull()
                Trace.event("station.lookup", "found" to near?.name, "radius" to near?.radiusM)
                // Innerhalb des alten Bereichs nur wechseln, wenn der neue Halt klar näher ist: Am Hbf mit Bushalt
                // nebenan soll die Wache nicht jede Minute hin und her springen und das Warten neu zählen.
                val better = near != null && (area == null || !area.contains(fix.at) ||
                    Geo.distanceM(near.center, fix.at) + 50 < Geo.distanceM(area.center, fix.at))
                if (near != null && near.id != area?.id && better) {
                    // Erst den alten Halt abschließen: Ist man von dort losgefahren, zählt diese Abfahrt, nicht der
                    // nächste Halt, an dem der Zug gerade vorbeikommt.
                    // Im Fahrzeug in den letzten 2 Minuten: Steht der Bus schon am nächsten Halt, sagt der Sensor
                    // gerade "unbekannt". 300 m zu Fuß dauern länger, und dabei sitzt niemand im Fahrzeug.
                    val rode = lastInVehicle?.let { fix.time - it <= 2.minutes } == true
                    watch?.leavingFor(fix, rode)?.let { e ->
                        Trace.event("station", "type" to "Departed", "station" to e.area.name, "detail" to "$e (on switch)")
                        return startCandidates(e, fix)
                    }
                    visited.addLast(near to fix.time)
                    while (visited.size > 8) visited.removeFirst()
                    watch = StationWatch(near)
                    watchArea = near
                    val s = state
                    if (s is JourneyState.Waiting) state = s.copy(station = near)
                }
            }
        }
        val w = watch ?: return emptyList()
        val events = w.onFix(fix)
        events.forEach { e -> Trace.event("station", "type" to e::class.simpleName, "station" to e.area.name, "detail" to e.toString()) }
        val here = watchArea
        if (here != null && here.contains(fix.at)) lastInStation = here to fix
        for (e in events) if (e is StationEvent.Departed) return startCandidates(e, fix)
        return events.filterIsInstance<StationEvent.Dwelling>().map { AutopilotEffect.Prefetch(it.area, fix.time) }
    }

    private suspend fun startCandidates(departed: StationEvent.Departed, fix: Fix): List<AutopilotEffect> {
        val station = departed.area
        val board = timetable.departures(station, departed.at)
        val waited = lastInStation?.second
        val stale = waited?.let { departed.at - it.time > 1.minutes } ?: false
        // Zwanzig statt zehn: Am großen Bahnhof fahren in drei Minuten mehr als zehn Züge ab, und die Richtung am
        // Bahnsteig täuscht (Kurve gleich hinter dem Bahnhof). Der Rest kommt in die Reserve.
        val all = Candidates.rank(departed, board, stale, planned, timetable.platforms(station), waited)
        val ranked = all.take(20)
        // Reserve ohne Richtungsregel und mit weitem Zeitfenster: Wenn alle Favoriten rausfliegen, lag die Regel daneben.
        val loose = board.filter { !it.cancelled && (it.time - departed.at).absoluteValue <= 8.minutes }
            .sortedBy { (it.time - departed.at).absoluteValue }
        reserve = station to (all.drop(20).map { it.departure } + loose).distinctBy { it.id }.filter { d -> ranked.none { it.departure.id == d.id } }
        val here = kotlinx.coroutines.coroutineScope {
            ranked.map { c -> async { timetable.trip(station, c.departure)?.let { it to c.score } } }.awaitAll().filterNotNull()
        }
        // Kurz vorher an anderen Halten gewesen und schon unterwegs? Dann auch deren Fahrten, die laut Fahrplan jetzt
        // genau hier sind und auf deren Strecke man ist. Ein Schnellbus, der nach einer Minute Warten losfuhr,
        // fällt sonst erst drei Halte später auf, an einem, an dem er gar nicht hält.
        val earlier = visited.filter { (st, at) -> st.id != station.id && departed.at - at in 0.minutes..15.minutes }
            .distinctBy { it.first.id }.takeLast(4)
        val extra = kotlinx.coroutines.coroutineScope {
            earlier.map { (st, at) ->
                async {
                    timetable.departures(st, at)
                        .filter { !it.cancelled && it.time >= at - 3.minutes && it.time <= departed.at }
                        .map { d -> async { timetable.trip(st, d) } }.awaitAll().filterNotNull()
                }
            }.awaitAll().flatten()
        }
            .filter { t -> here.none { it.first.departure.id == t.departure.id } }
            .distinctBy { it.departure.id }
            .filter { t -> t.routeDistance(fix.at)?.let { (dd, tt) -> dd <= tt } == true }
            .filter { t -> t.expectedAt(fix.time)?.let { Geo.distanceM(it, fix.at) < 1_500 } == true }
            .map { it to 0.8 }
        val trips = here + extra
        Trace.event("candidates", "station" to station.name, "departed" to departed.at.toString(), "board" to board.size,
            "ranked" to ranked.map { mapOf("line" to it.departure.line, "id" to it.departure.id, "score" to it.score, "confidence" to it.confidence) },
            "withTrip" to trips.size, "earlier" to extra.map { it.first.departure.line + " " + it.first.departure.id })
        follow = Follow(trips, boardedHere = waited != null && !stale).also { it.onFix(fix) }
        lastInStation = null
        remindedFirst = false
        remindedFinal = false
        state = JourneyState.WhichTrain(state.legs, station, departed.at, follow!!.ranked(), askedAt = fix.time)
        return emptyList()
    }

    /** Im Tunnel eingestiegen: Kandidaten sind Züge, die laut Fahrplan jetzt hier sein müssten. Immer fragen. */
    /** Kandidaten nach einer Tunnelfahrt; null, wenn keine Fahrt dazu passt (dann war es wohl doch kein Zug). */
    private suspend fun startUnderground(station: StationArea, lastInside: Fix, fix: Fix): List<AutopilotEffect>? {
        val board = timetable.departures(station, lastInside.time)
        val slow = (fix.speedMs?.toDouble() ?: 0.0) < 10.kmh
        val trips = board.filter { !it.cancelled && it.time >= lastInside.time - 1.minutes && it.time <= fix.time }
            .mapNotNull { timetable.trip(station, it) }
            .filter { t ->
                // Noch an Bord: Der Zug ist laut Fahrplan gerade hier.
                val aboard = t.expectedAt(fix.time)?.let { Geo.distanceM(it, fix.at) < 1_500 } == true
                // Schon ausgestiegen: Der Zug hielt in der Lücke an einem Halt gleich hier, und man ist jetzt zu Fuß.
                val leftHere = slow && t.ahead.drop(1).any { st ->
                    val arr = st.arrival
                    st.at != null && !st.cancelled && Geo.distanceM(st.at, fix.at) < 400 &&
                        arr != null && arr >= lastInside.time && arr <= fix.time + 1.minutes
                }
                aboard || leftHere
            }
            // Schon eingecheckt und ausgestiegen: Eine Ortungslücke danach ist kein Grund, dieselbe Fahrt zweimal zu buchen.
            .filter { t -> state.legs.none { it.trip.departure.id == t.departure.id } }
            .map { it to 1.0 }
        // Wo man schon ausgestiegen ist, merken: Nach dem Check-in gleich als Ziel eintragen, statt zu warten,
        // bis die Bahn ohne einen weiterfährt. Die ist längst weg, die Treppe hoch hat man schon hinter sich.
        tunnelExit = if (!slow) emptyMap() else trips.mapNotNull { (t, _) ->
            t.ahead.drop(1).filter { it.at != null && !it.cancelled }.minByOrNull { Geo.distanceM(it.at!!, fix.at) }
                ?.takeIf { Geo.distanceM(it.at!!, fix.at) < 400 }?.let { t.departure.id to (it to fix) }
        }.toMap()
        if (trips.isEmpty()) {
            Trace.event("underground.none", "station" to station.name, "gap" to (fix.time - lastInside.time).inWholeSeconds)
            return null
        }
        Trace.event("underground", "station" to station.name, "trips" to trips.size, "slow" to slow)
        follow = Follow(trips).also { f ->
            // Halte, die der Sensor im Tunnel gezählt hat, bevor das GPS wieder da war: jetzt nachreichen.
            sensorStops.filter { it.first > lastInside.time && it.second <= fix.time }.forEach { (from, to) -> f.onSensorStop(from, to) }
            f.onFix(fix)
        }
        lastInStation = null
        remindedFirst = false
        remindedFinal = false
        val s = JourneyState.WhichTrain(state.legs, station, lastInside.time, follow!!.ranked(), askedAt = fix.time, underground = true)
        state = s
        // Eindeutig? Dann gleich einchecken. Auf die nächste Ortung warten heißt unter der Erde: warten bis Godot,
        // oder bis zur nächsten Durchsage "Grund dafür ist eine Verzögerung im Betriebsablauf".
        val sure = follow?.certain() ?: return emptyList()
        Trace.event("certain", "line" to sure.trip.departure.line, "id" to sure.trip.departure.id, "evidence" to follow?.evidence,
            "confidence" to sure.confidence, "alive" to follow?.alive?.size, "by" to "underground")
        // Im Dunkeln schon etwas anderes gebucht, das zur selben Zeit fuhr? In zwei Bahnen zugleich saß niemand.
        val arrives = (tunnelExit[sure.trip.departure.id]?.first ?: sure.trip.last).arrival
        val ghost = s.legs.lastOrNull()?.takeIf { l ->
            val on = l.trip.stops[l.trip.boardIndex].departure
            val off = (l.exit ?: l.trip.last).arrival
            correcting == null && userLeft != l.trip.departure.id && on != null && off != null && arrives != null &&
                on >= lastInside.time - 1.minutes && on < arrives && sure.trip.stops[sure.trip.boardIndex].departure?.let { it < off } == true
        } ?: return board(s.legs, sure.trip)
        correcting = ghost
        return board(s.legs.dropLast(1), sure.trip)
    }

    /**
     * Sitzt man im richtigen Zug? Auch nach dem Einchecken weiter abgleichen: Drei gute Ortungen hintereinander
     * neben der Strecke heißt falscher Zug. Dann die Abfahrten am Einstiegshalt um die Einstiegszeit neu lesen,
     * diesmal alle, und nur behalten, auf wessen Strecke man gerade ist. Einer übrig: sofort umbuchen. Mehrere: weiter
     * verfolgen wie beim Einsteigen. Wie ein Schaffner, der zweimal hinschaut, bevor er den Fahrschein knipst.
     */
    private suspend fun checkWrongTrain(s: JourneyState.OnTrain, fix: Fix, m: Motion): List<AutopilotEffect>? {
        if (m != Motion.InVehicle || fix.accuracyM > 30f || s.inTunnel) return null
        val trip = s.leg.trip
        val boardStop = trip.stops[trip.boardIndex]
        if (boardStop.at != null && Geo.distanceM(boardStop.at, fix.at) < 400) return null
        val (d, allowed) = trip.routeDistance(fix.at) ?: return null
        // Ohne echten Linienverlauf ist die Luftlinie zwischen weit entfernten Halten ungenau: dann mehr Spielraum und
        // länger daneben, bevor wir einen eingecheckten Zug anzweifeln. Umbuchen soll nie aus einer Laune heraus passieren.
        val known = trip.route?.let { it.size >= 2 } == true
        val tolerance = if (known) allowed else allowed * 1.5
        offTrack = if (d > tolerance) offTrack + 1 else 0
        // Bus und Tram fahren bei Sperrungen Umleitung, oft ein Stück über die Strecke einer anderen Linie. Darum dort
        // erst nach gut einer Minute daneben zweifeln: Eine Baustelle macht noch keinen falschen Bus.
        val strikes = when {
            trip.departure.onRoad -> 12
            known -> 3
            else -> 6
        }
        if (offTrack < strikes) return null
        offTrack = 0
        // Das Modell sieht die ganze Fahrt und ist sich sicher: Dann liegt eher die Streckenlinie daneben als der Zug.
        // Sonst korrigieren die Regeln und das Modell checkt gleich wieder ein, im Kreis, wie eine Weiche im Winter.
        if (modelDecides) {
            val p = model.belief().current.filter { it.first.trip.departure.id == trip.departure.id }.sumOf { it.second }
            if (p >= 0.9) {
                Trace.event("model.keeps", "line" to trip.departure.line, "model" to p, "distance" to d.toInt())
                return null
            }
        }
        Trace.event("wrongTrain", "line" to trip.departure.line, "id" to trip.departure.id, "distance" to d.toInt(), "allowed" to tolerance.toInt())
        // Vorher schon an einem Halt nach dem Ausstieg gefragt und von dort weitergefahren: dort umgestiegen.
        val halt = askedHalt
        val left = askedHaltLeft
        if (halt != null && left != null) return changedAt(s.legs, s.leg, halt, fix, left, "changed at ${halt.name}: off the route since")
        val station = StationArea(boardStop.stationId, boardStop.name, boardStop.at ?: fix.at, 250.0)
        val board = timetable.departures(station, trip.departure.time)
        val fits = board
            .filter { !it.cancelled && it.id != trip.departure.id && (it.time - trip.departure.time).absoluteValue <= 12.minutes }
            .mapNotNull { timetable.trip(station, it) }
            .filter { t -> t.routeDistance(fix.at)?.let { (dd, tt) -> dd <= tt } == true }
            .ifEmpty { aroundHere(fix, trip.departure.id) }
            .filter { f -> s.legs.none { it.trip.departure.id == f.departure.id } && couldBoard(s.leg, f, fix.time) }
        Trace.event("correct.candidates", "station" to station.name, "board" to board.size, "fits" to fits.map { it.departure.line + " " + it.departure.id })
        if (fits.isEmpty()) return emptyList() // Nichts passt besser: weiter beobachten, beim nächsten Mal neu prüfen.
        correcting = s.leg
        follow = Follow(fits.map { it to 1.0 }).also { it.onFix(fix) }
        state = JourneyState.WhichTrain(s.legs, station, trip.departure.time, follow!!.ranked(), askedAt = fix.time)
        follow!!.certain()?.let { c ->
            Trace.event("certain", "line" to c.trip.departure.line, "id" to c.trip.departure.id, "evidence" to 0, "correction" to true)
            return board(s.legs, c.trip)
        }
        return emptyList()
    }

    /** Reserve vom Einstieg: Fahrten, auf deren Strecke man ist und die laut Fahrplan gerade hier sein müssten. */
    private suspend fun fromReserve(fix: Fix): List<CandidateTrip> {
        val (station, deps) = reserve ?: return emptyList()
        reserve = null // Einmal reicht: danach sucht die Rettung rundherum.
        return kotlinx.coroutines.coroutineScope { deps.take(30).map { d -> async { timetable.trip(station, d) } }.awaitAll() }
            .filterNotNull()
            .filter { t -> t.routeDistance(fix.at)?.let { (dd, tt) -> dd <= tt } == true }
            .filter { t -> t.expectedAt(fix.time)?.let { Geo.distanceM(it, fix.at) < 1_500 } == true }
    }

    /**
     * Am Einstieg passt nichts: Vielleicht war schon der Einstiegshalt falsch erkannt (ein Schnellbus rollt an einem
     * Halt vorbei, an dem er gar nicht hält). Dann Fahrten der Halte rundherum, die laut Fahrplan jetzt genau hier sind.
     */
    private suspend fun aroundHere(fix: Fix, wrongId: String): List<CandidateTrip> =
        timetable.stationsNear(fix.at, 1_500.0).take(3).flatMap { st ->
            timetable.departures(st, fix.time - 20.minutes)
                // Auch Züge, die gleich erst hier ankommen: Wer auf Münster zufährt, ist dort noch nicht abgefahren.
                .filter { !it.cancelled && it.id != wrongId && it.time <= fix.time + 10.minutes && it.time >= fix.time - 30.minutes }
                .mapNotNull { timetable.trip(st, it) }
        }
            .distinctBy { it.departure.id }
            .filter { t -> t.routeDistance(fix.at)?.let { (dd, tt) -> dd <= tt } == true }
            .filter { t -> t.expectedAt(fix.time)?.let { Geo.distanceM(it, fix.at) < 1_500 } == true }

    /** Im Zug: am Halt stehen bleiben, während der Zug weiterfährt, heißt Ausstieg. */
    private fun onTrainFix(s: JourneyState.OnTrain, fix: Fix, m: Motion, gap: Duration): List<AutopilotEffect> {
        val trip = s.leg.trip
        if (s.inTunnel || gap >= 90.seconds) {
            // Zurück aus dem Tunnel: passt die Lage zum Fahrplan? Sonst fragen.
            state = s.copy(inTunnel = false)
            val expected = trip.expectedAt(fix.time)
            if (expected != null && Geo.distanceM(expected, fix.at) > 3_000) {
                val near = trip.ahead.filter { it.at != null }.sortedBy { Geo.distanceM(it.at!!, fix.at) }.take(3)
                state = JourneyState.WhichExit(s.legs, s.leg, near, askedAt = fix.time)
                return emptyList()
            }
        }
        // Fährt ein Zug einen Bahnhof zweimal an (Kopfmachen), gilt der Halt, dessen Ankunft am nächsten an jetzt liegt.
        val stop = s.exitCheck?.takeIf { it.visible }?.stop ?: trip.ahead.drop(1).filter { it.at != null && !it.cancelled && Geo.distanceM(it.at!!, fix.at) <= 250 }
            .minByOrNull { s -> s.arrival?.let { (it - fix.time).absoluteValue } ?: Duration.INFINITE }
        val slow = m == Motion.Still || m == Motion.Walking || (fix.speedMs?.let { it < 7.kmh } ?: false)
        if (stop == null || !slow) {
            if (exitStop != null && m == Motion.InVehicle) {
                exitStop = null
                exitSince = null
            }
            return emptyList()
        }
        if (exitStop?.stationId != stop.stationId) {
            exitStop = stop
            exitSince = fix.time
        }
        // Am selbst genannten Ziel und dort 45 s langsam: ausgestiegen, ohne Rückfrage. Sofort eintragen, denn
        // Träwelling rechnet die Punkte beim Ändern des Ziels mit der aktuellen Uhrzeit neu.
        val planned = s.leg.plannedExit
        if (planned != null && planned.stationId == stop.stationId && exitDeclined != stop.stationId && fix.time - exitSince!! >= 45.seconds) {
            Trace.event("exit.auto", "station" to stop.name, "reason" to "planned exit, slow for 45 s")
            return onExit(AutopilotInput.ConfirmExit(fix.time, stop.stationId))
        }
        val dep = stop.departure ?: return emptyList()
        // Langer Halt, aber man sitzt noch drin: erst fragen, wenn der Zug laut Echtzeit weg sein müsste.
        if (fix.time >= dep + 1.minutes && exitDeclined != stop.stationId) {
            Trace.event("exit.ask", "station" to stop.name, "reason" to "slow at stop after its departure")
            askedHalt = stop
            askedHaltLeft = null
            val idx = trip.stops.indexOfFirst { it === stop }
            val options = listOfNotNull(stop, trip.stops.getOrNull(idx + 1), trip.stops.getOrNull(idx - 1)?.takeIf { idx - 1 > trip.boardIndex })
            state = JourneyState.WhichExit(s.legs, s.leg, options, askedAt = fix.time)
        }
        return emptyList()
    }

    /**
     * Ausstiegsfrage offen, und das Handy fährt wieder schnell:
     * auf der Strecke des Zuges heißt doch nicht ausgestiegen, auf einer anderen Strecke heißt umgestiegen.
     */
    private suspend fun onExitQuestionFix(s: JourneyState.WhichExit, fix: Fix, m: Motion): List<AutopilotEffect> {
        val stop = exitStop ?: s.likely ?: return emptyList()
        val at = stop.at ?: return emptyList()
        // Zuletzt noch am Halt gesehen: Das ist die beste Schätzung für die Abfahrt des nächsten Zuges. Kommt die
        // nächste Ortung erst Kilometer später (GPS weg, Handy im Rucksack), wäre "jetzt minus eine Minute" viel zu spät.
        if (Geo.distanceM(at, fix.at) <= 400) lastAtStop = stop.stationId to fix.time
        if (m != Motion.InVehicle || Geo.distanceM(at, fix.at) <= 400) return emptyList()
        val (d, tolerance) = s.leg.trip.routeDistance(fix.at) ?: return emptyList()
        exitStop = null
        exitSince = null
        if (d <= tolerance) {
            // Noch auf der Strecke, aber das kann ein gemeinsames Stück Gleis sein: Halt und Abfahrtszeit merken.
            askedHalt = stop
            askedHaltLeft = fix.time - 1.minutes
            state = JourneyState.OnTrain(s.legs, s.leg)
            return emptyList()
        }
        val seen = lastAtStop?.takeIf { it.first == stop.stationId }?.second
        val leftAt = seen?.takeIf { fix.time - it < 15.minutes }?.let { minOf(it + 30.seconds, fix.time) } ?: (fix.time - 1.minutes)
        return changedAt(s.legs, s.leg, stop, fix, leftAt, "left on another route")
    }

    /**
     * Umgestiegen, ohne zu antworten: Der Ausstieg ist damit klar. Sofort eintragen, aus zwei Gründen:
     * Der nächste Check-in überschnitte sich sonst mit dem alten bis zum Endhalt (erzwungen = 1 Punkt), und
     * Träwelling rechnet beim Ändern des Ziels mit der Uhrzeit von jetzt (später = nur noch 25 %).
     */
    private suspend fun changedAt(legs: List<Leg>, leg: Leg, stop: TripStop, fix: Fix, leftAt: Instant, reason: String): List<AutopilotEffect> {
        val at = stop.at ?: fix.at
        Trace.event("exit.auto", "station" to stop.name, "reason" to reason)
        askedHalt = null
        askedHaltLeft = null
        offTrack = 0
        val done = legs + leg.copy(exit = stop, review = review(leg, stop, guessed = reason == LEFT_IN_TUNNEL))
        val area = StationArea(stop.stationId, stop.name, at)
        state = JourneyState.Changing(done, area)
        val put = leg.statusId?.takeIf { stop.stationId != leg.trip.last.stationId }?.let { AutopilotEffect.SetDestination(it, stop) }
        val departed = StationEvent.Departed(area, leftAt, Geo.bearingDeg(at, fix.at), speedKmh = (fix.speedMs ?: 0f) * 3.6)
        return listOfNotNull(put) + startCandidates(departed, fix)
    }

    // ---------------------------------------------------------------- Uhr

    private fun onTick(now: Instant): List<AutopilotEffect> {
        val s = state
        if (s is JourneyState.Finished) return emptyList()
        if (now - started >= 12.hours) return finish(FinishReason.MaxDuration)
        if (now - lastMoving >= 2.hours) return finish(FinishReason.NoMovement)

        // Keine Ortung seit 90 s im Zug: Tunnel, dem Fahrplan folgen.
        if (s is JourneyState.OnTrain && !s.inTunnel && lastGood?.let { now - it.time >= 90.seconds } == true) {
            state = s.copy(inTunnel = true)
        }

        // Erinnerung: nach 5 min, und noch einmal kurz bevor volle Punkte verfallen.
        // Träwelling gibt volle Punkte nur für Check-ins bis zur Ankunft; also vor der frühesten Ankunft am Ende.
        if (s is JourneyState.WhichExit) {
            val likely = s.likely
            val arrived = likely?.arrival
            if (!remindedExit && now - s.askedAt >= 2.minutes) {
                remindedExit = true
                return listOf(AutopilotEffect.Remind(final = false))
            }
            // Keine Antwort: Volle Punkte gibt es nur bis Ankunft + 10 min, danach rechnet Träwelling neu und gibt
            // ein Viertel. Also nach 7 min den wahrscheinlichsten Halt nehmen. Lieber gut geraten als Punkte verschenkt.
            if (likely != null && arrived != null && now >= arrived + 7.minutes) {
                // Kein Schritt seit der Ankunft: Dann steht nur die Bahn, und die Frage hat sich erledigt.
                if (!s.leg.trip.departure.onRoad && likely.stationId != s.leg.trip.last.stationId && !gotOff(s.leg, likely, now)) return onStillOnBoard(byUser = false)
                Trace.event("exit.auto", "station" to likely.name, "reason" to "no answer, 7 min after arrival")
                return onExit(AutopilotInput.ConfirmExit(now, likely.stationId), guessed = true)
            }
        }
        if (s is JourneyState.WhichTrain && !s.quiet && askSoftly != s.askedAt) {
            val out = mutableListOf<AutopilotEffect>()
            if (!remindedFirst && now - s.askedAt >= 5.minutes) {
                remindedFirst = true
                out += AutopilotEffect.Remind(final = false)
            }
            val closes = s.options.filter { it.ruledOut == null }.mapNotNull { it.trip.last.arrival }.minOrNull()
            // Frühestens 2 Minuten nach der Frage: Bei kurzen Fahrten läge "10 Minuten vorher" sonst direkt auf der Frage,
            // und die Meldung klingelt, bevor man sie überhaupt gelesen hat.
            if (!remindedFinal && closes != null && now >= closes - 10.minutes && now - s.askedAt >= 2.minutes) {
                remindedFinal = true
                remindedFirst = true
                out += AutopilotEffect.Remind(final = true)
            }
            return out
        }
        return emptyList()
    }

    // ---------------------------------------------------------------- Tipps

    private suspend fun onPick(input: AutopilotInput.PickTrain): List<AutopilotEffect> {
        val s = state as? JourneyState.WhichTrain ?: return emptyList()
        val picked = s.options.firstOrNull { it.trip.departure.id == input.departureId } ?: return emptyList()
        // Erst nach der Ankunft beantwortet: gleich mit dem Halt, an dem man laut Modell ausgestiegen ist.
        val b = model.belief()
        val exit = b.finished.firstOrNull { it.first.trip.departure.id == input.departureId }?.first?.exitStop
        if (exit != null && offSince(picked.trip)) return bookRidden(s.legs, picked.trip, exit, input.time)
        // Selbst angetippt: Das ist Fakt, kein Vorbehalt.
        return board(s.legs, picked.trip).also { (state as? JourneyState.OnTrain)?.let { st -> state = st.copy(confidence = 1.0) } }
    }

    /**
     * Einsteigen: einchecken, und zwar bis zum geplanten Ziel oder, wenn keins bekannt ist, bis zum Endhalt.
     * Der Endhalt ist für die Punkte sicher (das 100-%-Fenster reicht bis zu seiner Ankunft + 10 min); das echte Ziel
     * kommt mit "Bis wohin?" oder spätestens beim Ausstieg dazu.
     */
    /** Ausstiege aus [startUnderground]: Fahrt-ID → (Halt, erste Ortung danach). */
    private var tunnelExit: Map<String, Pair<TripStop, Fix>> = emptyMap()

    /** Die letzte Ortung vor dem jüngsten Check-in. Kam bis zum Auftauchen keine mehr, wurde blind gebucht. */
    private var bookedAfter: Instant? = null

    /** Wann man nach einem blinden Check-in wieder auftauchte. */
    private var emerged: Instant? = null

    private suspend fun board(legs: List<Leg>, trip: CandidateTrip): List<AutopilotEffect> {
        bookedAfter = lastGood?.time
        val left = tunnelExit[trip.departure.id]
        tunnelExit = emptyMap()
        val effects = boardOnly(legs, trip)
        val s = state
        if (left == null || s !is JourneyState.OnTrain) return effects
        val (stop, fix) = left
        return effects + changedAt(s.legs, s.leg, stop, fix, stop.arrival ?: fix.time, LEFT_IN_TUNNEL)
    }

    /**
     * In [trip] war man schon eingecheckt, und sie fährt weiter: Dann war der Ausstieg ein Irrtum. Dieselbe Fahrt geht
     * weiter, statt ein zweites Mal bei Träwelling zu landen.
     */
    private fun resumeLast(legs: List<Leg>, trip: CandidateTrip): List<AutopilotEffect> {
        val last = legs.lastOrNull()?.takeIf { it.trip.departure.id == trip.departure.id } ?: return emptyList()
        val back = last.copy(exit = null, review = emptyList())
        model.resume(back.trip)
        leftFor.remove(trip.departure.id)
        exitWatch = null
        autoExited = null
        follow = null
        askFor = null
        watch = null
        watchArea = null
        offTrack = 0
        remindedExit = false
        exitStop = null
        exitSince = null
        state = JourneyState.OnTrain(legs.dropLast(1), back, confidence = 1.0)
        Trace.event("exit.reopened", "line" to trip.departure.line, "reason" to "still the same ride")
        return listOfNotNull(back.statusId?.let { AutopilotEffect.SetDestination(it, back.plannedExit ?: back.trip.last) })
    }

    private fun boardOnly(legs: List<Leg>, trip: CandidateTrip): List<AutopilotEffect> {
        if (correcting == null && legs.any { it.trip.departure.id == trip.departure.id }) return resumeLast(legs, trip)
        follow = null
        // Eingestiegen heißt beantwortet. Die Auswahl am Umstieg kann dieselbe Uhrzeit tragen und erbte sonst die Frage.
        askFor = null
        exitStop = null
        exitSince = null
        exitDeclined = null
        autoChange = autoLeft?.takeIf { l -> legs.lastOrNull()?.let { it.trip.departure.id == l.id && it.exit?.stationId == l.stationId } == true }
            ?.let { AutoChange(it.id, trip.departure.id, it.stationId) }
        autoLeft = null
        remindedExit = false
        offTrack = 0
        askedHalt = null
        askedHaltLeft = null
        // Korrektur: Den falschen Check-in löschen, sein schon genanntes Ziel übernehmen, wenn es auf der neuen Fahrt liegt.
        val wrong = correcting
        correcting = null
        val effects = mutableListOf<AutopilotEffect>()
        if (wrong != null) {
            wrong.statusId?.let { effects += AutopilotEffect.DeleteStatus(it) } ?: discarded.add(wrong.trip.departure.id)
            Trace.event("corrected", "from" to wrong.trip.departure.line, "to" to trip.departure.line, "id" to trip.departure.id)
        }
        val planned = destinationStationId?.let { id -> trip.ahead.firstOrNull { it.stationId == id } }
            ?: wrong?.plannedExit?.let { p -> trip.ahead.drop(1).firstOrNull { it.stationId == p.stationId } }
        val p = model.belief().current.filter { it.first.trip.departure.id == trip.departure.id }.sumOf { it.second }
        state = JourneyState.OnTrain(legs, Leg(trip, plannedExit = planned), askWhereTo = planned == null && trip.ahead.size > 2, confidence = p)
        // Halte, die man seit der Abfahrt schon pünktlich passiert hat, zählen gleich mit.
        val since = trip.stops.getOrNull(trip.boardIndex)?.departure
        matchTimeAndPlace(trail.filter { since == null || it.time >= since })
        return effects + AutopilotEffect.CheckIn(trip, planned ?: trip.last)
    }

    /** "Bis wohin?": Ziel merken und, wenn schon eingecheckt, sofort eintragen (Punkte rechnen mit jetzt, also gleich). */
    private fun onPickExit(input: AutopilotInput.PickExit): List<AutopilotEffect> {
        val s = state as? JourneyState.OnTrain ?: return emptyList()
        val stop = s.leg.trip.ahead.drop(1).firstOrNull { it.stationId == input.stationId } ?: return emptyList()
        state = s.copy(leg = s.leg.copy(plannedExit = stop), askWhereTo = false)
        val id = s.leg.statusId ?: return emptyList() // Kommt mit dem Check-in (siehe onCheckedIn).
        return if (stop.stationId != s.leg.trip.last.stationId) listOf(AutopilotEffect.SetDestination(id, stop)) else emptyList()
    }

    private fun onCheckedIn(input: AutopilotInput.CheckedIn): List<AutopilotEffect> {
        // Antwort zu einem schon verworfenen (falschen) Zug: gleich wieder löschen.
        if (discarded.remove(input.departureId)) return listOf(AutopilotEffect.DeleteStatus(input.statusId))
        // Antwort zum Abschnitt, der gerade korrigiert wird: merken, damit er beim Umbuchen gelöscht wird.
        correcting?.takeIf { it.trip.departure.id == input.departureId && it.statusId == null }?.let {
            correcting = it.copy(statusId = input.statusId)
            return emptyList()
        }
        // "Bis wohin?" kam schneller als Träwelling: Das Ziel jetzt nachreichen.
        val pending = (state as? JourneyState.OnTrain)?.leg
            ?.takeIf { it.trip.departure.id == input.departureId && it.statusId == null }
            ?.plannedExit?.takeIf { p -> p.stationId != (state as JourneyState.OnTrain).leg.trip.last.stationId && destinationStationId != p.stationId }
        state = when (val s = state) {
            is JourneyState.OnTrain -> if (s.leg.trip.departure.id == input.departureId) s.copy(leg = s.leg.copy(statusId = input.statusId)) else s
            is JourneyState.WhichExit -> if (s.leg.trip.departure.id == input.departureId) s.copy(leg = s.leg.copy(statusId = input.statusId)) else s
            else -> s
        }
        if (pending != null) return listOf(AutopilotEffect.SetDestination(input.statusId, pending))
        // Schon ausgestiegen, bevor Träwelling geantwortet hat (kurze Busfahrt, langsames Netz): Ausstieg nachreichen.
        val legs = state.legs
        val i = legs.indexOfFirst { it.trip.departure.id == input.departureId && it.statusId == null }
        if (i >= 0) {
            val leg = legs[i].copy(statusId = input.statusId)
            state = state.withLegs(legs.toMutableList().also { it[i] = leg })
            val exit = leg.exit
            if (exit != null && exit.stationId != leg.trip.last.stationId) return listOf(AutopilotEffect.SetDestination(input.statusId, exit))
        }
        return emptyList()
    }

    /** Halte, die nach diesem Ausstieg noch in Frage kommen; leer, wenn er eindeutig war. */
    private fun review(leg: Leg, stop: TripStop, guessed: Boolean): List<TripStop> {
        val (ride, off) = exitWatch?.takeIf { exitWatchFor == leg.trip.departure.id }?.between ?: (null to null)
        return ExitReview.options(leg.trip, stop, ride, off, guessed).also {
            if (it.isNotEmpty()) Trace.event("exit.review", "station" to stop.name, "options" to it.map { s -> s.name }, "guessed" to guessed)
        }
    }

    /** Den Ausstieg im Nachhinein festlegen. Danach ist er eine Aussage und wird nicht mehr angezweifelt. */
    private fun onCorrectExit(input: AutopilotInput.CorrectExit): List<AutopilotEffect> {
        // Selbst festgelegt oder bestätigt: Dann ist der Ausstieg Fakt, auch wenn die Fahrt danach falsch war.
        if (autoChange?.from == input.departureId) autoChange = null
        if (autoLeft?.id == input.departureId) autoLeft = null
        val (legs, effects) = correctExit(state.legs, input.departureId, input.stationId) ?: return emptyList()
        if (autoExited?.first?.trip?.departure?.id == input.departureId) autoExited = null
        state = state.withLegs(legs)
        return effects
    }

    /** [byUser]: selbst angetippt, also Fakt. [guessed]: Der Halt ist nur geschätzt. */
    private fun onExit(input: AutopilotInput.ConfirmExit, byUser: Boolean = false, guessed: Boolean = false): List<AutopilotEffect> {
        val (legs, leg) = when (val s = state) {
            is JourneyState.WhichExit -> s.legs to s.leg
            is JourneyState.OnTrain -> s.legs to s.leg
            else -> return emptyList()
        }
        val stop = input.stationId?.let { id -> leg.trip.stops.firstOrNull { it.stationId == id } } ?: leg.trip.last
        val done = legs + leg.copy(exit = stop, review = if (byUser) emptyList() else review(leg, stop, guessed))
        model.leave(leg.trip.departure.id, stop.stationId, input.time)
        leftFor[leg.trip.departure.id] = input.time
        if (byUser) userLeft = leg.trip.departure.id
        autoLeft = null
        exitWatch = null
        autoExited = null
        val effects = mutableListOf<AutopilotEffect>()
        if (leg.statusId != null && stop.stationId != leg.trip.last.stationId) {
            effects += AutopilotEffect.SetDestination(leg.statusId, stop)
        }
        exitStop = null
        exitSince = null
        if (destinationStationId != null && stop.stationId == destinationStationId) {
            state = JourneyState.Finished(done, FinishReason.Rider)
            effects += AutopilotEffect.DeleteTrack
            return effects
        }
        // Umsteigen: am Ausstieg neu warten. Man stand dort schon, also gleich als wartend.
        val area = StationArea(stop.stationId, stop.name, stop.at ?: lastGood?.at ?: LatLon(0.0, 0.0))
        watch = StationWatch(area).also { w -> lastGood?.let { w.onFix(it) } }
        watchArea = area
        state = JourneyState.Changing(done, area)
        return effects
    }

    /** [byUser] false: nur das Modell meint das. Dann prüft [exitWatch] weiter, statt an diesem Halt zu schweigen. */
    private fun onStillOnBoard(byUser: Boolean = true): List<AutopilotEffect> {
        if (byUser) exitWatch?.decline()
        (state as? JourneyState.OnTrain)?.let { s ->
            exitDeclined = s.exitCheck?.stop?.stationId ?: exitDeclined
            state = s.copy(exitCheck = null)
            return emptyList()
        }
        val s = state as? JourneyState.WhichExit ?: return emptyList()
        exitDeclined = exitStop?.stationId
        state = JourneyState.OnTrain(s.legs, s.leg)
        return emptyList()
    }

    private fun finish(reason: FinishReason): List<AutopilotEffect> {
        val s = state
        if (s is JourneyState.Finished) return emptyList()
        // "Fahrt beenden", während die App fragt, ob man hier ausgestiegen ist: Das ist die Antwort. Wer am Halt
        // aussteigt und dann beendet, soll nicht bis zur Endhaltestelle eingecheckt bleiben, nur weil er nicht zuerst
        // "Ja" getippt hat. Wer weiterfährt, beendet ja nicht.
        val asked = (s as? JourneyState.WhichExit)?.likely
        if (asked != null) {
            Trace.event("exit.auto", "station" to asked.name, "reason" to "finished while asked")
            val effects = onExit(AutopilotInput.ConfirmExit(lastGood?.time ?: started, asked.stationId), guessed = true)
            val after = state
            if (after is JourneyState.Finished) return effects
            state = JourneyState.Finished(after.legs, reason)
            follow = null
            watch = null
            return effects + AutopilotEffect.DeleteTrack
        }
        val legs = when (s) {
            // Mitten in der Fahrt beendet: Eingecheckt ist man bis zum Endhalt, den Ausstieg kann man danach nennen.
            is JourneyState.OnTrain -> s.legs + s.leg.copy(
                review = if (s.leg.plannedExit != null) emptyList() else s.progress?.let { ExitReview.unknown(s.leg.trip, it.next) }.orEmpty(),
            )
            is JourneyState.WhichExit -> s.legs + s.leg
            else -> s.legs
        }
        state = JourneyState.Finished(legs, reason)
        follow = null
        watch = null
        return listOf(AutopilotEffect.DeleteTrack)
    }

    companion object {
        /** Sicher draußen (Regel [outSomewhere]): höchstens so viel für "noch drin", so viel für alle Ausstiege, so viel für den Halt. */
        private const val STILL_IN = 0.001
        private const val OUT_SURE = 0.95
        private const val OUT_HERE = 0.2
        private const val LEFT_IN_TUNNEL = "left in the tunnel"

        /** Näher beieinander als das: derselbe Ort, nur eine andere Haltestelle (Hbf und Hbf Bussteig 3). */
        /** So viele Konkurrenten bekommen höchstens frische Live-Zeiten. */
        private const val RIVALS = 3
        private const val SAME_PLACE_M = 300.0
        /** Zwei Züge gleichauf: jeder mindestens so viel, beide zusammen fast alles. */
        private const val TWIN_EACH = 0.25
        private val TRAIL = 2.hours
        private val THERE_LATE = 6.minutes
        private const val TWIN_BOTH = 0.8
        /** So lange gegangen, dann ist man draußen. Der Weg durch den Wagen zur Tür ist kürzer. */
        private val WALKED_OFF = 40.seconds

        /** Ab hier entscheidet das Modell: Bei 3 zu 1 lieber einchecken als fragen, korrigiert wird unterwegs. */
        const val SURE = 0.75
        /** Ab hier ist die Fahrt Fakt: "Erkannt" statt "vorläufig". */
        const val RECOGNIZED = 0.99
        /** So lange muss das Modell ununterbrochen sicher sein, bevor es wirklich eincheckt. */
        val SURE_FOR = 30.seconds
        /** So weit muss das Handy vom Einstieg weg sein: Am Bahnsteig stehen ist kein Mitfahren. */
        const val AWAY_M = 250.0
        /** Vor Ablauf der vollen Punkte reicht "sehr wahrscheinlich": lieber gleich richtig als zu spät perfekt. */
        const val LIKELY = 0.9

        /**
         * Fahrt nach einem App-Neustart wiederherstellen: alle Eingaben noch einmal abspielen.
         * Wirkungen werden dabei verworfen, denn eingecheckt ist ja schon (das [AutopilotInput.CheckedIn] steht mit drin).
         */
        suspend fun restore(
            timetable: Timetable, started: Instant, planned: Set<String>, destination: Long?, journal: List<AutopilotInput>,
            modelDecides: Boolean = false,
            params: ModelParams = ModelParams.current,
            background: Timetable? = null,
        ): Autopilot {
            val pilot = Autopilot(timetable, started, planned, destination, modelDecides, params, background)
            for (input in journal) pilot.handle(input)
            return pilot
        }
    }
}
