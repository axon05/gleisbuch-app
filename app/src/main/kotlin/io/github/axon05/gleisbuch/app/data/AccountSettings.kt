package io.github.axon05.gleisbuch.app.data

import android.util.Base64
import io.github.axon05.gleisbuch.shared.TrwlData
import io.github.axon05.gleisbuch.shared.TrwlSettings
import io.github.axon05.gleisbuch.shared.TrwlVisibility
import io.ktor.client.call.body
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import javax.inject.Inject
import javax.inject.Singleton

private val settingsJson = Json { ignoreUnknownKeys = true }

/** Die Einstellungen, als wäre [patch] schon gespeichert. */
fun TrwlSettings.with(patch: JsonObject): TrwlSettings =
    settingsJson.decodeFromJsonElement(JsonObject(settingsJson.encodeToJsonElement(TrwlSettings.serializer(), this) as JsonObject + patch))

/** Eine Änderung an genau einem Feld. null geht ausdrücklich mit: So schaltet man "nach 30 Tagen verbergen" wieder ab. */
fun settingsPatch(field: String, value: Any?): JsonObject = JsonObject(
    mapOf(
        field to when (value) {
            null -> JsonNull
            is Boolean -> JsonPrimitive(value)
            is Number -> JsonPrimitive(value)
            else -> JsonPrimitive(value.toString())
        },
    ),
)

/** Warum eine Änderung nicht übernommen wurde. */
sealed interface SettingsError {
    data object Offline : SettingsError
    /** Der Anmeldung fehlt das Recht dafür: einmal neu anmelden. */
    data object SignInAgain : SettingsError
    /** Testmodus: Es geht absichtlich nichts an Träwelling. */
    data object Simulation : SettingsError
    /** Träwelling hat geantwortet, aber den alten Wert behalten. */
    data object NotApplied : SettingsError
    data class Rejected(val message: String) : SettingsError
}

/**
 * Hält Träwellings Einstellungen und die noch nicht bestätigten Änderungen auseinander. Angezeigt wird beides
 * zusammen, damit ein Schalter sofort umspringt; lehnt Träwelling ab, fällt nur diese eine Änderung wieder heraus.
 * Ohne Android und Netz, damit es sich testen lässt.
 */
