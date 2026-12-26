package io.github.axon05.gleisbuch.app.ui.ride

import io.github.axon05.gleisbuch.shared.TrwlDeparture
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Clock
import io.github.axon05.gleisbuch.app.ui.posts.RidePreview
import io.github.axon05.gleisbuch.app.ui.posts.parseTime
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.axon05.gleisbuch.app.data.RidePeople
import io.github.axon05.gleisbuch.app.data.RideRepository
import io.github.axon05.gleisbuch.app.data.SessionStore
import io.github.axon05.gleisbuch.app.data.SocialRepository
import io.github.axon05.gleisbuch.shared.TrwlUser
import io.github.axon05.gleisbuch.shared.TrwlEvent
import io.github.axon05.gleisbuch.app.data.CheckinRepository
import io.github.axon05.gleisbuch.app.data.EditDraft
import io.github.axon05.gleisbuch.app.data.StatusChange
import io.github.axon05.gleisbuch.app.data.TraewellingException
import io.github.axon05.gleisbuch.app.ui.checkin.Loadable
import io.github.axon05.gleisbuch.app.ui.checkin.eventsNearFirst
import java.time.ZoneId
import kotlin.time.toJavaInstant
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.TrwlStopover
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Was die Detailseite zeigt. Halte und Strecke kommen nach; ohne sie bleibt die Seite trotzdem brauchbar. */
data class RideDetailState(
    val status: TrwlStatus? = null,
    val failed: Boolean = false,
    val stopovers: List<TrwlStopover> = emptyList(),
    /** GeoJSON der Strecke, null = keine oder noch nicht da. */
    val route: String? = null,
    val people: RidePeople = RidePeople(),
    /** Konten mit Folgen-Status, nach Benutzername. Für Mitfahrende einzeln nachgeladen. */
    val users: Map<String, TrwlUser> = emptyMap(),
    /** Das eigene Konto bekommt keinen Folgen-Knopf; sich selbst folgt nicht mal die Bahn-Hotline. */
    val me: String? = null,
    /** Was am Ziel nach der Ankunft abfährt; null, solange es nicht geladen ist. Nur für die Live-Seite. */
    val connections: List<TrwlDeparture>? = null,
    /** Gelöscht, hier oder anderswo: Die Seite schließt sich. */
    val deleted: Boolean = false,
    val events: Loadable<List<TrwlEvent>> = Loadable.Loading,
    val saving: Boolean = false,
    /** Fehlertext vom letzten Speichern; leer = ohne Text von Träwelling. */
    val saveError: String? = null,
) {
    /** Noch unterwegs (bis 30 Minuten nach der Ankunft): Nur dann lohnt es, weiter nachzufragen. */
    val isActive: Boolean
        get() {
            val d = status?.checkin?.destination ?: return false
            val arrival = parseTime(d.arrivalReal ?: d.arrivalPlanned) ?: return false
            return arrival + 30.minutes > Clock.System.now()
        }

    val isOwn: Boolean get() = status != null && me != null && status.user.username.equals(me, ignoreCase = true)
}

