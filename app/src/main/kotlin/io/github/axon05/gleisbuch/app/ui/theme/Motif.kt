package io.github.axon05.gleisbuch.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.acos
import kotlin.math.tan

/**
 * Der Linienverlauf, den ein Design oben hinter den Inhalt malt. Nur ein Bündel, in derselben Dicke wie die Linien im
 * Vordergrund und in Winkeln von 45 und 90 Grad. Vor der ersten Karte ist es ausgeblendet.
 */
enum class Motif {
    /** Nur die Fläche: höchster Kontrast. */
    PLAIN,
    /** Zwei Linien wechseln die Spur. */
    CITY,
    /** Zwei Linien kommen von rechts und biegen nach unten ab. */
    PRINT,
    /** Drei Linien steigen vom Rand nach rechts oben. */
    RISE,
    /** Zwei Linien trennen sich an einer Weiche. */
    FORK,
    /** Drei Linien fächern sich auf. */
    FAN,
    /** Zwei Linien queren mit einem sanften Versatz. */
    SWING,
    /** Zwei Linien in Stufen. */
    STAIRS,
    /** Zwei Linien wenden in einer Schleife. */
    LOOP,
    /** Eine einzige Linie. */
    SINGLE,
    /** Sechs Linien nebeneinander, in den Farben der Flagge. */
    PRIDE,
    /** Fünf Linien in Hellblau, Rosa und Weiß. */
    TRANS,
    /** Zwei Linien in einem großen Bogen. */
    ARC,
    /** Zwei Linien ziehen lang und flach durchs Bild. */
    NIGHT,
    /** Drei Linien im rechten Winkel, wie eine Zierleiste. */
    TRIM,
    /** Ein Ast geht von der Linie ab. */
    BRANCH,
}

/** Seiten mit eigenem Netzplan (Profil, Benachrichtigungen) brauchen dahinter keinen zweiten. */
object Backdrop {
    var covered by mutableIntStateOf(0)
        internal set
}

/** Solange die Seite steht, bleibt der Hintergrund ohne Linien. */
@Composable
fun QuietBackdrop() = DisposableEffect(Unit) { Backdrop.covered++; onDispose { Backdrop.covered-- } }

/** Abstand zweier Linien im Bündel und ihre Dicke, in Anteilen der Breite. 0,015 sind auf dem Handy 6 dp, wie im Feed. */
private const val LANE = 0.027f
private const val WIDE = 0.015f

/** Rundung in der Mitte des Bündels. Innen wird sie kleiner, außen größer: So bleiben alle Linien parallel. */
private const val BEND = 0.11f

/** Hier beginnt das Ausblenden, und hier ist nichts mehr zu sehen. */
private const val FADE_FROM = 0.24f
private const val FADE_TO = 0.60f

/**
 * Der Verlauf [points] (x und y im Wechsel), um [shift] zur Seite versetzt, in Fahrtrichtung nach rechts. Die Kurven sind
 * echte Kreisbögen um denselben Mittelpunkt.
 */
internal fun lanePath(points: List<Offset>, shift: Float, bend: Float): Path = Path().apply {
    val lane = lane(points, shift, bend)
    moveTo(lane.start.x, lane.start.y)
    for (t in lane.turns) { lineTo(t.from.x, t.from.y); cubicTo(t.pullFrom.x, t.pullFrom.y, t.pullTo.x, t.pullTo.y, t.to.x, t.to.y) }
    lineTo(lane.end.x, lane.end.y)
}

/** Eine Kurve: wo sie beginnt und endet, dazwischen die beiden Griffe des Bogens. */
internal class Turn(val from: Offset, val pullFrom: Offset, val pullTo: Offset, val to: Offset)
internal class Lane(val start: Offset, val turns: List<Turn>, val end: Offset)

/** Die Rechnung hinter [lanePath], ohne zu malen: So lässt sie sich prüfen. */
internal fun lane(points: List<Offset>, shift: Float, bend: Float): Lane {
    val dirs = points.zipWithNext { a, b -> (b - a) / (b - a).getDistance() }
    fun side(d: Offset) = Offset(-d.y, d.x)
    val turns = (1 until points.lastIndex).map { i ->
        val a = dirs[i - 1]
        val b = dirs[i]
        val cos = a.x * b.x + a.y * b.y
        val corner = points[i] + (side(a) + side(b)) * (shift / (1f + cos))
        val right = a.x * b.y - a.y * b.x > 0f
        val r = (if (right) bend - shift else bend + shift).coerceAtLeast(bend * 0.1f)
        val angle = acos(cos.coerceIn(-1f, 1f))
        val reach = r * tan(angle / 2)
        val pull = r * 4f / 3f * tan(angle / 4)
        val p1 = corner - a * reach
        val p2 = corner + b * reach
        Turn(p1, p1 + a * pull, p2 - b * pull, p2)
    }
    return Lane(points.first() + side(dirs.first()) * shift, turns, points.last() + side(dirs.last()) * shift)
}

