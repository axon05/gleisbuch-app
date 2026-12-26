package io.github.axon05.gleisbuch.app.data

import io.github.axon05.gleisbuch.shared.TrwlNotification
import io.github.axon05.gleisbuch.shared.TrwlReport
import io.github.axon05.gleisbuch.shared.TrwlData
import io.github.axon05.gleisbuch.shared.TrwlPage
import io.github.axon05.gleisbuch.shared.TrwlLightUser
import io.github.axon05.gleisbuch.shared.TrwlTrustedBy
import io.github.axon05.gleisbuch.shared.TrwlUser
import io.github.axon05.gleisbuch.shared.toSummary
import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLPathPart
import io.github.axon05.gleisbuch.shared.ReportReason
import io.github.axon05.gleisbuch.shared.UserSummary
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Folgen, Blockieren, Melden, Suche und Benachrichtigungen, alles bei Träwelling. */
@Singleton
class SocialRepository @Inject constructor(
    private val traewelling: TraewellingApi,
) {

    /** Ungelesene Benachrichtigungen, für den Punkt an der Glocke. */
    private val _unread = MutableStateFlow(0)
    val unread: StateFlow<Int> = _unread.asStateFlow()

    suspend fun setFollow(handle: String, follow: Boolean) = onTraewelling(handle, "follow", follow)

    suspend fun setMute(handle: String, mute: Boolean) = onTraewelling(handle, "mute", mute)

    suspend fun setBlock(handle: String, block: Boolean) = onTraewelling(handle, "block", block)

    /** Offene Anfragen. Die Träwelling-Ids merkt sich die App für Annehmen und Ablehnen. */
    suspend fun followRequests(): List<UserSummary> = trwlMessage {
        traewelling.get<TrwlPage<TrwlUser>>("/v1/user/self/follow-requests").data
            .onEach { ids[it.username.lowercase()] = it.id }
            .map { it.toSummary() }
    }

    suspend fun answerRequest(handle: String, accept: Boolean) = trwlMessage {
        val id = idOf(handle)
        traewelling.call(if (accept) HttpMethod.Put else HttpMethod.Delete, "/v1/user/self/follow-requests/$id")
        Unit
    }

    /** Personensuche über Träwelling: Man findet alle, nicht nur die, die schon Gleisbuch nutzen. */
    /** Dieselbe Suche, mit Folgen-Status aus Sicht des angemeldeten Kontos. */
    suspend fun findUsers(query: String): List<TrwlUser> = trwlMessage {
        traewelling.get<TrwlPage<TrwlUser>>("/v1/user/search/${query.encodeURLPathPart()}").data.onEach { ids[it.username.lowercase()] = it.id }
    }

    suspend fun blocked(): List<UserSummary> = trwlMessage {
        traewelling.get<TrwlPage<TrwlUser>>("/v1/users/self/blocks").data
            .onEach { ids[it.username.lowercase()] = it.id }
            .map { it.toSummary() }
    }

    suspend fun muted(): List<UserSummary> = trwlMessage { lightUsers("/v1/users/self/mutes") }

    /** Wem ich folge, als Vorschlag für die Liste der Vertrauten. */
    suspend fun followings(): List<UserSummary> = trwlMessage { lightUsers("/v1/user/self/followings") }

    /** Wer mir folgt. */
    suspend fun followers(): List<UserSummary> = trwlMessage { lightUsers("/v1/user/self/followers") }

    private suspend fun lightUsers(path: String): List<UserSummary> = traewelling.get<TrwlPage<TrwlLightUser>>(path).data
        .onEach { ids[it.username.lowercase()] = it.id }
        .map { it.toSummary() }

    /** Meine Vertrauten: Sie sehen Fahrten "nur für Vertraute" und dürfen mich, je nach Einstellung, mit einchecken. */
    suspend fun trusted(): List<UserSummary> = trwlMessage {
        traewelling.get<TrwlPage<TrwlTrustedBy>>("/v1/user/self/trusted").data.map { it.user }
            .onEach { ids[it.username.lowercase()] = it.id }
            .map { it.toSummary() }
    }

    suspend fun setTrusted(handle: String, on: Boolean): Unit = trwlMessage {
        val id = idOf(handle)
        if (on) traewelling.call(HttpMethod.Post, "/v1/user/self/trusted") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("userId" to id.toString()))
        } else traewelling.call(HttpMethod.Delete, "/v1/user/self/trusted/$id")
        Unit
    }

    /** Benutzername → Träwelling-Id. Die API will Ids, Gleisbuch denkt in Benutzernamen. */
    private val ids = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private suspend fun idOf(handle: String): Long = ids[handle.lowercase()]
        ?: traewelling.get<TrwlData<TrwlUser>>("/v1/user/$handle").data.id.also { ids[handle.lowercase()] = it }

    private suspend fun onTraewelling(handle: String, what: String, on: Boolean) = trwlMessage {
        traewelling.call(if (on) HttpMethod.Post else HttpMethod.Delete, "/v1/user/${idOf(handle)}/$what")
        Unit
    }

    /** Macht aus einer Ablehnung eine Meldung, die man anzeigen kann. */
    private suspend fun <T> trwlMessage(block: suspend () -> T): T = try {
        block()
    } catch (e: TraewellingException) {
        throw ServerRejectedException(e.message ?: "Träwelling")
    }

    /**
     * Meldet einen Check-in ([statusId]) oder ein Konto ([handle]) beim Team von Träwelling. Dort liegen die Inhalte,
     * nur dort können sie geprüft und gelöscht werden.
     */
    suspend fun report(reason: ReportReason, statusId: Long? = null, handle: String? = null, note: String? = null): Unit = trwlMessage {
        val subject = statusId ?: idOf(requireNotNull(handle))
        traewelling.call(HttpMethod.Post, "/v1/reports") {
            contentType(ContentType.Application.Json)
            setBody(TrwlReport(if (statusId != null) "Status" else "User", subject, reason, note.orEmpty().ifBlank { reason.name.lowercase() }))
        }
        Unit
    }

    suspend fun notifications(cursor: String? = null): TrwlPage<TrwlNotification> = trwlMessage {
        traewelling.get("/v2/notifications") { if (cursor != null) parameter("cursor", cursor) }
    }

    suspend fun refreshUnread() {
        runCatching { traewelling.getInBackground<TrwlData<Int>>("/v1/notifications/unread/count").data }.onSuccess { _unread.value = it }
    }

    /** Alles gelesen, auch auf traewelling.de. */
    suspend fun markAllRead() {
        runCatching { traewelling.call(HttpMethod.Put, "/v1/notifications/read/all") }.onSuccess { _unread.value = 0 }
    }

}
