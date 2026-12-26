package io.github.axon05.gleisbuch.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.axon05.gleisbuch.shared.TraewellingAccessToken
import io.github.axon05.gleisbuch.shared.User
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import io.github.axon05.gleisbuch.shared.UserSummary
import javax.inject.Inject
import javax.inject.Singleton

// Eigene Datei für die Sitzung, getrennt von den Einstellungen: Abmelden löscht nur diese.
private val Context.session by preferencesDataStore(name = "session")

// Der Demomodus merkt sich seine Sachen woanders, die echte Anmeldung rührt er nicht an.
private val Context.demoSession by preferencesDataStore(name = "demo_session")

/** Eine Anmeldung: Token für den Server und das eigene Konto. */
data class Session(val token: String, val user: User)

/** Hält die Anmeldung auf dem Gerät. Ohne Sitzung zeigt die App nur den Anmeldebildschirm. */
@Singleton
class SessionStore @Inject constructor(@ApplicationContext private val context: Context) {

    private val store = if (DemoMode.on) context.demoSession else context.session

    private val tokenKey = stringPreferencesKey("token")
    private val userKey = stringPreferencesKey("user")
    private val traewellingKey = stringPreferencesKey("traewelling")
    private val pendingSecretKey = stringPreferencesKey("pending_secret")

    val session: Flow<Session?> = store.data.map { prefs ->
        if (DemoMode.on) return@map DemoMode.session
        val token = prefs[tokenKey] ?: return@map null
        val user = prefs[userKey]?.let { runCatching { Json.decodeFromString<User>(it) }.getOrNull() } ?: return@map null
        Session(token, user)
    }

    suspend fun token(): String? = session.first()?.token

    suspend fun save(session: Session) {
        store.edit {
            it.remove(expiredKey)
            it[tokenKey] = session.token
            it[userKey] = Json.encodeToString(session.user)
        }
    }

    /** Das kurzlebige Träwelling-Token, mit dem die App direkt bei Träwelling anfragt. */
    suspend fun traewelling(): TraewellingAccessToken? = if (DemoMode.on) DemoMode.token else
        store.data.first()[traewellingKey]?.let { runCatching { Json.decodeFromString<TraewellingAccessToken>(it) }.getOrNull() }

    suspend fun saveTraewelling(token: TraewellingAccessToken?) {
        store.edit {
            if (token == null) it.remove(traewellingKey) else it[traewellingKey] = Json.encodeToString(token)
        }
    }

    /**
     * Das Geheimnis einer begonnenen Anmeldung. Liegt auf der Platte statt im Speicher, weil Android die App
     * beenden darf, während man im Browser-Tab bei Träwelling ist.
     */
    suspend fun pendingSecret(): String? = store.data.first()[pendingSecretKey]

    suspend fun savePendingSecret(secret: String?) {
        store.edit { if (secret == null) it.remove(pendingSecretKey) else it[pendingSecretKey] = secret }
    }

    private val visibilityKey = androidx.datastore.preferences.core.intPreferencesKey("default_visibility")

    /**
     * Zuletzt bekannte Standard-Sichtbarkeit des Kontos, für Check-ins ohne Netz davor. Liegt bei der Sitzung, damit
     * sie mit dem Abmelden verschwindet und nie für das nächste Konto gilt.
     */
    suspend fun knownVisibility(): Int? = store.data.first()[visibilityKey]

    suspend fun saveVisibility(value: Int) {
        store.edit { it[visibilityKey] = value }
    }

    private val seenKey = stringPreferencesKey("notifications_seen")

    /** Zeitpunkt der neuesten schon gemeldeten Benachrichtigung (ISO 8601); null vor dem ersten Mal. */
    suspend fun notificationsSeen(): String? = store.data.first()[seenKey]

    suspend fun saveNotificationsSeen(at: String) {
        store.edit { it[seenKey] = at }
    }

    private val searchedKey = stringPreferencesKey("people_searched")

    /** Zuletzt gesuchte Reisende, neueste zuerst. Bei der Sitzung, damit sie mit dem Abmelden verschwinden. */
    val searched: Flow<List<UserSummary>> = store.data.map { prefs ->
        prefs[searchedKey]?.let { runCatching { Json.decodeFromString<List<UserSummary>>(it) }.getOrNull() }.orEmpty()
    }

    suspend fun saveSearched(people: List<UserSummary>) {
        store.edit { if (people.isEmpty()) it.remove(searchedKey) else it[searchedKey] = Json.encodeToString(people) }
    }

    private val greetingKey = stringPreferencesKey("greeting")

    /** Was die Begrüßung vom letzten Öffnen weiß. Bei der Sitzung, damit es mit dem Abmelden verschwindet. */
    suspend fun greeting(): io.github.axon05.gleisbuch.app.ui.start.GreetingMemory =
        store.data.first()[greetingKey]?.let { runCatching { Json.decodeFromString<io.github.axon05.gleisbuch.app.ui.start.GreetingMemory>(it) }.getOrNull() } ?: io.github.axon05.gleisbuch.app.ui.start.GreetingMemory()

    suspend fun saveGreeting(memory: io.github.axon05.gleisbuch.app.ui.start.GreetingMemory) {
        // Inzwischen abgemeldet? Dann nichts mehr ablegen.
        store.edit { if (DemoMode.on || it[tokenKey] != null) it[greetingKey] = Json.encodeToString(memory) }
    }

    private val expiredKey = androidx.datastore.preferences.core.booleanPreferencesKey("expired")

    /** Die letzte Anmeldung ist abgelaufen oder wurde widerrufen: Dann reicht der kurze Weg zurück, ohne Vorstellung der App. */
    val expired: Flow<Boolean> = store.data.map { it[expiredKey] ?: false }

    /** Wie [clear], nur weiß die Anmeldeseite danach, warum man wieder dort ist. */
    suspend fun expire() {
        store.edit { it.clear(); it[expiredKey] = true }
    }

    suspend fun clear() {
        store.edit { it.clear() }
    }
}
