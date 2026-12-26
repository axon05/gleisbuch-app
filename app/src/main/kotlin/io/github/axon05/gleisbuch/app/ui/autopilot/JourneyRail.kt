package io.github.axon05.gleisbuch.app.ui.autopilot

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Platz links für die Linie. */
internal val GUTTER = 38.dp
private val RAIL_X = 13.dp
/** Höhe über dem ersten Halt, in der die Linie aus der Mitte nach links biegt. */
internal val LEAD = 46.dp
internal val FINALE = 58.dp
private val CORNER = 16.dp
/** Zweige, Chips, Sprechblasen und Knopf haben denselben Rand: Linie und Kasten sind ein Zug. */
internal val LINE_BORDER = 2.dp

/** Sammelt, wo Halte, Sprechblasen und Knopf liegen, alles in Pixeln der gemeinsamen Zeichenfläche. */
internal class Rail(private val plan: androidx.compose.ui.unit.Dp, width: androidx.compose.ui.unit.Dp = plan * LINE_WIDTH) {
    /** So breit wie die Linien des Plans darüber: Dann ist es dieselbe Linie, die nur weiterläuft. */
    val stroke = width
    var root by mutableStateOf<LayoutCoordinates?>(null, androidx.compose.runtime.neverEqualPolicy())
    /** Die Halte in Fahrtrichtung, als Nummern. */
    var keys by mutableStateOf<List<Int>>(emptyList())
    /** Mündet die Linie am Ende in den Knopf? */
    var toButton by mutableStateOf(false)
    private val stations = mutableStateMapOf<Int, Float>()
    val bubbles = mutableStateMapOf<Int, Rect>()
    val branches = mutableStateMapOf<Int, Animatable<Float, *>>()
    var button by mutableStateOf<Float?>(null)

    private fun rect(c: LayoutCoordinates): Rect? = root?.takeIf { it.isAttached && c.isAttached }?.localBoundingBoxOf(c, clipBounds = false)

    fun top(c: LayoutCoordinates): Float? = rect(c)?.top
    fun station(step: Int, c: LayoutCoordinates) { rect(c)?.let { stations[step] = it.center.y } }
    fun bubble(step: Int, c: LayoutCoordinates) { rect(c)?.let { bubbles[step] = it } }

    /** Der Pfad zu den aktuellen Positionen, null vor der ersten Messung. */
    fun shape(density: Density): RailShape? = with(density) {
        val width = root?.takeIf { it.isAttached }?.size?.width?.toFloat() ?: return null
        val ys = keys.map { it to (stations[it] ?: return null) }
        if (ys.isEmpty()) return null
        val x = RAIL_X.toPx()
        val r = CORNER.toPx()
        val bend = LEAD.toPx() * 0.42f
        val head = listOf(Offset(width / 2, -(plan * PLAN_FADE).toPx()), Offset(width / 2, bend), Offset(x, bend))
        fun length(points: List<Offset>) = PathMeasure().apply { setPath(roundedLine(points, r), false) }.length
        val at = ys.map { (step, y) -> step to length(head + Offset(x, y)) }
        val lastY = ys.last().second
        val end = button
        val points = if (toButton && end != null && end > lastY) {
            val turn = end - FINALE.toPx() * 0.5f
            head + listOf(Offset(x, turn), Offset(width / 2, turn), Offset(width / 2, end))
        } else head + Offset(x, lastY)
        val measure = PathMeasure().apply { setPath(roundedLine(points, r), false) }
        RailShape(measure, at, ys.map { Offset(x, it.second) }, bubbles.toMap(), branches.toMap(), x, stroke.toPx())
    }
}

/**
 * Wie sichtbar der Inhalt eines Halts bei [station] ist, wenn das Licht bei [progress] steht. Am letzten Halt endet die
 * Linie, da fährt nichts mehr vorbei: Ist sie angekommen, ist auch er ganz da.
 */
internal fun riseAt(station: Float, length: Float, progress: Float, softness: Float): Float =
    ((progress - minOf(station - softness * 0.3f, length - softness)) / softness).coerceIn(0f, 1f)

internal class RailShape(
    val measure: PathMeasure,
    /** Weg vom Plan bis zu jedem Halt, in Pixeln. */
    val stations: List<Pair<Int, Float>>,
    val points: List<Offset>,
    val bubbles: Map<Int, Rect>,
    val branches: Map<Int, Animatable<Float, *>>,
    val x: Float,
    val stroke: Float,
) {
    val target: Float get() = measure.length

    /** Wie weit das Licht Halt [key] schon erreicht hat, 0..1. Damit erscheinen Texte genau, wenn es vorbeikommt. */
    fun reached(key: Int, progress: Float, softness: Float): Float =
        stations.firstOrNull { it.first == key }?.let { riseAt(it.second, target, progress, softness) } ?: 0f
}

