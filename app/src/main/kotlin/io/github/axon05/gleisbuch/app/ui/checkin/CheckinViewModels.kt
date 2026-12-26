package io.github.axon05.gleisbuch.app.ui.checkin

import io.github.axon05.gleisbuch.app.data.AccountSettings
import io.github.axon05.gleisbuch.app.data.CheckinDefaults
import io.github.axon05.gleisbuch.app.data.coarse
import io.github.axon05.gleisbuch.shared.TrwlTagSuggestion
import io.github.axon05.gleisbuch.app.data.DebugLog
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.axon05.gleisbuch.app.data.CheckinConflictException
import io.github.axon05.gleisbuch.app.data.CheckinRepository
import io.github.axon05.gleisbuch.app.data.EventChoice
import io.github.axon05.gleisbuch.app.data.FriendsNotAllowedException
import io.github.axon05.gleisbuch.app.data.GleisbuchTags
import io.github.axon05.gleisbuch.app.data.TraewellingException
import io.github.axon05.gleisbuch.app.ui.posts.parseTime
import io.github.axon05.gleisbuch.shared.TrwlEvent
import io.github.axon05.gleisbuch.shared.TrwlLightUser
import java.time.ZoneId
import kotlin.time.toJavaInstant
import io.github.axon05.gleisbuch.app.data.currentLocation
import io.github.axon05.gleisbuch.shared.TrwlCheckinResult
import io.github.axon05.gleisbuch.shared.TrwlDeparture
import io.github.axon05.gleisbuch.shared.TrwlDepartures
import io.github.axon05.gleisbuch.shared.TrwlStation
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.TrwlStopover
import io.github.axon05.gleisbuch.shared.TrwlTrip
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Laden, Fehler oder fertig, für alles, was von Träwelling kommt. */
sealed interface Loadable<out T> {
    data object Loading : Loadable<Nothing>
    /** [status] wie bei [TraewellingException]: 0 kein Netz, 429 zu viele Anfragen, sonst HTTP. */
    data class Failed(val status: Int) : Loadable<Nothing>
    data class Ready<T>(val value: T) : Loadable<T>
}

internal fun Throwable.status(): Int = (this as? TraewellingException)?.status ?: -1

data class StationPickerState(
    val query: String = "",
    val results: List<TrwlStation> = emptyList(),
    val searching: Boolean = false,
    val history: List<TrwlStation> = emptyList(),
    /** Haltestellen um den Standort, nächste zuerst, alle Verkehrsmittel. */
    val nearby: List<NearbyStop> = emptyList(),
    val locating: Boolean = false,
    /** true: Standort gesucht, aber keine Station gefunden (oder keine Erlaubnis). */
    val nearbyMissing: Boolean = false,
    val failed: Boolean = false,
    /** Die nächsten Abfahrten an der nächsten Haltestelle. */
    val board: Loadable<List<TrwlDeparture>> = Loadable.Loading,
)

