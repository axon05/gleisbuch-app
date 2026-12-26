package io.github.axon05.gleisbuch.app.ui.user

import io.github.axon05.gleisbuch.app.data.pointsOff
import io.github.axon05.gleisbuch.app.data.DebugLog
import kotlinx.coroutines.async
import io.github.axon05.gleisbuch.shared.TraewellingStats
import io.github.axon05.gleisbuch.shared.TrwlUser
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.axon05.gleisbuch.app.data.AccountRepository
import io.github.axon05.gleisbuch.app.data.RideSummary
import io.github.axon05.gleisbuch.app.data.RideSummaryRepository
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.data.SocialRepository
import io.github.axon05.gleisbuch.shared.ReportReason
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import io.github.axon05.gleisbuch.app.ui.posts.PostList
import io.github.axon05.gleisbuch.app.data.Timeline
import io.github.axon05.gleisbuch.app.data.ServerRejectedException
import io.github.axon05.gleisbuch.shared.Page
import io.github.axon05.gleisbuch.app.data.TraewellingApi
import io.github.axon05.gleisbuch.shared.TrwlPage
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.ktor.client.request.parameter
import io.github.axon05.gleisbuch.shared.UserProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Kopf des Profils: null = lädt, Result.failure = Fehler. */
typealias ProfileHeader = Result<UserProfile>?

