package io.github.axon05.gleisbuch.app.data

import android.app.ActivityManager
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.http.HttpMethod
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/** Abmelden und alles vergessen. Das Konto selbst gehört Träwelling, Gleisbuch hat keins. */
@Singleton
class AccountRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val sessions: SessionStore,
    private val traewelling: TraewellingApi,
    private val direct: DirectTraewelling,
) {
    /** Träwelling macht das Token ungültig, die App vergisst es. Ohne Netz ist man danach trotzdem lokal abgemeldet. */
    suspend fun logout() {
        // Im Demomodus heißt Abmelden: Demo beenden. Die echte Anmeldung bleibt.
        if (DemoMode.on) return DemoMode.switch(context, false)
        revoke()
        direct.forget()
        sessions.clear()
    }

    /**
     * Löscht alles, was Gleisbuch auf diesem Gerät gespeichert hat, wie "Daten löschen" in den Android-Einstellungen:
     * Anmeldung, Einstellungen, Verlauf, Protokolle, Bilder. Android beendet die App dabei. Check-ins bei Träwelling bleiben.
     */
    suspend fun eraseEverything() {
        if (DemoMode.on) return DemoMode.switch(context, false)
        revoke()
        context.getSystemService(ActivityManager::class.java).clearApplicationUserData()
    }

    private suspend fun revoke() {
        withTimeoutOrNull(5.seconds) { runCatching { traewelling.call(HttpMethod.Post, "/v1/auth/logout") } }
    }
}

/** Die Anmeldung kam mit einem Fehler zurück: access_denied oder invalid_request. */
class LoginFailedException(val reason: String) : Exception(reason)

/** Der Rücksprung aus dem Browser-Tab, so wie er in der App ankommt. */
data class LoginReturn(val code: String?, val error: String?, val state: String? = null)

/**
 * Briefkasten zwischen [DirectTraewelling] (prüft den Rücksprung) und dem Anmeldebildschirm.
 * Ein StateFlow, damit nichts verloren geht, wenn der Bildschirm erst nach dem Rücksprung entsteht.
 */
@Singleton
class LoginReturns @Inject constructor() {
    val pending = kotlinx.coroutines.flow.MutableStateFlow<LoginReturn?>(null)
}