/** Malt das Motiv oben ins Bild, mit [reach] über 1 weiter hinunter. Alles hängt an der Breite, damit es auch als kleine Vorschau stimmt. */
internal fun DrawScope.drawMotif(palette: Palette, strength: Float = 1f, reach: Float = 1f) {
    if (strength <= 0f) return
    val w = size.width
    val (a, b, c) = palette.lines
    val visible = strength * if (palette.dark) 0.20f else 0.24f
    fun bundle(colors: List<Color>, vararg xy: Float, bend: Float = BEND, lanes: List<Float> = colors.indices.map { it - (colors.size - 1) / 2f }) {
        val points = List(xy.size / 2) { Offset(xy[it * 2] * w, xy[it * 2 + 1] * w) }
        colors.forEachIndexed { i, color ->
            val fade = Brush.verticalGradient(listOf(color.copy(alpha = visible), color.copy(alpha = 0f)), FADE_FROM * reach * w, FADE_TO * reach * w)
            drawPath(lanePath(points, lanes[i] * LANE * w, bend * w), fade, style = Stroke(WIDE * w, cap = StrokeCap.Butt))
        }
    }
    when (palette.motif) {
        Motif.PLAIN -> Unit
        Motif.CITY -> bundle(listOf(b, a), 0.62f, -0.1f, 0.62f, 0.14f, 0.86f, 0.38f, 0.86f, 0.9f)
        Motif.PRINT -> bundle(listOf(a, c), 1.1f, 0.14f, 0.84f, 0.14f, 0.66f, 0.32f, 0.66f, 0.9f)
        Motif.RISE -> bundle(listOf(b, a, c), 0.30f, 0.62f, 1.1f, -0.18f)
        Motif.FORK -> {
            bundle(listOf(a), 0.80f, 0.9f, 0.80f, 0.36f, 0.64f, 0.20f, 0.64f, -0.1f, lanes = listOf(-0.5f))
            bundle(listOf(c), 0.80f, 0.9f, 0.80f, 0.36f, 0.96f, 0.20f, 0.96f, -0.1f, lanes = listOf(0.5f))
        }
        Motif.FAN -> {
            bundle(listOf(c), 0.78f, 0.9f, 0.78f, 0.38f, 0.60f, 0.20f, 0.60f, -0.1f, lanes = listOf(-1f))
            bundle(listOf(b), 0.78f, 0.9f, 0.78f, -0.1f, lanes = listOf(0f))
            bundle(listOf(a), 0.78f, 0.9f, 0.78f, 0.38f, 0.96f, 0.20f, 0.96f, -0.1f, lanes = listOf(1f))
        }
        Motif.SWING -> bundle(listOf(a, c), -0.1f, 0.16f, 0.44f, 0.16f, 0.62f, 0.34f, 1.1f, 0.34f, bend = 0.2f)
        Motif.STAIRS -> bundle(listOf(b, a), 0.46f, -0.1f, 0.46f, 0.08f, 0.60f, 0.22f, 0.76f, 0.22f, 0.90f, 0.36f, 0.90f, 0.9f, bend = 0.08f)
        Motif.LOOP -> bundle(listOf(a, b), 0.62f, -0.1f, 0.62f, 0.36f, 0.88f, 0.36f, 0.88f, -0.1f)
        Motif.SINGLE -> bundle(listOf(a), 0.62f, -0.1f, 0.62f, 0.14f, 0.86f, 0.38f, 0.86f, 0.9f)
        Motif.PRIDE -> bundle(PrideColors.reversed(), 0.58f, -0.1f, 0.58f, 0.12f, 0.82f, 0.36f, 0.82f, 0.9f, bend = 0.14f)
        Motif.TRANS -> bundle(TransColors, 0.58f, -0.1f, 0.58f, 0.12f, 0.82f, 0.36f, 0.82f, 0.9f, bend = 0.14f)
        Motif.ARC -> bundle(listOf(a, b), 1.1f, 0.12f, 0.64f, 0.12f, 0.64f, 0.9f, bend = 0.3f)
        Motif.NIGHT -> bundle(listOf(a, b), 1.1f, 0.10f, 0.72f, 0.10f, 0.52f, 0.30f, -0.1f, 0.30f)
        Motif.TRIM -> bundle(listOf(b, a, b), 0.70f, -0.1f, 0.70f, 0.28f, 1.1f, 0.28f, bend = 0.08f)
        Motif.BRANCH -> {
            bundle(listOf(b), 0.70f, 0.9f, 0.70f, -0.1f, lanes = listOf(0f))
            bundle(listOf(a), 0.70f, 0.9f, 0.70f, 0.40f, 0.90f, 0.20f, 0.90f, -0.1f, lanes = listOf(1f))
        }
    }
}
