package io.github.axon05.gleisbuch.app.data

import kotlin.time.Duration
import io.github.axon05.gleisbuch.app.BuildConfig
import io.github.axon05.gleisbuch.shared.TraewellingAccessToken
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** So stellt sich die App bei Bildern und anderen Diensten vor: Name, Version und Website. */
val USER_AGENT = "Gleisbuch/${BuildConfig.VERSION_NAME} (${BuildConfig.PROJECT_URL})"

/** Für Träwelling mit Mailadresse, darum hat das Team gebeten: So können sie sich melden, wenn etwas auffällt. */
val TRAEWELLING_USER_AGENT = "Gleisbuch-Android/${BuildConfig.VERSION_NAME} (${BuildConfig.CONTACT_MAIL.ifBlank { BuildConfig.PROJECT_URL }})"

/**
 * Träwelling hat die Anfrage abgelehnt oder war nicht erreichbar. [status] 0 = kein Netz.
 * [body] ist die Antwort als Text, z. B. die Überschneidungen bei 409.
 */
class TraewellingException(val status: Int, message: String, val body: String? = null) : Exception(message)

/**
 * Spricht direkt mit Träwelling. Läuft das Zugriffstoken ab oder sagt Träwelling 401, holt [DirectTraewelling] ein neues.
 */
@Singleton
class TraewellingApi @Inject constructor(
    private val sessions: SessionStore,
    private val direct: DirectTraewelling,
) {
    val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    val client: HttpClient = HttpClient(OkHttp) {
        engine {
            addInterceptor(DemoMode.interceptor)
            addInterceptor { chain -> SimulationGuard.local?.interceptor?.intercept(chain) ?: chain.proceed(chain.request()) }
        }
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) { requestTimeoutMillis = 20_000 }
        install(NetworkLog)
        // Simulationsmodus: nichts Schreibendes an das echte Träwelling (siehe SimulationGuard).
        install(SimulationBlock)
        expectSuccess = true
    }

    private val tokenLock = Mutex()

    /**
     * Nach einer gescheiterten Erneuerung eine Minute Ruhe. Sonst versuchte es jede wartende Anfrage gleich selbst
     * nochmal, Träwelling antwortete mit 429 (zu viele Anfragen), und die Sperre verlängerte sich mit jedem Versuch.
     */
    @Volatile private var refreshFailed: Pair<kotlin.time.Instant, Int>? = null
    private val limiter = RequestLimiter(perWindow = 420)
    private val overload = OverloadPause()

    /** Ein gültiges Token, nötigenfalls frisch erneuert. */
    suspend fun token(forceNew: Boolean = false): TraewellingAccessToken = tokenLock.withLock {
        val stored = sessions.traewelling()
        if (!forceNew && stored != null && stored.expiresAt > Clock.System.now() + 1.minutes) return stored
        refreshFailed?.let { (at, status) ->
            if (Clock.System.now() < at + 1.minutes) throw TraewellingException(status, "Träwelling: sign in again")
        }
        val fresh = try {
            direct.refresh()
        } catch (e: ResponseException) {
            // 400 bis 403: Zugriff widerrufen oder abgelaufen. Ohne Träwelling kein Gleisbuch, also zurück zur Anmeldung.
            if (e.response.status.value in 400..403) sessions.expire()
            refreshFailed = Clock.System.now() to e.response.status.value
            TraewellingHealth.authFailed(e.response.status.value)
            DebugLog.e("trwl", "token refresh failed: ${e.response.status.value}, next try in 1 min")
            throw TraewellingException(e.response.status.value, "Träwelling: sign in again")
        }
        sessions.saveTraewelling(fresh)
        refreshFailed = null
        fresh
    }

    /**
     * Eine Anfrage an Träwelling, [path] relativ zu /api, z. B. "/v1/dashboard". Bei 401 einmal mit neuem Token.
     */
    suspend fun call(method: HttpMethod, path: String, background: Boolean = false, configure: HttpRequestBuilder.() -> Unit = {}): HttpResponse {
        suspend fun send(token: TraewellingAccessToken): HttpResponse {
            val queued = System.nanoTime()
            limiter.acquire(background)
            // Träwelling hat eben "zu viele Anfragen" gesagt: gar nicht erst fragen, bis die Pause vorbei ist.
            overload.remaining()?.let { throw TraewellingException(429, "Träwelling: too many requests, next try in ${it.inWholeSeconds + 1} s") }
            val waited = (System.nanoTime() - queued) / 1_000_000
            // Wer am Limit warten musste, steht im Log: Sonst sieht ein hängender Feed aus wie ein Netzproblem.
            if (waited > 200) DebugLog.w("trwl", "${method.value} $path waited $waited ms for the rate limit (background=$background)")
            TraewellingHealth.begin()
            val started = System.nanoTime()
            var status = 0
            try {
            return client.request(token.apiBase.trimEnd('/') + "/api" + path) {
                this.method = method
                bearerAuth(token.accessToken)
                header(HttpHeaders.Accept, "application/json")
                // Träwelling will wissen, wer anfragt: Name, Version und eine Mailadresse.
                header(HttpHeaders.UserAgent, TRAEWELLING_USER_AGENT)
                // Nicht "build" nennen: Das ist schon eine Methode von HttpRequestBuilder und gewinnt, still und leise.
                // Dann landet jeder Parameter im Nirgendwo, wie ein Fahrgast im falschen Zugteil.
                configure()
            }.also { status = it.status.value }
            } catch (e: ResponseException) {
                status = e.response.status.value
                if (status == 429) {
                    val pause = overload.start(e.response.headers[HttpHeaders.RetryAfter])
                    DebugLog.w("trwl", "429, no requests for ${pause.inWholeSeconds} s")
                }
                throw e
            } finally {
                TraewellingHealth.end((System.nanoTime() - started) / 1_000_000, status)
            }
        }
        return try {
            try {
                send(token())
            } catch (e: ResponseException) {
                if (e.response.status != HttpStatusCode.Unauthorized) throw e
                DebugLog.w("trwl", "${method.value} $path → 401, retrying with a fresh token")
                send(token(forceNew = true))
            }
        } catch (e: ResponseException) {
            val text = runCatching { e.response.bodyAsText() }.getOrNull()
            val message = text?.let { runCatching { json.decodeFromString<TrwlMessage>(it).message }.getOrNull() }
            DebugLog.w("trwl", "${method.value} $path → ${e.response.status.value}: ${text?.take(600)}")
            throw TraewellingException(e.response.status.value, message ?: "Träwelling: HTTP ${e.response.status.value}", text)
        } catch (e: java.io.IOException) {
            DebugLog.w("trwl", "${method.value} $path → offline", e)
            throw TraewellingException(0, e.message ?: "offline")
        }
    }

    suspend inline fun <reified T> get(path: String, noinline configure: HttpRequestBuilder.() -> Unit = {}): T =
        call(HttpMethod.Get, path, configure = configure).body()

    /** Für Beiwerk (Mitfahrende, Likes unter Karten): stellt sich hinten an, damit Seiten und Tipps nie warten. */
    suspend inline fun <reified T> getInBackground(path: String, noinline configure: HttpRequestBuilder.() -> Unit = {}): T =
        call(HttpMethod.Get, path, background = true, configure = configure).body()

    @kotlinx.serialization.Serializable
    private data class TrwlMessage(val message: String? = null)
}

