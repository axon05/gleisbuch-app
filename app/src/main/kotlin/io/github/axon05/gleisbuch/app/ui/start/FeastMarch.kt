package io.github.axon05.gleisbuch.app.ui.start

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sin

/** Was jemand auf der Demo trägt. Die Uhr steht auf acht: Um den Achtstundentag ging es am 1. Mai von Anfang an. */
private enum class Carry { Heart, Eight, Fist, Number, Letters, Flag, Megaphone, Pennants }

/** Eine Person im Zug: Abstand zur Spitze und Größe in Metern, Farben für Haut, Oberteil, Haar und Schild. */
private class Marcher(val back: Float, val tall: Float, val skin: Color, val top: Color, val hair: Color, val carry: Carry, val sign: Color = Color.White)

private val Paper = Color(0xFFFBF7EC)
private val Ink = Color(0xFF26343D)
private val Trousers = Color(0xFF3D5163)
private val Wood = Color(0xFFB98D62)

private val MARCH = listOf(
    Marcher(0f, 1.62f, Color(0xFFC98E68), Color(0xFF4FB3A5), Color(0xFF3B2A25), Carry.Megaphone),
    Marcher(1.2f, 1.7f, Color(0xFFD9A27A), Color(0xFFF2B36B), Color(0xFFD96C9F), Carry.Flag),
    Marcher(3.1f, 1.78f, Color(0xFFF0C5A0), Color(0xFF7F8CF0), Color(0xFF8A5A3A), Carry.Heart, Paper),
    Marcher(4.2f, 1.58f, Color(0xFF8D5B41), Color(0xFFF08BB0), Color(0xFF2C2224), Carry.Letters, Ink),
    Marcher(5.3f, 1.74f, Color(0xFFE5B48C), Color(0xFF58A8E0), Color(0xFF5A4038), Carry.Eight, Color(0xFFBFE8D6)),
    Marcher(6.4f, 1.66f, Color(0xFFF0C5A0), Color(0xFF9FCB7A), Color(0xFFB9B4B0), Carry.Number, Paper),
    Marcher(7.5f, 1.8f, Color(0xFFA87050), Color(0xFFB08BE8), Color(0xFF2C2224), Carry.Fist, Color(0xFFFFC9DA)),
    Marcher(8.5f, 1.6f, Color(0xFFE5B48C), Color(0xFF4FB3A5), Color(0xFF6B4A34), Carry.Pennants),
)

private val HEART_SIGN by lazy { Path().apply { moveTo(0f, .9f); cubicTo(-1.5f, -.1f, -.8f, -1.2f, 0f, -.45f); cubicTo(.8f, -1.2f, 1.5f, -.1f, 0f, .9f); close() } }
/** 161. */
private val NUMBER by lazy { Path().apply { for (x in listOf(-.25f, .27f)) { moveTo(x - .07f, -.13f); lineTo(x, -.2f); lineTo(x, .2f) }; moveTo(.07f, -.2f); cubicTo(-.06f, -.14f, -.1f, -.02f, -.1f, .09f); addOval(Rect(Offset(0f, .09f), .1f)) } }
/** FCK NZS, in zwei Zeilen. */
private val LETTERS by lazy { androidx.compose.ui.graphics.vector.PathParser().parsePathString("M-0.170 -0.290 L-0.330 -0.290 L-0.330 -0.060M-0.330 -0.175 L-0.202 -0.175M0.080 -0.290 L-0.024 -0.290Q -0.080 -0.290 -0.080 -0.209 L-0.080 -0.140Q -0.080 -0.060 -0.024 -0.060 L0.080 -0.060M0.170 -0.290 L0.170 -0.060M0.330 -0.290 L0.170 -0.157 L0.330 -0.060M-0.330 0.290 L-0.330 0.060 L-0.170 0.290 L-0.170 0.060M-0.080 0.060 L0.080 0.060 L-0.080 0.290 L0.080 0.290M0.330 0.060 L0.218 0.060Q 0.170 0.060 0.170 0.117Q 0.170 0.175 0.218 0.175 L0.282 0.175Q 0.330 0.175 0.330 0.233Q 0.330 0.290 0.282 0.290 L0.170 0.290").toPath() }
private val HORN by lazy { Path().apply { moveTo(0f, -.05f); lineTo(.36f, -.19f); lineTo(.36f, .19f); lineTo(0f, .05f); close() } }

