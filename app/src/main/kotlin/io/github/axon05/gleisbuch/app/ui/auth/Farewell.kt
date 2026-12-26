package io.github.axon05.gleisbuch.app.ui.auth

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.ui.autopilot.beat
import io.github.axon05.gleisbuch.app.ui.autopilot.inkOn
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import io.github.axon05.gleisbuch.app.ui.theme.pilotGreen
import kotlinx.coroutines.launch

/** Höhe des Lichtpunkts im Vorspann des Autopiloten. In ihn zieht sich der Schluss der Einrichtung zurück. */
internal const val PILOT_EYE = 0.46f

/** Das Ende der Einrichtung liegt über der ganzen App: Darunter wird die Seite getauscht, ohne dass man es sieht. */
class Farewell {
    internal class Run(val pilot: Boolean, val from: Float, val back: Boolean, val covered: () -> Unit)
    internal var run by mutableStateOf<Run?>(null)
    /** Wo auf der Startseite "Gleisbuch" steht, im Fenster. Dorthin fliegt der Schriftzug. */
    var title: Rect? = null
    /** Dort steht wirklich "Gleisbuch" und nicht gerade die laufende Fahrt. */
    var titled = true
    /** Der Film beim Öffnen läuft: Dann merken sich die Beiträge, wo ihr Profilbild steht. Dort landen die Gesichter. */
    var watching by mutableStateOf(false)
    /** So viele Beiträge darf die Startseite hinter der Begrüßung schon bauen. Jeder kostet zwei, drei Bilder: Der Film gibt sie frei, wenn die Kamera steht. */
    var cards by androidx.compose.runtime.mutableIntStateOf(Int.MAX_VALUE)
        internal set
    val posts = HashMap<Long, Rect>()
    /** Verdeckt gerade alles. Der Vorspann des Autopiloten wartet, bis das vorbei ist. */
    var covering by mutableStateOf(false)
        internal set

    /** [from]: Höhe, von der aus sich das Bild füllt. [covered]: Jetzt sieht man nichts mehr von der Seite darunter.
     * [back]: Es kommt vom Autopiloten, aus "Gleisbuch Autopilot" wird wieder "Gleisbuch". */
    internal fun start(pilot: Boolean, from: Float, back: Boolean = false, covered: () -> Unit) { if (run == null) { covering = true; run = Run(pilot, from, back, covered) } }
}

val LocalFarewell = staticCompositionLocalOf { Farewell() }

/**
 * Angekommen: Farbe flutet das Bild, das App-Icon springt auf, darunter "Gleisbuch". Geht es zum Autopiloten, wird aus
 * dem Icon sein Zeichen, unter "Gleisbuch" klappt "Autopilot" auf, und alles zieht sich in den Lichtpunkt zurück, mit
 * dem sein Vorspann beginnt. Sonst fliegt "Gleisbuch" nach oben und bleibt als Titel der Startseite stehen.
 */
