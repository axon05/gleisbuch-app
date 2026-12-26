package io.github.axon05.gleisbuch.app.ui.autopilot

import io.github.axon05.gleisbuch.app.ui.components.rememberFace
import io.github.axon05.gleisbuch.app.ui.components.face
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.autopilot.Leg
import io.github.axon05.gleisbuch.app.autopilot.NetworkPlan
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Ein Stück der Reise in Metern um den ersten Halt, schon gedreht: Die Reise führt nach oben, vom Betrachter weg. [color] null: zu Fuß. */
internal class JourneyPart(val points: List<Offset>, val color: Color?)

/** Die Reise als Strecke, der erste Halt im Ursprung, das Ziel (oder bei einer Rundfahrt der fernste Punkt) genau oben. */
internal fun journeyParts(legs: List<Leg>, color: (Leg) -> Color): List<JourneyPart> {
    val origin = legs.firstNotNullOfOrNull { l -> l.trip.stops.getOrNull(l.trip.boardIndex)?.at } ?: return emptyList()
    val raw = ArrayList<JourneyPart>()
    legs.forEach { l ->
        val exit = l.exit?.let { e -> l.trip.stops.indexOfLast { it.stationId == e.stationId } }?.takeIf { it > l.trip.boardIndex } ?: l.trip.stops.lastIndex
        val points = l.trip.stops.subList(l.trip.boardIndex, exit + 1).mapNotNull { s -> s.at?.let { meters(origin, it) } }
        if (points.size < 2) return@forEach
        raw.lastOrNull()?.points?.last()?.let { from -> if ((points.first() - from).getDistance() > 40f) raw += JourneyPart(listOf(from, points.first()), null) }
        raw += JourneyPart(points, color(l))
    }
    val all = raw.flatMap { it.points }.ifEmpty { return emptyList() }
    val reach = all.maxOf { it.getDistance() }
    val goal = all.last().takeIf { it.getDistance() > reach * 0.4f } ?: all.maxBy { it.getDistance() }
    val turn = -atan2(goal.x, -goal.y)
    fun rotate(p: Offset) = Offset(p.x * cos(turn) - p.y * sin(turn), p.x * sin(turn) + p.y * cos(turn))
    return raw.map { part -> JourneyPart(part.points.map(::rotate), part.color) }
}

/** So viele Pixel je Meter, dass die Reise in [up] nach oben und [side] zur Seite passt. */
internal fun journeyScale(parts: List<JourneyPart>, up: Float, side: Float): Float {
    val all = parts.flatMap { it.points }
    val high = all.maxOf { -it.y }.coerceAtLeast(1f)
    val wide = all.maxOf { kotlin.math.abs(it.x) }.coerceAtLeast(1f)
    return minOf(up / high, side / wide)
}

/**
 * Das Fazit als Karte: Die ganze Reise liegt nach hinten gekippt vor einem und zeichnet sich noch einmal, während die Kamera
 * aus dem ersten Halt zurückweicht. Von diesem Halt ([dot] von oben) läuft dieselbe Linie unten in die Seite weiter.
 */
