package io.github.axon05.gleisbuch.app.live

import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.Instant

/** Die gerade simulierte Fahrt (Entwicklermenü, adb). Der Feed-Kopf zeigt sie wie eine echte. */
/**
 * Bühnenmodus (nur über adb im Debug-Build): Die App zeigt nur das Titel-Widget auf reinem Magenta,
 * ohne Feed, Navigation und Schleier. Zum Freistellen von Animationen für GIFs und Videos.
 */
object StageMode {
    val on = MutableStateFlow(false)

    /** Nur für Fotos: blendet die Hinweise auf eine Simulation aus. Setzen kann das nur die Entwicklerversion. */
    val photo = MutableStateFlow(false)
}

object LiveRideState {
    /** Check-in des Autopiloten ohne bekannten Ausstieg. Bei Träwelling steht dafür die Endstation. */
    val openEnd = MutableStateFlow<Long?>(null)

    /** Nur Debug: Zustand des Autopilot-Knopfs zum Ansehen (LIVE_SIM --es button listening|asking|riding|off). */
    val simButton = MutableStateFlow<io.github.axon05.gleisbuch.app.ui.navigation.AutopilotBadge?>(null)

    /** Nur Debug: vorgegebenes Tempo statt GPS (LIVE_SIM --ei kmh 87). */
    val simKmh = kotlinx.coroutines.flow.MutableStateFlow<Int?>(null)

    val simulated = MutableStateFlow<LiveRide?>(null)

    /** Start und Zeitraffer der Simulation; ohne Simulation läuft die Uhr normal. */
    @Volatile var simStart: Instant? = null
    @Volatile var simSpeed: Int = 1

    /** Nur Debug: Uhr der Live-Seite verschieben, um sie mit einer alten Fahrt anzusehen (MainActivity --el live <id>). */
    @Volatile var shift: kotlin.time.Duration = kotlin.time.Duration.ZERO

    fun clock(real: Instant): Instant {
        if (simulated.value == null) return real + shift
        val start = simStart ?: return real
        return start + (real - start) * simSpeed
    }
}
