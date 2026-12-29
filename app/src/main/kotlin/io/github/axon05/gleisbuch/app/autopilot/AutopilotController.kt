package io.github.axon05.gleisbuch.app.autopilot

import io.github.axon05.gleisbuch.app.BuildConfig
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.axon05.gleisbuch.app.data.CheckinRepository
import io.github.axon05.gleisbuch.app.data.GleisbuchTags
import io.github.axon05.gleisbuch.app.data.SettingsRepository
import io.github.axon05.gleisbuch.shared.TrwlCheckinRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Was die Oberfläche vom Autopiloten wissen will, ohne den Dienst zu kennen. */
sealed interface AutopilotEvent {
    data class OpenBoard(val stationId: Long, val name: String) : AutopilotEvent
    data class Finished(val legs: List<Leg>, val reason: FinishReason) : AutopilotEvent
    data class Failed(val message: String) : AutopilotEvent
}

/**
 * Hält den laufenden Autopiloten zusammen: Positionen, Uhr und Tipps rein, eine nach der anderen; Zustand für
 * Benachrichtigung und App raus; Wirkungen ausführen. Läuft im Vordergrund-Dienst [AutopilotService].
 *
 * Eingecheckt wird hier, und nur hier, und nur als Antwort auf [AutopilotEffect.CheckIn]. Das wiederum entsteht nur
 * aus einem Tipp ([AutopilotInput.PickTrain]).
 */
