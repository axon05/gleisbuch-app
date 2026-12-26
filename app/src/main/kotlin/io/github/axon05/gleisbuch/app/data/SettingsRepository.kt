package io.github.axon05.gleisbuch.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.axon05.gleisbuch.app.autopilot.JourneySetup
import io.github.axon05.gleisbuch.app.ui.theme.ThemeChoice
import kotlinx.serialization.json.Json
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

// Eine Datei für alle App-Einstellungen. DataStore schreibt asynchron und sicher, anders als SharedPreferences.
private val Context.settings by preferencesDataStore(name = "settings")

/** Was nach der Anmeldung einmal eingerichtet wird: gleich danach das Konto, der Autopilot erst beim ersten Öffnen. */
enum class Welcome { Account, Autopilot }

/** Einstellungen, die auf dem Gerät bleiben, z. B. das gewählte Design. */
@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext private val context: Context) {

    private val themeKey = stringPreferencesKey("theme")

    /** Das gewählte Design. Unbekannte Werte (z. B. aus einer späteren Version) fallen auf Nachtgleis zurück. */
    val theme: Flow<ThemeChoice> = context.settings.data.map { prefs ->
        prefs[themeKey]?.let { name -> ThemeChoice.entries.firstOrNull { it.name == name } } ?: ThemeChoice.NACHTGLEIS
    }

    suspend fun setTheme(choice: ThemeChoice) {
        context.settings.edit { it[themeKey] = choice.name }
    }


    private val modelKey = booleanPreferencesKey("autopilot_model")

    /**
     * Autopilot entscheidet mit dem Modell der ganzen Fahrt (docs/DEVELOPERS.md). An, weil es in allen
     * Testfahrten öfter und nie falsch eincheckt; aus heißt: die alten Regeln, das Modell läuft nur mit.
     */
    val autopilotModel: Flow<Boolean> = context.settings.data.map { it[modelKey] ?: true }

    suspend fun setAutopilotModel(on: Boolean) {
        context.settings.edit { it[modelKey] = on }
    }

    private val tagKey = booleanPreferencesKey("autopilot_tag")

    /** Check-ins des Autopiloten bei Träwelling mit einem Tag kennzeichnen. An, bis der Nutzer es ausschaltet. */
    val autopilotTag: Flow<Boolean> = context.settings.data.map { it[tagKey] ?: true }

    suspend fun setAutopilotTag(on: Boolean) {
        context.settings.edit { it[tagKey] = on }
    }

    private val welcomeKey = stringSetPreferencesKey("welcome_open")
    private val welcomeUserKey = stringPreferencesKey("welcome_user")

    /** Was noch einzurichten ist. Leer für alle, die schon angemeldet waren, bevor es das gab. */
    val welcome: Flow<Set<Welcome>> = context.settings.data.map { prefs ->
        prefs[welcomeKey].orEmpty().mapNotNull { name -> Welcome.entries.firstOrNull { it.name == name } }.toSet()
    }

    /** Nach der Anmeldung. Dasselbe Konto noch einmal wird nicht wieder gefragt, außer mit [again]. */
    suspend fun startWelcome(user: String, again: Boolean = false) {
        context.settings.edit {
            if (!again && it[welcomeUserKey] == user) return@edit
            it[welcomeUserKey] = user
            it[welcomeKey] = Welcome.entries.map { w -> w.name }.toSet()
        }
    }

    suspend fun reopenWelcome(step: Welcome) {
        context.settings.edit { it[welcomeKey] = it[welcomeKey].orEmpty() + step.name }
    }

    suspend fun finishWelcome(step: Welcome) {
        context.settings.edit { it[welcomeKey] = it[welcomeKey].orEmpty() - step.name }
    }

    private val lastSetupKey = stringPreferencesKey("autopilot_last_setup")
    private val json = Json { ignoreUnknownKeys = true }

    /** Angaben der letzten Autopilot-Fahrt, für "Wie letztes Mal". null: noch keine. */
    val lastSetup: Flow<JourneySetup?> = context.settings.data.map { prefs ->
        prefs[lastSetupKey]?.let { runCatching { json.decodeFromString<JourneySetup>(it) }.getOrNull() }
    }

    suspend fun setLastSetup(setup: JourneySetup) {
        context.settings.edit { it[lastSetupKey] = json.encodeToString(JourneySetup.serializer(), setup) }
    }

    private val purposeKey = intPreferencesKey("checkin_purpose")

    /** Anlass, der beim Einchecken vorgewählt ist: 0 privat, 1 dienstlich, 2 Arbeitsweg. */
    val defaultPurpose: Flow<Int> = context.settings.data.map { it[purposeKey] ?: 0 }

    suspend fun setDefaultPurpose(value: Int) {
        context.settings.edit { it[purposeKey] = value }
    }

    private val tootKey = booleanPreferencesKey("checkin_toot")

    /** Neue Check-ins auch bei Mastodon posten. Aus, bis der Nutzer es einschaltet. */
    val toot: Flow<Boolean> = context.settings.data.map { it[tootKey] ?: false }

    suspend fun setToot(on: Boolean) {
        context.settings.edit { it[tootKey] = on }
    }

    private val defaultTagsKey = stringPreferencesKey("default_tags")

    /** Tags, die jeder neue Check-in von selbst bekommt, je nach Verkehrsmittel. */
    val defaultTags: Flow<List<DefaultTag>> = context.settings.data.map { prefs ->
        prefs[defaultTagsKey]?.let { runCatching { json.decodeFromString<List<DefaultTag>>(it) }.getOrNull() }.orEmpty()
    }

    suspend fun setDefaultTags(tags: List<DefaultTag>) {
        context.settings.edit { it[defaultTagsKey] = json.encodeToString(tags) }
    }

    private val notifyKey = booleanPreferencesKey("notify_traewelling")

    /** Likes, Follower und Mitfahrende als Benachrichtigung zeigen. Aus, bis der Nutzer es einschaltet. */
    val notify: Flow<Boolean> = context.settings.data.map { it[notifyKey] ?: false }

    suspend fun setNotify(on: Boolean) {
        context.settings.edit { it[notifyKey] = on }
    }

    private val liveRideKey = booleanPreferencesKey("notify_live_ride")

    /** Die laufende Fahrt als Live-Benachrichtigung zeigen. */
    val liveRide: Flow<Boolean> = context.settings.data.map { it[liveRideKey] ?: true }

    suspend fun setLiveRide(on: Boolean) {
        context.settings.edit { it[liveRideKey] = on }
    }

    private val greetingKey = booleanPreferencesKey("greeting_film")

    /** Der kurze Film beim Öffnen der App. An, bis der Nutzer ihn ausschaltet. */
    val greeting: Flow<Boolean> = context.settings.data.map { it[greetingKey] ?: true }

    suspend fun setGreeting(on: Boolean) {
        context.settings.edit { it[greetingKey] = on }
    }

    private val coRidersKey = booleanPreferencesKey("co_riders")

    /** Mitfahrer per Bluetooth (Teil B). Aus, bis der Nutzer es einschaltet. */
    val coRiders: Flow<Boolean> = context.settings.data.map { it[coRidersKey] ?: false }

    suspend fun setCoRiders(on: Boolean) {
        context.settings.edit { it[coRidersKey] = on }
    }
}
