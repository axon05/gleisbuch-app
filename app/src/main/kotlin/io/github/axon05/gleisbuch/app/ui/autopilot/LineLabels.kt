package io.github.axon05.gleisbuch.app.ui.autopilot

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.math.ceil

/** Ein möglicher Platz für ein Linienschild. [shared]: Hier fahren auch andere Linien, das Schild wäre weniger eindeutig. */
internal class LabelSpot(val at: Offset, val shared: Boolean)

/** Was beschriftet werden soll: [key] ist die Linie, [size] das Schild in Pixeln, [spots] die Plätze in Metern. */
internal class LabelRequest(val key: String, val size: Size, val spots: List<LabelSpot>)

/** Ein platziertes Schild in Pixeln. [anchor] liegt auf der Linie; [leader]: Das Schild steht abseits und braucht einen Strich dorthin. */
internal class PlacedLabel(val key: String, val rect: Rect, val anchor: Offset, val leader: Boolean, val alpha: Float)

/** Der Ausschnitt des Plans: rechnet Meter in Pixel um. [turn]: um so viel Grad ist die Karte im Uhrzeigersinn gedreht. */
internal class PlanView(val center: Offset, val camera: Offset, val scale: Float, turn: Float = 0f, private val tilt: Tilt? = null) {
    private val sin = kotlin.math.sin(turn * kotlin.math.PI.toFloat() / 180f)
    private val cos = kotlin.math.cos(turn * kotlin.math.PI.toFloat() / 180f)
    fun toScreen(p: Offset) = flat(p).let { tilt?.project(it) ?: it }
    fun toPlan(p: Offset) = onPlan(tilt?.unproject(p) ?: p)
    private fun flat(p: Offset) = center + (p - camera).let { Offset(it.x * cos - it.y * sin, it.x * sin + it.y * cos) } * scale
    private fun onPlan(p: Offset) = camera + ((p - center) / scale).let { Offset(it.x * cos + it.y * sin, it.y * cos - it.x * sin) }
}

/**
 * Die nach hinten gekippte Bühne in Zahlen, wie Android sie zeichnet: Drehachse ist die Unterkante bei [pivot], das Auge
 * sitzt [distance] Pixel davor. Damit stehen Schilder und Profilbild aufrecht genau über ihrem Punkt auf der Karte.
 */
internal class Tilt(private val pivot: Offset, degrees: Float, private val distance: Float, private val zoom: Float = 1f) {
    private val sin = kotlin.math.sin(degrees * kotlin.math.PI.toFloat() / 180f)
    private val cos = kotlin.math.cos(degrees * kotlin.math.PI.toFloat() / 180f)
    fun project(p: Offset): Offset {
        val up = (pivot.y - p.y) * zoom
        val f = distance / (distance + up * sin).coerceAtLeast(1f)
        return Offset(pivot.x + (p.x - pivot.x) * zoom * f, pivot.y - up * cos * f)
    }
    fun unproject(p: Offset): Offset {
        val v = pivot.y - p.y
        val up = v * distance / (distance * cos - v * sin).coerceAtLeast(1f)
        return Offset(pivot.x + (p.x - pivot.x) * (distance + up * sin) / distance / zoom, pivot.y - up / zoom)
    }
}

/**
 * Verteilt die Linienschilder auf dem Netzplan. Feste Regel: Kein Schild überlappt ein anderes, das Profilbild oder den Rand.
 * Gesucht wird erst auf der Linie, dann neben ihr, zuletzt irgendwo frei mit einem Strich zur Linie.
 *
 * Merkt sich die Plätze: Ein Schild bleibt an seiner Stelle auf der Karte, solange sie frei ist. Sonst würden die Schilder
 * bei jedem Bild neu verteilt und umherspringen. Muss eins umziehen, blendet es am neuen Platz ein, statt
 * hinzugleiten, denn unterwegs würde es andere überdecken.
 */
internal class LineLabelLayout {
    private class Slot(val anchor: Offset, val shift: Offset, val leader: Boolean, var alpha: Float = 0f)

    private val slots = HashMap<String, Slot>()

    /**
     * Ein Bild weiter. [requests] in der Reihenfolge ihrer Wichtigkeit, [marker]/[markerRadius] das Profilbild,
     * [avoid] Punkte, die möglichst frei bleiben (Umsteigepunkte, Ziel), [gap] der Mindestabstand. Alles in Pixeln.
     */
    fun place(
        requests: List<LabelRequest>, view: PlanView, safe: Rect,
        marker: Offset, markerRadius: Float, avoid: List<Offset>, gap: Float, fadeStep: Float,
    ): List<PlacedLabel> {
        slots.keys.retainAll(requests.mapTo(HashSet()) { it.key })
        val taken = HashMap<String, Rect>()

        fun free(key: String, r: Rect, margin: Float): Boolean =
            r.left >= safe.left && r.top >= safe.top && r.right <= safe.right && r.bottom <= safe.bottom &&
                distance(r, marker) >= markerRadius + margin &&
                taken.none { (k, other) -> k != key && r.inflate(margin).overlaps(other) }

        // Erst alle, die bleiben können: Ein neues Schild verdrängt kein altes.
        for (q in requests) {
            val slot = slots[q.key] ?: continue
            val anchor = view.toScreen(slot.anchor)
            val rect = centered(anchor + slot.shift, q.size)
            if (safe.contains(anchor) && free(q.key, rect, gap)) taken[q.key] = rect else slots.remove(q.key)
        }
        // Dann die ohne Platz, und die mit Strich, falls inzwischen auf der Linie etwas frei ist. Neue Plätze brauchen
        // doppelten Abstand, sonst wären sie beim nächsten Bild gleich wieder weg.
        for (q in requests) {
            val old = slots[q.key]
            if (old != null && !old.leader) continue
            val visible = q.spots.map { it to view.toScreen(it.at) }.filter { safe.contains(it.second) }
            if (visible.isEmpty()) continue
            val ranked = visible.sortedBy { (spot, p) -> cost(spot, p, safe, marker, avoid, q.size) }
            val found = onLine(q, ranked) { free(q.key, it, gap * 2) }
                ?: if (old == null) offLine(q, ranked, view, safe, gap) { free(q.key, it, gap * 2) } else null
            if (found != null) {
                slots[q.key] = found
                taken[q.key] = centered(view.toScreen(found.anchor) + found.shift, q.size)
            }
        }
        return requests.mapNotNull { q ->
            val slot = slots[q.key] ?: return@mapNotNull null
            slot.alpha = (slot.alpha + fadeStep).coerceAtMost(1f)
            PlacedLabel(q.key, taken.getValue(q.key), view.toScreen(slot.anchor), slot.leader, slot.alpha)
        }
    }