@HiltViewModel(assistedFactory = RideDetailViewModel.Factory::class)
class RideDetailViewModel @AssistedInject constructor(
    @Assisted private val id: Long,
    private val rides: RideRepository,
    private val social: SocialRepository,
    private val sessions: SessionStore,
    private val checkins: CheckinRepository,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(id: Long): RideDetailViewModel
    }

    private val _state = MutableStateFlow(RideDetailState())
    val state: StateFlow<RideDetailState> = _state.asStateFlow()

    init {
        load()
        viewModelScope.launch {
            checkins.changes.collect { change ->
                if (change.id != id) return@collect
                _state.update {
                    when (change) {
                        is StatusChange.Updated -> it.copy(status = change.status)
                        is StatusChange.Deleted -> it.copy(deleted = true)
                    }
                }
            }
        }
    }

    /** Formular geöffnet: Events am Ankunftstag holen, die am Ziel zuerst. */
    fun prepareEdit() {
        _state.update { it.copy(saveError = null) }
        val stop = _state.value.status?.checkin?.destination ?: return
        val arrival = parseTime(stop.arrivalPlanned ?: stop.departurePlanned) ?: return
        val day = arrival.toJavaInstant().atZone(ZoneId.systemDefault()).toLocalDate()
        viewModelScope.launch {
            val loaded = runCatching { checkins.events(day) }
                .fold({ Loadable.Ready(eventsNearFirst(it, stop.station)) }, { Loadable.Failed(0) })
            _state.update { it.copy(events = loaded) }
        }
    }

    /** Speichern; [done] nur bei Erfolg, sonst bleibt das Formular mit Fehlertext offen. */
    fun save(draft: EditDraft, done: () -> Unit) {
        val before = _state.value.status ?: return
        if (_state.value.saving) return
        _state.update { it.copy(saving = true, saveError = null) }
        viewModelScope.launch {
            runCatching { checkins.edit(before, draft) }
                .onSuccess { after ->
                    _state.update { it.copy(saving = false) }
                    done()
                    // Neues Ziel, neue Strecke auf der Karte.
                    if (after.checkin.destination.station.id != before.checkin.destination.station.id) {
                        runCatching { rides.polyline(id) }.onSuccess { r -> _state.update { it.copy(route = r) } }
                    }
                }
                .onFailure { e -> _state.update { it.copy(saving = false, saveError = (e as? TraewellingException)?.message.orEmpty()) } }
        }
    }

    /**
     * Hält Halte, Verspätung und Anschlüsse frisch, solange die Live-Seite zu sehen ist. Leise: Klappt eine Abfrage nicht,
     * bleibt der letzte Stand stehen. Eine halbe Stunde nach der Ankunft ist Schluss.
     */
    suspend fun watch() {
        var first = true
        while (true) {
            var status = state.first { it.status != null || it.failed }.status ?: return
            if (!first) {
                runCatching { rides.status(id) }.onSuccess { status = it; _state.update { s -> s.copy(status = it) } }
                status.checkin.tripUuid?.let { trip -> runCatching { rides.stopovers(trip) }.onSuccess { l -> if (l.isNotEmpty()) _state.update { s -> s.copy(stopovers = l) } } }
            }
            first = false
            val end = status.checkin.destination
            val arrival = parseTime(end.arrivalReal ?: end.arrivalPlanned)
            if (arrival != null) {
                val next = runCatching { checkins.departures(end.station.id, arrival, null).data }.getOrNull()?.let { connections(it, arrival, status.checkin.hafasId) }
                _state.update { it.copy(connections = next ?: it.connections ?: emptyList()) }
            }
            if (!_state.value.isActive) return
            kotlinx.coroutines.delay(LIVE_EVERY_MS)
        }
    }

    suspend fun delete() {
        checkins.deleteStatus(id)
    }

    fun load() {
        _state.value = RideDetailState(status = RidePreview.last?.takeIf { it.id == id })
        viewModelScope.launch {
            val status = runCatching { rides.status(id) }.getOrNull()
            if (status == null) {
                _state.value = RideDetailState(failed = true)
                return@launch
            }
            val me = sessions.session.first()?.user?.handle
            _state.value = RideDetailState(status = status, me = me)
            // Halte und Strecke gleichzeitig: zwei Anfragen, eine Wartezeit.
            val stops = async { status.checkin.tripUuid?.let { runCatching { rides.stopovers(it) }.getOrNull() }.orEmpty() }
            val route = async { runCatching { rides.polyline(id) }.getOrNull() }
            val people = async { runCatching { rides.people(status, fresh = true) }.getOrDefault(RidePeople()) }
            _state.update { it.copy(stopovers = stops.await(), route = route.await(), people = people.await()) }
            loadUsers()
        }
    }

    /** Liker kommen mit Folgen-Status; Mitfahrende nicht, die holen wir einzeln (es sind selten viele). */
    private suspend fun loadUsers() {
        val people = _state.value.people
        val known = people.likers.associateBy { it.username.lowercase() }
        _state.update { it.copy(users = it.users + known) }
        val missing = people.coRiders.map { it.user.username }.distinct().filter { it.lowercase() !in known }.take(20)
        val loaded = coroutineScope {
            missing.map { name -> async { runCatching { rides.user(name) }.getOrNull() } }.awaitAll().filterNotNull()
        }
        _state.update { it.copy(users = it.users + loaded.associateBy { u -> u.username.lowercase() }) }
    }

    /** Folgen oder entfolgen, sofort sichtbar; bei privaten Konten wird daraus eine Anfrage. */
    fun toggleFollow(user: TrwlUser) {
        val follow = !(user.following || user.followPending)
        val changed = user.copy(
            following = follow && !user.privateProfile,
            followPending = follow && user.privateProfile,
        )
        val key = user.username.lowercase()
        _state.update { it.copy(users = it.users + (key to changed)) }
        viewModelScope.launch {
            runCatching { social.setFollow(user.username, follow) }
                .onFailure { _state.update { s -> s.copy(users = s.users + (key to user)) } }
        }
    }

    /** Like sofort zeigen, Träwelling im Hintergrund fragen; scheitert es, springt das Herz zurück. */
    fun toggleLike() {
        val status = _state.value.status ?: return
        if (!status.isLikable) return
        val liked = !status.liked
        val changed = status.copy(liked = liked, likes = (status.likes + if (liked) 1 else -1).coerceAtLeast(0))
        _state.update { it.copy(status = changed) }
        viewModelScope.launch {
            runCatching { rides.setLike(id, liked) }
                .onSuccess {
                    // Liste der Liker neu, damit man sich selbst darin findet (oder eben nicht mehr).
                    val people = runCatching { rides.people(changed, fresh = true) }.getOrNull()
                    if (people != null) {
                        _state.update { s -> s.copy(people = people) }
                        loadUsers()
                    }
                }
                .onFailure { _state.update { s -> s.copy(status = status) } }
        }
    }
}

/** Träwelling erlaubt 500 Anfragen in 5 Minuten; drei alle 45 Sekunden fallen nicht auf. */
private const val LIVE_EVERY_MS = 45_000L

/** Die nächsten Abfahrten nach der Ankunft, ohne Ausfälle und ohne den Zug, in dem man schon sitzt. */
internal fun connections(all: List<TrwlDeparture>, arrival: kotlin.time.Instant, ownTrip: String?, limit: Int = 6): List<TrwlDeparture> = all
    .filter { !it.cancelled && it.tripId != ownTrip }
    .mapNotNull { d -> parseTime(d.`when` ?: d.plannedWhen)?.takeIf { it >= arrival }?.let { it to d } }
    .sortedBy { it.first }.map { it.second }.take(limit)