/** Profil eines Kontos: Zahlen oben, darunter seine Posts. Für das eigene Profil und für fremde. */
@HiltViewModel(assistedFactory = UserProfileViewModel.Factory::class)
class UserProfileViewModel @AssistedInject constructor(
    @Assisted val handle: String,
    private val social: SocialRepository,
    private val traewelling: TraewellingApi,
    private val rideSummaries: RideSummaryRepository,
    checkins: io.github.axon05.gleisbuch.app.data.CheckinRepository,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(handle: String): UserProfileViewModel
    }

    private val _header = MutableStateFlow<ProfileHeader>(null)
    val header: StateFlow<ProfileHeader> = _header.asStateFlow()

    val posts = PostList(
        viewModelScope,
        name = "profile:$handle",
        load = Timeline({ page -> traewelling.get<TrwlPage<TrwlStatus>>("/v1/user/$handle/statuses") { parameter("page", page) } })::load,
    )

    init {
        loadHeader()
        viewModelScope.launch { checkins.changes.collect { posts.apply(it) } }
    }

    /** Kurze Rückmeldung als Text-Ressource, z. B. "Gemeldet". */
    private val _notice = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val notice: SharedFlow<Int> = _notice.asSharedFlow()

    /** Folgen sofort anzeigen und im Hintergrund speichern; schlägt es fehl, springt es zurück. */
    fun toggleFollow() {
        val profile = _header.value?.getOrNull() ?: return
        // Folgen, entfolgen oder eine offene Anfrage zurückziehen. Bei privaten Profilen wird Folgen zur Anfrage.
        val follow = !profile.followedByMe && !profile.followRequested
        _header.value = Result.success(
            when {
                follow && profile.privateProfile -> profile.copy(followRequested = true)
                follow -> profile.copy(followedByMe = true, followerCount = profile.followerCount + 1)
                profile.followRequested -> profile.copy(followRequested = false)
                else -> profile.copy(followedByMe = false, followerCount = profile.followerCount - 1)
            },
        )
        viewModelScope.launch {
            runCatching { social.setFollow(handle, follow) }.onFailure { _header.value = Result.success(profile) }
        }
    }

    fun toggleMute() {
        val profile = _header.value?.getOrNull() ?: return
        val mute = !profile.mutedByMe
        _header.value = Result.success(profile.copy(mutedByMe = mute))
        viewModelScope.launch {
            runCatching { social.setMute(handle, mute) }
                .onSuccess { _notice.tryEmit(if (mute) R.string.muted_done else R.string.unmuted_done) }
                .onFailure { _header.value = Result.success(profile) }
        }
    }

    fun toggleBlock() {
        val profile = _header.value?.getOrNull() ?: return
        val block = !profile.blockedByMe
        viewModelScope.launch {
            runCatching { social.setBlock(handle, block) }.onSuccess {
                _notice.tryEmit(if (block) R.string.blocked_done else R.string.unblocked_done)
                refresh()
            }
        }
    }

    fun report(reason: ReportReason, note: String?) {
        viewModelScope.launch {
            runCatching { social.report(reason, handle = handle, note = note) }
                .onSuccess { _notice.tryEmit(R.string.report_done) }
                .onFailure { _notice.tryEmit(R.string.sightings_error) }
        }
    }

    fun refresh() {
        loadHeader()
        posts.refresh()
    }

    /**
     * Follower und Gefolgt, von Träwelling gezählt. Träwelling hat dafür keinen Zähler und zeigt die Listen nur fürs
     * eigene Konto, 15 pro Seite: also Seite für Seite durchzählen. null = zählt noch (oder fremdes Profil).
     */
    private val _followCounts = MutableStateFlow<Pair<Int, Int>?>(null)
    val followCounts: StateFlow<Pair<Int, Int>?> = _followCounts.asStateFlow()

    fun loadFollowCounts() {
        if (_followCounts.value != null) return
        viewModelScope.launch {
            val followers = async { countPages("/v1/user/self/followers") }
            val following = async { countPages("/v1/user/self/followings") }
            runCatching { followers.await() to following.await() }
                .onSuccess {
                    DebugLog.d("profile", "follow counts from Träwelling: ${it.first} followers, ${it.second} following")
                    _followCounts.value = it
                }
                .onFailure { DebugLog.w("profile", "follow counts failed", it) }
        }
    }

    /** Zählt eine Träwelling-Liste durch, höchstens 60 Seiten (900 Einträge). Wer mehr hat, ist ohnehin Bahnprominenz. */
    private suspend fun countPages(path: String): Int {
        var total = 0
        for (page in 1..60) {
            val result = traewelling.getInBackground<TrwlPage<TrwlUser>>(path) { parameter("page", page) }
            total += result.data.size
            if (result.links?.next == null || result.data.isEmpty()) break
        }
        return total
    }

    /** Zusammenfassung der Träwelling-Check-ins, einmal pro Bildschirm gezählt. */
    private var summary: RideSummary? = null

    /** Wie weit die Zählung ist. Die Kacheln brauchen das: Was nie kommt, soll nicht ewig schimmern. */
    data class Counting(
        /** Es gibt mehr Fahrten, als gezählt wurden. */
        val more: Boolean = false,
        val failed: Boolean = false,
    )

    private val _counting = MutableStateFlow(Counting())
    val counting: StateFlow<Counting> = _counting.asStateFlow()

    /** Das Konto, frisch von Träwelling: Kilometer, Stunden, Punkte, Bio. */
    private var trwlUser: TrwlUser? = null

    /** Legt die gezählten Fahrten und die Kontozahlen in den Kopf. */
    private fun withTraewelling(profile: UserProfile): UserProfile {
        val u = trwlUser
        val base = profile.traewelling
        val stats = when {
            u != null -> (base ?: TraewellingStats(0, 0, 0)).copy(
                distanceMeters = u.totalDistance,
                durationMinutes = u.totalDuration,
                points = u.points,
                pointsOff = pointsOff(u.pointsEnabled, u.points, u.totalDistance),
                bio = u.bio?.takeIf { it.isNotBlank() } ?: base?.bio,
            )
            else -> base
        } ?: return profile
        val s = summary ?: return profile.copy(traewelling = stats)
        return profile.copy(traewelling = stats.copy(rides = s.rides, rideLikes = s.likes))
    }

    private suspend fun loadTrwlUser(): TrwlUser =
        traewelling.get<io.github.axon05.gleisbuch.shared.TrwlData<TrwlUser>>("/v1/user/$handle").data.also { trwlUser = it }

    private suspend fun fromTraewelling(): UserProfile {
        val u = trwlUser ?: loadTrwlUser()
        return UserProfile(
            user = io.github.axon05.gleisbuch.shared.UserSummary(id = "trwl-${u.id}", handle = u.username, displayName = u.displayName, avatarUrl = u.profilePicture),
            followedByMe = u.following,
            followRequested = u.followPending,
            mutedByMe = u.muted,
            blockedByMe = u.blocked,
            privateProfile = u.privateProfile,
        )
    }

    private fun loadHeader(quiet: Boolean = false) {
        if (!quiet) _header.value = null
        viewModelScope.launch {
            val result = runCatching { loadTrwlUser(); fromTraewelling() }
            result.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            if (!quiet || result.isSuccess) _header.value = result.map { withTraewelling(it) }
            // Fahrten, Likes und gefahrene Baureihen kosten mehrere Anfragen: erst den Kopf zeigen, dann nachzählen.
            if (summary == null) {
                if (_counting.value.failed) _counting.value = Counting()
                val counted = runCatching { rideSummaries.summary(handle) }
                counted.onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    DebugLog.w("profile", "counting rides of $handle failed", e)
                    _counting.value = Counting(failed = true)
                }
                counted.onSuccess { s ->
                    summary = s
                    _counting.value = Counting(more = !s.complete)
                    _header.value = _header.value?.map { withTraewelling(it) }
                }
            }
        }
    }
}
