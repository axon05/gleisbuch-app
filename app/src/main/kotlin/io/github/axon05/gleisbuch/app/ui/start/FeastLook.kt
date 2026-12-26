package io.github.axon05.gleisbuch.app.ui.start

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/*
 * Wie ein besonderer Tag im Begrüßungsfilm aussieht: Himmelsfarbe und ein Motiv, das zwischen den Linien schwebt.
 * Keine Flaggen und keine nationalen Symbole, auch nicht aus Versehen: Schwarz, Rot und Gold stehen nie zusammen.
 */

internal enum class Motif { Fireworks, Snow, Candles, Confetti, Hearts, Eggs, Petals, Leaves, Bats, Rainbow, Star, Crescent, Clouds, Train, Clock, Tickets, Questions, Tunnel, Mist, March }

internal class FeastLook(val motif: Motif, val sky: Color, val colors: List<Color>, val ride: Ride? = null)

private val Cream = Color(0xFFFFF1D0)
private val Ice = Color(0xFFDCEBFF)
private val Rose = Color(0xFFFF8FB8)
private val Lilac = Color(0xFFB794FF)
private val Mint = Color(0xFF7BE8B5)
private val Sky = Color(0xFF6CC4FF)
private val Amber = Color(0xFFFFC46B)

internal fun feastLook(pool: Pool): FeastLook? = when (pool) {
    Pool.NewYear, Pool.NewYearsEve -> FeastLook(Motif.Fireworks, Color(0xFF5B6CFF), listOf(Cream, Rose, Sky, Mint, Lilac))
    Pool.Kings -> FeastLook(Motif.Star, Color(0xFF5B6CFF), listOf(Cream))
    Pool.Valentine -> FeastLook(Motif.Hearts, Color(0xFFFF6FA5), listOf(Rose, Color(0xFFFFB3CF), Lilac))
    Pool.Mothers -> FeastLook(Motif.Hearts, Color(0xFFFFA9C6), listOf(Rose, Cream))
    Pool.Carnival -> FeastLook(Motif.Confetti, Color(0xFFB45CFF), listOf(Rose, Sky, Mint, Lilac, Cream))
    Pool.Women -> FeastLook(Motif.Petals, Color(0xFF9B6BFF), listOf(Lilac, Cream))
    Pool.GoodFriday -> FeastLook(Motif.Mist, Color(0xFF7C8AA5), listOf(Ice))
    Pool.Easter -> FeastLook(Motif.Eggs, Color(0xFF8FE3A8), listOf(Rose, Sky, Mint, Lilac, Cream))
    Pool.April -> FeastLook(Motif.Questions, Color(0xFF5CE0D8), listOf(Mint, Lilac, Sky))
    Pool.Pentecost, Pool.Corpus -> FeastLook(Motif.Petals, Color(0xFF8FE3A8), listOf(Color(0xFFFFD3E2), Cream))
    Pool.Labour -> FeastLook(Motif.March, Color(0xFFFF7A8A), listOf(Cream))
    Pool.Ascension -> FeastLook(Motif.Clouds, Color(0xFF7CC8FF), listOf(Ice))
    Pool.Pride, Pool.PrideSeason, Pool.Idahobit, Pool.ComingOut -> FeastLook(Motif.Rainbow, Color(0xFFB45CFF), listOf(Color(0xFFF2545B), Color(0xFFFF9F45), Color(0xFFFFE066), Color(0xFF4BC27D), Color(0xFF4D96FF), Color(0xFFA569E0)))
    Pool.TransDay -> FeastLook(Motif.Rainbow, Color(0xFF5BCEFA), listOf(Color(0xFF5BCEFA), Color(0xFFF5A9B8), Color(0xFFFFFFFF), Color(0xFFF5A9B8), Color(0xFF5BCEFA)))
    Pool.October -> FeastLook(Motif.Leaves, Color(0xFF7FB7A4), listOf(Color(0xFFB7C26A), Color(0xFFD9A15B), Color(0xFF8FB08C)))
    Pool.Halloween -> FeastLook(Motif.Bats, Color(0xFF8A4DFF), listOf(Color(0xFFFFA04D), Color(0xFFB79CFF)))
    Pool.AllSaints -> FeastLook(Motif.Candles, Color(0xFF7C8AA5), listOf(Cream))
    Pool.Nicholas, Pool.ChristmasEve, Pool.Christmas -> FeastLook(Motif.Snow, Color(0xFF6FA8FF), listOf(Color.White, Ice))
    Pool.Advent -> FeastLook(Motif.Candles, Color(0xFFFFB45E), listOf(Cream))
    Pool.Hanukkah -> FeastLook(Motif.Candles, Color(0xFF5B8CFF), listOf(Cream))
    Pool.EidFitr, Pool.EidAdha -> FeastLook(Motif.Crescent, Color(0xFF4FA3A5), listOf(Cream))
    Pool.Timetable -> FeastLook(Motif.Tickets, Color(0xFF7CC8FF), listOf(Ice, Mint, Amber))
    Pool.ClockOn, Pool.ClockOff -> FeastLook(Motif.Clock, Color(0xFF7CC8FF), listOf(Ice))
    Pool.Leap -> FeastLook(Motif.Questions, Color(0xFF7CC8FF), listOf(Sky, Mint))
    Pool.Rail2016 -> FeastLook(Motif.Tunnel, Color(0xFF7CC8FF), listOf(Cream))
    Pool.Railway, Pool.Rail1825, Pool.Rail1869, Pool.Rail1883 -> FeastLook(Motif.Train, Color(0xFFE0A46B), listOf(Ice), rideOf(pool))
    else -> rideOf(pool)?.let { FeastLook(Motif.Train, Color(0xFF7CC8FF), listOf(Ice), it) }
}

