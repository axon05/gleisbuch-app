package io.github.axon05.gleisbuch.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Wie es Träwelling gerade geht, aus Sicht dieser App: offene Anfragen, wie lange die letzte dauerte, letzter Fehler.
 * Füttert den Streifen hinter der Statusleiste (ui/SyncEdge). Keine Pfade, keine Tokens: nur Zahlen und Zeiten.
 */
object TraewellingHealth {
    data class State(
        val inFlight: Int = 0,
        /** Seit wann ununterbrochen mindestens eine Anfrage offen ist (ms seit Start), sonst null. */
        val busySince: Long? = null,
        val lastMs: Long = 0,
        val lastAt: Long = 0,
        /** Letzter Fehler: HTTP-Status oder 0 für kein Netz; null nach einer erfolgreichen Antwort. */
        val error: Int? = null,
        val errorAt: Long = 0,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun begin() = _state.update { it.copy(inFlight = it.inFlight + 1, busySince = it.busySince ?: now()) }

    fun end(ms: Long, status: Int) = _state.update {
        val left = (it.inFlight - 1).coerceAtLeast(0)
        val failed = status == 0 || status >= 400 && status != 404 && status != 409 && status != 422
        it.copy(
            inFlight = left,
            busySince = if (left == 0) null else it.busySince,
            lastMs = ms,
            lastAt = now(),
            error = if (failed) status else null,
            errorAt = if (failed) now() else it.errorAt,
        )
    }

    /** Erneuerung des Tokens gescheitert: zählt wie eine Antwort mit diesem Status. */
    fun authFailed(status: Int) = _state.update { it.copy(error = status, errorAt = now()) }

    private fun now() = android.os.SystemClock.elapsedRealtime()
}
