package io.github.axon05.gleisbuch.app.ui.autopilot

import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import java.util.WeakHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Ein Band aus Dreiecken: Ecken (x, y), Deckkraft je Ecke, je drei Nummern ein Dreieck. */
internal class Ribbon(val xy: FloatArray, val alpha: IntArray, val index: ShortArray) {
    private val tints = IntArray(alpha.size)
    private var last = 0

    /** Die Farbe je Ecke. Neu gerechnet wird nur, wenn sich [tint] ändert. */
    fun tinted(tint: Int): IntArray {
        if (tint != last) { for (i in tints.indices) tints[i] = (tint and 0xFFFFFF) or (((tint ushr 24) * alpha[i] / 255) shl 24); last = tint }
        return tints
    }
}

/**
 * Zerlegt einen Linienzug in ein Band der Breite [width] mit runden Enden. [line] sind Dreiergruppen (Anteil der Länge, x, y),
 * gezeichnet wird das Stück von [from] bis [to]. Der Rand läuft auf [soft] aus: Das ist die Kantenglättung.
 *
 * Warum nicht einfach drawPath? Breite Linien mit Bögen malt Android sonst mit dem Prozessor, und zwar jedes Mal neu,
 * wenn sich die Kamera bewegt. Dreiecke verschiebt, dreht und vergrößert der Grafikchip.
 */
internal fun ribbon(line: FloatArray, from: Float, to: Float, width: Float, soft: Float): Ribbon? {
    val points = ArrayList<FloatArray>()
    fun add(x: Float, y: Float) { if (points.lastOrNull().let { it == null || hypot(it[0] - x, it[1] - y) > width * 1e-3f }) points += floatArrayOf(x, y) }
    if (to <= from) return null
    for (i in 0 until line.size / 3) {
        val f = line[3 * i]
        if (i > 0) {
            val g = line[3 * i - 3]
            fun cut(at: Float) { val q = (at - g) / (f - g); add(line[3 * i - 2] + (line[3 * i + 1] - line[3 * i - 2]) * q, line[3 * i - 1] + (line[3 * i + 2] - line[3 * i - 1]) * q) }
            if (from > g && from < f) cut(from)
            if (to > g && to < f) cut(to)
        }
        if (f in from..to) add(line[3 * i + 1], line[3 * i + 2])
    }
    val n = points.size
    if (n < 2) return null
    val arc = 10
    val xy = FloatArray(2 * (4 * n + 2 * (1 + 2 * (arc + 1))))
    val alpha = IntArray(xy.size / 2)
    val index = ShortArray(3 * (6 * (n - 1) + 2 * 3 * arc))
    var v = 0
    var k = 0
    fun put(x: Float, y: Float, a: Int): Int { xy[2 * v] = x; xy[2 * v + 1] = y; alpha[v] = a; return v++ }
    fun tri(a: Int, b: Int, c: Int) { index[k++] = a.toShort(); index[k++] = b.toShort(); index[k++] = c.toShort() }
    val inner = (width - soft).coerceAtLeast(0f) / 2
    val outer = inner + soft
    val folds = folds(points, outer)
    for (i in 0 until n) {
        val p = points[i]
        val a = points.getOrNull(i - 1)
        val b = points.getOrNull(i + 1)
        val inX = p[0] - (a ?: p)[0]; val inY = p[1] - (a ?: p)[1]
        val outX = (b ?: p)[0] - p[0]; val outY = (b ?: p)[1] - p[1]
        val inLen = hypot(inX, inY); val outLen = hypot(outX, outY)
        val before = if (a != null) atan2(inY, inX) else atan2(outY, outX)
        var turn = (if (b != null) atan2(outY, outX) else before) - before
        if (turn > PI) turn -= 2 * PI.toFloat() else if (turn < -PI) turn += 2 * PI.toFloat()
        val dir = before + turn / 2
        val nx = -sin(dir); val ny = cos(dir)
        val miter = 1f / cos(turn / 2).coerceAtLeast(0.6f)
        // Innen in der Kurve nie weiter als bis zu ihrem Mittelpunkt, sonst faltet sich das Band und wird doppelt so kräftig.
        val room = if (a == null || b == null || abs(turn) < 1e-3f) Float.MAX_VALUE else minOf(inLen, outLen) / abs(turn)
        for (s in listOf(-outer to 0, -inner to 255, inner to 255, outer to 0)) {
            val inside = s.first * turn > 0
            val fold = folds[i]
            if (inside && fold != null) { put(fold[0] + fold[2] * abs(s.first), fold[1] + fold[3] * abs(s.first), s.second); continue }
            val d = (s.first * miter).let { if (inside) it.coerceIn(-room, room) else it }
            put(p[0] + nx * d, p[1] + ny * d, s.second)
        }
        if (i > 0) for (j in 0..2) {
            val q = 4 * i + j
            tri(q - 4, q - 3, q); tri(q - 3, q + 1, q)
        }
    }
    for (end in listOf(0, n - 1)) {
        val p = points[end]
        val o = points[if (end == 0) 1 else n - 2]
        val dir = atan2(p[1] - o[1], p[0] - o[0]) - PI.toFloat() / 2
        val c = put(p[0], p[1], 255)
        for (j in 0..arc) {
            val w = dir + PI.toFloat() * j / arc
            put(p[0] + cos(w) * inner, p[1] + sin(w) * inner, 255)
            put(p[0] + cos(w) * outer, p[1] + sin(w) * outer, 0)
            if (j > 0) {
                val q = c + 1 + 2 * j
                tri(c, q - 2, q); tri(q - 2, q - 1, q); tri(q - 1, q + 1, q)
            }
        }
    }
    return Ribbon(xy, alpha, index)
}