/** Ein weicher Lichthof ohne sichtbaren Rand. */
private fun DrawScope.halo(color: Color, at: Offset, radius: Float, alpha: Float) =
    drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(0f to color.copy(alpha = alpha.coerceIn(0f, 1f)), .4f to color.copy(alpha = (alpha * .45f).coerceIn(0f, 1f)), 1f to color.copy(alpha = 0f), center = at, radius = radius), radius, at)

/** Die Farbe an der Stelle [at] eines Farbkreises aus [colors], weich gemischt. */
internal fun flow(colors: List<Color>, at: Float): Color {
    val p = (at - floor(at)) * colors.size; val i = p.toInt() % colors.size
    return androidx.compose.ui.graphics.lerp(colors[i], colors[(i + 1) % colors.size], ((p - i - .25f) / .75f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) })
}

/** Nur Schnee, Konfetti, der Demozug und die Fahrzeuge der Jahrestage sind vor den Linien. Alles andere bleibt dahinter, damit das Bild ruhig ist. */
private val FRONT = setOf(Motif.Snow, Motif.Confetti, Motif.Train, Motif.March)

/** Streut gleichmäßig, aber immer gleich: derselbe Index ergibt dieselbe Zahl von 0 bis 1. */
private fun spread(i: Int, salt: Int): Float { val x = sin(i * 127.1f + salt * 311.7f) * 43758.547f; return x - floor(x) }

private fun wrap(v: Float) = v - floor(v)

/** Verteilt wenige Stücke gleichmäßig über die Fläche, ohne Klumpen und ohne sichtbares Raster. */
private fun acrossOf(i: Int) = wrap(.14f + i * .7549f)
private fun downOf(i: Int) = wrap(.10f + i * .5698f)

