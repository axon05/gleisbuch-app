package io.github.axon05.gleisbuch.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect

/**
 * Eine Ebene über der ganzen App, im selben Fenster. Für Morphs, die aus einem Element herauswachsen:
 * Ein Popup wäre ein eigenes Fenster mit eigenen Koordinaten (Statusleiste), dann rutscht der Morph.
 */
class OverlayHost {
    var content by mutableStateOf<(@Composable () -> Unit)?>(null)
    /** Der Autopilot füllt gerade die ganze App: Die Navigation weicht. [banner]: Höhe des Simulationsbalkens unten. */
    var cinema by mutableStateOf(false)
    var banner by mutableStateOf(androidx.compose.ui.unit.Dp(0f))
    /** Wo der Knopf des Autopiloten, sein Schriftzug und sein Netzplan liegen, im Fenster. Dazwischen morpht der Auftritt. */
    var autopilotButton: Rect? = null
    var autopilotTitle: Rect? = null
    var autopilotPlan: Rect? = null
    /** Gerade fährt ein Film zu einem Profil und landet gleich darin. */
    var arrival by mutableStateOf<io.github.axon05.gleisbuch.app.ui.user.ProfileArrival?>(null)
    /** In welcher Linienfarbe man wen zuletzt gesehen hat; in ihr fährt der Film zum Profil. */
    val tints = HashMap<String, androidx.compose.ui.graphics.Color>()
    /** Das eigene Bild in der Navigation, im Fenster: Von hier fliegt es ins Profil. */
    var myFace: Rect? = null
    /** Der Startknopf, aus dem sich das Gespräch öffnet. */
    var autopilotStart: Rect? = null
}

val LocalOverlayHost = staticCompositionLocalOf { OverlayHost() }

/** Ganz oben im Wurzel-Layout aufrufen; zeigt, was gerade eingehängt ist. */
@Composable
fun OverlayLayer(host: OverlayHost) {
    host.content?.invoke()
}
