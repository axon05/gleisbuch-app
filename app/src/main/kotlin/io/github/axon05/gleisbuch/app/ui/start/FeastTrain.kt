package io.github.axon05.gleisbuch.app.ui.start

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** Welches Fahrzeug an einem Jahrestag durchs Bild fährt: das echte Vorbild dieses Tages. */
internal enum class Ride(val model: RideModel, val fast: Boolean = false) {
    Locomotion(LocomotionModel), Adler(AdlerModel), Metropolitan(MetropolitanModel), Jupiter(JupiterModel), Siemens(Siemens1879Model), Tram(Tram1881Model), Orient(OrientModel),
    Benz(Benz1895Model), Kaiserwagen(KaiserwagenModel), UBahn(UBahnModel), SBahn(SBahnModel), Shinkansen(ShinkansenModel, true), E103(E103Model), Tgv(TgvModel, true),
    Ice1(Ice1Model, true), Eurostar(EurostarModel, true), Ice3(Ice3Model, true), V150(V150Model, true), Ice4(Ice4Model, true),
}

internal fun rideOf(pool: Pool): Ride? = when (pool) {
    Pool.Railway -> Ride.Adler
    Pool.Rail1825 -> Ride.Locomotion
    Pool.Rail1863 -> Ride.Metropolitan
    Pool.Rail1869 -> Ride.Jupiter
    Pool.Rail1879 -> Ride.Siemens
    Pool.Rail1881 -> Ride.Tram
    Pool.Rail1883 -> Ride.Orient
    Pool.Rail1895 -> Ride.Benz
    Pool.Rail1901 -> Ride.Kaiserwagen
    Pool.Rail1902 -> Ride.UBahn
    Pool.Rail1924 -> Ride.SBahn
    Pool.Rail1964 -> Ride.Shinkansen
    Pool.Rail1971 -> Ride.E103
    Pool.Rail1981 -> Ride.Tgv
    Pool.Rail1991 -> Ride.Ice1
    Pool.Rail1994 -> Ride.Eurostar
    Pool.Rail2002, Pool.Rail2006 -> Ride.Ice3
    Pool.Rail2007 -> Ride.V150
    Pool.Rail2017 -> Ride.Ice4
    else -> null
}

/** Ein Teil der Zeichnung. [width] 0 heißt gefüllt. */
internal class RidePart(val color: Color, val width: Float, val path: Path)

internal class RideWheel(val at: Offset, val radius: Float, val spokes: Int, val color: Color)

/** Die Zeichnung eines Fahrzeugs. [scale]: dp je Meter, [length] in Metern, [smoke]: Schornstein, [rod]: zwei gekuppelte Achsen und ihr Radius. */
internal class RideModel(val scale: Float, val length: Float, wheels: String, parts: String, val smoke: Pair<Float, Float>? = null, val rod: Triple<Float, Float, Float>? = null) {
    // Erst beim Gebrauch gelesen: An den meisten Tagen fährt nichts.
    val parts by lazy { parts.trim().lines().map { line -> val (color, width, path) = line.split(' ', limit = 3); RidePart(paint(color), width.toFloat(), PathParser().parsePathString(path).toPath()) } }
    val wheels by lazy { wheels.split(';').map { one -> val (x, y, r, n, color) = one.split(' '); RideWheel(Offset(x.toFloat(), y.toFloat()), r.toFloat(), n.toInt(), paint(color)) } }
    private fun paint(hex: String) = Color(0xFF000000 or hex.toLong(16))
}

private val Steam = Color(0xFFE9F1F5)
private val Rail = Color(0xFF5E6B73)
private val Girder = Color(0xFF4F8A6B)
private val Tyre = Color(0xFF39434A)
private val Hollow = Color(0xFF0C1417)

internal val PUFF by lazy { Path().apply { for ((x, y, r) in listOf(Triple(-1.05f, .3f, .62f), Triple(-.35f, -.2f, .82f), Triple(.55f, -.05f, .74f), Triple(1.2f, .35f, .55f))) addOval(Rect(Offset(x, y), r)); addRoundRect(RoundRect(-1.6f, .2f, 1.7f, .92f, CornerRadius(.36f))) } }

