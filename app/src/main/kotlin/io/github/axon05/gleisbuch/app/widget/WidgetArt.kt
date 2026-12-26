package io.github.axon05.gleisbuch.app.widget

import androidx.compose.ui.geometry.Offset
import io.github.axon05.gleisbuch.app.ui.autopilot.STAGE_LINES
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.res.ResourcesCompat
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.live.LiveRide
import io.github.axon05.gleisbuch.app.live.TrackerIcon
import io.github.axon05.gleisbuch.app.live.railArgb
import io.github.axon05.gleisbuch.app.live.sectionLengths
import io.github.axon05.gleisbuch.app.live.shortLine
import io.github.axon05.gleisbuch.app.ui.autopilot.HUB
import io.github.axon05.gleisbuch.app.ui.autopilot.INTERCHANGES
import io.github.axon05.gleisbuch.app.ui.autopilot.LINES
import io.github.axon05.gleisbuch.app.ui.autopilot.roundedLine
import io.github.axon05.gleisbuch.app.ui.navigation.AutopilotBadge
import io.github.axon05.gleisbuch.app.ui.posts.LineShape
import io.github.axon05.gleisbuch.app.ui.posts.lineLook
import io.github.axon05.gleisbuch.app.ui.posts.readableOn
import io.github.axon05.gleisbuch.app.ui.theme.Palette
import io.github.axon05.gleisbuch.app.ui.theme.drawMotif
import kotlin.math.min
import kotlin.math.roundToInt

/** Ein fertiges Bild und wie groß es im Widget steht, in dp. */
class Art(val bitmap: Bitmap, val width: Float, val height: Float)

/**
 * Was ein Widget nicht selbst kann, wird hier gemalt: die Linie mit Halten, Linienschilder, Zahlen in der App-Schrift
 * und der Hintergrund des gewählten Designs. Android lässt im Widget nur Text, Bilder und Flächen zu.
 */
class WidgetArt(private val context: Context, private val palette: Palette) {
    private val density = context.resources.displayMetrics.density
    private val font: Typeface = Typeface.create(ResourcesCompat.getFont(context, R.font.space_grotesk), Typeface.BOLD)

    private fun art(width: Float, height: Float, scale: Float = density, draw: (Canvas) -> Unit): Art {
        val bitmap = Bitmap.createBitmap((width * scale).roundToInt().coerceIn(1, 2000), (height * scale).roundToInt().coerceIn(1, 2000), Bitmap.Config.ARGB_8888)
        // Ab hier wird in dp gemalt.
        draw(Canvas(bitmap).apply { scale(bitmap.width / width, bitmap.height / height) })
        return Art(bitmap, width, height)
    }

