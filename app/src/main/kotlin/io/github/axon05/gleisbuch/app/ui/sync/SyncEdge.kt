package io.github.axon05.gleisbuch.app.ui.sync

import io.github.axon05.gleisbuch.app.BuildConfig
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.runtime.collectAsState
import io.github.axon05.gleisbuch.app.autopilot.AutopilotController
import io.github.axon05.gleisbuch.app.data.TraewellingHealth
import kotlinx.coroutines.delay

/** Was der Streifen zeigt: Farbe, wie voll der Balken ist (0..1), ob er pulsiert. */
data class SyncLook(val color: Color, val fill: Float, val pulse: Boolean)

/**
 * Entscheidet aus Träwelling-Zustand, Simulator-Gleichlauf und offenem Check-in, ob und wie der Streifen erscheint.
 * null = alles gut, nichts zeigen. Reine Funktion, damit sie testbar bleibt wie ein Fahrplan, der stimmt.
 */
fun syncLook(
    health: TraewellingHealth.State,
    sync: AutopilotController.Sync,
    simulating: Boolean,
    journeyRunning: Boolean,
    nowMs: Long,
): SyncLook? {
    val errorFresh = health.error != null && nowMs - health.errorAt < 60_000
    // Rot: Anmeldung abgelaufen oder widerrufen. Ohne Eingreifen geht kein Check-in durch.
    if (errorFresh && health.error in setOf(401, 403)) return SyncLook(Color(0xFFE5484D), 1f, false)
    // Orange: Träwelling bremst uns (zu viele Anfragen). Wartet von selbst ab.
    if (errorFresh && health.error == 429) return SyncLook(Color(0xFFF76B15), 1f - ((nowMs - health.errorAt) / 60_000f), false)
    if (sync.sendingCheckIn) return SyncLook(Color(0xFF3E8ED0), 1f, true)
    if (journeyRunning || simulating) {
        // Grau: kein Netz. Der Autopilot fährt mit dem gespeicherten Fahrplan weiter.
        if (errorFresh && health.error == 0) return SyncLook(Color(0xFF7C8A96), 1f, false)
        // Gelb: Anfragen hängen. Balken füllt sich bis 10 s.
        val busy = health.busySince?.let { nowMs - it } ?: 0
        if (busy > 3_000) return SyncLook(Color(0xFFFFB224), (busy / 10_000f).coerceIn(0f, 1f), false)
    }
    if (simulating) {
        // Simulation: immer sichtbar. Grün im Gleichlauf, dann gelb und orange mit dem Rückstand der App.
        val lag = if (sync.simSent != null && sync.processed != null) (sync.simSent - sync.processed).inWholeSeconds.coerceAtLeast(0) else 0
        val color = when {
            lag > 60 -> Color(0xFFF76B15)
            lag > 20 -> Color(0xFFFFB224)
            else -> Color(0xFF30A46C)
        }
        return SyncLook(color, (lag / 120f).coerceIn(0.02f, 1f), false)
    }
    return null
}

/**
 * Schmaler Streifen am oberen Rand, hinter der Statusleiste: Farbe für den Zustand, dünner Balken für den Rückstand.
 * Kein Text: Dort sitzen Uhr, Symbole und das Kameraloch. Für Nutzer nur bei Problemen, in der Simulation immer.
 */
@Composable
fun SyncEdge(controller: AutopilotController) {
    val health by TraewellingHealth.state.collectAsState()
    val sync by controller.sync.collectAsState()
    val simulating by controller.simulation.collectAsState()
    val journey by controller.state.collectAsState()
    // Viermal pro Sekunde neu bewerten: "hängt seit 3 s" ändert sich auch ohne neues Ereignis.
    val now by produceState(android.os.SystemClock.elapsedRealtime()) {
        while (true) {
            delay(250)
            value = android.os.SystemClock.elapsedRealtime()
        }
    }
    // Die Testversion simuliert nur das Buchen; ihre Leiste trägt schon eine eigene Farbe.
    val look = syncLook(health, sync, simulating && !BuildConfig.TRIAL, journey != null, now)
    // Langsame Übergänge wie überall in der App: kein Blinken, ein Farbwechsel wie ein Signal, das umspringt.
    val color by animateColorAsState(look?.color ?: Color.Transparent, tween(900), label = "syncColor")
    val fill by animateFloatAsState(look?.fill ?: 0f, tween(700), label = "syncFill")
    val pulse = if (look?.pulse == true) 0.55f + 0.45f * kotlin.math.abs(kotlin.math.sin(now / 400.0)).toFloat() else 1f
    Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars)) {
        Canvas(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars)) {
            if (color.alpha == 0f) return@Canvas
            // Schleier von oben, nach unten auslaufend: färbt die Statusleiste, ohne die Symbole zu verdecken.
            drawRect(Brush.verticalGradient(listOf(color.copy(alpha = 0.55f * color.alpha * pulse), color.copy(alpha = 0.12f * color.alpha))))
            // Balken an der Unterkante: wie weit hinterher (Simulation) oder wie lange es schon hängt.
            val y = size.height - 1.5f
            drawLine(color.copy(alpha = 0.25f), Offset(0f, y), Offset(size.width, y), strokeWidth = 3f)
            drawLine(color.copy(alpha = pulse), Offset(0f, y), Offset(size.width * fill, y), strokeWidth = 3f, cap = StrokeCap.Round)
        }
    }
}
