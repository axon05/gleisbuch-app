package io.github.axon05.gleisbuch.app.ui.sightings

import io.github.axon05.gleisbuch.app.data.RideRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlin.time.Duration.Companion.seconds
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.axon05.gleisbuch.app.data.CheckinListener
import io.github.axon05.gleisbuch.app.data.CheckinRepository
import io.github.axon05.gleisbuch.app.data.FeedItem
import io.github.axon05.gleisbuch.app.data.SocialRepository
import io.github.axon05.gleisbuch.app.ui.posts.PostList
import io.github.axon05.gleisbuch.app.data.Timeline
import io.github.axon05.gleisbuch.app.data.TraewellingApi
import io.github.axon05.gleisbuch.shared.TrwlPage
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.ktor.client.request.parameter
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Der Feed: die Fahrten aus dem eigenen Träwelling-Dashboard. */
@HiltViewModel
class SightingsViewModel @Inject constructor(
    private val social: SocialRepository,
    traewelling: TraewellingApi,
    private val checkins: CheckinRepository,
    private val rides: RideRepository,
    private val live: io.github.axon05.gleisbuch.app.live.LiveRideTracker,
    greeter: io.github.axon05.gleisbuch.app.ui.start.Greeter,
) : ViewModel() {
    // Fahrten kommen aus dem Träwelling-Dashboard: eigene und die der Gefolgten. Das globale Dashboard wäre ganz
    // Deutschland auf einmal, und so viel Verspätung passt in keinen Feed.
    private val dashboard: suspend (Int) -> TrwlPage<TrwlStatus> = { page ->
        // Beim Öffnen hat die Begrüßung die erste Seite schon angefragt: nicht zweimal laden.
        val asked = if (page == 1) greeter.firstPage() else null
        asked?.let { runCatching { it.await() }.getOrNull() } ?: traewelling.get("/v1/dashboard") { parameter("page", page) }
    }

    val feed = PostList(viewModelScope, name = "feed", load = Timeline(dashboard)::load)

    val unread: StateFlow<Int> = social.unread

    // Ein neuer Check-in steht sofort oben, ohne dass der ganze Feed neu lädt.
    private val onCheckin = CheckinListener {
        feed.prepend(FeedItem.Ride(it))
        _current.value = it
    }

    init {
        refreshUnread()
        checkins.addListener(onCheckin)
        viewModelScope.launch {
            checkins.changes.collect { change ->
                feed.apply(change)
                _current.update { now ->
                    if (now?.id != change.id) now else (change as? io.github.axon05.gleisbuch.app.data.StatusChange.Updated)?.status
                }
            }
        }
        // Jede Minute nachsehen, ob die eigene Fahrt noch läuft; gefragt wird Träwelling dabei nur alle zehn.
        viewModelScope.launch {
            while (isActive) {
                refreshCurrent()
                delay(60.seconds)
            }
        }
    }

    /** Die eigene laufende Fahrt, für das Widget im Kopf. */
    private val _current = MutableStateFlow<TrwlStatus?>(null)
    val current: StateFlow<TrwlStatus?> = _current.asStateFlow()

    // Wann zuletzt bei Träwelling nach der eigenen Fahrt gefragt wurde. Eigene Check-ins kommen sofort über den
    // Listener; nachfragen muss man nur für Check-ins von woanders (Web, andere App), und die eilen nicht.
    private var activeAt = 0L

    fun refreshCurrent(force: Boolean = false) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && activeAt != 0L && now - activeAt < 10 * 60_000L) return
        activeAt = now
        viewModelScope.launch { runCatching { rides.active() }.onSuccess { _current.value = it; it?.let(live::follow) } }
    }

    override fun onCleared() {
        checkins.removeListener(onCheckin)
    }

    fun refreshUnread() {
        viewModelScope.launch { social.refreshUnread() }
    }
}