    private fun fill(color: Color) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toArgb() }

    /** Fläche, Farbschein und Motiv des Designs, mit feinem Rand. Halbe Auflösung: Es ist nur Hintergrund. */
    fun background(width: Float, height: Float): Art = art(width, height, scale = min(density, 1.75f)) { canvas ->
        val radius = radius()
        val box = RectF(0f, 0f, width, height)
        canvas.clipPath(Path().apply { addRoundRect(box, radius, radius, Path.Direction.CW) })
        canvas.drawColor(palette.surface.toArgb())
        canvas.drawRect(box, Paint().apply {
            shader = LinearGradient(0f, 0f, width * 0.7f, height, palette.accent.copy(alpha = 0.16f).toArgb(), palette.accent.copy(alpha = 0f).toArgb(), Shader.TileMode.CLAMP)
        })
        // Das Motiv richtet sich nach der Breite. In einem flachen Widget säße der Bogen unter dem Rand, also kleiner und rechts.
        val side = min(width, height * 1.7f)
        // Nur ein Hauch: Darüber stehen Zeiten, und die gehen vor.
        val layer = canvas.saveLayerAlpha(box, 90)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(canvas), Size(side, height)) {
            translate(left = width - side) { drawMotif(palette) }
        }
        canvas.restoreToCount(layer)
        canvas.drawRoundRect(RectF(0.5f, 0.5f, width - 0.5f, height - 0.5f), radius, radius, fill(palette.line).apply { style = Paint.Style.STROKE; strokeWidth = 1f })
    }

    /** So rund wie die Widgets des Systems. */
    fun radius(): Float =
        if (Build.VERSION.SDK_INT >= 31) context.resources.getDimension(android.R.dimen.system_app_widget_background_radius) / density else 24f

    fun number(text: String, size: Float, color: Color = palette.accent): Art {
        val paint = fill(color).apply { typeface = font; textSize = size }
        return art(paint.measureText(text) + 2f, size * 1.12f) { it.drawText(text, 1f, size * 0.9f, paint) }
    }

    /** Linienschild in Form und Farbe wie in der App. */
    fun sign(line: String, category: String?, operator: String?, color: String?, height: Float = 24f): Art {
        val look = lineLook(line, category, operator, color, null)
        val label = shortLine(line)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = look.text.toInt(); typeface = font; textSize = height * 0.66f; textAlign = Paint.Align.CENTER }
        val width = maxOf(paint.measureText(label) + height * 0.75f, height * 1.5f)
        return art(width, height) { canvas ->
            val radius = when (look.shape) { LineShape.PILL -> height / 2; LineShape.ROUNDED -> height / 4; else -> height / 8 }
            val box = RectF(0.75f, 0.75f, width - 0.75f, height - 0.75f)
            canvas.drawRoundRect(box, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = look.background.toInt() })
            look.border?.let { edge -> canvas.drawRoundRect(box, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = edge.toInt(); style = Paint.Style.STROKE; strokeWidth = 1.5f }) }
            canvas.drawText(label, width / 2, height / 2 - (paint.ascent() + paint.descent()) / 2, paint)
        }
    }

    /**
     * Die Fahrt als Linie wie in der App: Abschnitte so lang wie ihre Fahrzeit, Halte als Ringe (verspätete gelb),
     * das Verkehrsmittel fährt als runde Marke mit.
     */
    fun rail(ride: LiveRide, units: Int, next: Int, width: Float, height: Float = 26f, me: String? = null): Art = art(width, height) { canvas ->
        val argb = railArgb(ride.line, ride.category, ride.operator, ride.color)
        val color = Color(argb)
        val lengths = ride.sectionLengths()
        val total = lengths.sum().coerceAtLeast(1)
        val y = height / 2
        val car = height / 2 - 1f
        val at = width * units.coerceIn(0, total) / total
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 4f; strokeCap = Paint.Cap.ROUND }
        // Halte, die zu dicht stünden, fallen weg: Sonst würde aus der Linie eine Perlenkette.
        val marks = buildList<Pair<Int, Float>> {
            var u = 0
            lengths.dropLast(1).forEachIndexed { i, l -> u += l; (width * u / total).let { x -> if (x - (lastOrNull()?.second ?: 0f) >= 13f && width - x >= 8f) add(i + 1 to x) } }
        }
        val edges = listOf(0f) + marks.map { it.second } + width
        edges.zipWithNext().forEachIndexed { i, (a, b) ->
            val from = a + if (i == 0) 2f else 5f
            val to = b - if (i == edges.size - 2) 2f else 5f
            val split = at.coerceIn(from, maxOf(from, to))
            if (split < to) canvas.drawLine(split, y, to, y, stroke.apply { this.color = color.copy(alpha = 0.3f).toArgb() })
            if (split > from) canvas.drawLine(from, y, split, y, stroke.apply { this.color = argb })
        }
        for ((stop, x) in marks) {
            val past = stop < next
            val edge = if (ride.stops[stop].delayMinutes >= 3) Color(0xFFFFC94D) else if (past) color else androidx.compose.ui.graphics.lerp(palette.line, color, 0.6f)
            canvas.drawCircle(x, y, 5.8f, fill(palette.surface))
            if (past) canvas.drawCircle(x, y, 4.3f, fill(Color.White))
            canvas.drawCircle(x, y, 4.3f, fill(edge).apply { style = Paint.Style.STROKE; strokeWidth = 1.8f })
        }
        val x = at.coerceIn(car, width - car)
        marker(canvas, x, y, car, color, ride.category, me)
    }

    /** Du auf der Linie: dein Profilbild im weißen Ring, sonst das Verkehrsmittel in Linienfarbe. */
    private fun marker(canvas: Canvas, x: Float, y: Float, r: Float, color: Color, category: String?, me: String?) {
        val bitmap = me?.let(::load)
        if (bitmap == null) {
            val argb = color.toArgb()
            val mark = TrackerIcon.bitmap(category, argb, readableOn(argb.toLong() and 0xFFFFFFFFL).toInt())
            canvas.drawBitmap(mark, null, RectF(x - r, y - r, x + r, y + r), smooth)
            return
        }
        canvas.drawCircle(x, y, r + 1.5f, fill(color))
        canvas.drawCircle(x, y, r, fill(Color.White))
        round(canvas, bitmap, x, y, r - 1.5f)
    }

    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    /** Datei auf dem Gerät oder "asset:…" für die Vorschau. */
    private fun load(picture: String): Bitmap? =
        runCatching { if (picture.startsWith("asset:")) context.assets.open(picture.removePrefix("asset:")).use(BitmapFactory::decodeStream) else BitmapFactory.decodeFile(picture) }.getOrNull()

    /** Bild rund ausgeschnitten, mittig statt gestaucht. */
    private fun round(canvas: Canvas, bitmap: Bitmap, x: Float, y: Float, r: Float) {
        val side = min(bitmap.width, bitmap.height)
        val left = (bitmap.width - side) / 2
        val top = (bitmap.height - side) / 2
        canvas.save()
        canvas.clipPath(Path().apply { addCircle(x, y, r, Path.Direction.CW) })
        canvas.drawBitmap(bitmap, Rect(left, top, left + side, top + side), RectF(x - r, y - r, x + r, y + r), smooth)
        canvas.restore()
    }

    private fun halt(canvas: Canvas, x: Float, y: Float, r: Float, edge: Color = palette.surface) {
        canvas.drawCircle(x, y, r + 2f, fill(edge))
        canvas.drawCircle(x, y, r, fill(Color.White))
    }

    /**
     * Die kommenden Halte als senkrechte Linie, wie in der App: oben fährst du, darunter je Zeile ein Halt.
     * [delays] in Minuten; [skipped]: Vor dem letzten Halt fehlen welche, dort ist die Linie gepunktet.
     */
    fun track(ride: LiveRide, delays: List<Int>, lead: Float, row: Float, skipped: Boolean, me: String?, width: Float = 26f): Art = art(width, lead + row * delays.size) { canvas ->
        val color = Color(railArgb(ride.line, ride.category, ride.operator, ride.color))
        val x = width / 2
        val r = min(lead / 2 - 1.5f, 11f)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 5f; strokeCap = Paint.Cap.ROUND }
        fun at(i: Int) = lead + row * (i + 0.5f)
        // Hinter dir ist die Linie voll, vor dir blass.
        canvas.drawLine(x, 0f, x, lead / 2, stroke.apply { this.color = color.toArgb(); strokeCap = Paint.Cap.BUTT })
        val ahead = androidx.compose.ui.graphics.lerp(palette.surface, color, 0.65f).toArgb()
        for (i in delays.indices) {
            val from = if (i == 0) lead / 2 else at(i - 1)
            if (i == delays.lastIndex && skipped) {
                var y = from + 9f
                while (y < at(i) - 6f) { canvas.drawCircle(x, y, 1.8f, fill(Color(ahead))); y += 5.5f }
            } else canvas.drawLine(x, from, x, at(i), stroke.apply { this.color = ahead })
        }
        delays.forEachIndexed { i, late -> halt(canvas, x, at(i), if (i == delays.lastIndex) 5.2f else 4.2f, if (late >= 3) palette.highlight else color) }
        marker(canvas, x, lead / 2, r, color, ride.category, me)
    }

    /** Der Feed als Linie wie auf der Startseite: Jeder Halt ist ein Mensch, das Stück danach hat die Farbe seiner Fahrt. */
    fun people(list: List<WidgetCheckin>, row: Float, face: Float): Art = art(face + 6f, row * list.size) { canvas ->
        val x = (face + 6f) / 2
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 5f }
        list.forEachIndexed { i, c ->
            val color = railArgb(c.line, c.category, c.operator, c.color)
            val y = row * (i + 0.5f)
            canvas.drawLine(x, y, x, row * (i + 1.5f), stroke.apply { this.color = color })
            if (i == 0) canvas.drawLine(x, 0f, x, y, stroke)
        }
        list.forEachIndexed { i, c ->
            val y = row * (i + 0.5f)
            canvas.drawCircle(x, y, face / 2 + 3f, fill(palette.surface))
            canvas.drawCircle(x, y, face / 2, fill(Color.White))
            val picture = c.picture?.let(::load)
            if (picture != null) round(canvas, picture, x, y, face / 2 - 1.5f)
            else {
                canvas.drawCircle(x, y, face / 2 - 1.5f, fill(palette.accentSoft))
                val text = fill(palette.onAccentSoft).apply { typeface = font; textAlign = Paint.Align.CENTER; textSize = face * 0.46f }
                canvas.drawText(c.name.take(1).uppercase(), x, y - (text.ascent() + text.descent()) / 2, text)
            }
        }
    }

    /**
     * Der Netzplan des Autopiloten bis an den Rand des Widgets, mit dir am Umsteigepunkt [hub] (Anteil von Breite und Höhe).
     * Unterwegs leuchtet die eigene Linie. [text]: Ab dort (Anteil) läuft der Plan für die Schrift aus, unten oder rechts.
     */
    fun net(badge: AutopilotBadge, width: Float, height: Float, side: Float, hub: Offset, me: String?, text: Float, below: Boolean): Art = art(width, height, scale = min(density, 2.5f)) { canvas ->
        val riding = badge as? AutopilotBadge.Riding
        val colors = listOf(riding?.let { Color(it.color) } ?: palette.accent) + palette.lines.drop(1)
        val bright = LINES.indices.map { i ->
            when (badge) {
                AutopilotBadge.Idle -> 0.75f
                AutopilotBadge.Listening -> if (i == 0) 1f else 0.5f
                AutopilotBadge.Asking -> if (i < 2) 1f else 0.25f
                is AutopilotBadge.Riding -> if (i == 0) 1f else 0.25f
            }
        }
        // Eigener Grund statt des Motivs: Netz auf Regenbogen wäre ein Knoten.
        canvas.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, width, height), radius(), radius(), Path.Direction.CW) })
        canvas.drawColor(palette.surface.toArgb())
        val stroke = side * 0.042f
        fun place(p: Offset) = Offset(width * hub.x + (p.x - HUB.x) * side, height * hub.y + (p.y - HUB.y) * side)
        fun line(color: Color, width: Float) = fill(color).apply { style = Paint.Style.STROKE; strokeWidth = width; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        // Die eigene Linie zuletzt: Sie liegt oben.
        for (i in STAGE_LINES.indices.reversed()) {
            val path = roundedLine(STAGE_LINES[i].map(::place), side * 0.07f).asAndroidPath()
            canvas.drawPath(path, line(palette.surface, stroke * 1.7f))
            canvas.drawPath(path, line(androidx.compose.ui.graphics.lerp(palette.surface, colors[i], bright[i]), stroke))
        }
        INTERCHANGES.drop(1).forEach { p -> place(p).let { halt(canvas, it.x, it.y, stroke * 0.85f) } }
        // Zur Schrift hin wird es ruhig.
        val clear = palette.surface.copy(alpha = 0f).toArgb()
        val solid = palette.surface.toArgb()
        canvas.drawRect(0f, 0f, width, height, Paint().apply {
            shader = LinearGradient(0f, 0f, if (below) 0f else width, if (below) height else 0f, intArrayOf(clear, clear, solid, solid), floatArrayOf(0f, (text - 0.16f).coerceAtLeast(0f), text, 1f), Shader.TileMode.CLAMP)
        })
        val c = place(HUB)
        val face = me?.let(::load)
        val r = stroke * if (face != null) 2.6f else 1.5f
        canvas.drawCircle(c.x, c.y, r * 1.45f, fill((if (badge == AutopilotBadge.Asking) palette.highlight else colors[0]).copy(alpha = 0.35f)))
        // Ring unterwegs: so weit ist die Fahrt.
        if (riding != null) canvas.drawArc(RectF(c.x - r * 1.45f, c.y - r * 1.45f, c.x + r * 1.45f, c.y + r * 1.45f), -90f, 360f * riding.progress, false, line(colors[0], r * 0.2f))
        canvas.drawCircle(c.x, c.y, r * 1.12f, fill(colors[0]))
        canvas.drawCircle(c.x, c.y, r, fill(Color.White))
        if (face != null) round(canvas, face, c.x, c.y, r * 0.88f)
    }

    /** Anteil einer Strecke, für "Köln → Berlin", in den Linienfarben des Designs; bei Pride und Trans die Flagge. */
    fun bar(share: Float, width: Float, me: String?, height: Float = 26f): Art = art(width, height) { canvas ->
        val y = height / 2
        val from = 7f
        val to = width - 7f
        val r = height / 2 - 2f
        val at = (from + (to - from) * share.coerceIn(0f, 1f)).coerceIn(r + 1f, width - r - 1f)
        val rail = palette.rail
        val piece = (to - from) / rail.size
        rail.forEachIndexed { i, color ->
            val a = from + piece * i
            val b = a + piece
            val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 5f }
            canvas.drawLine(a, y, b, y, stroke.apply { this.color = androidx.compose.ui.graphics.lerp(palette.surface, color, 0.35f).toArgb() })
            if (at > a) canvas.drawLine(a, y, min(b, at), y, stroke.apply { this.color = color.toArgb() })
        }
        halt(canvas, from, y, 4.5f, rail.first())
        halt(canvas, to, y, 4.5f, rail.last())
        val face = me?.let(::load)
        canvas.drawCircle(at, y, if (face != null) r + 1f else 7.5f, fill(palette.accent))
        canvas.drawCircle(at, y, if (face != null) r - 0.5f else 4.5f, fill(Color.White))
        if (face != null) round(canvas, face, at, y, r - 2f)
    }

    /** Rundes Zeichen wie der Knopf in der App: ruhig, lauschend, fragend oder unterwegs in Linienfarbe mit Ring. */
    fun pilot(badge: AutopilotBadge, size: Float): Art = art(size, size) { canvas ->
        val c = size / 2
        val ring = size * 0.055f
        val inner = c - ring * 2.4f
        fun arc(color: Color, sweep: Float) = canvas.drawArc(RectF(ring, ring, size - ring, size - ring), -90f, sweep, false,
            fill(color).apply { style = Paint.Style.STROKE; strokeWidth = ring * 1.5f; strokeCap = Paint.Cap.ROUND })
        when (badge) {
            is AutopilotBadge.Riding -> {
                val color = Color(badge.color)
                arc(color.copy(alpha = 0.3f), 360f)
                arc(color, 360f * badge.progress)
                canvas.drawCircle(c, c, inner, fill(color))
                val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = font; textAlign = Paint.Align.CENTER; textSize = size * 0.32f
                    this.color = readableOn(badge.color.toLong() and 0xFFFFFFFFL).toInt()
                }
                val label = shortLine(badge.line)
                text.measureText(label).let { if (it > inner * 1.6f) text.textSize *= inner * 1.6f / it }
                canvas.drawText(label, c, c - (text.ascent() + text.descent()) / 2, text)
            }
            else -> {
                val asking = badge == AutopilotBadge.Asking
                if (badge != AutopilotBadge.Idle) arc((if (asking) palette.highlight else palette.accent).copy(alpha = 0.45f), 360f)
                val back = if (asking) palette.highlight else if (badge == AutopilotBadge.Idle) palette.accentSoft else palette.accent
                val front = if (asking) palette.canvas else if (badge == AutopilotBadge.Idle) palette.onAccentSoft else palette.onAccent
                canvas.drawCircle(c, c, inner, fill(back))
                if (asking) {
                    val text = fill(front).apply { typeface = font; textAlign = Paint.Align.CENTER; textSize = size * 0.46f }
                    canvas.drawText("?", c, c - (text.ascent() + text.descent()) / 2, text)
                } else canvas.drawBitmap(TrackerIcon.icon("auto", Icons.Filled.AutoMode, front.toArgb()), null, RectF(c - inner * 0.6f, c - inner * 0.6f, c + inner * 0.6f, c + inner * 0.6f), Paint(Paint.FILTER_BITMAP_FLAG))
            }
        }
    }

    fun icon(key: String, icon: ImageVector, color: Color): Bitmap = TrackerIcon.icon(key, icon, color.toArgb())

    val add: ImageVector get() = Icons.Filled.Add
    val auto: ImageVector get() = Icons.Filled.AutoMode
}
