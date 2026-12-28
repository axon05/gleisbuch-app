package io.github.axon05.gleisbuch.app.ui.autopilot

import android.content.Context
import android.location.LocationManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.axon05.gleisbuch.app.autopilot.Geo
import io.github.axon05.gleisbuch.app.autopilot.LatLon
import io.github.axon05.gleisbuch.app.autopilot.NetworkPlan
import io.github.axon05.gleisbuch.app.autopilot.NetworkPlanRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import io.github.axon05.gleisbuch.app.autopilot.JourneySetup
import io.github.axon05.gleisbuch.app.data.CheckinRepository
import io.github.axon05.gleisbuch.app.data.SettingsRepository
import io.github.axon05.gleisbuch.app.ui.checkin.Loadable
import io.github.axon05.gleisbuch.shared.TrwlEvent
import io.github.axon05.gleisbuch.shared.TrwlLightUser
import java.time.LocalDate
import io.github.axon05.gleisbuch.app.autopilot.AutopilotController
import io.github.axon05.gleisbuch.app.autopilot.AutopilotInput
import io.github.axon05.gleisbuch.app.autopilot.JourneyState
import io.github.axon05.gleisbuch.app.data.DebugLog
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlin.time.Instant
import javax.inject.Inject

/**
 * Der Autopilot-Tab: reicht nur durch, was der [AutopilotController] weiß, und schickt Tipps zurück.
 * Denken tut der Autopilot selbst; dieser Bildschirm ist sein Gesicht.
 */