private val STRIPES = listOf(0xFFE40303, 0xFFFF8C00, 0xFFFFED00, 0xFF008026, 0xFF004DFF, 0xFF750787).map { Color(it) }
/** Der Keil am Mast, von außen nach innen: Tiefe und Farbe. */
private val WEDGE = listOf(.76f to Color(0xFF111111), .64f to Color(0xFF613915), .52f to Color(0xFF74D7EE), .40f to Color(0xFFFFAFC8), .28f to Color.White)

private val TRANS = listOf(0xFF5BCEFA, 0xFFF5A9B8, 0xFFFFFFFF, 0xFFF5A9B8, 0xFF5BCEFA).map { Color(it) }
private val NONBINARY = listOf(0xFFFCF434, 0xFFFFFFFF, 0xFF9C59D1, 0xFF2C2C2C).map { Color(it) }

/** Ein wehendes Tuch: Der Mast steht bei x = 0, es weht nach hinten, also nach links. Am Mast hält es, zum Ende hin schlägt es immer weiter aus. */
private class Cloth(val wide: Float, val half: Float, val mid: Float, val t: Float) {
    fun at(x: Float, y: Float) = Offset(-x, mid + y + .057f * x * sin(x / wide * 6.9f - t * 6f) + .05f * x)
}

private fun DrawScope.stripes(cloth: Cloth, colors: List<Color>) {
    val high = 2 * cloth.half / colors.size
    colors.forEachIndexed { i, c ->
        val top = -cloth.half + i * high
        // Ein Hauch Überlappung, sonst blitzt zwischen den Streifen der Hintergrund durch.
        val low = top + high + if (i < colors.lastIndex) .012f else 0f
        drawPath(Path().apply { for (k in 0..14) cloth.at(cloth.wide * k / 14, top).let { if (k == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }; for (k in 14 downTo 0) cloth.at(cloth.wide * k / 14, low).let { lineTo(it.x, it.y) }; close() }, c)
    }
}

/** Ein kleines Fähnchen für die Hand bei (0, 0). */
private fun DrawScope.pennant(colors: List<Color>, t: Float) {
    drawLine(Wood, Offset(0f, .1f), Offset(0f, -.62f), .04f, StrokeCap.Round)
    stripes(Cloth(.6f, .19f, -.4f, t), colors)
}

/** Die Progress-Pride-Fahne. */
private fun DrawScope.progressFlag(t: Float) {
    val half = .48f; val cloth = Cloth(1.5f, half, -1.12f, t)
    drawLine(Wood, Offset(0f, .35f), Offset(0f, cloth.mid - half - .1f), .06f, StrokeCap.Round)
    stripes(cloth, STRIPES)
    for ((d, c) in WEDGE) {
        val edge = if (d > half) listOf(0f to -half, d - half to -half, d to 0f, d - half to half, 0f to half) else listOf(0f to -d, d to 0f, 0f to d)
        drawPath(Path().apply { edge.forEachIndexed { k, (x, y) -> cloth.at(x, y).let { if (k == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }; close() }, c)
    }
}

/** Der Demozug zum 1. Mai geht nach rechts durchs Bild. [y] ist der Boden. */
internal fun DrawScope.march(t: Float, amount: Float, y: Float) {
    val s = 41.dp.toPx(); val lead = 5.6f + t * 1.7f
    val canvas = drawContext.canvas
    // Als Ganzes blenden, sonst scheinen die Teile durcheinander durch.
    if (amount < .995f) canvas.saveLayer(Rect(0f, y - 3.4f * s, size.width, y + .3f * s), Paint().apply { alpha = amount })
    withTransform({ translate(0f, y); scale(s, s, Offset.Zero) }) {
        drawLine(Color(0xFF5E6B73), Offset(0f, .04f), Offset(size.width / s, .04f), .05f)
        for ((i, m) in MARCH.withIndex()) {
            val x = lead - m.back; if (x < -1f || x > size.width / s + 1f) continue
            val step = sin(t * 6.4f + i * 1.9f); val bob = -.035f * abs(sin(t * 6.4f + i * 1.9f + 1.57f))
            withTransform({ translate(x, bob) }) {
                val hip = -m.tall * .47f; val shoulder = -m.tall * .80f; val head = -m.tall * .90f
                for (side in listOf(-1f, 1f)) drawLine(if (side < 0) Ink else Trousers, Offset(0f, hip), Offset(.2f * step * side, -bob - .03f), .15f, StrokeCap.Round)
                // Das Schild wird hinter dem Kopf hochgehalten und wippt im Schritt mit.
                val sign = m.carry != Carry.Megaphone && m.carry != Carry.Pennants && m.carry != Carry.Flag
                if (sign) withTransform({ translate(.2f, shoulder); rotate(5f * sin(t * 3.2f + i * 1.3f) + if (i % 2 == 0) -4f else 4f, Offset.Zero) }) {
                    drawLine(Wood, Offset(0f, .3f), Offset(0f, -.8f), .06f, StrokeCap.Round)
                    drawRoundRect(m.sign, Offset(-.44f, -1.5f), Size(.88f, .8f), CornerRadius(.07f))
                    withTransform({ translate(0f, -1.1f) }) {
                        when (m.carry) {
                            Carry.Heart -> withTransform({ scale(.27f, .27f, Offset.Zero) }) { drawPath(HEART_SIGN, Color(0xFFE8568A)) }
                            Carry.Eight -> { drawCircle(Ink, .27f, Offset.Zero, style = Stroke(.06f)); drawLine(Ink, Offset.Zero, Offset(0f, -.18f), .05f, StrokeCap.Round); drawLine(Ink, Offset.Zero, Offset(-.115f, .066f), .06f, StrokeCap.Round) }
                            Carry.Number -> drawPath(NUMBER, Ink, style = Stroke(.085f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            Carry.Letters -> drawPath(LETTERS, Color.White, style = Stroke(.062f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            else -> {
                                // Faust: Handrücken, vier Finger, Daumen, Arm.
                                drawRoundRect(Ink, Offset(-.11f, .08f), Size(.22f, .24f), CornerRadius(.03f)); drawRoundRect(Ink, Offset(-.19f, -.12f), Size(.38f, .24f), CornerRadius(.07f))
                                for (k in 0..3) drawRoundRect(Ink, Offset(-.19f + .098f * k, -.27f), Size(.084f, .2f), CornerRadius(.04f)); drawLine(m.sign, Offset(-.13f, -.03f), Offset(.07f, -.03f), .03f, StrokeCap.Round)
                            }
                        }
                    }
                }
                if (m.carry == Carry.Flag) withTransform({ translate(.2f, shoulder) }) { progressFlag(t) }
                if (m.carry == Carry.Pennants) {
                    // In jeder Hand ein Fähnchen, beide winken im Wechsel.
                    val left = Offset(-.36f, shoulder - .2f + .05f * sin(t * 6.4f + i))
                    drawPath(Path().apply { moveTo(-.06f, shoulder + .1f); lineTo(-.32f, shoulder + .12f); lineTo(left.x, left.y) }, m.top, style = Stroke(.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)); drawCircle(m.skin, .075f, left)
                    withTransform({ translate(left.x, left.y); rotate(-10f + 6f * sin(t * 5f), Offset.Zero) }) { pennant(NONBINARY, t + 1f) }
                }
                drawRoundRect(m.top, Offset(-.19f, shoulder), Size(.38f, hip - shoulder + .08f), CornerRadius(.15f))
                val hand = when { sign || m.carry == Carry.Flag -> Offset(.2f, shoulder - .1f); m.carry == Carry.Megaphone -> Offset(.3f, head + .1f); else -> Offset(.27f, shoulder - .42f - .05f * sin(t * 6.4f + i)) }
                val elbow = if (m.carry == Carry.Pennants) Offset(.29f, shoulder - .06f) else Offset(.3f, shoulder + .2f)
                drawCircle(m.skin, .145f, Offset(.02f, head)); drawArc(m.hair, 150f, 200f, true, Offset(-.14f, head - .17f), Size(.31f, .3f))
                drawPath(Path().apply { moveTo(.06f, shoulder + .1f); lineTo(elbow.x, elbow.y); lineTo(hand.x, hand.y) }, m.top, style = Stroke(.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)); drawCircle(m.skin, .075f, hand)
                if (m.carry == Carry.Pennants) withTransform({ translate(hand.x, hand.y); rotate(4f + 6f * sin(t * 5f + 2f), Offset.Zero) }) { pennant(TRANS, t) }
                if (m.carry == Carry.Megaphone) withTransform({ translate(.24f, head + .04f); rotate(-10f, Offset.Zero) }) {
                    drawPath(HORN, Paper)
                    // Der Ruf: drei Bögen, die nacheinander aufleuchten.
                    for (k in 0..2) drawArc(Paper, -32f, 64f, false, Offset(.2f - .16f * k, -.32f - .16f * k), Size(.64f + .32f * k, .64f + .32f * k), (sin(t * 7f - k) * .5f + .4f).coerceIn(0f, 1f), Stroke(.05f, cap = StrokeCap.Round))
                }
            }
        }
    }
    if (amount < .995f) canvas.restore()
}