/** Das Fahrzeug fährt nach rechts und wird in der Bildmitte langsamer, damit man es sieht. [y] ist die Schienenoberkante. */
internal fun DrawScope.passing(ride: Ride, t: Float, amount: Float, y: Float) {
    val model = ride.model; val s = model.scale.dp.toPx(); val wide = size.width / s
    // Zur Begrüßung in der Mitte, vor der ersten Geschichte wieder draußen. Zügig herein, ruhig durch die Mitte, zügig hinaus. Ab hier in Metern.
    val q = ((t - .4f) / 4f).coerceIn(0f, 1f); val c = 2 * q - 1; val go = .5f + .5f * (.45f * c + .55f * c * c * c)
    val x = -1f + go * (wide + model.length + 2f)
    val canvas = drawContext.canvas
    // Als Ganzes blenden, sonst scheinen die Teile durcheinander durch.
    if (amount < .995f) canvas.saveLayer(Rect(0f, y - 8f * s, size.width, y + s), Paint().apply { alpha = amount })
    withTransform({ translate(0f, y); scale(s, s, Offset.Zero) }) {
        if (ride == Ride.Kaiserwagen) {
            // Schiene und Fachwerk, an dem der Wagen hängt.
            drawLine(Girder, Offset(0f, -3.32f), Offset(wide, -3.32f), .2f); drawLine(Girder, Offset(0f, -5.3f), Offset(wide, -5.3f), .24f)
            var at = 0f; while (at < wide) { drawLine(Girder, Offset(at, -3.32f), Offset(at + 1.6f, -5.3f), .1f); drawLine(Girder, Offset(at + 1.6f, -5.3f), Offset(at + 3.2f, -3.32f), .1f); at += 3.2f }
        } else drawLine(Rail, Offset(0f, .06f), Offset(wide, .06f), .12f)
        // Fahrtwind und Dampf liegen hinter dem Fahrzeug.
        if (ride.fast) for (k in 0 until 4) { val ly = -.7f - .8f * k; val far = x - model.length - 1.5f - 1.5f * (k % 2); drawLine(Brush.horizontalGradient(listOf(Color.Transparent, Steam.copy(alpha = .5f)), far - 9f, far), Offset(far - 9f, ly), Offset(far, ly), .14f, StrokeCap.Round) }
        model.smoke?.let { (sx, sy) ->
            for (k in 0 until 7) {
                val p = (t * .42f + k / 7f).let { it - floor(it) }; val r = .45f + 1.3f * p
                withTransform({ translate(x + sx - p * 7f, sy - .3f - 2.2f * p); scale(r, r, Offset.Zero) }) { drawPath(PUFF, Steam, alpha = .75f * (1f - p) * (p * 9f).coerceAtMost(1f)) }
            }
        }
        withTransform({ translate(x, 0f) }) {
            for (part in model.parts) if (part.width > 0f) drawPath(part.path, part.color, style = Stroke(part.width, cap = StrokeCap.Round, join = StrokeJoin.Round)) else drawPath(part.path, part.color)
            for (wheel in model.wheels) {
                val r = wheel.radius
                drawCircle(if (wheel.spokes > 0) Hollow else Tyre, r, wheel.at); drawCircle(wheel.color, r * .86f, wheel.at, style = Stroke(r * if (wheel.spokes > 0) .2f else .28f))
                // Die Räder drehen sich so weit, wie das Fahrzeug rollt.
                for (k in 0 until wheel.spokes) { val a = x / r + k * 2 * PI.toFloat() / wheel.spokes; drawLine(wheel.color, wheel.at, wheel.at + Offset(cos(a), sin(a)) * (r * .82f), r * .09f) }
                drawCircle(wheel.color, r * .2f, wheel.at)
            }
            model.rod?.let { (back, fore, r) -> val a = x / r; val d = Offset(cos(a), sin(a)) * (r * .42f) + Offset(0f, -r); drawLine(Steam, Offset(back, 0f) + d, Offset(fore, 0f) + d, .13f, StrokeCap.Round) }
        }
    }
    if (amount < .995f) canvas.restore()
}
