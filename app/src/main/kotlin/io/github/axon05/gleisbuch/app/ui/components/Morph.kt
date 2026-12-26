package io.github.axon05.gleisbuch.app.ui.components

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope

/**
 * Gleisbuchs Morph: Ein Element wächst an Ort und Stelle zu etwas Größerem, auf einer weichen S-Kurve.
 * Dieselbe Kurve und Dauer für das Titel-Widget und für Karten, die sich zur Seite öffnen.
 * (Die steile Apple-Kurve 0.32, 0.72, 0, 1 war in der Bildanalyse nach 150 ms fast fertig.)
 */
val MorphEasing = CubicBezierEasing(0.5f, 0f, 0.15f, 1f)
const val MORPH_OPEN = 1_500
const val MORPH_CLOSE = 1_100

/**
 * Navigation darf nicht bremsen: Karten, die sich zur Seite öffnen, morphen in derselben Formsprache,
 * aber zügig (Material "emphasized decelerate"). Langsam sind nur Widget und Überblendungen.
 */
val NavMorphEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
const val NAV_MORPH = 420

// ---- Bewegungs-Bausteine: Jeder Bildschirm nimmt diese Werte, keiner erfindet eigene. (docs/MOTION.md) ----

/** Seitenwechsel: Unterseiten schieben sich herein (Dauer), alte Seite blendet etwas schneller aus. */
const val PAGE_IN = 300
const val PAGE_OUT = 220

/** Tab-Wechsel: kurze Überblendung, damit es nach Umschalten aussieht, nicht nach Reise. */
const val TAB_FADE_IN = 220
const val TAB_FADE_OUT = 160

/** Gestaffelte Buchstaben und Listen: jedes Element mit eigener Kurve, versetzt gestartet. */
val LetterEasing = CubicBezierEasing(0.33f, 0f, 0.15f, 1f)
const val STAGGER_ITEM = 30
const val STAGGER_MAX_ITEMS = 8

/** Antippen einer Fläche: drückt sich leicht ein und federt zurück. */
const val PRESS_SCALE = 0.94f
fun <T> pressSpring(): SpringSpec<T> = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium)

/** Kleine Sprünge (Herz, Icon in der Pille): von 0.7 auf 1 mit deutlichem Nachfedern. */
fun <T> popSpring(): SpringSpec<T> = spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMedium)

/** Gleitende Markierungen (Pillen-Indikator): schwingt kurz nach, wie ein Stromabnehmer am Fahrdraht. */
fun <T> slideSpring(): SpringSpec<T> = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)

/** Auf- und Zuklappen innerhalb einer Liste: weich, ohne Hüpfen. */
fun <T> expandSpring(): SpringSpec<T> = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)

/** Fortschritt (Fahrtbalken): folgt der Zeit langsam, ohne Sprünge bei jeder neuen Minute. */
fun <T> progressSpring(): SpringSpec<T> = spring(stiffness = 40f)

/** Fehler: Die Fläche schüttelt den Kopf, zweimal, 6 dp. */
const val SHAKE_DP = 6
const val SHAKE_MS = 360

/** Die SharedTransitionLayout um die Navigation; null, wo es keine gibt (Vorschau, Tests). */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/**
 * Markiert ein Element als Morph-Partner: Gleicher [key] auf der Karte und auf der Seite, dann wächst die
 * Karte beim Öffnen in die Seite und schrumpft beim Zurück wieder hinein. Der Inhalt blendet langsam über.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.morphBounds(key: Any): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    if (io.github.axon05.gleisbuch.app.ui.navigation.LocalBackCard.current) return this
    val scope = LocalNavAnimatedContentScope.current
    return with(shared) {
        this@morphBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = scope,
            // Alter Inhalt geht zuerst, neuer kommt, wenn die Form schon fast groß ist. Alles zügig.
            enter = fadeIn(tween(220, delayMillis = 120)),
            exit = fadeOut(tween(120)),
            boundsTransform = { _, _ -> tween(NAV_MORPH, easing = NavMorphEasing) },
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
            clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(20.dp)),
        )
    }
}

/**
 * Merkt sich, welche Listeneinträge schon eingeblendet wurden. Einmal pro Liste (bzw. pro Inhalt, über [keys]):
 * Was man schon gesehen hat, blendet beim Zurückscrollen nicht noch einmal ein. Sonst wäre jeder Scroll eine Ansage.
 */
class Stagger internal constructor(private val done: Boolean = false) {
    /** Es wurde gescrollt: Was ab jetzt ins Bild kommt, steht fertig da. */
    internal var scrolled by mutableStateOf(false)
    internal val still: Boolean get() = done || scrolled

    /** [done]: Man kommt zu dieser Seite zurück, da steht schon alles. */
    internal val seen = object : HashSet<Any>() {
        override fun add(element: Any) = super.add(element) && !done
    }

    /** Wartezeit (ms), bevor die Linie losfährt, z. B. bis der Netzplan beim Start gezeichnet ist. */
    internal var lag = 0L
}

private val StaggerSaver = Saver<Stagger, Int>(save = { 1 }, restore = { Stagger(done = true) })

@Composable
fun rememberStagger(vararg keys: Any?): Stagger = rememberSaveable(*keys, saver = StaggerSaver) { Stagger() }

/**
 * Listeneintrag kommt an: blendet ein und rutscht 8 dp hoch, versetzt nach [index]. Ab [STAGGER_MAX_ITEMS]
 * kommen alle übrigen mit dem letzten Takt gemeinsam, sonst stünde das Ende der Liste vor ihrem Anfang da.
 * Spielt pro [key] nur einmal.
 */
@Composable
fun Modifier.staggerIn(stagger: Stagger, key: Any, index: Int): Modifier {
    val play = remember(stagger, key) { stagger.seen.add(key) }
    val p = remember(stagger, key) { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(stagger, key) {
        if (p.value < 1f) {
            delay(index.coerceAtMost(STAGGER_MAX_ITEMS) * STAGGER_ITEM.toLong())
            p.animateTo(1f, tween(320, easing = LetterEasing))
        }
    }
    val rise = with(LocalDensity.current) { 8.dp.toPx() }
    return graphicsLayer {
        alpha = p.value
        translationY = (1f - p.value) * rise
    }
}

/** Kopfschütteln bei Fehlern: Jede Änderung von [trigger] (außer 0) schüttelt die Fläche zweimal. */
@Composable
fun Modifier.shake(trigger: Int): Modifier {
    val x = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        x.animateTo(0f, keyframes {
            durationMillis = SHAKE_MS
            -1f at SHAKE_MS / 8
            1f at SHAKE_MS * 3 / 8
            -0.6f at SHAKE_MS * 5 / 8
            0.3f at SHAKE_MS * 7 / 8
        })
    }
    val d = with(LocalDensity.current) { SHAKE_DP.dp.toPx() }
    return graphicsLayer { translationX = x.value * d }
}