/**
 * Enge Kurven, die schmaler sind als das halbe Band: Dort treffen sich die Innenkanten der beiden Geraden in einem Punkt.
 * Je Punkt der Kurve: Ecke (x, y) und wie weit die Innenkante je Einheit Breite von ihr weg liegt; sonst null.
 */
private fun folds(points: List<FloatArray>, reach: Float): Array<FloatArray?> {
    val n = points.size
    val out = arrayOfNulls<FloatArray>(n)
    fun dir(i: Int) = atan2(points[i + 1][1] - points[i][1], points[i + 1][0] - points[i][0])
    fun len(i: Int) = hypot(points[i + 1][0] - points[i][0], points[i + 1][1] - points[i][1])
    fun turn(i: Int): Float { val t = dir(i) - dir(i - 1); return if (t > PI) t - 2 * PI.toFloat() else if (t < -PI) t + 2 * PI.toFloat() else t }
    var i = 1
    while (i < n - 1) {
        val first = turn(i)
        if (abs(first) < 1e-3f) { i++; continue }
        // Die ganze Kurve: alle Punkte, an denen es in dieselbe Richtung weitergeht, ohne ein langes gerades Stück dazwischen.
        var j = i
        var sum = first
        while (j + 1 < n - 1 && turn(j + 1) * first > 0 && abs(turn(j + 1)) >= 1e-3f && len(j) < reach) { j++; sum += turn(j) }
        val tight = (i..j).any { minOf(len(it - 1).takeIf { _ -> it > i } ?: Float.MAX_VALUE, len(it).takeIf { _ -> it < j } ?: Float.MAX_VALUE) < reach * abs(turn(it)) } || i == j
        if (tight && abs(sum) < 2.6f) {
            val a = points[i]; val b = points[j]
            val u = dir(i - 1); val w = dir(j)
            val cross = sin(w - u)
            // Schnittpunkt der beiden Geraden; bei einer einzelnen Ecke ist es die Ecke selbst.
            val t = if (i == j || abs(cross) < 1e-3f) 0f else ((b[0] - a[0]) * sin(w) - (b[1] - a[1]) * cos(w)) / cross
            val side = if (sum > 0) 1f else -1f
            val mid = u + sum / 2
            val far = 1f / cos(sum / 2)
            val back = reach * abs(kotlin.math.tan(sum / 2)) - t
            if (back < len(i - 1) && back < len(j)) for (k in i..j) out[k] = floatArrayOf(a[0] + cos(u) * t, a[1] + sin(u) * t, -sin(mid) * side * far, cos(mid) * side * far)
        }
        i = j + 1
    }
    return out
}

/** Merkt sich die Bänder fertiger Linien. Wird ein Pfad nicht mehr gebraucht, verschwinden seine Bänder mit ihm. */
internal class RibbonInk {
    private class Known(val line: FloatArray) { val whole = HashMap<Float, Ribbon?>() }
    private val known = WeakHashMap<Path, Known>()
    private val paint = Paint()

    /** [px]: So groß ist ein Bildpunkt in den Einheiten des Pfads. */
    fun draw(canvas: Canvas, path: Path, color: Color, width: Float, px: Float, from: Float, to: Float) {
        if (color.alpha <= 0f || width <= 0f) return
        val k = known.getOrPut(path) { Known(path.asAndroidPath().approximate(px * 0.15f)) }
        val whole = from <= 0f && to >= 1f
        // Pulsierende Breiten gibt es viele: nicht alle aufheben.
        if (whole && k.whole.size > 12) k.whole.clear()
        val r = (if (whole) k.whole.getOrPut(width) { ribbon(k.line, 0f, 1f, width, 1.4f * px) } else ribbon(k.line, from, to, width, 1.4f * px)) ?: return
        canvas.drawVertices(Canvas.VertexMode.TRIANGLES, r.xy.size, r.xy, 0, null, 0, r.tinted(color.toArgb()), 0, r.index, 0, r.index.size, paint)
    }
}

/** Wie drawPath mit rundem Strich, aber für Linien unter bewegter Kamera, siehe [ribbon]. */
internal fun DrawScope.ribbon(ink: RibbonInk, path: Path, color: Color, width: Float, px: Float = 1f, from: Float = 0f, to: Float = 1f) =
    ink.draw(drawContext.canvas.nativeCanvas, path, color, width, px, from, to)
