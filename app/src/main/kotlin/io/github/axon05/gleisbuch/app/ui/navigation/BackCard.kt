package io.github.axon05.gleisbuch.app.ui.navigation

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import io.github.axon05.gleisbuch.app.ui.theme.LocalPalette
import io.github.axon05.gleisbuch.app.ui.theme.gleisbuchBackground

/** Läuft gerade eine Zurück-Geste? Dann morphen Karten nicht (morphBounds), sonst fehlte unten im Feed eine. */
val LocalBackCard = compositionLocalOf { false }

/** So lange (ms) dauert der ganze Weg; die Geste spult darin vor und zurück. */
const val BACK_MS = 380

private class Hold {
    var on = false
    /** Je Geste einmal entschieden: Nach dem Loslassen ist die Seite schon vom Stapel, [on] muss trotzdem gelten. */
    var decided = false
    var direction = 1
}

/** Jede Seite bekommt [BackCard] um sich herum. [card] sagt beim Beginn der Geste, ob die oberste Seite zur Karte wird. */
@Composable
fun <T : Any> rememberBackCardDecorator(card: () -> Boolean): NavEntryDecorator<T> =
    remember { NavEntryDecorator(decorate = { entry -> BackCard(card) { entry.Content() } }) }

/**
 * Zurück-Geste: Die Seite wird zu einer festen Karte mit runden Ecken, folgt dem Finger und fährt beim Loslassen ganz
 * hinaus. Die vorige liegt darunter, etwas kleiner und abgedunkelt, und kommt nach vorn. Unsere Seiten sind sonst
 * durchsichtig (das Polarlicht liegt dahinter); ohne eigenen Hintergrund läse man beide Texte übereinander.
 */
@Composable
private fun BackCard(card: () -> Boolean, content: @Composable () -> Unit) {
    val transition = LocalNavAnimatedContentScope.current.transition
    val gesture = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher?.transitionState?.collectAsState()?.value as? NavigationEventTransitionState.InProgress
    val hold = remember { Hold() }
    val moving = transition.currentState != transition.targetState
    // Bleibt nach dem Loslassen an, bis die Seite wirklich steht. Kein State: Es zählt nur in diesem Durchlauf.
    if (moving && gesture != null) {
        if (!hold.decided) { hold.on = card(); hold.decided = true }
        hold.direction = if (gesture.latestEvent.swipeEdge == NavigationEvent.EDGE_RIGHT) -1 else 1
    } else if (!moving) { hold.on = false; hold.decided = false }
    val on = hold.on
    // 0: Seite steht, 1: ganz draußen (gehend) oder noch ganz unten (kommend).
    val away by transition.animateFloat({ tween(BACK_MS, easing = LinearEasing) }, label = "back") { if (it == EnterExitState.Visible) 0f else 1f }
    val leaving = transition.targetState == EnterExitState.PostExit || transition.currentState == EnterExitState.PostExit
    val palette = LocalPalette.current
    CompositionLocalProvider(LocalBackCard provides on) {
        Box(
            Modifier.fillMaxSize().then(
                if (!on) Modifier
                else if (leaving) Modifier.graphicsLayer {
                    val p = away
                    val s = 1f - 0.1f * (1f - (1f - p) * (1f - p))
                    scaleX = s
                    scaleY = s
                    // Erst ein Stück mit dem Finger, zum Schluss ganz hinaus.
                    translationX = hold.direction * size.width * (0.1f * p + 0.95f * p * p * p)
                    shape = RoundedCornerShape(36.dp * (p * 10f).coerceAtMost(1f))
                    clip = true
                    shadowElevation = 24.dp.toPx() * (p * 10f).coerceAtMost(1f)
                }.gleisbuchBackground(palette) { if (io.github.axon05.gleisbuch.app.ui.theme.Backdrop.covered > 0) 0f else 1f }.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(36.dp))
                else Modifier.graphicsLayer {
                    val s = 1f - 0.06f * away
                    scaleX = s
                    scaleY = s
                }.drawWithContent {
                    drawContent()
                    drawRect(Color.Black, alpha = 0.55f * away)
                },
            ),
        ) { content() }
    }
}