/** Schritt 1: Bahnhof finden, per Suche (Name oder RL100), Standort oder zuletzt benutzt. */
@HiltViewModel
class StationPickerViewModel @Inject constructor(
    private val repository: CheckinRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val _state = MutableStateFlow(StationPickerState())
    val state: StateFlow<StationPickerState> = _state.asStateFlow()
    private val queries = MutableStateFlow("")

    init {
        viewModelScope.launch {
            runCatching { repository.history() }.onSuccess { h -> _state.update { it.copy(history = h.take(8)) } }
        }
        viewModelScope.launch {
            // 300 ms Ruhe abwarten: Wer "Koblenz" tippt, braucht nicht sieben Suchen.
            @OptIn(FlowPreview::class)
            queries.debounce(300).distinctUntilChanged().collect { q ->
                if (q.trim().length < 2) {
                    _state.update { it.copy(results = emptyList(), searching = false, failed = false) }
                    return@collect
                }
                _state.update { it.copy(searching = true) }
                runCatching { repository.search(q) }
                    .onSuccess { r -> _state.update { it.copy(results = r, searching = false, failed = false) } }
                    .onFailure { _state.update { it.copy(searching = false, failed = true) } }
            }
        }
    }

    fun onQuery(query: String) {
        _state.update { it.copy(query = query) }
        queries.value = query
    }

    /** Nach der Standort-Erlaubnis aufgerufen; ohne Erlaubnis gibt es einfach keinen Treffer. */
    fun locate() {
        if (_state.value.locating) return
        _state.update { it.copy(locating = true, nearbyMissing = false) }
        viewModelScope.launch {
            val here = context.currentLocation()
            val stops = here?.let { findStops(it.latitude, it.longitude) }.orEmpty()
            _state.update { it.copy(locating = false, nearby = stops, nearbyMissing = stops.isEmpty(), board = Loadable.Loading) }
            stops.firstOrNull()?.let { watchBoard(it.station.id) }
        }
    }

    private var boardJob: Job? = null

    /** Hält die Tafel der nächsten Haltestelle frisch, einmal je Minute. Scheitert eine Runde, bleibt die alte stehen. */
    private fun watchBoard(stationId: Long) {
        boardJob?.cancel()
        boardJob = viewModelScope.launch {
            while (isActive) {
                runCatching { repository.departures(stationId, null, null) }
                    .onSuccess { b -> _state.update { it.copy(board = Loadable.Ready(b.data)) } }
                    .onFailure { e -> _state.update { if (it.board is Loadable.Ready) it else it.copy(board = Loadable.Failed(e.status())) } }
                delay(1.minutes)
            }
        }
    }

    /**
     * Erst 600 m, dann 1,5 km: In der Stadt reicht ein Block, auf dem Land wartet der Bus weiter weg.
     * Der nächste Bahnhof aus Träwellings eigener Suche kommt dazu, falls er im Kasten fehlt.
     */
    private suspend fun findStops(lat: Double, lon: Double): List<NearbyStop> {
        var stops = runCatching { nearbyStops(repository.stopsNearMe(lat, lon, 600), lat, lon) }.getOrDefault(emptyList())
        if (stops.size < 3) {
            stops = runCatching { nearbyStops(repository.stopsNearMe(lat, lon, 1500), lat, lon) }.getOrDefault(stops)
        }
        val station = runCatching { repository.nearby(coarse(lat), coarse(lon)) }.getOrNull()
        if (station != null && stops.none { it.station.id == station.id }) {
            stops = nearbyStops(stops.map { it.station } + station, lat, lon)
        }
        return stops
    }
}

/** Verkehrsmittel-Filter, wie Träwelling sie kennt. */
val TRAVEL_TYPES = listOf("express", "regional", "suburban", "subway", "tram", "bus", "ferry")

data class DeparturesState(
    val board: Loadable<TrwlDepartures> = Loadable.Loading,
    /** null = jetzt. */
    val time: Instant? = null,
    val travelType: String? = null,
    val refreshing: Boolean = false,
)

/** Schritt 2: Abfahrtstafel einer Station, mit Zeit und Verkehrsmittel-Filter. */
@HiltViewModel(assistedFactory = DeparturesViewModel.Factory::class)
class DeparturesViewModel @AssistedInject constructor(
    @Assisted private val stationId: Long,
    private val repository: CheckinRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(stationId: Long): DeparturesViewModel
    }

    private val _state = MutableStateFlow(DeparturesState())
    val state: StateFlow<DeparturesState> = _state.asStateFlow()
    private var job: Job? = null

    init {
        load()
        // Jede Minute frisch, solange "jetzt" gilt: Verspätungen wachsen leider auch, wenn keiner hinsieht.
        viewModelScope.launch {
            while (isActive) {
                delay(1.minutes)
                if (_state.value.time == null) load(quiet = true)
            }
        }
    }

    fun setTime(time: Instant?) {
        _state.update { it.copy(time = time) }
        load()
    }

    /** Um [minutes] Minuten verschieben, ausgehend von der angezeigten Zeit. */
    fun shift(minutes: Int) = setTime((_state.value.time ?: Clock.System.now()) + minutes.minutes)

    fun setTravelType(type: String?) {
        _state.update { it.copy(travelType = type) }
        load()
    }

    fun refresh() = load(quiet = true, pull = true)

    private fun load(quiet: Boolean = false, pull: Boolean = false) {
        job?.cancel()
        val s = _state.value
        if (!quiet) _state.update { it.copy(board = Loadable.Loading) }
        if (pull) _state.update { it.copy(refreshing = true) }
        job = viewModelScope.launch {
            runCatching { repository.departures(stationId, s.time, s.travelType) }
                .onSuccess { b -> _state.update { it.copy(board = Loadable.Ready(b), refreshing = false) } }
                .onFailure { e ->
                    // Leise Aktualisierung darf scheitern, ohne die Tafel wegzuwerfen.
                    _state.update {
                        if (quiet && it.board is Loadable.Ready) it.copy(refreshing = false)
                        else it.copy(board = Loadable.Failed(e.status()), refreshing = false)
                    }
                }
        }
    }
}

