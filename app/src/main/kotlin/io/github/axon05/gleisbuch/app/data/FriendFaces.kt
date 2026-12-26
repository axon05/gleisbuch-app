package io.github.axon05.gleisbuch.app.data

import io.github.axon05.gleisbuch.shared.UserSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Wem du folgst und wer dir folgt, für die Gesichter in allen Animationen. Nur im Arbeitsspeicher. */
@Singleton
class FriendFaces @Inject constructor(private val social: SocialRepository) {
    private val _friends = MutableStateFlow<List<UserSummary>>(emptyList())
    val friends: StateFlow<List<UserSummary>> = _friends.asStateFlow()

    private val _hidden = MutableStateFlow<Set<String>?>(null)
    /** Benutzernamen, klein geschrieben, die stummgeschaltet oder blockiert sind; null, bis es bekannt ist. */
    val hidden: StateFlow<Set<String>?> = _hidden.asStateFlow()

    /** Lädt sie für das angemeldete Konto. Geht etwas schief, bleiben die Platzhalter: Wer stummgeschaltet oder blockiert ist, darf nie auftauchen. */
    suspend fun load() {
        _friends.value = emptyList()
        _hidden.value = null
        try {
            coroutineScope {
                val following = async { social.followings() }
                val followers = async { social.followers() }
                val muted = async { social.muted() }
                val blocked = async { social.blocked() }
                val out = muted.await() + blocked.await()
                _hidden.value = out.map { it.handle.lowercase() }.toSet()
                _friends.value = faces(following.await(), followers.await(), out)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }
}

/** Wer im Film auftreten darf: erst wer dir folgt und dem du folgst, dann die übrigen. Jedes Mal in anderer Reihenfolge. */
fun faces(following: List<UserSummary>, followers: List<UserSummary>, hidden: List<UserSummary>, random: kotlin.random.Random = kotlin.random.Random): List<UserSummary> {
    val out = hidden.map { it.handle.lowercase() }.toSet()
    val back = followers.map { it.handle.lowercase() }.toSet()
    return (following + followers).distinctBy { it.handle.lowercase() }
        .filter { it.avatarUrl != null && it.handle.lowercase() !in out }
        .shuffled(random)
        .sortedByDescending { f -> f.handle.lowercase() in back && following.any { it.handle.equals(f.handle, ignoreCase = true) } }
}