internal fun DrawScope.drawRail(shape: RailShape, progress: Float, color: (Int) -> Color, casing: Color, ink: Color, t: Float, launching: Boolean, content: Float) {
    val stroke = shape.stroke
    val m = shape.measure
    val shown = progress.coerceIn(0f, m.length)
    val branch = LINE_BORDER.toPx()
    // Rand in Hintergrundfarbe nur zwischen den Halten. Aus dem Plan heraus und in den Knopf hinein hat die Linie
    // keinen: Dort säße er als dunkle Kante genau auf der Naht.
    val first = shape.stations.first().second
    val last = minOf(shown, shape.stations.last().second)
    if (last > first) drawPath(Path().also { m.getSegment(first, last, it, true) }, casing, style = Stroke(stroke * 1.7f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = StrokeJoin.Round))
    // Zweige unter der Linie: von der Antwort waagrecht zur Linie, dann mit 45° hinein, wie eine Einfädelung.
    shape.bubbles.forEach { (step, box) ->
        val p = shape.branches[step]?.value ?: return@forEach
        if (p <= 0f || content <= 0f) return@forEach
        val join = 16.dp.toPx()
        val y = box.center.y
        val pts = listOf(Offset(box.left, y), Offset(shape.x + join, y), Offset(shape.x, y + join))
        if (box.left <= shape.x + join * 2) return@forEach
        val b = PathMeasure().apply { setPath(roundedLine(pts, 8.dp.toPx()), false) }
        drawPath(Path().also { b.getSegment(0f, b.length * p, it, true) }, color(step).copy(alpha = content), style = Stroke(branch, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = StrokeJoin.Round))
        if (p < 1f) light(b.getPosition(b.length * p), stroke, 1f)
    }
    // Ein Halt gibt dem Stück nach ihm seine Farbe (und dem Weg vom Plan zum ersten Halt): So mündet der Zweig einer
    // Antwort in eine Linie derselben Farbe, und im Fazit hat ein Abschnitt die Farbe der Linie, die dort abfuhr.
    var from = 0f
    shape.stations.forEachIndexed { i, (step, _) ->
        val to = shape.stations.getOrNull(i + 1)?.second ?: m.length
        if (shown > from) {
            val part = Path().also { m.getSegment(from, minOf(shown, to), it, true) }
            drawPath(part, color(step), style = Stroke(stroke, join = StrokeJoin.Round))
        }
        from = to
    }
    // Halte: weiße Ringe wie die Umsteigepunkte im Plan. Sie ploppen auf, wenn die Linie sie erreicht.
    shape.stations.forEachIndexed { i, (step, at) ->
        val pop = ((shown - at + stroke * 5) / (stroke * 5)).coerceIn(0f, 1f)
        if (pop <= 0f) return@forEachIndexed
        val c = shape.points[i]
        val over = pop + 0.35f * sin(pop * PI.toFloat())
        if (i == shape.stations.lastIndex && !launching) {
            val pulse = (t % 1.8f) / 1.8f
            drawCircle(color(step).copy(alpha = 0.4f * (1f - pulse) * pop), stroke * (1.4f + 2.4f * pulse), c)
        }
        // Dieselben Umsteigepunkte wie im Plan: Rand, weiße Scheibe, Ring in Schriftfarbe (hell sonst unsichtbar).
        drawCircle(casing.copy(alpha = pop), stroke * 1.6f * over, c)
        drawCircle(Color.White.copy(alpha = pop), stroke * 1.2f * over, c)
        drawCircle(ink.copy(alpha = 0.85f * pop), stroke * 1.2f * over, c, style = Stroke(stroke * 0.32f))
    }
    // Das Licht: beim Wachsen vorn an der Linie, beim Start mit langem Schweif zurück in den Plan.
    val moving = abs(m.length - shown) > 2f
    if (moving && shown > 0f) {
        val behind = if (launching) 1f else -1f
        val tail = if (launching) 12 else 6
        for (k in tail downTo 1) {
            val d = shown + behind * k * stroke * 1.3f
            if (d in 0f..m.length) drawCircle(Color.White.copy(alpha = 0.4f * (1f - k / (tail + 1f))), stroke * (0.9f - 0.05f * k), m.getPosition(d))
        }
        light(m.getPosition(shown), stroke, 1f)
    } else if (!launching && shown > 0f && t > 0f) {
        // Ruhe: ein kleines Fahrzeug gleitet wie oben im Plan über die fertige Linie.
        val p = (t * 0.13f) % 1f
        light(m.getPosition(m.length * p), stroke * 0.8f, sin(p * PI.toFloat()).coerceAtLeast(0f))
    }
}

private fun DrawScope.light(at: Offset, stroke: Float, alpha: Float) {
    drawCircle(Color.White.copy(alpha = 0.28f * alpha), stroke * 1.7f, at)
    drawCircle(Color.White.copy(alpha = alpha), stroke * 0.7f, at)
}

/** Pause im Ablauf; ohne Animationen (Bedienungshilfe) entfällt sie, und alles steht sofort da. */
internal suspend fun beat(ms: Long) {
    if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor != 0f) delay(ms)
}

/**
 * Takt für alles, was endlos weiterläuft (Lichter im Netzplan, Polarlicht): rund 30 Bilder pro Sekunde. So langsam, wie
 * sich das bewegt, sieht man keinen Unterschied zu 120, der Prozessor schon. Übergänge laufen weiter in voller Rate.
 */
internal suspend fun lightFrames(onFrame: (Long) -> Unit) {
    while (true) {
        withFrameNanos(onFrame)
        delay(25)
    }
}

/**
 * Sekunden seit dem ersten Bild; bleibt bei 0, wenn Animationen ausgeschaltet sind. [full]: für Filme, die nach ein paar
 * Sekunden vorbei sind und in denen etwas durchs Bild fährt. Dort sähe man die 30 Bilder pro Sekunde als Ruckeln.
 */
@Composable
internal fun rememberMovingTime(full: Boolean = false): () -> Float {
    var seconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        val start = withFrameNanos { it }
        if (full) while (true) withFrameNanos { seconds = (it - start) / 1e9f }
        lightFrames { seconds = (it - start) / 1e9f }
    }
    return { seconds }
}
