package io.github.axon05.gleisbuch.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import io.github.axon05.gleisbuch.app.ui.sightings.LocalPull
import io.github.axon05.gleisbuch.app.ui.sightings.LocalReveal
import io.github.axon05.gleisbuch.app.ui.sightings.PullMotion
import io.github.axon05.gleisbuch.app.ui.sightings.PullTitle
import kotlinx.coroutines.delay

/** Schnellere Wechsel (Tempo) haben keine Zeit für das Ein- und Ausblenden der Tafel. */
private const val BOARD_MIN_MS = 800
private const val FLAP_IN_MS = 1_500

/**
 * Zahlen wie auf der alten Abfahrtstafel, aber die Tafel kommt nur, wenn sie gebraucht wird: Die Kästchen blenden ein, die
 * Blätter fallen auf den neuen Wert, die Kästchen blenden aus. So beim Laden, und danach an jeder Stelle, die sich ändert. Kommt man zurück oder scrollt wieder hin, steht die Zahl schon. Vorgelesen wird [value] am Stück.
 */
@Composable
fun FlapText(value: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified, delayMs: Int = 0, turnMs: Int = 1_100) {
    var played by rememberSaveable { mutableStateOf(false) }
    val reveal = remember { Animatable(if (played) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (played) return@LaunchedEffect
        delay(delayMs.toLong())
        reveal.animateTo(1f, tween(FLAP_IN_MS, easing = LinearEasing))
        played = true
    }
    val still = remember { PullMotion() }
    CompositionLocalProvider(LocalReveal provides reveal.value, LocalPull provides still) {
        Box(modifier.clearAndSetSemantics { text = AnnotatedString(value) }) { PullTitle(value, style, color = color, turnMs = turnMs, board = turnMs >= BOARD_MIN_MS) }
    }
}