// Erst beim ersten Zeichnen angelegt: Die Regeln laufen auch in Tests ohne Android.
private val HEART by lazy { Path().apply { moveTo(0f, .9f); cubicTo(-1.5f, -.1f, -.8f, -1.2f, 0f, -.45f); cubicTo(.8f, -1.2f, 1.5f, -.1f, 0f, .9f); close() } }
private val PETAL by lazy { Path().apply { moveTo(0f, -1f); cubicTo(.9f, -.4f, .6f, .8f, 0f, 1f); cubicTo(-.6f, .8f, -.9f, -.4f, 0f, -1f); close() } }
private val LEAF by lazy { Path().apply { moveTo(0f, -1.1f); cubicTo(1f, -.5f, .9f, .5f, 0f, .9f); cubicTo(-.9f, .5f, -1f, -.5f, 0f, -1.1f); close(); moveTo(-.07f, .8f); lineTo(.07f, .8f); lineTo(.1f, 1.5f); lineTo(-.04f, 1.5f); close() } }
private val EGG by lazy { Path().apply { moveTo(0f, -1.15f); cubicTo(.75f, -1.15f, 1.05f, .95f, 0f, .95f); cubicTo(-1.05f, .95f, -.75f, -1.15f, 0f, -1.15f); close() } }
private val BAT by lazy {
    Path().apply {
        moveTo(0f, .55f); quadraticTo(-.35f, .05f, -.8f, .35f); quadraticTo(-1.1f, -.05f, -1.75f, .1f); quadraticTo(-1.3f, -.75f, -.35f, -.3f); lineTo(-.22f, -.62f); lineTo(0f, -.42f)
        lineTo(.22f, -.62f); lineTo(.35f, -.3f); quadraticTo(1.3f, -.75f, 1.75f, .1f); quadraticTo(1.1f, -.05f, .8f, .35f); quadraticTo(.35f, .05f, 0f, .55f); close()
    }
}
private val STAR by lazy { Path().apply { for (i in 0 until 8) { val r = if (i % 2 == 0) 1f else .28f; val a = i * PI.toFloat() / 4; if (i == 0) moveTo(0f, -r) else lineTo(sin(a) * r, -cos(a) * r) }; close() } }

private fun DrawScope.shape(path: Path, at: Offset, size: Float, turn: Float, color: Color, alpha: Float, flip: Float = 1f) {
    if (alpha <= 0f) return
    withTransform({ translate(at.x, at.y); rotate(turn, Offset.Zero); scale(size * flip, size, Offset.Zero) }) { drawPath(path, color, alpha.coerceAtMost(1f)) }
}

/**
 * Zeichnet das Motiv. [t] in Sekunden, [amount] blendet, [drift] ist der Weg der Kamera in Pixeln: Das Motiv zieht langsamer mit als
 * die Linien und liegt dadurch weiter hinten. Jeder Tag hat genau ein Motiv aus wenigen Stücken. [front]: gerade vor den Linien. [lit] sind die brennenden Kerzen von [candles]. [focus] ist der Halt im Bild.
 */
