package io.github.axon05.gleisbuch.app.ui.social

import kotlinx.coroutines.flow.combine
import io.github.axon05.gleisbuch.app.data.SessionStore
import io.github.axon05.gleisbuch.app.data.CompanionRepository
import io.github.axon05.gleisbuch.app.data.FellowRider
import kotlinx.coroutines.flow.update
import io.github.axon05.gleisbuch.shared.toSummary
import io.github.axon05.gleisbuch.shared.TrwlNotification
import io.github.axon05.gleisbuch.app.data.RideRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.axon05.gleisbuch.app.data.SocialRepository
import io.github.axon05.gleisbuch.shared.UserSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import io.github.axon05.gleisbuch.app.data.TraewellingApi
import io.github.axon05.gleisbuch.app.data.together
import io.github.axon05.gleisbuch.shared.TrwlPage
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.TrwlUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Laden, Inhalt oder Fehler: der Zustand jeder einfachen Liste. */
sealed interface ListState<out T> {
    data object Loading : ListState<Nothing>
    data object Error : ListState<Nothing>
    data class Content<T>(val items: List<T>) : ListState<T>
}

/** Die Glocke. [people] sind Profilbilder, die nach und nach dazukommen; [cursor] führt zur nächsten Seite. */
data class NotificationsState(
    val items: List<TrwlNotification>? = null,
    val failed: Boolean = false,
    val people: Map<String, UserSummary> = emptyMap(),
    val cursor: String? = null,
    val loadingMore: Boolean = false,
)

@HiltViewModel
class NotificationsViewModel @Inject constructor(private val social: SocialRepository, private val rides: RideRepository) : ViewModel() {
    private val _state = MutableStateFlow(NotificationsState())
    val state: StateFlow<NotificationsState> = _state.asStateFlow()
    /** Offene Follow-Anfragen, nur bei privatem Profil nicht leer. */
    private val _requests = MutableStateFlow<List<UserSummary>>(emptyList())
    val requests: StateFlow<List<UserSummary>> = _requests.asStateFlow()

    init {
        load()
    }

    fun answer(user: UserSummary, accept: Boolean) {
        _requests.value -= user
        viewModelScope.launch { runCatching { social.answerRequest(user.handle, accept) } }
    }

    fun load() {
        _state.value = NotificationsState()
        viewModelScope.launch { _requests.value = runCatching { social.followRequests() }.getOrDefault(emptyList()) }
        viewModelScope.launch {
            runCatching { social.notifications() }.onSuccess { page ->
                _state.value = NotificationsState(items = page.data, cursor = nextCursor(page.links?.next))
                // Wer die Liste gesehen hat, hat sie gelesen. Die gefüllten Halte bleiben bis zum nächsten Öffnen.
                if (page.data.any { it.readAt == null }) social.markAllRead()
                faces(page.data)
            }.onFailure { _state.value = NotificationsState(failed = true) }
        }
    }

    fun more() {
        val s = _state.value
        if (s.cursor == null || s.loadingMore) return
        _state.value = s.copy(loadingMore = true)
        viewModelScope.launch {
            runCatching { social.notifications(s.cursor) }.onSuccess { page ->
                val known = s.items.orEmpty().mapTo(HashSet()) { it.id }
                _state.update { it.copy(items = it.items.orEmpty() + page.data.filter { n -> n.id !in known }, cursor = nextCursor(page.links?.next), loadingMore = false) }
                faces(page.data)
            }.onFailure { _state.update { it.copy(loadingMore = false, cursor = null) } }
        }
    }

    /** Träwelling nennt nur Namen; die Bilder holen wir einzeln, jedes Konto höchstens einmal. */
    private suspend fun faces(items: List<TrwlNotification>) {
        items.mapNotNull { it.username }.distinct().filter { it.lowercase() !in _state.value.people }.take(20).forEach { name ->
            runCatching { rides.user(name).toSummary() }.onSuccess { u -> _state.update { it.copy(people = it.people + (name.lowercase() to u)) } }
        }
    }
}

/** Der Zeiger auf die nächste Seite steckt in der Adresse, die Träwelling mitschickt. */
internal fun nextCursor(next: String?): String? = next?.substringAfter("cursor=", "")?.substringBefore('&')?.ifEmpty { null }
    ?.let { java.net.URLDecoder.decode(it, "UTF-8") }

private const val LIKE_PEOPLE = 5
private const val LIKE_PAGES = 3
/** Bei so vielen Menschen fragt die Suche höchstens nach, ob du ihnen schon folgst. */
private const val ASK_ACCOUNTS = 8

/** Was Träwelling auf die Eingabe geantwortet hat. */
data class Found(val people: List<TrwlUser> = emptyList(), val waiting: Boolean = false, val failed: Boolean = false)