class SettingsEditor(
    private val load: suspend () -> TrwlSettings,
    private val send: suspend (JsonObject) -> TrwlSettings,
    private val confirmed: suspend (TrwlSettings) -> Unit = {},
) {
    data class State(val saved: TrwlSettings? = null, val pending: List<JsonObject> = emptyList(), val failed: SettingsError? = null) {
        val shown: TrwlSettings? get() = saved?.let { pending.fold(it, TrwlSettings::with) }
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val _errors = MutableSharedFlow<SettingsError>(extraBufferCapacity = 8)
    val errors: SharedFlow<SettingsError> = _errors.asSharedFlow()

    // Eine nach der anderen: Zwei schnelle Tipps sollen in der getippten Reihenfolge ankommen.
    private val lock = Mutex()

    /** Neu laden. null bei Fehler; was schon da war, bleibt stehen. */
    suspend fun refresh(): TrwlSettings? = lock.withLock {
        try {
            load().also { accept(it) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _state.update { it.copy(failed = errorOf(e)) }
            null
        }
    }

    /** Ändern. Läuft zu Ende, auch wenn man die Seite dabei verlässt. */
    suspend fun change(patch: JsonObject): Boolean = withContext(NonCancellable) {
        _state.update { it.copy(pending = it.pending + patch) }
        lock.withLock {
            val result = runCatching { send(patch) }
            result.onSuccess { accept(it) }
            _state.update { s -> s.copy(pending = s.pending - patch) }
            val now = result.getOrNull()
            // Texte darf Träwelling zurechtschneiden (Leerzeichen, HTML); Schalter und Zahlen müssen stimmen.
            val ignored = now != null && patch.values.none { it is JsonPrimitive && it.isString } && now.with(patch) != now
            when {
                ignored -> _errors.emit(SettingsError.NotApplied)
                now == null -> _errors.emit(errorOf(result.exceptionOrNull()!!))
            }
            now != null && !ignored
        }
    }

    private suspend fun accept(settings: TrwlSettings) {
        _state.update { it.copy(saved = settings, failed = null) }
        confirmed(settings)
    }

    companion object {
        fun errorOf(e: Throwable): SettingsError = when {
            e is SimulationBlockedException -> SettingsError.Simulation
            e is TraewellingException && e.status == 0 -> SettingsError.Offline
            e is TraewellingException && (e.status == 401 || e.status == 403) -> SettingsError.SignInAgain
            else -> SettingsError.Rejected(e.message.orEmpty())
        }
    }
}

/** Die Einstellungen des Träwelling-Kontos: laden, ändern, Profilbild. */
@Singleton
class AccountSettings @Inject constructor(
    private val traewelling: TraewellingApi,
    private val sessions: SessionStore,
    private val social: SocialRepository,
) {
    private val editor = SettingsEditor(
        load = { traewelling.get<TrwlData<TrwlSettings>>("/v1/settings/profile").data },
        send = { patch ->
            traewelling.call(HttpMethod.Put, "/v1/settings/profile") {
                contentType(ContentType.Application.Json)
                setBody(patch)
            }.body<TrwlData<TrwlSettings>>().data
        },
        confirmed = ::remember,
    )
    val state = editor.state
    val errors = editor.errors

    suspend fun refresh(): TrwlSettings? = editor.refresh()

    suspend fun change(field: String, value: Any?): Boolean = editor.change(settingsPatch(field, value))

    /** Neues Profilbild, schon quadratisch und klein. */
    suspend fun setPicture(jpeg: ByteArray) {
        traewelling.call(HttpMethod.Post, "/v1/settings/profile-picture") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("image" to "data:image/jpeg;base64," + Base64.encodeToString(jpeg, Base64.NO_WRAP)))
        }
        refresh()
    }

    suspend fun removePicture() {
        traewelling.call(HttpMethod.Delete, "/v1/settings/profile-picture")
        refresh()
    }

    private suspend fun remember(settings: TrwlSettings) {
        settings.defaultStatusVisibility?.let { sessions.saveVisibility(it) }
        // Name und Bild stehen auch in der Sitzung, für Profil und Karte.
        val session = sessions.session.first() ?: return
        val user = session.user.copy(
            displayName = settings.displayName.ifBlank { session.user.displayName },
            avatarUrl = settings.profilePicture ?: session.user.avatarUrl,
            ownPicture = settings.profilePictureSet,
        )
        if (settings.username.equals(session.user.handle, ignoreCase = true) && user != session.user) sessions.save(session.copy(user = user))
    }
}

/**
 * Wer einen neuen Check-in sieht: der frische Standard des Kontos, sonst der zuletzt bekannte. Weiß die App gar
 * nichts, sieht ihn nur man selbst: Öffnen kann man später, zurückholen nicht.
 */
fun chooseVisibility(fresh: Int?, known: Int?): Int = fresh ?: known ?: TrwlVisibility.PRIVATE

/** Mastodon ist öffentlich genug: Nur was ohnehin jeder sehen darf, geht dorthin mit. */
fun mayToot(visibility: Int): Boolean = visibility == TrwlVisibility.PUBLIC || visibility == TrwlVisibility.UNLISTED

/** Womit Check-ins von Hand vorbelegt sind. Der Autopilot übernimmt davon nur die Sichtbarkeit. */
@Singleton
class CheckinDefaults @Inject constructor(
    private val account: AccountSettings,
    private val settings: SettingsRepository,
    private val sessions: SessionStore,
) {
    suspend fun visibility(): Int {
        // Kurz warten, dann mit dem Gemerkten weiter: Der Zug wartet auch nicht.
        val fresh = withTimeoutOrNull(4_000) { account.refresh() }?.defaultStatusVisibility
        return chooseVisibility(fresh, sessions.knownVisibility())
    }

    suspend fun purpose(): Int = settings.defaultPurpose.first()
    suspend fun toot(): Boolean = settings.toot.first()
    suspend fun tags(category: String?): Map<String, String> = tagsFor(settings.defaultTags.first(), category)
}