    /** Mitten auf der Linie, sonst direkt daneben. */
    private fun onLine(q: LabelRequest, ranked: List<Pair<LabelSpot, Offset>>, free: (Rect) -> Boolean): Slot? {
        ranked.firstOrNull { (_, p) -> free(centered(p, q.size)) }?.let { (spot, _) -> return Slot(spot.at, Offset.Zero, false) }
        val dx = q.size.width * 0.6f
        val dy = q.size.height * 0.9f
        val shifts = listOf(Offset(dx, 0f), Offset(-dx, 0f), Offset(0f, -dy), Offset(0f, dy))
        for ((spot, p) in ranked) for (s in shifts) if (free(centered(p + s, q.size))) return Slot(spot.at, s, false)
        return null
    }

    /** Der nächste freie Platz im Raster, mit Strich zur Linie. Ist wirklich alles voll: keiner, denn verdecken ist verboten. */
    private fun offLine(
        q: LabelRequest, ranked: List<Pair<LabelSpot, Offset>>, view: PlanView, safe: Rect, gap: Float, free: (Rect) -> Boolean,
    ): Slot? {
        val anchor = ranked.first().second
        var best: Offset? = null
        var y = safe.top + q.size.height / 2
        while (y <= safe.bottom - q.size.height / 2) {
            var x = safe.left + q.size.width / 2
            while (x <= safe.right - q.size.width / 2) {
                val c = Offset(x, y)
                val b = best
                if ((b == null || (c - anchor).getDistance() < (b - anchor).getDistance()) && free(centered(c, q.size))) best = c
                x += q.size.width / 2 + gap
            }
            y += q.size.height / 2 + gap
        }
        return best?.let { Slot(view.toPlan(anchor), it - anchor, true) }
    }

    /** Je kleiner, desto besser: mittlerer Abstand zu dir, eigene Strecke statt Stammstrecke, keine Umsteigepunkte verdecken. */
    private fun cost(spot: LabelSpot, p: Offset, safe: Rect, marker: Offset, avoid: List<Offset>, size: Size): Float {
        val far = abs((p - marker).getDistance() / safe.width - 0.3f)
        val rect = centered(p, size)
        return far + (if (spot.shared) 0.5f else 0f) + (if (avoid.any { distance(rect, it) < size.height * 0.4f }) 0.3f else 0f)
    }
}

private fun centered(c: Offset, s: Size) = Rect(Offset(c.x - s.width / 2, c.y - s.height / 2), s)

/** Abstand von [p] zum Rand von [r], 0 wenn der Punkt darin liegt. */
internal fun distance(r: Rect, p: Offset): Float =
    (p - Offset(p.x.coerceIn(r.left, r.right), p.y.coerceIn(r.top, r.bottom))).getDistance()

/**
 * Plätze entlang jeder Linie, alle [step] Meter. Nur bis [reach] Meter um den Mittelpunkt: Ein ICE fährt weiter, als
 * der Plan zeigt, und niemand braucht ein Schild in München, wenn er in Köln steht.
 */
internal fun labelSpots(lines: List<List<Offset>>, step: Float, reach: Float): List<List<LabelSpot>> {
    val points = lines.map { pts ->
        buildList {
            for (i in 1 until pts.size) {
                val a = pts[i - 1]
                val d = pts[i] - a
                val len = d.getDistance()
                if (len == 0f) continue
                val unit = d / len
                // Nur das Stück der Strecke, das im Umkreis liegen kann.
                val foot = -(a.x * unit.x + a.y * unit.y)
                val from = (foot - reach).coerceIn(0f, len)
                val to = (foot + reach).coerceIn(0f, len)
                val n = ceil((to - from) / step).toInt()
                for (k in 0 until n) (a + unit * (from + (to - from) * k / n)).let { if (it.getDistance() <= reach) add(it) }
            }
            pts.lastOrNull()?.let { if (it.getDistance() <= reach) add(it) }
        }
    }
    return points.mapIndexed { i, own ->
        own.map { p ->
            LabelSpot(p, points.withIndex().any { (j, other) -> j != i && other.any { (it - p).getDistanceSquared() < step * step } })
        }
    }
}