@HiltViewModel
class PeopleSearchViewModel @Inject constructor(
    private val social: SocialRepository,
    private val sessions: SessionStore,
    private val rides: RideRepository,
    private val companions: CompanionRepository,
    private val traewelling: TraewellingApi,
) : ViewModel() {
    private val _known = MutableStateFlow(KnownPeople())
    /** Womit die Seite schon vor dem Tippen gefüllt ist. */
    val known: StateFlow<KnownPeople> = _known.asStateFlow()
    private val _me = MutableStateFlow("")
    val me: StateFlow<String> = _me.asStateFlow()
    /** Wem man auf dieser Seite gerade gefolgt ist: Die Zeile bleibt stehen, bis man geht. */
    private val _justFollowed = MutableStateFlow(emptySet<String>())
    val justFollowed: StateFlow<Set<String>> = _justFollowed.asStateFlow()
    private var loading: Job? = null

    init {
        viewModelScope.launch { sessions.searched.collect { l -> _known.update { it.copy(searched = l) } } }
        viewModelScope.launch { sessions.session.collect { _me.value = it?.user?.handle.orEmpty() } }
        load()
    }

    /** Alles auf einmal, jedes für sich: Was fertig ist, steht schon da. Es wird nur gelesen. */
    fun load() {
        loading?.cancel()
        _known.update { KnownPeople(searched = it.searched, accounts = it.accounts) }
        loading = viewModelScope.launch {
            launch { runCatching { social.muted() + social.blocked() }.onSuccess { l -> _known.update { it.copy(hidden = l.mapTo(HashSet()) { u -> u.handle.lowercase() }) } } }
            launch {
                val feed = runCatching { traewelling.get<TrwlPage<TrwlStatus>>("/v1/dashboard").data }
                _known.update { it.copy(feed = feed.getOrDefault(emptyList()), offline = it.offline || feed.isFailure) }
            }
            launch {
                val mine = runCatching { rides.active() }.getOrNull() ?: return@launch
                val aboard = rides.people(mine, fresh = true).coRiders.filter { together(mine, it) }
                _known.update { it.copy(aboard = aboard) }
                ask(aboard.map { it.user.username })
            }
            launch { val l = runCatching { social.followings() }.getOrDefault(emptyList()); _known.update { it.copy(followings = l) } }
            launch {
                var met = emptyList<FellowRider>()
                runCatching { companions.recent().collect { l -> met = l; _known.update { it.copy(companions = l) } } }
                _known.update { it.copy(companions = met) }
                ask(met.sortedByDescending { it.rides }.map { it.user.username })
            }
            launch { likes() }
        }
    }

    /** Wer zuletzt Fahrten geliked hat. Gelesen ist erst, was man in der Glocke gesehen hat. */
    private suspend fun likes() {
        var found = emptyList<TrwlNotification>()
        var cursor: String? = null
        for (page in 1..LIKE_PAGES) {
            val next = runCatching { social.notifications(cursor) }.getOrNull() ?: break
            found = latestLikes(found + next.data)
            cursor = nextCursor(next.links?.next)
            if (found.size >= LIKE_PEOPLE || cursor == null) break
        }
        ask(found.take(LIKE_PEOPLE).map { it.username!! })
        _known.update { k -> k.copy(likes = found.take(LIKE_PEOPLE).mapNotNull { n -> k.accounts[n.username!!.lowercase()]?.let { Like(it.toSummary(), n.line, n.createdAt) } }) }
    }

    /** Holt die Konten, die noch fehlen. Erst dann bietet die Liste „Folgen“ an. */
    private suspend fun ask(names: List<String>) {
        for (name in names.distinct().filter { it.lowercase() !in _known.value.accounts }.take(ASK_ACCOUNTS)) {
            runCatching { rides.user(name) }.onSuccess { u -> _known.update { it.copy(accounts = it.accounts + (name.lowercase() to u)) } }
        }
    }

    /** Folgen oder zurücknehmen, sofort sichtbar; schlägt es fehl, springt es zurück. */
    fun toggleFollow(user: TrwlUser) {
        val key = user.username.lowercase()
        val on = !user.following && !user.followPending
        fun show(u: TrwlUser) {
            _known.update { it.copy(accounts = it.accounts + (key to u)) }
            _found.update { f -> f.copy(people = f.people.map { if (it.id == u.id) u else it }) }
        }
        _justFollowed.update { it + key }
        show(user.copy(following = on && !user.privateProfile, followPending = on && user.privateProfile))
        viewModelScope.launch { runCatching { social.setFollow(user.username, on) }.onFailure { show(user) } }
    }

    /** Aus den Treffern geöffnet: fürs nächste Mal merken. */
    fun remember(user: UserSummary) {
        viewModelScope.launch { sessions.saveSearched((listOf(user) + _known.value.searched.filter { it.id != user.id }).take(5)) }
    }

    fun forgetSearched() {
        viewModelScope.launch { sessions.saveSearched(emptyList()) }
    }

    private val tries = MutableStateFlow(0)
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    private val _found = MutableStateFlow(Found())
    val found: StateFlow<Found> = _found.asStateFlow()

    init {
        viewModelScope.launch {
            combine(_query, tries) { q, _ -> q }.collectLatest { q ->
                val text = q.trim()
                val name = text.removePrefix("@")
                if (name.length < 2) { _found.value = Found(); return@collectLatest }
                // Die alten Treffer bleiben stehen, bis neue da sind: Sonst flackert die Liste bei jedem Buchstaben.
                _found.update { it.copy(waiting = true, failed = false) }
                delay(300)
                runCatching { social.findUsers(name) }.fold({ l -> _found.update { it.copy(people = l, waiting = false) } }, { e -> if (e is CancellationException) throw e; _found.update { it.copy(people = emptyList(), waiting = false, failed = true) } })
            }
        }
    }

    /** Dieselbe Suche noch einmal, nach einem Fehler. */
    fun retry() { tries.value++ }

    fun onQueryChange(value: String) { _query.value = value }
}

/** Blockierte Konten, für die Einstellungen. */
@HiltViewModel
class PrivacyViewModel @Inject constructor(private val social: SocialRepository) : ViewModel() {
    private val _blocked = MutableStateFlow<List<UserSummary>>(emptyList())
    val blocked: StateFlow<List<UserSummary>> = _blocked.asStateFlow()

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch { runCatching { social.blocked() }.onSuccess { _blocked.value = it } }
    }

    fun unblock(handle: String) {
        viewModelScope.launch {
            runCatching { social.setBlock(handle, false) }
            load()
        }
    }
}
