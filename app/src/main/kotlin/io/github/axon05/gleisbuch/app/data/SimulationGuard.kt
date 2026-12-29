package io.github.axon05.gleisbuch.app.data

import io.github.axon05.gleisbuch.app.BuildConfig
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.HttpMethod

/**
 * Simulationsmodus: Solange der Autopilot-Simulator läuft, geht nichts Schreibendes an das echte Träwelling.
 * Kein Check-in, keine Zieländerung, kein Like, nichts. Lesen (Abfahrten, Fahrten, Halte) bleibt erlaubt, sonst
 * gäbe es kein echtes Netz zum Üben. Die Sperre sitzt im HTTP-Client selbst, damit auch ein Weg, an den heute
 * niemand denkt, nicht durchrutscht. Wie ein Sperrsignal: Wer drüberfährt, kommt nicht weit.
 */
object SimulationGuard {
    /** In der Testversion von Anfang an und für immer: Sie schreibt nie etwas zu Träwelling. */
    @Volatile var active: Boolean = BuildConfig.TRIAL
        set(value) { field = value || BuildConfig.TRIAL }

    /** Nur in der Testversion: nimmt Check-ins auf dem Handy an, statt sie abzulehnen. */
    @Volatile var local: LocalTraewelling? = null
}

/** Ein Träwelling auf dem Handy. Es sieht jede Anfrage zuerst und darf selbst nur lesend nach draußen. */
interface LocalTraewelling {
    fun takes(method: String, path: String): Boolean
    val interceptor: okhttp3.Interceptor
}

class SimulationBlockedException(method: String, path: String) :
    IllegalStateException("simulation mode: $method $path not sent to Träwelling")

/** Hält im Simulationsmodus jede Anfrage außer GET an, bevor sie das Gerät verlässt. */
val SimulationBlock = createClientPlugin("SimulationBlock") {
    onRequest { request, _ ->
        if (SimulationGuard.active && request.method != HttpMethod.Get && SimulationGuard.local?.takes(request.method.value, request.url.build().encodedPath) != true) {
            DebugLog.w("simulation", "blocked ${request.method.value} ${request.url.build().encodedPath}")
            throw SimulationBlockedException(request.method.value, request.url.build().encodedPath)
        }
    }
}
