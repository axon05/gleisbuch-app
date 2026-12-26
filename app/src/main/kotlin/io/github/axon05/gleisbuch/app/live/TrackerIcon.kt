package io.github.axon05.gleisbuch.app.live

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoMode
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.ui.posts.LineShape
import io.github.axon05.gleisbuch.app.ui.posts.lineLook
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import io.github.axon05.gleisbuch.app.ui.checkin.transportIcon

/**
 * Das Verkehrsmittel als runde Marke für den Fortschrittsbalken: Kreis in App-Farbe, Symbol dunkel darauf.
 * Gezeichnet aus denselben Symbolen wie in der App, damit Bus und Tram in der Benachrichtigung
 * nicht plötzlich anders aussehen. Ein Ersatzbus bleibt trotzdem ein Bus.
 */
object TrackerIcon {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Bitmap>()

    fun bitmap(category: String?, background: Int, foreground: Int, sizePx: Int = 96): Bitmap =
        cache.getOrPut("$category-$background-$foreground-$sizePx") { draw(transportIcon(category), background, foreground, sizePx) }

    /** Das grüne Zeichen des Autopiloten allein, solange noch keine Linie feststeht, und als Marke auf dem Balken. */
    fun autopilot(context: Context, size: Int = 192): Bitmap = cache.getOrPut("autopilot-$size") {
        draw(Icons.Filled.AutoMode, ContextCompat.getColor(context, R.color.live_accent), ContextCompat.getColor(context, R.color.live_on_accent), size, share = 0.74f)
    }

    /**
     * Das Linienschild als großes Symbol, in Form und Farbe wie in der App. Mit [autopilot] sitzt unten rechts sein
     * grünes Zeichen: So sieht man auf einen Blick, wer hier fährt.
     */
    fun sign(context: Context, line: String, category: String?, operator: String?, color: String?, autopilot: Boolean): Bitmap =
        cache.getOrPut("sign-$line-$category-$operator-$color-$autopilot") {
            val look = lineLook(line, category, operator, color, null)
            val size = 192
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = look.text.toInt()
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(ResourcesCompat.getFont(context, R.font.space_grotesk), Typeface.BOLD)
                textSize = if (autopilot) 92f else 76f
            }
            val label = shortLine(line)
            // Lange Namen werden kleiner, das Schild bleibt gleich groß.
            val room = size - 36f
            text.measureText(label).let { if (it > room) text.textSize *= room / it }
            val width = maxOf(text.measureText(label) + 36f, 130f)
            // Mit Zeichen rückt das Schild nach oben und macht ihm Platz.
            val top = if (autopilot) 0f else 44f
            val box = RectF((size - width) / 2, top, (size + width) / 2, top + 104f)
            val radius = when (look.shape) { LineShape.PILL -> 52f; LineShape.ROUNDED -> 26f; else -> 12f }
            canvas.drawRoundRect(box, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = look.background.toInt() })
            look.border?.let { edge ->
                canvas.drawRoundRect(box, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = edge.toInt(); style = Paint.Style.STROKE; strokeWidth = 5f })
            }
            canvas.drawText(label, size / 2f, box.centerY() - (text.ascent() + text.descent()) / 2, text)
            if (autopilot) {
                val mark = draw(Icons.Filled.AutoMode, ContextCompat.getColor(context, R.color.live_accent), ContextCompat.getColor(context, R.color.live_on_accent), 88, share = 0.74f)
                // Ein ausgestanzter Rand trennt das Zeichen vom Schild, egal welche Farbe es hat.
                canvas.drawCircle(147f, 148f, 50f, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
                canvas.drawBitmap(mark, 103f, 104f, null)
            }
            bitmap
        }

    /** Nur das Symbol in einer Farbe, für die Widgets. */
    fun icon(key: String, icon: ImageVector, color: Int): Bitmap = cache.getOrPut("icon-$key-$color") { draw(icon, 0, color, 96, share = 1f) }

    /** Nur das Symbol, weiß auf durchsichtig: So will Android kleine Symbole, die Farbe macht das System. */
    fun glyph(key: String, icon: ImageVector): Bitmap =
        cache.getOrPut("glyph-$key") { draw(icon, 0, 0xFFFFFFFF.toInt(), 96, share = 0.92f) }

    private fun draw(icon: ImageVector, background: Int, foreground: Int, size: Int, share: Float = 0.6f): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val half = size / 2f
        canvas.drawCircle(half, half, half, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = background })
        // Symbol auf 60 % des Kreises (ohne Kreis fast ganz), mittig.
        val glyph = size * share
        val matrix = Matrix().apply {
            setScale(glyph / icon.viewportWidth, glyph / icon.viewportHeight)
            postTranslate((size - glyph) / 2f, (size - glyph) / 2f)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = foreground; style = Paint.Style.FILL }
        fun visit(node: VectorNode) {
            when (node) {
                is VectorGroup -> node.forEach(::visit)
                is VectorPath -> {
                    val path = node.pathData.toPath().asAndroidPath()
                    path.transform(matrix)
                    canvas.drawPath(path, paint)
                }
            }
        }
        visit(icon.root)
        return bitmap
    }
}