internal fun DrawScope.feast(look: FeastLook, t: Float, amount: Float, drift: Offset, focus: Offset, bright: Boolean, lit: Int, candles: Int, front: Boolean) {
    if (amount <= 0.01f || front != look.motif in FRONT) return
    val w = size.width; val h = size.height * .62f; val u = 1.dp.toPx()
    fun tint(i: Int) = look.colors[i % look.colors.size].let { c -> if (bright) Color(c.red * .72f, c.green * .72f, c.blue * .78f) else c }
    /** Fallendes: [n] Stück, [speed] Bildhöhen je Sekunde, seitlich schaukelnd. */
    fun falling(n: Int, speed: Float, sway: Float, draw: (Int, Offset, Float, Float) -> Unit) {
        for (i in 0 until n) {
            val deep = .45f + .55f * spread(i, 1)
            val y = wrap(downOf(i) + t * speed * deep - drift.y * .35f * deep / h)
            val x = wrap(acrossOf(i) - drift.x * .35f * deep / w) * w + sin(t * (.7f + spread(i, 4)) + i) * sway * u
            draw(i, Offset(x, y * h * 1.05f - h * .02f), deep, amount * (y * 8f).coerceAtMost(1f) * ((1f - y) * 4f).coerceAtMost(1f))
        }
    }
    when (look.motif) {
        Motif.Snow -> falling(34, .08f, 9f) { i, p, deep, al -> drawCircle(tint(i), (1.2f + 3f * deep) * u, p, al * (.25f + .65f * deep)) }
        Motif.Hearts -> for (i in 0 until 7) {
            // Herzen steigen.
            val y = 1f - wrap(downOf(i) + t * .06f * (.6f + spread(i, 1)) + drift.y * .2f / h)
            shape(HEART, Offset(wrap(acrossOf(i) - drift.x * .3f / w) * w + sin(t + i) * 10 * u, y * h), (11f + 13f * spread(i, 5)) * u, sin(t * .8f + i) * 12f, tint(i), amount * .85f * ((1f - y) * 5f).coerceAtMost(1f) * (y * 5f).coerceAtMost(1f))
        }
        Motif.Petals -> falling(11, .06f, 24f) { i, p, deep, al -> shape(PETAL, p, (8f + 9f * deep) * u, t * 40f * (spread(i, 6) - .5f) + i * 47f, tint(i), al * .85f, .4f + .6f * abs(cos(t * .9f + i))) }
        Motif.Leaves -> falling(8, .07f, 34f) { i, p, deep, al -> shape(LEAF, p, (12f + 11f * deep) * u, sin(t * .9f + i) * 60f + i * 31f, tint(i), al * .9f, .35f + .65f * abs(cos(t * .8f + i))) }
        Motif.Confetti -> falling(20, .12f, 16f) { i, p, deep, al ->
            withTransform({ translate(p.x, p.y); rotate(t * 120f * (spread(i, 6) - .5f) + i * 40f, Offset.Zero); scale(1f, .25f + .75f * abs(cos(t * 3f + i)), Offset.Zero) }) { drawRect(tint(i), Offset(-5f * u, -8f * u) * deep, Size(10 * u, 16 * u) * deep, al * .95f) }
        }
        Motif.Eggs -> falling(6, .045f, 14f) { i, p, deep, al ->
            val r = (17f + 13f * deep) * u; val turn = sin(t * 1.1f + i) * 24f
            shape(EGG, p, r, turn, tint(i), al)
            withTransform({ translate(p.x, p.y); rotate(turn, Offset.Zero) }) {
                // Ein Zickzackband mit Punkten darüber und darunter, wie von Hand bemalt.
                val paint = Stroke(r * .13f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round); val band = Path().apply { for (k in 0..6) { val x = (-.66f + .22f * k) * r; val y = (.12f + if (k % 2 == 0) .10f else -.10f) * r; if (k == 0) moveTo(x, y) else lineTo(x, y) } }
                drawPath(band, tint(i + 2), al, paint)
                for (k in -1..1) { drawCircle(tint(i + 3), r * .085f, Offset(k * .3f * r, -.42f * r), al); drawCircle(tint(i + 3), r * .085f, Offset(k * .32f * r, .56f * r), al) }
            }
        }
        Motif.Bats -> {
            val moon = Offset(w * .8f - drift.x * .05f, h * .2f)
            halo(tint(0), moon, w * .30f, amount * .5f); drawCircle(tint(0), w * .115f, moon, amount * .9f)
                for ((x, y, r) in listOf(Triple(-.4f, -.3f, .24f), Triple(.35f, .1f, .17f), Triple(-.1f, .5f, .13f))) drawCircle(Color.Black, w * .115f * r, moon + Offset(x, y) * (w * .115f), amount * .10f)
            for (i in 0 until 4) {
                val x = wrap(acrossOf(i) + t * .045f * (.6f + spread(i, 4)) - drift.x * .3f / w); val s = (13f + 9f * spread(i, 1)) * u
                val p = Offset(x * w * 1.2f - w * .1f, (.10f + .16f * i) * h + sin(t * 2f + i) * 12 * u)
                val flap = .55f + .45f * abs(sin(t * 7f + i * 2f))
                shape(BAT, p, s, 0f, look.colors[1], amount, flap)
            }
        }
        Motif.Fireworks -> for (i in 0 until 3) {
            // Drei Raketen im Wechsel: Aufstieg, Aufblühen, langsames Verglühen.
            val round = t / 3.6f + i / 3f + .18f; val q = wrap(round); val seed = i + floor(round).toInt() * 3
            val c = Offset(listOf(.20f, .78f, .24f)[i] * w + (spread(seed, 1) - .5f) * w * .14f, listOf(.20f, .34f, .56f)[i] * h); val col = tint(seed)
            if (q < .2f) { val go = q / .2f; val y = c.y + (h * 1.1f - c.y) * (1f - go) * (1f - go); for (k in 0 until 6) drawCircle(col, (2.4f - .3f * k) * u, Offset(c.x, y + k * 7 * u), amount * (.9f - .15f * k)) }
            else {
                val p = (q - .2f) / .8f; val open = 1f - (1f - p) * (1f - p) * (1f - p) * (1f - p); val full = w * .23f; val al = amount * (1f - p * p); val fall = 30 * u * p * p
                drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(col.copy(alpha = .45f * al * (1f - p)), Color.Transparent), c, full * 1.3f), full * 1.3f, c)
                for (ring in 0..1) for (k in 0 until 16) {
                    val a = (k + ring * .5f) * PI.toFloat() / 8; val d = Offset(cos(a), sin(a)); val r = full * open * (if (ring == 0) 1f else .58f); val tone = if (ring == 0) col else Cream
                    for (m in 0 until 5) { val back = r * (1f - m * .07f); drawCircle(if (m == 0) Color.White else tone, (2.6f - m * .4f) * u, c + d * back + Offset(0f, fall * (1f - m * .08f)), al * (1f - m * .19f)) }
                }
            }
        }
        Motif.Star -> {
            for (i in 0 until 12) shape(STAR, Offset(wrap(acrossOf(i) - drift.x * .1f / w) * w, wrap(downOf(i) - drift.y * .1f / h) * h), (2f + 4f * spread(i, 1)) * u, 0f, tint(i), amount * (.35f + .5f * abs(sin(t * 1.4f + i))))
            val s = Offset(w * .78f, h * .2f)
            // Der Schweif läuft weich aus.
            val end = s + Offset(-w * .5f, h * .17f); val side = Offset(h * .17f, w * .5f).let { it / it.getDistance() } * (13 * u)
            drawPath(Path().apply { moveTo(s.x + side.x, s.y + side.y); lineTo(end.x, end.y); lineTo(s.x - side.x, s.y - side.y); close() }, androidx.compose.ui.graphics.Brush.linearGradient(listOf(tint(0).copy(alpha = .55f), Color.Transparent), s, end), amount)
            halo(tint(0), s, 58 * u, amount * .6f); shape(STAR, s, (24f + 2f * sin(t * 2f)) * u, 0f, tint(0), amount)
        }
        Motif.Crescent -> {
            for (i in 0 until 9) shape(STAR, Offset(acrossOf(i) * w, wrap(downOf(i) - drift.y * .08f / h) * h), (2f + 4f * spread(i, 1)) * u, 0f, tint(i), amount * (.3f + .5f * abs(sin(t * 1.2f + i))))
            // Laternen hängen von oben und schwingen leicht.
            for (i in 0 until 3) {
                val x = listOf(.14f, .30f, .84f)[i] * w; val long = listOf(.22f, .40f, .52f)[i] * h; val swing = sin(t * 1.1f + i) * 5 * u; val p = Offset(x + swing, long)
                drawLine(tint(0), Offset(x, 0f), p, 1.2f * u, alpha = amount * .5f); halo(Amber, p + Offset(0f, 22 * u), 54 * u, amount * .65f)
                val body = Path().apply { moveTo(p.x - 7 * u, p.y + 6 * u); cubicTo(p.x - 20 * u, p.y + 16 * u, p.x - 14 * u, p.y + 34 * u, p.x - 6 * u, p.y + 38 * u); lineTo(p.x + 6 * u, p.y + 38 * u); cubicTo(p.x + 14 * u, p.y + 34 * u, p.x + 20 * u, p.y + 16 * u, p.x + 7 * u, p.y + 6 * u); close() }
                drawPath(body, Amber, amount * .9f); drawPath(body, tint(0), amount * .8f, Stroke(1.6f * u)); drawLine(tint(0), p + Offset(0f, 6 * u), p + Offset(0f, 38 * u), 1.3f * u, alpha = amount * .7f)
                drawRoundRect(tint(0), p + Offset(-8 * u, 2 * u), Size(16 * u, 5 * u), androidx.compose.ui.geometry.CornerRadius(2 * u), alpha = amount); drawRoundRect(tint(0), p + Offset(-7 * u, 37 * u), Size(14 * u, 4 * u), androidx.compose.ui.geometry.CornerRadius(2 * u), alpha = amount)
            }
        }
        Motif.Candles -> {
            val y = h * .36f; val wide = (w * .8f / candles).coerceAtMost(w * .2f)
            for (i in 0 until candles) {
                // In der Mitte läuft die Linie: Dort bleibt Platz.
                val slot = i - (candles - 1) / 2f; val x = w / 2 + slot * wide + (if (slot < 0) -1 else if (slot > 0) 1 else 0) * w * .05f
                val tall = (if (candles > 4) 46 else 62) * u * (if (candles == 9 && i == 4) 1.35f else 1f); val fat = (if (candles > 4) 9 else 15) * u
                drawRoundRect(tint(0), Offset(x - fat / 2, y - tall), Size(fat, tall), androidx.compose.ui.geometry.CornerRadius(fat / 3), alpha = amount * .55f)
                if (i < lit) { val f = Offset(x + sin(t * 6f + i) * 1.2f * u, y - tall - fat * .9f); halo(Color(0xFFFFB45E), f, fat * 4.6f, amount * (.55f + .06f * sin(t * 9f + i))); shape(PETAL, f, fat * .8f, sin(t * 5f + i * 2f) * 6f, Color(0xFFFFC46B), amount); shape(PETAL, f + Offset(0f, fat * .25f), fat * .4f, 0f, Color.White, amount * .9f) }
            }
        }
        Motif.Rainbow -> {
            // Der Bogen spannt sich auf, darin steigen ein paar Herzen, alles in den Farben der Fahne.
            val band = w * .385f / look.colors.size; val centre = Offset(w / 2 - drift.x * .12f, h * .9f - drift.y * .10f); val open = 180f * (1f - (1f - (t / 2.4f).coerceIn(0f, 1f)).let { it * it * it })
            look.colors.forEachIndexed { i, c ->
                val r = w * .94f - band * i
                drawArc(c, 180f, open, false, centre - Offset(r, r), Size(2 * r, 2 * r), amount * if (bright) .7f else .5f, Stroke(band * 1.02f))
            }
                // Ein weicher Glanz wandert über den Bogen.
                val r = w * .94f - band * (look.colors.size - 1) / 2f; val at = .5f + wrap(t * .16f) * .5f; val soft = .07f
                val shine = androidx.compose.ui.graphics.Brush.sweepGradient(0f to Color.Transparent, (at - soft).coerceIn(0f, .98f) to Color.Transparent, at.coerceAtMost(.99f) to Color.White.copy(alpha = .30f), (at + soft).coerceAtMost(1f) to Color.Transparent, center = centre)
                drawArc(shine, 180f, open, false, centre - Offset(r, r), Size(2 * r, 2 * r), amount, Stroke(band * look.colors.size))
            for (i in 0 until 5) {
                val y = 1f - wrap(downOf(i) + t * .06f * (.6f + spread(i, 1)) + drift.y * .2f / h); val size = (11f + 9f * spread(i, 5)) * u
                val p = Offset(wrap(acrossOf(i) - drift.x * .3f / w) * w + sin(t + i) * 10 * u, y * h); val al = amount * ((1f - y) * 5f).coerceAtMost(1f) * (y * 5f).coerceAtMost(1f)
                shape(HEART, p, size * 1.16f, sin(t * .8f + i) * 14f, Color.White, al * .9f); shape(HEART, p, size, sin(t * .8f + i) * 14f, look.colors[i % look.colors.size], al)
            }
        }
        Motif.Clouds, Motif.Mist -> for (i in 0 until 4) {
            val slow = look.motif == Motif.Mist; val x = wrap(acrossOf(i) + t * (if (slow) .008f else .02f) * (1 + i % 3) - drift.x * .2f / w) * w * 1.6f - w * .3f; val y = (.08f + .8f * i / 4f) * h - drift.y * .04f % h; val s = w * (.1f + .07f * spread(i, 1))
withTransform({ translate(x, y); scale(s * 1.15f, s, Offset.Zero) }) { drawPath(PUFF, tint(0), alpha = amount * if (slow) .10f else .34f) }
        }
        Motif.Train -> look.ride?.let { passing(it, t, amount, h * .36f) }
        Motif.March -> march(t, amount, h * .36f)
        Motif.Tunnel -> for (i in 0 until 4) {
            val q = wrap(t * .16f + i / 4f); val r = w * (.12f + 1.15f * q * q)
            drawCircle(tint(0), r, focus, amount * .75f * (q * 4f).coerceAtMost(1f) * (1f - q), style = Stroke((1.5f + 5f * q) * u))
            for (k in 0 until 8) { val a = (k + .5f) * PI.toFloat() / 4; drawCircle(tint(0), (1.2f + 3f * q) * u, focus + Offset(cos(a), sin(a)) * r, amount * .9f * q * (1f - q) * 3f) }
        }
        Motif.Tickets -> falling(6, .05f, 16f) { i, p, deep, al ->
            // Klappt um wie die Anzeigetafel.
            val a = 20 * u * deep; withTransform({ translate(p.x, p.y); rotate(sin(t * .7f + i) * 14f, Offset.Zero); scale(1f, .12f + .88f * abs(cos(t * 1.6f + i)), Offset.Zero) }) {
                drawRoundRect(tint(i), Offset(-a * 1.5f, -a), Size(a * 3f, a * 2f), androidx.compose.ui.geometry.CornerRadius(a * .35f), alpha = al * .55f); drawLine(Color.Black, Offset(-a * 1.5f, 0f), Offset(a * 1.5f, 0f), 1.2f * u, alpha = al * .5f)
            }
        }
        Motif.Questions -> falling(6, .045f, 20f) { i, p, deep, al ->
            val r = (9f + 8f * deep) * u; withTransform({ translate(p.x, p.y); rotate(180f * sin(t * .8f + i), Offset.Zero) }) {
                drawArc(tint(i), -180f, 235f, false, Offset(-r, -2.2f * r), Size(2 * r, 2 * r), al * .9f, Stroke(r * .42f, cap = StrokeCap.Round)); drawLine(tint(i), Offset(r * .3f, -.45f * r), Offset(0f, .35f * r), r * .42f, StrokeCap.Round, alpha = al * .9f); drawCircle(tint(i), r * .28f, Offset(0f, 1.15f * r), al * .9f)
            }
        }
        Motif.Clock -> {
            // Der Halt wird zur Bahnhofsuhr: Der Zeiger springt eine Stunde weiter oder zurück.
            val r = w * .30f; drawCircle(tint(0), r, focus, amount * .75f, style = Stroke(3.5f * u))
            for (k in 0 until 12) { val a = k * PI.toFloat() / 6; val d = Offset(sin(a), -cos(a)); drawLine(tint(0), focus + d * (r * .84f), focus + d * (r * .94f), (if (k % 3 == 0) 5f else 2.4f) * u, StrokeCap.Round, alpha = amount * .85f) }
            val p = ((t - 1.6f) / 1.2f).coerceIn(0f, 1f); val step = p * p * (3 - 2 * p) * if (lit > 0) 1f else -1f
            val hour = ((if (lit > 0) 2f else 3f) + step) * PI.toFloat() / 6; val minute = step * 2 * PI.toFloat()
            drawLine(tint(0), focus, focus + Offset(sin(hour), -cos(hour)) * (r * .55f), 7 * u, StrokeCap.Round, alpha = amount); drawLine(tint(0), focus, focus + Offset(sin(minute), -cos(minute)) * (r * .78f), 4.5f * u, StrokeCap.Round, alpha = amount)
        }
    }
}
