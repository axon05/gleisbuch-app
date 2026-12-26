package io.github.axon05.gleisbuch.app.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.axon05.gleisbuch.app.data.AccountRepository
import io.github.axon05.gleisbuch.app.data.LoginFailedException
import io.github.axon05.gleisbuch.app.data.LoginReturns
import io.github.axon05.gleisbuch.app.data.ServerRejectedException
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.delay

/** Warum die Anmeldung nicht geklappt hat. */
enum class AuthProblem { CANCELLED, SUSPENDED, TRAEWELLING, EXPIRED, OFFLINE }

data class AuthUiState(
    val busy: Boolean = false, val problem: AuthProblem? = null, val serverMessage: String? = null,
    /** Der Browser ist offen oder war es gerade: Die App wartet auf Träwellings Antwort. */
    val waiting: Boolean = false,
)

/** So lange darf die Antwort nach der Rückkehr noch auf sich warten lassen, dann gilt die Anmeldung als abgebrochen. */
internal const val RETURN_GRACE = 2_500L

/**
 * Anmelden über Träwelling. Startet die Anmeldung, der Bildschirm öffnet die Adresse im Browser-Tab,
 * und wenn der Rücksprung kommt, wird er hier eingelöst. Danach wechselt die App von selbst, weil die Sitzung da ist.
 */
@HiltViewModel
class AuthViewModel @Inject constructor(
    private val returns: LoginReturns,
    private val direct: io.github.axon05.gleisbuch.app.data.DirectTraewelling,
    private val sessions: io.github.axon05.gleisbuch.app.data.SessionStore,
) : ViewModel() {

    private val _state = MutableStateFlow(AuthUiState())
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    /** Adressen, die der Bildschirm im Browser-Tab öffnen soll. */
    private val _open = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val open: SharedFlow<String> = _open.asSharedFlow()

    /** Ob man den Anmeldebildschirm gerade sieht oder noch im Browser ist. */
    private val visible = MutableStateFlow(false)

    fun onVisible(now: Boolean) {
        visible.value = now
    }

    /** Nach einer abgelaufenen Anmeldung kommt gleich die letzte Seite. null: noch nicht gelesen. */
    val expired: StateFlow<Boolean?> = sessions.expired.map { it || preview == "AGAIN" }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    companion object {
        /** Nur Debug: eine Störung oder das Warten ansehen, ohne sich anzumelden (siehe docs/DEVELOPERS.md). */
        var preview: String? = null
    }

    init {
        preview?.let { p -> _state.value = if (p == "WAITING") AuthUiState(waiting = true) else if (p == "BUSY") AuthUiState(busy = true) else AuthUiState(problem = AuthProblem.entries.firstOrNull { it.name == p }) }
        // Wer den Browser schließt, ohne sich anzumelden, bekommt keine Antwort von Träwelling. Nach kurzer Zeit sagt die App das.
        viewModelScope.launch {
            visible.collectLatest { seen ->
                if (!seen) return@collectLatest
                if (!_state.value.waiting || preview != null) return@collectLatest
                // Beim Öffnen des Browsers ist die Seite noch einen Moment zu sehen; der Wechsel in den Hintergrund bricht das Warten ab.
                delay(RETURN_GRACE)
                _state.update { if (it.waiting && !it.busy) AuthUiState(problem = AuthProblem.CANCELLED) else it }
            }
        }
        viewModelScope.launch {
            // Erst einlösen, wenn die App wieder vorn ist: Wer im Browser länger braucht (Passwort tippen), dessen App
            // liegt im Hintergrund, und dort sperrt Android ihr das Internet. Bis dahin bleibt der Rücksprung im
            // Briefkasten, denn Android legt für die Rückkehr oft einen zweiten Anmeldebildschirm an, und nur der
            // sichtbare darf ihn abholen.
            combine(returns.pending, visible) { ret, seen -> ret.takeIf { seen } }.filterNotNull().collect { ret ->
                if (!returns.pending.compareAndSet(ret, null)) return@collect
                _state.value = AuthUiState(busy = true)
                runCatching {
                    direct.complete(ret.code, ret.state, ret.error, sessions)
                }.onFailure(::fail)
            }
        }
    }

    /** Öffnet die Anmeldeseite von Träwelling. Eine andere [clientId] kommt nur aus dem versteckten Testfeld. */
    fun start(clientId: String = io.github.axon05.gleisbuch.app.data.DirectTraewelling.CLIENT_ID) {
        if (_state.value.busy) return
        _state.value = AuthUiState(busy = true)
        viewModelScope.launch {
            // Im Demomodus nie zu Träwelling: Wer dort schon angemeldet ist, käme ohne Rückfrage mit einer echten Anmeldung zurück.
            runCatching { if (io.github.axon05.gleisbuch.app.data.DemoMode.on) "https://gleisbuch.de/" else direct.authorizeUrl(clientId) }
                .onSuccess {
                    _open.emit(it)
                    // Der Knopf ist wieder frei: Wer den Tab ohne Anmeldung schließt, soll neu starten können.
                    _state.value = AuthUiState(waiting = true)
                }
                .onFailure(::fail)
        }
    }

    private fun fail(e: Throwable) {
        _state.value = when (e) {
            is LoginFailedException -> AuthUiState(
                problem = when (e.reason) {
                    "access_denied" -> AuthProblem.CANCELLED
                    "suspended" -> AuthProblem.SUSPENDED
                    "traewelling_failed" -> AuthProblem.TRAEWELLING
                    else -> AuthProblem.EXPIRED
                },
            )
            is ServerRejectedException -> AuthUiState(problem = AuthProblem.EXPIRED, serverMessage = e.message)
            // "Verbindung prüfen" nur, wenn wirklich das Netz fehlt. Im Debug-Build den echten Grund zeigen.
            else -> AuthUiState(
                problem = if (e is java.io.IOException) AuthProblem.OFFLINE else AuthProblem.TRAEWELLING,
                serverMessage = if (io.github.axon05.gleisbuch.app.BuildConfig.DEBUG) "${e.javaClass.simpleName}: ${e.message}".take(400) else null,
            )
        }
    }
}