/**
 * Höchstens [perWindow] Anfragen in [window]. Träwelling erlaubt 500 in 5 Minuten; mit demselben Fenster darf ein
 * großes Profil kurz viel holen, solange es danach ruhiger wird. Ein Minutenlimit ließ solche Seiten halb leer stehen.
 */
class RequestLimiter(
    private val perWindow: Int,
    private val reserved: Int = perWindow / 3,
    private val window: Duration = 5.minutes,
    private val now: () -> kotlin.time.Instant = { Clock.System.now() },
) {
    private val mutex = Mutex()
    private val recent = ArrayDeque<kotlin.time.Instant>()

    /**
     * [background]: darf die letzten [reserved] Plätze nicht nehmen. Sonst blockieren beim schnellen Scrollen die
     * Mitfahrer-Abfragen der Karten die nächste Seite, und der Feed hängt. Wie ein Güterzug vor dem ICE.
     */
    suspend fun acquire(background: Boolean = false) {
        val limit = if (background) perWindow - reserved else perWindow
        while (true) {
            val wait = mutex.withLock {
                val now = now()
                while (recent.isNotEmpty() && recent.first() <= now - window) recent.removeFirst()
                if (recent.size < limit) {
                    recent.addLast(now)
                    null
                } else {
                    recent[recent.size - limit] + window - now
                }
            } ?: return
            delay(wait)
        }
    }
}