data class TripState(
    val trip: Loadable<TrwlTrip> = Loadable.Loading,
    val boarding: TrwlStopover? = null,
    val exits: List<TrwlStopover> = emptyList(),
    val exit: TrwlStopover? = null,
    val draft: CheckinDraft = CheckinDraft(),
    val sending: Boolean = false,
    val conflicts: List<TrwlStatus> = emptyList(),
    /** Fehler beim Einchecken: HTTP-Status oder 0 ohne Netz. */
    val error: Int? = null,
    val errorMessage: String? = null,
    val result: TrwlCheckinResult? = null,
    /** Wen man mitnehmen darf; null, solange unbekannt. */
    val friends: List<TrwlLightUser>? = null,
    /** Namen derer, die Träwelling gerade abgelehnt hat. */
    val refused: List<String> = emptyList(),
    val events: Loadable<List<TrwlEvent>> = Loadable.Loading,
    /** Eingecheckt, aber das eigene Event ließ sich nicht anhängen. */
    val eventFailed: Boolean = false,
    /** Eingecheckt, aber diese Tags (Schlüssel) fehlen. */
    val tagsFailed: List<String> = emptyList(),
    /** Hat das Konto Mastodon verbunden? Nur dann gibt es den Schalter dafür. */
    val mastodon: Boolean = false,
    val tagSuggestions: List<TrwlTagSuggestion> = emptyList(),
)