@HiltViewModel
class AutopilotViewModel @Inject constructor(
    private val controller: AutopilotController,
    private val plans: NetworkPlanRepository,
    @param:ApplicationContext private val context: Context,
    sessions: io.github.axon05.gleisbuch.app.data.SessionStore,
    private val checkins: CheckinRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    /** Dein Träwelling-Profilbild für den Marker auf der Karte; null ohne Bild (dann der grüne Punkt). */
    val avatar: StateFlow<String?> = sessions.session.map { it?.user?.face }
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, null)

    val state: StateFlow<JourneyState?> = controller.state
    val lastJourney: StateFlow<JourneyState.Finished?> = controller.lastJourney
    val points: StateFlow<Map<Long, Int>> = controller.points

    val checkInFailed = controller.checkInFailed
    val checkInProblem = controller.checkInProblem
    val exitFailed = controller.exitFailed
    fun retryCheckIn() = controller.retryCheckIn()
    fun retryExit(statusId: Long) = controller.retryExit(statusId)
    fun correctExit(departureId: String, stationId: Long) = controller.correctExit(departureId, stationId)

    /** Fazit weglegen, zurück zur Startseite. */
    fun dismissJourney() = controller.dismissLastJourney()

    /** Der echte Netzplan rund um dich, nur während einer Fahrt geladen; null, solange er lädt oder ohne Standort. */
    private val _plan = MutableStateFlow<NetworkPlan?>(null)
    val plan: StateFlow<NetworkPlan?> = _plan.asStateFlow()

    /* ---- Startgespräch ---- */

    private val _chat = MutableStateFlow(StartChatState())
    val chat: StateFlow<StartChatState> = _chat.asStateFlow()

    private val _friends = MutableStateFlow<List<TrwlLightUser>?>(null)
    val friends: StateFlow<List<TrwlLightUser>?> = _friends.asStateFlow()

    private val _events = MutableStateFlow<Loadable<List<TrwlEvent>>>(Loadable.Loading)
    val events: StateFlow<Loadable<List<TrwlEvent>>> = _events.asStateFlow()

    /** Angaben der letzten Fahrt, für den Chip "Wie letztes Mal". */
    val lastSetup: StateFlow<JourneySetup?> = settings.lastSetup.map { it?.stillValid(LocalDate.now()) }
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, null)

    fun openChat() {
        _chat.value = StartChatState(open = true, hasFriends = _friends.value?.isNotEmpty())
        viewModelScope.launch {
            // Ohne Netz keine Freunde: Dann entfällt die Frage, statt am Bahnsteig festzuhalten.
            val list = withTimeoutOrNull(6_000) { runCatching { checkins.friends() }.getOrNull() }
            _friends.value = list
            _chat.update { it.friendsKnown(!list.isNullOrEmpty()) }
        }
        viewModelScope.launch {
            _events.value = Loadable.Loading
            _events.value = runCatching { checkins.events(LocalDate.now()) }.fold({ Loadable.Ready(it) }, { Loadable.Failed(0) })
        }
    }

    fun chat(change: (StartChatState) -> StartChatState) = _chat.update { if (it.launching) it else change(it) }

    /** Eine Frage zurück; von der ersten aus zur Startseite. */
    fun chatBack() = _chat.update { if (it.launching) it else it.previous()?.let(it::back) ?: StartChatState() }

    init {
        // Erst wenn der Autopilot wirklich läuft, ist das Gespräch vorbei: Sonst blitzte dazwischen die Startseite auf.
        viewModelScope.launch {
            controller.state.collect { if (it != null && it !is JourneyState.Finished) _chat.value = StartChatState() }
        }
        viewModelScope.launch {
            // Kennt der Autopilot einen Bahnhof, ist das der beste Mittelpunkt: genau dort fährt man ab.
            // Nur während einer Fahrt: Ohne Autopilot zeigt der Tab den stilisierten Plan und ortet nichts.
            controller.state.collect { s ->
                if (s == null || s is JourneyState.Finished) return@collect
                val station = when (s) {
                    is JourneyState.Waiting -> s.station
                    is JourneyState.WhichTrain -> s.station
                    is JourneyState.Changing -> s.station
                    else -> null
                }
                if (station != null) planAround(station.center) else if (_plan.value == null) planHere()
            }
        }
        viewModelScope.launch {
            // Unterwegs mitwandern: Wer 3 km aus der Mitte heraus ist, bekommt das Netz rund um den neuen Ort.
            controller.position.collect { fix ->
                val s = controller.state.value
                if (fix == null || (s !is JourneyState.OnTrain && s !is JourneyState.WhichExit && s !is JourneyState.WhichTrain)) return@collect
                val current = _plan.value
                if (current == null || Geo.distanceM(current.center, fix.at) > 3_000) planAround(fix.at)
            }
        }
    }

    /** Letzte Ortung der Fahrt, für die Kamera der Karte. */
    val position = controller.position

    /** Plan für den letzten bekannten Standort, falls freigegeben. Keine neue Ortung: Der Tab soll nicht orten, nur zeigen. */
    @android.annotation.SuppressLint("MissingPermission") // LocationConsent.has prüft die Erlaubnis mit; das sieht Lint nicht.
    fun planHere() {
        // Simulation: Der echte Standort liegt woanders als die simulierte Fahrt, dort kennt ihr Fahrplan nichts.
        if (controller.simulatedTimetable != null) return
        if (!io.github.axon05.gleisbuch.app.data.LocationConsent.has(context, io.github.axon05.gleisbuch.app.data.LocationPurpose.Autopilot)) return
        val manager = context.getSystemService(LocationManager::class.java) ?: return
        val last = runCatching {
            manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time }
        }.getOrNull() ?: return
        planAround(LatLon(last.latitude, last.longitude))
    }

    private var loading: kotlinx.coroutines.Job? = null
    private var failedAt: Pair<LatLon, Long>? = null
    private var loadedAt = 0L

    private fun planAround(at: LatLon) {
        // Kaum bewegt: Der alte Plan passt noch. Und nie zwei Ladevorgänge zugleich, der Zug wartet ja auch nicht.
        val current = _plan.value
        if (current != null && Geo.distanceM(current.center, at) < 400) return
        if (loading?.isActive == true) return
        // Nach einem Fehlschlag eine Minute Ruhe: Sonst fragt jede Ortung erneut beim Server an, der gerade nicht kann.
        if (failedAt?.let { (where, time) -> android.os.SystemClock.elapsedRealtime() - time < 60_000 && Geo.distanceM(where, at) < 2_000 } == true) return
        // Höchstens alle 20 s neu laden: Im ICE (und im Zeitraffer erst recht) wären 3 km sonst ein Dauerauftrag.
        val sinceLast = android.os.SystemClock.elapsedRealtime() - loadedAt
        if (current != null && sinceLast < 20_000) return
        loadedAt = android.os.SystemClock.elapsedRealtime()
        loading = viewModelScope.launch {
            // In der Simulation derselbe Fahrplan und dieselbe Uhr wie der Autopilot, sonst das echte Träwelling.
            val plan = plans.around(at, controller.planTimetable, controller.now(), sim = controller.simulatedTimetable != null)?.takeIf { it.lines.isNotEmpty() }
            if (plan != null) _plan.value = plan else failedAt = at to android.os.SystemClock.elapsedRealtime()
        }
    }

    /** Uhr des Autopiloten: In der Simulation läuft sie im Zeitraffer, sonst ist es die echte. */
    fun now(): Instant = controller.now()

    fun start() {
        if (controller.running) return
        val setup = _chat.value.setup(_friends.value?.map { it.id }?.toSet())
        viewModelScope.launch { settings.setLastSetup(setup) }
        DebugLog.i("autopilot", "started from the tab")
        // Startet Android den Dienst nicht, bleibt das Gespräch offen und man kann es noch einmal versuchen.
        if (!controller.start(emptySet(), null, null, setup)) _chat.update { it.copy(launching = false) }
        planHere()
    }

    fun finish() {
        DebugLog.i("autopilot", "finished from the tab")
        controller.finish()
    }

    fun pick(departureId: String) = controller.send(AutopilotInput.PickTrain(now(), departureId))
    fun otherTrain() = controller.send(AutopilotInput.OtherTrain(now()))
    fun exitAt(stationId: Long?) = controller.send(AutopilotInput.ConfirmExit(now(), stationId))
    fun stillOnBoard() = controller.send(AutopilotInput.StillOnBoard(now()))

    fun wrongTrip(departureId: String) = controller.send(AutopilotInput.WrongTrip(now(), departureId))
}