@Singleton
class AutopilotController @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val checkin: CheckinRepository,
    private val settings: SettingsRepository,
    private val traewelling: TraewellingTimetable,
    private val defaults: io.github.axon05.gleisbuch.app.data.CheckinDefaults,
) {
    private val _state = MutableStateFlow<JourneyState?>(null)
    /** null: Autopilot aus. */
    val state: StateFlow<JourneyState?> = _state.asStateFlow()

    private val _events = MutableSharedFlow<AutopilotEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<AutopilotEvent> = _events.asSharedFlow()

    /** Ergebnis der letzten Fahrt für "Fahrt beendet". Nur im Speicher, die Spur ist schon gelöscht. */
    /** Letzte brauchbare Ortung während einer Fahrt: Danach richtet sich die Karte im Autopilot-Tab. */
    private val _position = MutableStateFlow<Fix?>(null)
    val position: StateFlow<Fix?> = _position.asStateFlow()

    private val _lastJourney = MutableStateFlow<JourneyState.Finished?>(null)
    val lastJourney: StateFlow<JourneyState.Finished?> = _lastJourney.asStateFlow()

    /** "Fahrt beendet" weggelegt: Der Tab zeigt wieder seine Startseite. */
    fun dismissLastJourney() { _lastJourney.value = null }

    /** Punkte je Check-in dieser Reise, für das Fazit. Nur im Speicher. */
    private val _points = MutableStateFlow<Map<Long, Int>>(emptyMap())
    val points: StateFlow<Map<Long, Int>> = _points.asStateFlow()

    /** Check-in, den Träwelling abgelehnt oder nicht beantwortet hat; null, solange alles klappt. */
    private val _checkInFailed = MutableStateFlow<AutopilotEffect.CheckIn?>(null)
    val checkInFailed: StateFlow<AutopilotEffect.CheckIn?> = _checkInFailed.asStateFlow()

    /** Der Grund zu [checkInFailed]. */
    private val _checkInProblem = MutableStateFlow<CheckInProblem?>(null)
    val checkInProblem: StateFlow<CheckInProblem?> = _checkInProblem.asStateFlow()

    /** Ausstiege, die bei Träwelling noch nicht angekommen sind (Status → Halt). */
    private val _exitFailed = MutableStateFlow<Map<Long, TripStop>>(emptyMap())
    val exitFailed: StateFlow<Map<Long, TripStop>> = _exitFailed.asStateFlow()

    /** Nur Debug-Simulation: So viele der nächsten Check-ins schlagen fehl, um die Störung zu sehen. */
    @Volatile var simulatedFailures = 0
    /** Nur Simulator: der Grund, den die gespielte Absage nennt. */
    @Volatile var simulatedProblem: CheckInProblem = CheckInProblem.Down(503)

    /** War die letzte Fahrt ein Testlauf? Ihre Status-Nummern sind erfunden und dürfen nie zu Träwelling. */
    @Volatile private var lastWasDry = false

    /** Für das, was man nach oder neben der Fahrt antippt: noch einmal versuchen, Ausstieg berichtigen. */
    private val ownScope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

    private val inputs = Channel<AutopilotInput>(Channel.UNLIMITED)
    val journal = Journal(File(context.noBackupFilesDir, "autopilot"))

    /** Zum Testen auf dem Handy (nur Debug): eine Spur statt GPS. */
    @Volatile var simulated: LocationSource? = null

    /** Simulator: Ortungen direkt statt über Androids Ortungsdienst (siehe [SimFeedSource]). Nur Debug-Builds setzen das. */
    @Volatile var simDirect: Boolean = false
    val simFixes = kotlinx.coroutines.flow.MutableSharedFlow<Fix>(
        extraBufferCapacity = 256, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )

    /**
     * Trockenlauf (Debug-Simulation): Ein Tipp auf einen Zug checkt nicht bei Träwelling ein, sondern tut nur so.
     * Damit eine Testfahrt nie auf dem echten Konto landet.
     */
    var dryRun: Boolean
        get() = simulationFlow.value
        set(wanted) {
            // Die Testversion läuft neben der richtigen App mit und darf nie buchen, sonst stünde jede Fahrt doppelt da.
            val value = wanted || BuildConfig.TRIAL
            // Erst die Sperre, dann das Banner: Im Simulationsmodus darf nichts an das echte Träwelling gehen.
            io.github.axon05.gleisbuch.app.data.SimulationGuard.active = value
            SimDebugFeed.clock = { clock() }
            SimDebugFeed.speed = { timeScale }
            SimDebugFeed.active = value && !BuildConfig.TRIAL
            AutopilotHistory.clock = { clock() }
            simulationFlow.value = value
        }

    private val simulationFlow = kotlinx.coroutines.flow.MutableStateFlow(BuildConfig.TRIAL)

    /** Läuft ein Testlauf (Simulator oder Trockenlauf)? Dann zeigt die App unten das rote Banner. */
    val simulation: kotlinx.coroutines.flow.StateFlow<Boolean> = simulationFlow

    /**
     * Für den Streifen hinter der Statusleiste: letzte vom Simulator geschickte Zeit, letzte vom Autopiloten verarbeitete
     * Ortung, und ob gerade ein Check-in zu Träwelling unterwegs ist.
     */
    data class Sync(val simSent: Instant? = null, val processed: Instant? = null, val sendingCheckIn: Boolean = false)
    val sync = MutableStateFlow(Sync())

    /** Debug-Simulation: eigener Fahrplan statt Träwelling. */
    @Volatile var simulatedTimetable: Timetable? = null

    /** Uhr des Autopiloten; die Simulation lässt sie im Zeitraffer laufen. */
    @Volatile var clock: () -> Instant = { Clock.System.now() }

    /** Zeitraffer des Simulators: so viel schneller läuft [clock] als die echte Zeit. 1 = echt. */
    var timeScale: Double
        get() = timeScaleFlow.value
        set(value) { timeScaleFlow.value = value }
    private val timeScaleFlow = kotlinx.coroutines.flow.MutableStateFlow(1.0)

    fun now(): Instant = clock()

    val running: Boolean get() = journal.exists()

    /**
     * Das trainierte Modell aus assets/autopilot-model.json (vom PC-Trainer), einmal gelesen. Fehlt es oder ist es
     * kaputt, fährt der Autopilot mit den Werten von Hand weiter: lieber der alte Fahrplan als gar keiner.
     */
    private fun modelParams(): ModelParams {
        loadedParams?.let { return it }
        val p = runCatching { context.assets.open("autopilot-model.json").bufferedReader().use { ModelParams.parse(it.readText()) } }
            .onFailure { if (it !is java.io.FileNotFoundException) Trace.event("model.params.error", "error" to it.toString()) }
            .getOrDefault(ModelParams())
        ModelParams.current = p
        loadedParams = p
        return p
    }
    @Volatile private var loadedParams: ModelParams? = null

    /**
     * Fahrplan von Träwelling, über einen Zwischenspeicher für alle Fahrten dieses App-Laufs ([SharedTimetable]).
     */
    private val shared by lazy { SharedTimetable(traewelling, { now() }) }

    /** Fahrplan für den Netzplan: derselbe wie für den Autopiloten, samt Zwischenspeicher. */
    val planTimetable: Timetable get() = simulatedTimetable ?: shared

    /**
     * Träwelling-Fahrtverläufe für den Abgleich beim Check-in, je Fahrt einmal. Daraus kommen die Halt-Nummern von
     * Träwelling für Einstieg und Ziel, auch für ein späteres neues Ziel derselben Fahrt.
     */
    /** Probelauf im Simulator: den Abgleich mit Träwelling trotzdem machen (nur lesen), um ihn zu prüfen. */
    @Volatile var verifyTrwl = false

    private val trwlTrips = java.util.concurrent.ConcurrentHashMap<String, io.github.axon05.gleisbuch.shared.TrwlTrip>()

    /** Halt-Nummer aus einem fremden Fahrplan (Simulator) → Träwelling-Halt-Nummer. Ein Bahnhof zieht selten um. */
    private val trwlStations = java.util.concurrent.ConcurrentHashMap<Long, Long>()

    /**
     * Die Fahrt bei Träwelling, frisch gelesen. Normal kommt sie schon von dort, ihre Nummer stimmt also. Kommt sie aus
     * dem Simulator oder aus einem Fahrtenbuch von früher, wird sie gesucht: Halt in der Nähe, Abfahrtstafel zur
     * geplanten Zeit, dort dieselbe Linie zur selben Minute.
     */
    private suspend fun trwlTrip(trip: CandidateTrip): Pair<String, io.github.axon05.gleisbuch.shared.TrwlTrip> {
        val key = trip.departure.id
        trwlTrips[key]?.let { return (it.tripId ?: key) to it }
        if (simulatedTimetable == null) runCatching { checkin.trip(key, trip.departure.line) }.getOrNull()?.let { t ->
            val known = if (t.tripId == null) t.copy(tripId = key) else t
            trwlTrips[key] = known
            return (known.tripId ?: key) to known
        }
        val board = trip.stops[trip.boardIndex]
        val at = board.at ?: error("no position for ${board.name}")
        val planned = board.departurePlanned ?: trip.departure.planned
        val near = trwlStations[board.stationId]?.let { listOf(it) }
            ?: checkin.stopsAround(at.lat, at.lon, 300, limit = 10)
                .sortedBy { s -> s.latitude?.let { la -> s.longitude?.let { lo -> Geo.distanceM(at, LatLon(la, lo)) } } ?: 999.0 }
                .map { it.id }.take(2)
        fun norm(l: String) = l.lowercase().replace(Regex("[^a-z0-9]"), "").removePrefix("bus").removePrefix("str").removePrefix("tram")
        for (sid in near) {
            val deps = checkin.departures(sid, planned - 2.minutes, null).data
            val hit = deps.filter { d -> d.plannedWhen?.let { (Instant.parse(it) - planned).absoluteValue <= 1.minutes } == true }
                .sortedByDescending { norm(it.line.name) == norm(trip.departure.line) }
                .firstOrNull { norm(it.line.name) == norm(trip.departure.line) || norm(it.line.name).endsWith(norm(trip.departure.line)) }
                ?: continue
            trwlStations[board.stationId] = sid
            val t = checkin.trip(hit.tripId, hit.line.name)
            Trace.event("trwl.trip", "line" to trip.departure.line, "found" to hit.line.name, "station" to hit.station.name)
            val fixed = if (t.tripId == null) t.copy(tripId = hit.tripId) else t
            trwlTrips[key] = fixed
            return (fixed.tripId ?: hit.tripId) to fixed
        }
        error("${trip.departure.line} at ${board.name} $planned not found at Träwelling")
    }

    /**
     * Welcher Halt bei Träwelling ist [stop]? Zuerst nach geplanter Zeit (Abfahrt am Einstieg, Ankunft am Ziel), dann
     * nach Name und Lage. Nur nach [after], damit eine Ringlinie nicht am ersten Halt gleichen Namens aussteigt.
     */
    private fun trwlStop(t: io.github.axon05.gleisbuch.shared.TrwlTrip, stop: TripStop, boarding: Boolean, after: Int = -1): Int? {
        val calls = t.stopovers
        fun time(i: Int) = (if (boarding) calls[i].departurePlanned else calls[i].arrivalPlanned)?.let { runCatching { Instant.parse(it) }.getOrNull() }
        fun words(n: String) = n.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 1 }.toSet()
        fun near(i: Int): Double? {
            val s = calls[i].station
            val a = stop.at ?: return null
            return Geo.distanceM(a, LatLon(s.latitude ?: return null, s.longitude ?: return null))
        }
        val want = if (boarding) stop.departurePlanned else stop.arrivalPlanned
        val range = (after + 1) until calls.size
        val byTime = range.filter { i -> want != null && time(i)?.let { (it - want).absoluteValue <= 1.minutes } == true }
        val pick = byTime.minByOrNull { near(it) ?: 0.0 }
            ?: range.filter { (near(it) ?: Double.MAX_VALUE) <= 400.0 || words(calls[it].station.name).intersect(words(stop.name)).size >= 2 }
                .minByOrNull { near(it) ?: 399.0 }
        Trace.event("trwl.match", "stop" to stop.name, "boarding" to boarding, "found" to pick?.let { calls[it].station.name },
            "id" to pick?.let { calls[it].station.id }, "byTime" to byTime.isNotEmpty())
        return pick
    }

    /** Startzeit der Fahrt im Fahrtenbuch, null ohne Fahrt. Unterscheidet "neue Fahrt" von "dieselbe noch da". */
    fun journeyStarted(): Long? = journal.header()?.started

    /** Fahrt starten: Fahrtenbuch anlegen, Dienst starten. [planned]: Plan-Schlüssel der gewählten Verbindung. */
    fun start(planned: Set<String>, destination: Long?, destinationName: String?, setup: JourneySetup = JourneySetup()): Boolean {
        // Eingerasteter Simulator: Jede neue Fahrt ist wieder eine Testfahrt, auch die aus der App.
        if (simulationPinned) dryRun = true
        // Was nach dem Ende der letzten Reise noch ankam, gehört nicht in diese. Eine Uhrzeit von dort stellte sonst die
        // Uhr des Modells vor, und es stieg stundenlang niemand ein.
        while (inputs.tryReceive().isSuccess) Unit
        // Testlauf (Simulation oder Trockenlauf) nie nach einem Neustart fortsetzen: Dann wäre dryRun weg, und die
        // Testfahrt checkte plötzlich echt ein.
        journal.start(Journal.Header(now().toEpochMilliseconds(), planned, destination, destinationName, simulated = simulated != null || dryRun, setup = setup))
        Trace.event("journey.start", "dryRun" to dryRun, "simulated" to (simulated != null), "destination" to destinationName,
            "business" to setup.business, "friends" to setup.friends.size, "event" to (setup.choice != null))
        _lastJourney.value = null
        _points.value = emptyMap()
        _checkInFailed.value = null
        _exitFailed.value = emptyMap()
        return startService().also { ok -> if (!ok) journal.delete() }
    }

    /**
     * Android startet einen Vordergrunddienst nur, solange die App sichtbar ist. Aus dem Hintergrund (Bildschirm aus,
     * andere App vorne) kommt eine Ausnahme statt eines Zuges, und die soll nicht gleich die ganze App mitnehmen.
     */
    private fun startService(): Boolean = runCatching {
        ContextCompat.startForegroundService(context, Intent(context, AutopilotService::class.java))
    }.onFailure {
        Trace.event("journey.error", "message" to "service not started: ${it.javaClass.simpleName}")
        Log.w("Autopilot", "service not started", it)
    }.isSuccess

    /**
     * Beim App-Start: Lief eine Fahrt, als das System die App beendet hat, geht sie weiter.
     * Eine simulierte wird stattdessen verworfen; die Spur und der Fahrplan dazu sind mit dem Prozess weg.
     */
    fun resumeIfNeeded() {
        val header = journal.header() ?: return
        if (header.simulated && simulated == null && !dryRun) {
            journal.delete()
            return
        }
        if (_state.value == null) startService()
    }

    /** Ein Tipp aus Benachrichtigung oder App. */
    fun send(input: AutopilotInput) {
        inputs.trySend(input)
        if (input !is AutopilotInput.Position) Log.d("Autopilot", "input ${input.javaClass.simpleName}")
    }

    /** Den abgelehnten Check-in noch einmal versuchen, sofern die Fahrt noch dazu passt. */
    fun retryCheckIn() {
        val failed = _checkInFailed.value ?: return
        val s = _state.value ?: return
        val leg = (s.legs + listOfNotNull((s as? JourneyState.OnTrain)?.leg, (s as? JourneyState.WhichExit)?.leg))
            .lastOrNull { it.trip.departure.id == failed.trip.departure.id && it.statusId == null } ?: return
        _checkInFailed.value = null
        perform(AutopilotEffect.CheckIn(leg.trip, leg.exit ?: failed.destination), ownScope) {}
    }

    /** Einen Ausstieg, der nicht ankam, noch einmal eintragen. */
    fun retryExit(statusId: Long) {
        _exitFailed.value[statusId]?.let { perform(AutopilotEffect.SetDestination(statusId, it), ownScope) {} }
    }

    /** Nach einem knappen Ausstieg: Hier war es wirklich. Geht während der Reise und danach im Fazit. */
    fun correctExit(departureId: String, stationId: Long) {
        if (_state.value != null) return send(AutopilotInput.CorrectExit(now(), departureId, stationId))
        val last = _lastJourney.value ?: return
        val (legs, effects) = correctExit(last.legs, departureId, stationId) ?: return
        _lastJourney.value = last.copy(legs = legs)
        effects.forEach { perform(it, ownScope) {} }
    }

    fun finish() = send(AutopilotInput.Finish(now()))

    /**
     * Der PC-Simulator ist verbunden (Debug-Bridge "start" bis "stop"). Dann bleibt der Simulationsmodus auch nach dem
     * Ende einer Fahrt eingerastet: Sonst startete die nächste Fahrt aus der App echt, mit Fake-GPS vom PC und
     * Check-ins auf dem echten Konto.
     */
    @Volatile var simulationPinned: Boolean = false

    /**
     * Bewegung vom PC-Simulator (Rütteln pro Sekunde). Im Simulationsmodus ersetzt sie den echten Sensor: Das Handy
     * liegt ja auf dem Schreibtisch und fährt nirgendwohin, auch wenn es das gern würde.
     */
    val simulatedMotion = MutableSharedFlow<MotionSample>(extraBufferCapacity = 1024)

    /** Bordportal im ICE-WLAN; der Simulator setzt sein nachgebautes. */
    val portal = BoardPortal(context)

    /** Angaben aus dem Startgespräch, für jeden Check-in dieser Reise. */
    @Volatile private var setup = JourneySetup()

    /** Fahrplan der laufenden Fahrt, mit Gedächtnis fürs Funkloch. */
    private var cache: CachingTimetable? = null
    /** Dasselbe Gedächtnis, aber mit dem kleinen Budget: für alles, was nur vielleicht gebraucht wird. */
    private var quiet: CachingTimetable? = null
    private var preload: kotlinx.coroutines.Job? = null

    /** Anschlüsse vorladen, solange es Netz gibt. Immer nur einer zur Zeit; der neuere weiß es besser. */
    private fun preloadTransfers(scope: CoroutineScope, trips: () -> List<CandidateTrip>, first: suspend () -> Unit = {}) {
        val q = quiet ?: return
        preload?.cancel()
        preload = scope.launch { runCatching { first(); q.prefetchTransfers(trips(), now()) } }
    }

    /** Dienst beendet (Fahrt vorbei): Simulation und Trockenlauf zurücksetzen, außer der Simulator hält sie fest. */
    fun stopped() {
        simulated = null
        if (simulationPinned) {
            if (_state.value != null) _state.value = null
            return
        }
        dryRun = false
        simDirect = false
        simulatedTimetable = null
        clock = { Clock.System.now() }
        timeScale = 1.0
        if (_state.value != null) _state.value = null
    }

    /**
     * Die Fahrt, bis sie endet. Vom Dienst aufgerufen; stellt eine unterbrochene Fahrt aus dem Fahrtenbuch wieder her
     *. [onState] aktualisiert die Benachrichtigung, [remind] lässt sie einmal klingeln.
     */
    suspend fun run(scope: CoroutineScope, onState: (JourneyState) -> Unit, remind: (Boolean) -> Unit) {
        val header = journal.header() ?: return
        val started = Instant.fromEpochMilliseconds(header.started)
        setup = header.setup
        // Echter Fahrplan: über den gemeinsamen Zwischenspeicher mit Budget. Der Simulator-Fahrplan vom PC nicht, der
        // ist ohnehin lokal und soll jede Frage sehen.
        val timetableSource = simulatedTimetable ?: shared
        val memory = CachingTimetable.Memory()
        val cached = CachingTimetable(timetableSource, memory).also { cache = it }
        val background = if (timetableSource === shared) CachingTimetable(shared.background, memory) else null
        quiet = background ?: cached
        // Gelesen beim Start der Fahrt (und nach einem Neustart neu): Wer mitten in der Fahrt umschaltet, bekommt es ab da.
        val modelDecides = settings.autopilotModel.first()
        val params = modelParams()
        val pilot = Autopilot.restore(cached, started, header.planned, header.destination, journal.read(), modelDecides, params, background)
        Trace.event("model.mode", "decides" to modelDecides, "params" to params.source)
        val plan = MutableStateFlow(Sampling.forState(pilot.state, now()))
        val source = simulated ?: if (simDirect) SimFeedSource(simFixes, plan) else SystemLocationSource(context, plan, timeScaleFlow)
        Trace.event("location.source", "kind" to source::class.simpleName)
        publish(pilot.state, onState)

        val ticks: Flow<AutopilotInput> = flow {
            while (true) {
                // Im Zeitraffer öfter ticken, damit 10 Sekunden Fahrplanzeit 10 Sekunden bleiben und nicht fünf Minuten.
                delay((10_000 / timeScale).toLong().coerceAtLeast(250))
                emit(AutopilotInput.Tick(now()))
            }
        }
        // Halte zählen ohne GPS: echter Sensor, in der Simulation die Bewegung vom PC.
        val counter = StopCounter()
        val motion = if (dryRun && !BuildConfig.TRIAL) simulatedMotion else SensorMotionSource(context) { now() }.samples()
        val steps = StepSense()
        val shakes = ShakeWindows()
        val sensorStops: Flow<AutopilotInput> = motion.transform { sample ->
            shakes.onSample(sample)?.let { emit(it) }
            if (steps.onSample(sample)) emit(AutopilotInput.Steps(sample.time))
            counter.onSample(sample)?.let { (from, to) ->
                Trace.event("motion.stop", "from" to from.toString(), "to" to to.toString())
                emit(AutopilotInput.VehicleStop(to, from))
            }
        }
        // Bordportal: Der ICE sagt, welcher er ist und wo er fährt. Seine Position nur, wenn das eigene GPS schweigt.
        var lastOwnFix: Instant? = null
        val portalInputs: Flow<AutopilotInput> = flow {
            while (true) {
                delay((20_000 / timeScale).toLong().coerceAtLeast(500))
                val st = portal.status() ?: continue
                val s = pilot.state
                if (s !is JourneyState.WhichTrain && s !is JourneyState.OnTrain && s !is JourneyState.WhichExit) continue
                val t = now()
                if (lastOwnFix?.let { t - it < 30.seconds } != true) {
                    Trace.event("portal.position", "lat" to st.at.lat, "lon" to st.at.lon, "speed" to st.speedKmh)
                    emit(AutopilotInput.Position(Fix(st.at, t, 30f, st.speedKmh?.let { (it / 3.6).toFloat() })))
                }
                val trip = portal.trip() ?: continue
                Trace.event("portal.train", "line" to trip.line, "stops" to trip.stops.size)
                emit(AutopilotInput.TrainSays(t, trip.trainType, trip.number))
            }
        }
        // Mitfahrer per Bluetooth (Teil B): nur eingeschaltet und mit Rechten. Auch im Trockenlauf, für den Test mit zwei Handys.
        val ble = BleCoRiders(context) { now() }.takeIf { !BuildConfig.TRIAL && settings.coRiders.first() && it.available() }
        Trace.event("ble.mode", "on" to (ble != null))
        val coRiders = CoRiders()
        val peerInputs: Flow<AutopilotInput> = ble?.adverts()?.mapNotNull { ad ->
            val riding = pilot.model.belief().riding >= 0.5
            coRiders.onAdvert(ad, riding)?.also { Trace.event("ble.coRider", "confidence" to it.confidence) }
        } ?: emptyFlow()
        val own = source.fixes().map { lastOwnFix = it.time; AutopilotInput.Position(it) }
        try {
            merge(own, ticks, inputs.receiveAsFlow(), sensorStops, portalInputs, peerInputs)
                .takeWhile { pilot.state !is JourneyState.Finished }
                .collect { input ->
                    journal.append(input)
                    if (input is AutopilotInput.Position && input.fix.accuracyM <= 100f) _position.value = input.fix
                    if (input is AutopilotInput.Position) sync.value = sync.value.copy(processed = input.fix.time)
                    val effects = pilot.handle(input)
                    // Senden, worin wir sitzen, aber erst ab 90 %: Unsicheres hilft keinem Mitfahrer.
                    ble?.let { b ->
                        val lead = pilot.model.leadingTag(input.time)?.takeIf { it.second >= 0.9 && pilot.model.belief().riding >= 0.9 }
                        b.advertise(lead?.first, lead?.second ?: 0.0)
                    }
                    val next = Sampling.forState(pilot.state, input.time)
                    if (next != plan.value) Trace.event("sampling", "interval" to next.interval.inWholeSeconds, "precise" to next.highAccuracy)
                    plan.value = next
                    publish(pilot.state, onState)
                    for (effect in effects) perform(effect, scope, remind)
                }
        } finally {
            // Fahrt vorbei (oder abgebrochen): nicht weiter in den Wagen funken.
            ble?.stop()
        }
    }

    private fun publish(state: JourneyState, onState: (JourneyState) -> Unit) {
        _state.value = if (state is JourneyState.Finished) null else state
        if (state is JourneyState.Finished) {
            _lastJourney.value = state
            lastWasDry = pretend
            _checkInFailed.value = null
            _events.tryEmit(AutopilotEvent.Finished(state.legs, state.reason))
        }
        onState(state)
    }

    /**
     * Wirkungen bei Träwelling nacheinander: Beim Umsteigen muss erst das Ziel der vorigen Fahrt stimmen, dann darf
     * der nächste Check-in kommen. Gleichzeitig abgeschickt überschnitten sie sich, und erzwungen gibt es 1 Punkt.
     */
    private val serial = kotlinx.coroutines.sync.Mutex()

    /** Im Trockenlauf die Gegenstelle: Status-IDs und Punkte wie bei Träwelling, nur ohne Träwelling. */
    private val pseudo = PseudoTraewelling()

    /** Die Testversion geht denselben Weg wie echte Check-ins; ihr Träwelling steht auf dem Handy (SimulationGuard.local). */
    private val pretend get() = dryRun && !BuildConfig.TRIAL

    private fun perform(effect: AutopilotEffect, scope: CoroutineScope, remind: (Boolean) -> Unit) {
        when (effect) {
            is AutopilotEffect.CheckIn -> {
                // Jetzt steht die Linie fest: ihre nächsten Umstiege vorladen, der Tunnel kommt vielleicht erst noch.
                preloadTransfers(scope, { listOf(effect.trip) })
                // Sofort anstellen (UNDISPATCHED): Zwei Check-ins auf einmal müssen in der Reihenfolge der Fahrt hinausgehen.
                scope.launch(start = CoroutineStart.UNDISPATCHED) { serial.withLock {
                    sync.value = sync.value.copy(sendingCheckIn = true)
                    try { checkInNow(effect) } finally { sync.value = sync.value.copy(sendingCheckIn = false) }
                } }
            }
            is AutopilotEffect.SetDestination -> scope.launch(start = CoroutineStart.UNDISPATCHED) { serial.withLock {
                if (pretend || effect.statusId < 0 || _state.value == null && lastWasDry) {
                    val r = pseudo.updateDestination(effect.statusId, effect.stop, now())
                    if (r != null) _points.value += effect.statusId to r.points
                    Trace.event("net.setDestination", "pseudo" to true, "ok" to (r != null), "status" to effect.statusId,
                        "points" to r?.points, "reason" to r?.reason, "km" to r?.distanceKm, "to" to effect.stop.name)
                    return@withLock
                }
                if (checkin.isRemoved(effect.statusId)) {
                    // Der Nutzer hat den Check-in inzwischen selbst gelöscht: nichts mehr nachzutragen.
                    Trace.event("net.setDestination", "skipped" to "removed", "status" to effect.statusId)
                    return@withLock
                }
                val arrival = effect.stop.arrivalPlanned ?: effect.stop.departurePlanned ?: return@withLock
                runCatching {
                    // Neues Ziel: Halt-Nummer aus dem Träwelling-Verlauf derselben Fahrt (meist schon vom Check-in da).
                    val leg = _state.value?.legs?.firstOrNull { it.statusId == effect.statusId }
                        ?: (_state.value as? JourneyState.OnTrain)?.leg?.takeIf { it.statusId == effect.statusId }
                        // Nach dem Ende im Fazit berichtigt.
                        ?: _lastJourney.value?.legs?.firstOrNull { it.statusId == effect.statusId }
                        ?: error("no leg for status ${effect.statusId}")
                    val (_, t) = trwlTrip(leg.trip)
                    val bi = trwlStop(t, leg.trip.stops[leg.trip.boardIndex], boarding = true) ?: -1
                    val di = trwlStop(t, effect.stop, boarding = false, after = bi) ?: error("destination ${effect.stop.name} not on the Träwelling trip")
                    checkin.updateDestination(effect.statusId, t.stopovers[di].station.id, arrival.toString())
                }
                    .onSuccess { _exitFailed.value -= effect.statusId; _points.value += effect.statusId to it.checkin.points; Trace.event("net.setDestination", "ok" to true, "status" to effect.statusId, "to" to effect.stop.name) }
                    .onFailure {
                        Trace.event("net.setDestination", "ok" to false, "error" to it.javaClass.simpleName)
                        _exitFailed.value += effect.statusId to effect.stop
                        fail("destination", it)
                    }
            } }
            is AutopilotEffect.OpenBoard -> _events.tryEmit(AutopilotEvent.OpenBoard(effect.station.id, effect.station.name)).also {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW).setClassName(context, "io.github.axon05.gleisbuch.app.MainActivity")
                        .setAction(ACTION_BOARD)
                        .putExtra(EXTRA_STATION, effect.station.id)
                        .putExtra(EXTRA_NAME, effect.station.name)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                )
            }
            is AutopilotEffect.Remind -> remind(effect.final)
            is AutopilotEffect.DeleteStatus -> scope.launch(start = CoroutineStart.UNDISPATCHED) { serial.withLock {
                if (pretend || effect.statusId < 0) {
                    Trace.event("net.deleteStatus", "pseudo" to true, "ok" to pseudo.delete(effect.statusId), "status" to effect.statusId)
                    return@withLock
                }
                runCatching { checkin.deleteStatus(effect.statusId) }
                    .onSuccess { Trace.event("net.deleteStatus", "ok" to true, "status" to effect.statusId) }
                    .onFailure {
                        Trace.event("net.deleteStatus", "ok" to false, "error" to it.javaClass.simpleName)
                        fail("delete", it)
                    }
            } }
            AutopilotEffect.DeleteTrack -> journal.delete()
            is AutopilotEffect.RefreshTrip -> cache?.let { c -> scope.launch {
                val stops = c.refresh(effect.trip) ?: return@launch
                Trace.event("trip.refresh", "line" to effect.trip.departure.line, "changed" to (effect.trip.withTimes(stops) != effect.trip))
                send(AutopilotInput.TripTimes(now(), effect.trip.departure.id, stops))
            } }
            is AutopilotEffect.Prefetch -> cache?.let { c ->
                preloadTransfers(scope, { c.known(effect.station, effect.at) }) { c.prefetch(effect.station, effect.at) }
            }
        }
    }

    /** Ein Check-in, echt oder im Trockenlauf. [AutopilotEffect.CheckIn] ruft das unter [serial] auf. */
    private suspend fun checkInNow(effect: AutopilotEffect.CheckIn) {
                val trip = effect.trip
                _checkInFailed.value = null
                if (pretend) {
                    if (simulatedFailures > 0) {
                        simulatedFailures--
                        Trace.event("net.checkIn", "pseudo" to true, "ok" to false)
                        _checkInProblem.value = simulatedProblem
                        _checkInFailed.value = effect
                        return
                    }
                    // Auch im Probelauf abgleichen: Genau dieser Schritt soll im Simulator geprüft werden.
                    if (verifyTrwl) runCatching {
                        val (_, t) = trwlTrip(trip)
                        val bi = trwlStop(t, trip.stops[trip.boardIndex], boarding = true)
                        trwlStop(t, effect.destination, boarding = false, after = bi ?: -1)
                    }.onFailure { Trace.event("trwl.match.error", "message" to it.message) }
                    val r = pseudo.checkIn(trip, effect.destination, now())
                    _points.value += r.statusId to r.points
                    Trace.event("net.checkIn", "pseudo" to true, "ok" to true, "status" to r.statusId, "points" to r.points,
                        "reason" to r.reason, "factor" to r.factor, "base" to r.base, "km" to r.distanceKm,
                        "line" to trip.departure.line, "to" to effect.destination.name,
                        "business" to setup.business, "friends" to setup.friends.size, "event" to (setup.choice != null))
                    Log.i("Autopilot", "dry run: pseudo check-in ${trip.departure.line} to ${effect.destination.name}, ${r.points} points")
                    send(AutopilotInput.CheckedIn(now(), trip.departure.id, r.statusId))
                    return
                }
                val board = trip.stops[trip.boardIndex]
                runCatching {
                    // Der einzige Lesezugriff auf Träwelling: der Fahrtverlauf, um seine Halt-Nummern zu finden.
                    val (trwlId, t) = trwlTrip(trip)
                    val bi = trwlStop(t, board, boarding = true) ?: error("boarding stop ${board.name} not on the Träwelling trip")
                    val di = trwlStop(t, effect.destination, boarding = false, after = bi)
                        ?: error("destination ${effect.destination.name} not on the Träwelling trip")
                    checkInWithFriends(
                        TrwlCheckinRequest(
                            tripId = trwlId,
                            lineName = t.lineName.ifEmpty { trip.departure.line },
                            start = t.stopovers[bi].station.id,
                            destination = t.stopovers[di].station.id,
                            departure = (board.departurePlanned ?: board.arrivalPlanned)!!.toString(),
                            arrival = (effect.destination.arrivalPlanned ?: effect.destination.departurePlanned)!!.toString(),
                            business = setup.business,
                            // Der Standard des Träwelling-Kontos, wie beim Einchecken von Hand; unbekannt heißt privat.
                            visibility = defaults.visibility(),
                            eventId = setup.event?.key,
                            with = setup.friends.ifEmpty { null },
                        ),
                    )
                }.onSuccess {
                    Trace.event("net.checkIn", "ok" to true, "status" to it.status.id, "points" to it.points?.points,
                        "reason" to it.points?.calculation?.reason, "line" to trip.departure.line, "to" to effect.destination.name)
                    send(AutopilotInput.CheckedIn(now(), trip.departure.id, it.status.id))
                    _points.value += it.status.id to (it.points?.points ?: it.status.checkin.points)
                    tagCheckIn(it.status)
                }.onFailure {
                    Trace.event("net.checkIn", "ok" to false, "error" to it.javaClass.simpleName,
                        "code" to (it as? io.github.axon05.gleisbuch.app.data.TraewellingException)?.status,
                        "conflicts" to (it as? io.github.axon05.gleisbuch.app.data.CheckinConflictException)?.conflicts?.map { c -> c.id })
                    _checkInProblem.value = CheckInProblem.of(it)
                    _checkInFailed.value = effect
                    fail("check-in", it)
                }
    }

    /**
     * Einchecken, notfalls ohne die Freunde, die es nicht (mehr) erlauben: Träwelling lehnt sonst den ganzen
     * Check-in ab, und dann säße man selbst ohne da.
     */
    private suspend fun checkInWithFriends(request: TrwlCheckinRequest) = try {
        checkin.checkin(request)
    } catch (e: io.github.axon05.gleisbuch.app.data.FriendsNotAllowedException) {
        Trace.event("net.checkIn.friends", "refused" to e.users.size)
        setup = setup.copy(friends = setup.friends - e.users.toSet())
        checkin.checkin(request.copy(with = request.with?.minus(e.users.toSet())?.ifEmpty { null }))
    }

    /** Das selbst eingetippte Event als Tag. Beiwerk: Scheitert es, bleibt der Check-in trotzdem gültig. */
    private suspend fun tagCheckIn(status: io.github.axon05.gleisbuch.shared.TrwlStatus) {
        val event = setup.openEvent ?: return
        runCatching { checkin.addTag(status, GleisbuchTags.EVENT, event) }
            .onSuccess { Trace.event("net.tag", "ok" to true, "key" to GleisbuchTags.EVENT) }
            .onFailure { Trace.event("net.tag", "ok" to false, "key" to GleisbuchTags.EVENT, "error" to it.javaClass.simpleName) }
    }

    private fun fail(what: String, e: Throwable) {
        // Nie Token oder Sitzung ins Log: nur was schiefging, nicht womit.
        Log.w("Autopilot", "$what failed: ${e.javaClass.simpleName}")
        _events.tryEmit(AutopilotEvent.Failed(e.message ?: what))
    }

    companion object {
        const val ACTION_BOARD = "app.gleisbuch.AUTOPILOT_BOARD"
        const val ACTION_OPEN = "app.gleisbuch.AUTOPILOT_OPEN"
        const val ACTION_FINISHED = "app.gleisbuch.AUTOPILOT_FINISHED"
        const val EXTRA_STATION = "station"
        const val EXTRA_NAME = "name"
    }
}