@Composable
fun FarewellLayer(farewell: Farewell) {
    val run = farewell.run ?: return
    val haptics = rememberHaptics()
    val flood = remember(run) { Animatable(0f) }
    val pop = remember(run) { Animatable(0f) }
    val morph = remember(run) { Animatable(if (run.back) 1f else 0f) }
    val color = MaterialTheme.colorScheme.primary.let { own -> if (run.pilot) pilotGreen() else if (run.back) lerp(own, pilotGreen(), morph.value) else own }
    val ink = inkOn(color)
    val leave = remember(run) { Animatable(0f) }
    var word by remember(run) { mutableStateOf<Rect?>(null) }
    val onGround = MaterialTheme.colorScheme.onBackground
    val titleSize = MaterialTheme.typography.titleLarge.fontSize.value
    LaunchedEffect(run) {
        launch { beat(300); pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 220f)) }
        flood.animateTo(1f, tween(700, easing = NavMorphEasing))
        run.covered()
        beat(750)
        if (run.pilot) {
            haptics.press()
            morph.animateTo(1f, tween(900, easing = LinearEasing))
            haptics.confirm()
            beat(850)
        } else if (run.back) {
            haptics.press()
            morph.animateTo(0f, tween(800, easing = LinearEasing))
            beat(450)
        } else beat(150)
        haptics.swoosh()
        leave.animateTo(1f, tween(850, easing = NavMorphEasing))
        farewell.covering = false
        // Einen Moment stehen lassen: Der Vorspann malt seinen Punkt an genau dieselbe Stelle.
        beat(120)
        farewell.run = null
    }
    BoxWithConstraints(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { }) {
        val tall = maxHeight
        Canvas(Modifier.fillMaxSize()) {
            val reach = size.height * 1.1f
            val start = Offset(size.width / 2, size.height * run.from)
            val eye = Offset(size.width / 2, size.height * PILOT_EYE)
            val f = flood.value
            val out = leave.value
            if (out > 0f) {
                // Beim Autopiloten endet der Kreis so groß wie sein Knopf, sonst zieht er sich in den Titel zurück.
                val end = if (run.pilot) 48.dp.toPx() else 0f
                drawCircle(color, lerp(reach, end, out), if (run.pilot) eye else lerp(eye, farewell.title?.center ?: Offset(size.width / 2, 80.dp.toPx()), out))
            } else {
                for (r in 1..2) drawCircle(color.copy(alpha = 0.45f * (1f - f)), reach * f * (1f + r * 0.25f), start, style = Stroke(14.dp.toPx()))
                drawCircle(color, reach * f, start)
            }
        }
        val m = morph.value
        val turn = NavMorphEasing.transform((m / 0.7f).coerceAtMost(1f))
        Box(Modifier.fillMaxWidth().offset(y = tall * PILOT_EYE - 60.dp).graphicsLayer { scaleX = 0.4f + 0.6f * pop.value; scaleY = scaleX; alpha = pop.value.coerceIn(0f, 1f) }, contentAlignment = Alignment.Center) {
            // Das Icon tritt zurück, an derselben Stelle wächst das Zeichen des Autopiloten heran. Beide stehen gerade.
            Box(Modifier.size(120.dp).graphicsLayer { scaleX = 1f - 0.35f * turn; scaleY = scaleX; alpha = (1f - turn * 1.8f).coerceAtLeast(0f) * (1f - leave.value * 2f).coerceAtLeast(0f) }, contentAlignment = Alignment.Center) { AppIcon(112.dp) }
            if (run.pilot || run.back) Icon(Icons.Filled.AutoMode, contentDescription = null, tint = ink, modifier = Modifier.size(100.dp).graphicsLayer {
                // Erst beim Aufbruch rollt es, einmal ganz herum: So steht es am Ende wieder gerade.
                rotationZ = -360f * leave.value
                scaleX = (0.65f + 0.35f * turn) * lerp(1f, 0.4f, leave.value); scaleY = scaleX
                alpha = ((turn - 0.35f) * 2f).coerceIn(0f, 1f)
            })
        }
        val shrink = titleSize / MaterialTheme.typography.displayLarge.fontSize.value
        Column(
            Modifier.fillMaxWidth().offset(y = tall * PILOT_EYE + 76.dp).onGloballyPositioned { if (leave.value == 0f) word = it.boundsInRoot() }.graphicsLayer {
                val o = leave.value
                if (!run.pilot) {
                    // Der Schriftzug schrumpft auf Titelgröße und fliegt genau auf den echten; der übernimmt am Schluss.
                    val to = farewell.title?.center ?: Offset(size.width / 2, 80.dp.toPx())
                    // Er ist da, bevor der Kreis den echten Titel freigibt.
                    val left = 1f - (o / 0.86f).coerceAtMost(1f)
                    val f = 1f - left * left
                    alpha = pop.value.coerceIn(0f, 1f) * (1f - (o - 0.97f) / 0.03f).coerceIn(0f, 1f)
                    scaleX = lerp(1f, shrink, f); scaleY = scaleX
                    word?.let { translationX = (to.x - it.center.x) * f; translationY = (to.y - it.center.y) * f }
                    return@graphicsLayer
                }
                alpha = pop.value.coerceIn(0f, 1f) * (1f - o * 2.2f).coerceAtLeast(0f)
                scaleX = 1f - 0.7f * o; scaleY = scaleX
                translationY = -size.height * o
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val style = MaterialTheme.typography.displayLarge
            Text(stringResource(R.string.app_name), style = style, fontWeight = FontWeight.Bold, maxLines = 1, color = if (run.pilot) ink else lerp(ink, onGround, ((leave.value - 0.90f) / 0.06f).coerceIn(0f, 1f)))
            if (run.pilot || run.back && m > 0f) {
                // "Autopilot" klappt Buchstabe für Buchstabe auf, wie an der Anzeigetafel.
                val word = stringResource(R.string.header_autopilot)
                androidx.compose.foundation.layout.Row {
                    word.forEachIndexed { i, ch ->
                        Text("$ch", style = style, fontWeight = FontWeight.Bold, color = ink, modifier = Modifier.graphicsLayer {
                            val p = ((m - 0.25f - 0.045f * i) / 0.32f).coerceIn(0f, 1f)
                            rotationX = 90f * (1f - NavMorphEasing.transform(p)); alpha = if (p > 0f) 1f else 0f
                            cameraDistance = 12f * density
                        })
                    }
                }
            }
        }
    }
}
