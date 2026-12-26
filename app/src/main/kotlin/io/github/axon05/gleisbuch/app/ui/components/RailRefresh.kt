package io.github.axon05.gleisbuch.app.ui.components

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp

/**
 * Aktualisieren ohne Kreisel: Beim Ziehen wächst oben eine Linie aus der Mitte zu zwei Halten; sind sie erreicht, reicht
 * es zum Loslassen. Solange geladen wird, fährt ein Licht zwischen ihnen hin und her.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RailRefresh(state: PullToRefreshState, refreshing: Boolean, modifier: Modifier = Modifier) {
    val line = MaterialTheme.colorScheme.primary
    val canvas = MaterialTheme.colorScheme.background
    val shown by animateFloatAsState(if (refreshing) 1f else 0f, tween(260), label = "refresh")
    val pulled = state.distanceFraction.coerceIn(0f, 1f)
    val grown = maxOf(pulled, shown)
    if (grown <= 0.01f) return
    val run = if (refreshing) {
        rememberInfiniteTransition(label = "light").animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "light")
    } else null
    Canvas(modifier.fillMaxWidth().padding(horizontal = 72.dp).height(28.dp)) {
        val y = size.height / 2
        val half = size.width / 2 * grown
        val from = size.width / 2 - half
        val to = size.width / 2 + half
        val w = 5.dp.toPx()
        drawLine(line.copy(alpha = grown), Offset(from, y), Offset(to, y), w, StrokeCap.Round)
        // Die Halte ploppen erst auf, wenn weit genug gezogen ist.
        val pop = ((grown - 0.8f) / 0.2f).coerceIn(0f, 1f)
        for (x in listOf(from, to)) {
            drawCircle(canvas, 8.5.dp.toPx() * pop, Offset(x, y))
            drawCircle(line, 6.5.dp.toPx() * pop, Offset(x, y))
            drawCircle(Color.White, 4.7.dp.toPx() * pop, Offset(x, y))
        }
        if (run != null) {
            val x = from + (to - from) * (0.06f + 0.88f * run.value)
            val tail = 34.dp.toPx()
            drawLine(
                Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.85f), Color.Transparent), x - tail, x + tail),
                Offset((x - tail).coerceAtLeast(from), y), Offset((x + tail).coerceAtMost(to), y), w * 0.6f,
            )
            drawCircle(Color.White, w * 0.6f, Offset(x, y))
        }
    }
}

/** Der Inhalt weicht der Linie nach unten aus, statt unter ihr zu liegen. */
@OptIn(ExperimentalMaterial3Api::class)
fun Modifier.pullShift(state: PullToRefreshState): Modifier = graphicsLayer { translationY = 32.dp.toPx() * state.distanceFraction.coerceIn(0f, 1.4f) }