@Composable
internal fun JourneyMap(legs: List<Leg>, plan: NetworkPlan?, dot: Dp, height: Dp, leaving: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val palette = planPalette()
    val parts = remember(legs, plan) { journeyParts(legs) { lineTint(plan, it.trip.departure.line) } }
    if (parts.isEmpty()) return
    val names = remember(legs) { listOfNotNull(legs.last().let { (it.exit ?: it.trip.last).name }) }
    val pull = remember { Animatable(0f) }
    val drawn = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pull.animateTo(1f, tween(2_400, easing = FastOutSlowInEasing)) }
    LaunchedEffect(leaving) { if (leaving) drawn.animateTo(0f, tween(520, easing = NavMorphEasing)) else { beat(500); drawn.animateTo(1f, tween(2_600, easing = FastOutSlowInEasing)) } }
    val time = rememberTime()
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val eye = 11f * density.density
    // Genau die Strecke in Pixeln, einmal gerechnet.
    val scene = remember(parts, dot, density) {
        with(density) {
            val screen = density.run { height.toPx() } * 0.45f
            val scale = journeyScale(parts, up = dot.toPx() * 0.95f, side = screen * 0.42f)
            parts.map { part ->
                val px = part.points.map { it * scale }
                val path = roundedLine(simplify(px, 3f), 14.dp.toPx())
                Triple(PathMeasure().apply { setPath(path, false) }, part.color, px)
            }
        }
    }
    val total = remember(scene) { scene.sumOf { it.first.length.toDouble() }.toFloat() }
    val me = rememberFace()
    Box(modifier) {
        Canvas(
            Modifier.fillMaxSize().graphicsLayer {
                transformOrigin = TransformOrigin(0.5f, dot.toPx() / size.height)
                rotationX = 26f
                cameraDistance = eye
                scaleX = 1f + 2.2f * (1f - pull.value)
                scaleY = scaleX
            }.lens { 0.12f * (1f - pull.value) },
        ) {
            val o = Offset(size.width / 2, dot.toPx())
            val w = 13.dp.toPx()
            val t = time()
            withTransform({ translate(o.x, o.y) }) {
                // Kulisse: das Netz, in dem man unterwegs war, nur angedeutet, bis zum Horizont.
                for (i in -3..6) {
                    val y = -i * 150.dp.toPx() + 60.dp.toPx()
                    drawLine(palette[(i + 4) % 4].copy(alpha = 0.3f), Offset(-size.width * 2, y), Offset(size.width * 2, y - (i % 3) * 90.dp.toPx()), w * 0.7f)
                }
                for (i in -2..2) if (i != 0) {
                    val x = i * 150.dp.toPx()
                    drawLine(palette[(i + 5) % 4].copy(alpha = 0.3f), Offset(x, size.height), Offset(x + i * 60.dp.toPx(), -size.height * 2), w * 0.7f)
                }
                var from = 0f
                val head = total * drawn.value
                scene.forEach { (m, color, stops) ->
                    val shown = (head - from).coerceIn(0f, m.length)
                    if (shown > 0f) {
                        val part = Path().also { m.getSegment(0f, shown, it, true) }
                        if (color == null) drawPath(part, colors.outline, style = Stroke(w * 0.6f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(w * 0.1f, w * 1.3f))))
                        else {
                            drawPath(part, color.copy(alpha = 0.2f), style = Stroke(w * 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            drawPath(part, colors.surface, style = Stroke(w * 1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            drawPath(part, color, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            // Halte erscheinen, sobald die Linie sie erreicht; der letzte des Abschnitts ist groß.
                            stops.forEachIndexed { i, p ->
                                val at = m.length * i / stops.lastIndex
                                if (shown >= at - 1f) drawCircle(Color.White, w * (if (i == 0 || i == stops.lastIndex) 1.15f else 0.45f), p)
                            }
                        }
                        if (shown < m.length) for (n in 14 downTo 0) drawCircle(Color.White.copy(alpha = if (n == 0) 1f else 0.4f * (1f - n / 15f)), w * (1.2f - 0.05f * n), m.getPosition((shown - n * w * 0.8f).coerceAtLeast(0f)))
                    }
                    from += m.length
                }
                // Danach fährt ein Licht die Reise immer wieder ab.
                if (drawn.value >= 1f && !leaving) {
                    var d = total * ((t * 0.12f) % 1f)
                    for ((m, c, _) in scene) {
                        if (d <= m.length) {
                            val p = m.getPosition(d)
                            if (me != null) face(me, p, w * 1.25f, c ?: colors.outline)
                            else { drawCircle(Color.White.copy(alpha = 0.35f), w * 1.6f, p); drawCircle(Color.White, w * 0.6f, p) }
                            break
                        }
                        d -= m.length
                    }
                }
                halt(Offset.Zero, w * 1.5f, colors.surface)
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            // Oben läuft die Karte in den Horizont aus. Der Name des Ziels steht aufrecht davor.
            drawRect(Brush.verticalGradient(0f to colors.surface.copy(alpha = 0.75f), 1f to Color.Transparent, endY = dot.toPx() * 0.45f))
            val show = ((drawn.value - 0.9f) / 0.1f).coerceIn(0f, 1f) * ((pull.value - 0.7f) / 0.3f).coerceIn(0f, 1f)
            val end = scene.last().third.last()
            if (show > 0f && end.getDistance() > 40.dp.toPx()) names.firstOrNull()?.let { name ->
                val o = Offset(size.width / 2, dot.toPx())
                val p = Tilt(o, 26f, eye * 72f).project(o + end)
                val text = measurer.measure(name, style, maxLines = 1)
                val pad = 10.dp.toPx()
                val box = Size(text.size.width + 2 * pad, text.size.height + pad)
                val x = (p.x - box.width / 2).coerceIn(12.dp.toPx(), (size.width - box.width - 12.dp.toPx()).coerceAtLeast(12.dp.toPx()))
                val y = p.y - box.height - 14.dp.toPx()
                drawRoundRect(colors.surface.copy(alpha = 0.85f), Offset(x, y), box, CornerRadius(box.height / 2), alpha = show)
                drawRoundRect(Color.White, Offset(x, y), box, CornerRadius(box.height / 2), alpha = show * 0.8f, style = Stroke(1.5.dp.toPx()))
                drawText(text, colors.onSurface, Offset(x + pad, y + pad / 2), alpha = show)
            }
        }
    }
}
