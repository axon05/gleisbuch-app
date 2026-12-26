package io.github.axon05.gleisbuch.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.ui.posts.lineLook
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/*
 * Die Linie als roter Faden der App: Was zusammengehört, hängt an einer Linie, jeder Punkt daran ist ein Halt.
 * Dieselben Formen wie im Autopiloten (weiße Ringe, Linie in Linienfarbe), aber als einfacher Baustein für Listen.
 */

/** Platz links für die Linie. */
val LINE_GUTTER = 34.dp
private val LINE_X = 11.dp
private val LINE_WIDTH = 5.dp
/** So lange braucht die Linie von einem Eintrag zum nächsten; hinter dem letzten gezählten steht sie sofort. */
private const val LINE_ITEM_MS = 55
private const val LINE_MAX_ITEMS = 30

/** Farbe einer Linie, wie auf ihrem Schild. Sehr dunkle werden auf dunklem Grund aufgehellt, sehr helle umgekehrt. */
@Composable
fun railColor(name: String, category: String?, operator: String?, color: String?, textColor: String? = null): Color {
    val raw = Color(lineLook(name, category, operator, color, textColor).background)
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return when {
        dark && raw.luminance() < 0.04f -> Color.White.copy(alpha = 0.35f).compositeOver(raw)
        !dark && raw.luminance() > 0.8f -> Color.Black.copy(alpha = 0.35f).compositeOver(raw)
        else -> raw
    }
}

/**
 * Zeichnet das Stück Linie dieses Eintrags und seinen Halt. Beim ersten Erscheinen wächst die Linie durch die
 * Einträge nach unten, der Ring ploppt auf, wenn sie ihn erreicht. Einträge ohne Abstand untereinander stellen,
 * sonst hat die Linie Lücken.
 *
 * [above] und [below] sind die Farben des Stücks über und unter dem Halt; null: Dort ist keine Linie.
 * [at] ist die Höhe des Halts; ohne Angabe die Mitte. [fill] füllt den Ring, z. B. für Ungelesenes.
 */
@Composable
fun Modifier.lineStop(
    stagger: Stagger,
    key: Any,
    index: Int,
    above: Color?,
    below: Color?,
    at: Dp? = null,
    big: Boolean = true,
    fill: Color? = null,
): Modifier {
    val name = "line" to key
    val play = remember(stagger, name) { stagger.seen.add(name) }
    val p = remember(stagger, name) { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(stagger, name) {
        if (p.value < 1f) {
            // Ein Eintrag nach dem anderen und gleichmäßig: So ist es eine Linie mit einer Spitze, nicht viele Stücke.
            delay(index.coerceAtMost(LINE_MAX_ITEMS) * LINE_ITEM_MS.toLong())
            p.animateTo(1f, tween(LINE_ITEM_MS, easing = LinearEasing))
        }
    }
    // Der Ring federt nach, wenn die Spitze schon weiter ist.
    val popped = animateFloatAsState(if (p.value > 0.45f || stagger.still) 1f else 0f, tween(if (play && !stagger.still) 260 else 0, easing = LetterEasing), label = "ring")
    val canvas = MaterialTheme.colorScheme.background
    val ink = MaterialTheme.colorScheme.onSurface
    val dark = canvas.luminance() < 0.5f
    return drawBehind {
        val cx = LINE_X.toPx()
        val cy = at?.toPx() ?: (size.height / 2)
        val w = LINE_WIDTH.toPx()
        val tip = size.height * if (stagger.still && p.value == 0f) 1f else p.value
        if (above != null) drawLine(above, Offset(cx, 0f), Offset(cx, minOf(cy, tip)), w)
        if (below != null && tip > cy) drawLine(below, Offset(cx, cy), Offset(cx, tip), w)
        val pop = popped.value
        if (pop > 0f) {
            val r = (if (big) 6.5.dp else 4.dp).toPx() * (pop + 0.3f * sin(pop * PI.toFloat()))
            drawCircle(canvas, r + 2.dp.toPx() * pop, Offset(cx, cy))
            drawCircle(fill ?: Color.White, r, Offset(cx, cy))
            // Auf hellem Grund braucht die weiße Scheibe einen Rand in Schriftfarbe, auf dunklem reicht die Linienfarbe.
            drawCircle(if (dark) (above ?: below ?: ink) else ink.copy(alpha = 0.8f), r, Offset(cx, cy), style = Stroke(1.8.dp.toPx()))
        }
        // Das Licht vorn an der Linie, solange sie wächst.
        if (p.value in 0.01f..0.99f && (below != null || tip < cy) && (above != null || tip > cy)) {
            drawCircle(Color.White.copy(alpha = 0.3f), w * 1.3f, Offset(cx, tip))
            drawCircle(Color.White, w * 0.55f, Offset(cx, tip))
        }
    }
}

/** Die Linie läuft an diesem Eintrag nur vorbei, ohne Halt. */
fun Modifier.lineRun(color: Color): Modifier = drawBehind {
    drawLine(color, Offset(LINE_X.toPx(), 0f), Offset(LINE_X.toPx(), size.height), LINE_WIDTH.toPx())
}

/** Ein Abschnitt eines Formulars als Halt: Überschrift mit Symbol neben dem Ring, darunter der Inhalt. */
@Composable
fun LineSection(
    title: String,
    icon: ImageVector,
    color: Color,
    stagger: Stagger,
    index: Int,
    modifier: Modifier = Modifier,
    first: Boolean = false,
    last: Boolean = false,
    /** Kurz, was gerade gilt; steht rechts in Akzentfarbe. */
    value: String? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        modifier.fillMaxWidth()
            .lineStop(stagger, title, index, above = color.takeIf { !first }, below = color.takeIf { !last }, at = 24.dp)
            .padding(start = LINE_GUTTER, bottom = 10.dp)
            .staggerIn(stagger, title, index),
    ) {
        Row(
            Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (value != null) Text(
                value,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
        content()
    }
}