/** Schritt 3 bis 5: Fahrt, Ausstieg wählen, Formular, Einchecken, Ergebnis. */
@HiltViewModel(assistedFactory = TripViewModel.Factory::class)
class TripViewModel @AssistedInject constructor(
    @Assisted("trip") private val tripId: String,
    @Assisted("line") private val lineName: String,
    @Assisted private val stationId: Long,
    @Assisted("departure") private val plannedDeparture: String?,
    @Assisted("exit") private val exitStationId: Long?,
    private val repository: CheckinRepository,
    private val defaults: CheckinDefaults,
    private val account: AccountSettings,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(
            @Assisted("trip") tripId: String,
            @Assisted("line") lineName: String,
            stationId: Long,
            @Assisted("departure") plannedDeparture: String?,
            @Assisted("exit") exitStationId: Long?,
        ): TripViewModel
    }

    private val _state = MutableStateFlow(TripState())
    val state: StateFlow<TripState> = _state.asStateFlow()

    init {
        load()
        viewModelScope.launch {
            runCatching { repository.friends() }.onSuccess { f -> _state.update { it.copy(friends = f) } }
        }
        viewModelScope.launch {
            val purpose = defaults.purpose()
            val toot = defaults.toot()
            _state.update { it.copy(draft = it.draft.copy(business = purpose, toot = toot)) }
            val visibility = defaults.visibility()
            // Wer schon selbst gewählt hat, behält seine Wahl.
            _state.update {
                it.copy(draft = it.draft.copy(visibility = it.draft.visibility ?: visibility), mastodon = account.state.value.saved?.mastodon != null)
            }
        }
        viewModelScope.launch {
            runCatching { repository.tagSuggestions() }.onSuccess { t -> _state.update { it.copy(tagSuggestions = t) } }
        }
    }

    /** Events am Ankunftstag, die am Ziel zuerst. */
    private fun loadEvents(exit: TrwlStopover) {
        val arrival = parseTime(exit.arrivalPlanned ?: exit.departurePlanned) ?: return
        val day = arrival.toJavaInstant().atZone(ZoneId.systemDefault()).toLocalDate()
        viewModelScope.launch {
            val loaded = runCatching { repository.events(day) }
                .fold({ Loadable.Ready(eventsNearFirst(it, exit.station)) }, { Loadable.Failed(it.status()) })
            _state.update { if (it.exit == exit) it.copy(events = loaded) else it }
        }
    }

    fun load() {
        _state.update { it.copy(trip = Loadable.Loading) }
        viewModelScope.launch {
            runCatching { repository.trip(tripId, lineName) }
                .onSuccess { trip ->
                    val tags = defaults.tags(trip.category)
                    val index = boardingIndex(trip.stopovers, stationId, plannedDeparture)
                    val exits = exits(trip.stopovers, index)
                    // Vorgewählter Ausstieg: der erste passende Halt nach dem Einstieg. Fehlt er, wählt man selbst.
                    val preset = exitStationId?.let { id -> exits.firstOrNull { it.station.id == id } }
                    _state.update {
                        it.copy(trip = Loadable.Ready(trip), boarding = trip.stopovers.getOrNull(index), exits = exits, exit = it.exit ?: preset, draft = it.draft.copy(tags = tags + it.draft.tags))
                    }
                    _state.value.exit?.let(::loadEvents)
                }
                .onFailure { e -> _state.update { it.copy(trip = Loadable.Failed(e.status())) } }
        }
    }

    fun pickExit(stop: TrwlStopover?) {
        DebugLog.d("checkin", if (stop == null) "exit cleared" else "exit picked: ${stop.station.name} (${stop.station.id}) arr=${stop.arrivalPlanned}")
        _state.update { it.copy(exit = stop, error = null, errorMessage = null, refused = emptyList(), conflicts = emptyList(), events = Loadable.Loading) }
        stop?.let(::loadEvents)
    }

    fun editDraft(change: (CheckinDraft) -> CheckinDraft) = _state.update { it.copy(draft = change(it.draft)) }

    /** Einchecken. Zweimal tippen schickt trotzdem nur einmal. [force] nur nach ausdrücklicher Bestätigung. */
    fun checkin(force: Boolean = false) {
        val s = _state.value
        val trip = (s.trip as? Loadable.Ready)?.value ?: return
        val boarding = s.boarding ?: return
        val exit = s.exit ?: return
        if (s.sending || s.result != null) {
            DebugLog.d("checkin", "ignored tap: sending=${s.sending} result=${s.result != null}")
            return
        }
        _state.update { it.copy(sending = true, error = null, errorMessage = null, refused = emptyList()) }
        viewModelScope.launch {
            // Getippt, bevor der Standard da war: kurz warten statt raten.
            val draft = if (s.draft.visibility != null) s.draft else s.draft.copy(visibility = defaults.visibility())
            runCatching { repository.checkin(checkinRequest(trip, boarding, exit, draft, force)) }
                .onSuccess { r ->
                    // Ein eigenes Event kennt Träwelling nicht, es kommt als Tag hinterher.
                    val own = (s.draft.event as? EventChoice.Open)?.name
                    val failed = repository.addTags(r.status, draft.tags + listOfNotNull(own?.let { GleisbuchTags.EVENT to it }))
                    _state.update {
                        it.copy(sending = false, result = r, conflicts = emptyList(), eventFailed = GleisbuchTags.EVENT in failed, tagsFailed = failed - GleisbuchTags.EVENT)
                    }
                }
                .onFailure { e ->
                    DebugLog.w("checkin", "failed (force=$force)", e)
                    _state.update {
                        when (e) {
                            // Abgelehnte gleich abwählen: Der nächste Tipp auf Einchecken klappt dann.
                            is FriendsNotAllowedException -> it.copy(
                                sending = false, error = 403,
                                refused = e.users.map { id -> it.friends?.firstOrNull { f -> f.id == id }?.displayName ?: "#$id" },
                                draft = it.draft.copy(friends = it.draft.friends - e.users.toSet()),
                            )
                            is CheckinConflictException -> it.copy(sending = false, conflicts = e.conflicts.ifEmpty { listOf() }, error = 409)
                            else -> it.copy(sending = false, error = e.status(), errorMessage = (e as? TraewellingException)?.message)
                        }
                    }
                }
        }
    }

    fun dismissConflict() = _state.update { it.copy(conflicts = emptyList(), error = null) }
}
