package io.github.axon05.gleisbuch.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.axon05.gleisbuch.app.BuildConfig
import io.github.axon05.gleisbuch.shared.TraewellingAccessToken
import io.github.axon05.gleisbuch.shared.User
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.URLBuilder
import io.ktor.http.parameters
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

private val Context.direct by preferencesDataStore(name = "direct_traewelling")

/**
 * Anmeldung direkt bei Träwelling. Jede Gleisbuch-App benutzt dieselbe Träwelling-Anwendung ([CLIENT_ID]); ein Geheimnis
 * gibt es nicht, denn in einer App bliebe es keins. Stattdessen schützt PKCE: Das Handy erzeugt für jede Anmeldung
 * einen Einmal-Schlüssel, der Code allein nützt also niemandem.
 */
@Singleton
class DirectTraewelling @Inject constructor(
    @ApplicationContext private val context: Context,
    private val returns: LoginReturns,
    private val settings: SettingsRepository,
) {

    companion object {
        /** Kennzeichen einer Sitzung in [SessionStore]; das echte Token liegt getrennt davon. */
        const val TOKEN = "direct-traewelling"
        const val CLIENT_ID = BuildConfig.TRAEWELLING_CLIENT_ID
        // Träwelling will eine echte URL, kein gleisbuch://. Android kennt diese Seite als Teil der App (App Link) und
        // öffnet statt ihr gleich Gleisbuch. Klappt das nicht, führt der Knopf auf der Seite über gleisbuch:// zurück.
        // Genau diese Adresse steht in der Träwelling-Anwendung; dort ist nur eine erlaubt.
        const val REDIRECT = "${BuildConfig.WEBSITE_URL}/login/"
        const val BASE = "https://traewelling.de"
        val SCOPES = listOf(
            "read-statuses", "read-notifications", "read-statistics", "read-search",
            "write-statuses", "write-likes", "write-notifications",
            "write-follows", "write-followers", "write-blocks", "write-event-suggestions",
            "read-settings", "read-settings-profile", "write-settings-profile", "write-settings-privacy", "read-settings-followers",
            "write-settings-profile-picture",
        )
    }

    @Serializable
    private data class State(
        val clientId: String,
        val refreshToken: String? = null,
        val verifier: String? = null,
        val state: String? = null,
    )

    @Serializable
    private data class TokenResponse(
        @SerialName("access_token") val accessToken: String,
        @SerialName("refresh_token") val refreshToken: String? = null,
        @SerialName("expires_in") val expiresIn: Long = 3600,
    )

    @Serializable
    private data class UserEnvelope(val data: TrwlUser)

    @Serializable
    private data class TrwlUser(
        val id: Long,
        val username: String,
        val displayName: String? = null,
        val profilePicture: String? = null,
        val privateProfile: Boolean = false,
    )

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val client = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(json) }
        // Träwelling will wissen, wer klopft (sonst 403): derselbe Name wie bei allen anderen Anfragen an Träwelling.
        install(io.ktor.client.plugins.DefaultRequest) {
            header(HttpHeaders.UserAgent, TRAEWELLING_USER_AGENT)
        }
        expectSuccess = true
    }
    private val key = stringPreferencesKey("state")
    private val lock = Mutex()

    private suspend fun load(): State? =
        context.direct.data.first()[key]?.let { runCatching { json.decodeFromString<State>(it) }.getOrNull() }

    private suspend fun store(s: State?) {
        context.direct.edit { if (s == null) it.remove(key) else it[key] = json.encodeToString(s) }
    }

    /** Adresse für den Browser-Tab: Träwellings Anmeldung mit frischem Einmal-Schlüssel. */
    suspend fun authorizeUrl(clientId: String = CLIENT_ID): String {
        val rnd = SecureRandom()
        val verifier = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(48).also(rnd::nextBytes))
        val state = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(16).also(rnd::nextBytes))
        // Eine bestehende Anmeldung bleibt gültig, bis die neue wirklich geklappt hat: Wer im Browser abbricht, verliert nichts.
        val kept = load()?.takeIf { it.clientId == clientId.trim() }?.refreshToken
        store(State(clientId.trim(), refreshToken = kept, verifier = verifier, state = state))
        val challenge = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        return URLBuilder("$BASE/oauth/authorize").apply {
            parameters.append("client_id", clientId.trim())
            parameters.append("redirect_uri", REDIRECT)
            parameters.append("response_type", "code")
            parameters.append("scope", SCOPES.joinToString(" "))
            parameters.append("state", state)
            parameters.append("code_challenge", challenge)
            parameters.append("code_challenge_method", "S256")
        }.buildString()
    }

    /**
     * Rücksprung, mit dem Android die App geöffnet hat: als App Link oder über den Knopf auf der Ersatzseite. Solche
     * Adressen kann jede App schicken, also zählt nur, was zur laufenden Anmeldung passt.
     */
    fun receive(uri: android.net.Uri?) {
        if (uri == null || !uri.isHierarchical) return
        if (uri.scheme != "gleisbuch" && !uri.toString().startsWith(REDIRECT)) return
        val back = LoginReturn(uri.getQueryParameter("code"), uri.getQueryParameter("error"), uri.getQueryParameter("state"))
        if (back.state == null) return
        scope.launch { if (load()?.state == back.state) returns.pending.value = back }
    }

    /** Löst den Rücksprung ein und legt die Sitzung an. Danach wechselt die App von selbst. */
    suspend fun complete(code: String?, state: String?, error: String?, sessions: SessionStore) = try {
        completeInner(code, state, error, sessions)
    } catch (e: io.ktor.client.plugins.ResponseException) {
        // Träwellings Antwort mit Grund, z. B. invalid_client oder invalid_grant.
        val body = runCatching { e.response.bodyAsText() }.getOrNull().orEmpty()
        DebugLog.w("trwl", "direct login: ${e.response.call.request.url.encodedPath} → ${e.response.status.value}: ${body.take(300)}")
        throw IllegalStateException("${e.response.call.request.url.encodedPath} → ${e.response.status.value}: ${body.take(200)}")
    }

    private suspend fun completeInner(code: String?, state: String?, error: String?, sessions: SessionStore) {
        if (error != null) throw LoginFailedException(error)
        val pending = load() ?: throw LoginFailedException("invalid_request")
        if (code == null || pending.verifier == null || state != pending.state) throw LoginFailedException("invalid_request")
        val tokens = retryWhileOffline {
            client.submitForm(
                "$BASE/oauth/token",
                parameters {
                    append("grant_type", "authorization_code")
                    append("client_id", pending.clientId)
                    append("redirect_uri", REDIRECT)
                    append("code_verifier", pending.verifier)
                    append("code", code)
                },
            ).body<TokenResponse>()
        }
        store(State(pending.clientId, refreshToken = tokens.refreshToken))
        val access = tokens.toAccess()
        val me = retryWhileOffline {
            client.get("$BASE/api/v1/auth/user") {
                bearerAuth(access.accessToken)
                header(HttpHeaders.Accept, "application/json")
            }.body<UserEnvelope>().data
        }
        sessions.saveTraewelling(access)
        // Vor der Sitzung: Sonst blitzt der Feed auf, bevor die Einrichtung kommt.
        settings.startWelcome("trwl-${me.id}")
        sessions.save(
            Session(
                TOKEN,
                User(
                    id = "trwl-${me.id}",
                    handle = me.username,
                    displayName = me.displayName ?: me.username,
                    createdAt = Clock.System.now(),
                    privateProfile = me.privateProfile,
                    avatarUrl = me.profilePicture,
                ),
            ),
        )
    }

    /** Neues Zugriffstoken mit dem Refresh-Token, ganz ohne Server. */
    suspend fun refresh(): TraewellingAccessToken = lock.withLock {
        val s = load() ?: throw IllegalStateException("no direct session")
        val refresh = s.refreshToken ?: throw IllegalStateException("no refresh token")
        val tokens = client.submitForm(
            "$BASE/oauth/token",
            parameters {
                append("grant_type", "refresh_token")
                append("client_id", s.clientId)
                append("refresh_token", refresh)
                // Kein "scope": Dann bleiben die Rechte der Anmeldung. Mehr zu verlangen, als damals erlaubt wurde,
                // lehnt Träwelling ab, und man flöge nach jedem neuen Recht aus der App.
            },
        ).body<TokenResponse>()
        // Träwelling tauscht den Refresh-Token bei jeder Erneuerung aus: den neuen sofort sichern.
        store(s.copy(refreshToken = tokens.refreshToken ?: refresh))
        tokens.toAccess()
    }

    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    suspend fun forget() = store(null)

    private fun TokenResponse.toAccess() =
        TraewellingAccessToken(accessToken, Clock.System.now() + expiresIn.seconds, BASE)
}
