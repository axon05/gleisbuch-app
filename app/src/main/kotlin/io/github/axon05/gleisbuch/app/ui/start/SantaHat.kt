package io.github.axon05.gleisbuch.app.ui.start

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.sin

private val Felt = Color(0xFFD93A45)
private val Fold = Color(0xFFB02733)
private val Fur = Color(0xFFFBFBF8)
private val FurShade = Color(0xFFD9DFE4)

// Maße in Radien des Profilbilds, dessen Mitte bei (0, 0) liegt.
// Unten folgt der Stoff der Rundung des Bilds und endet unter dem Pelz.
private val HAT by lazy { Path().apply { moveTo(-.84f, -.62f); cubicTo(-.72f, -1.35f, -.3f, -2.02f, .32f, -2.06f); cubicTo(.86f, -2.08f, 1.3f, -1.7f, 1.42f, -1.2f); cubicTo(1.2f, -1.42f, .98f, -1.44f, .82f, -1.36f); cubicTo(.9f, -1.1f, .9f, -.85f, .84f, -.62f); quadraticTo(0f, -1.45f, -.84f, -.62f); close() } }
private val CREASE by lazy { Path().apply { moveTo(.82f, -1.36f); cubicTo(.72f, -1.6f, .5f, -1.74f, .22f, -1.74f); cubicTo(.46f, -1.62f, .62f, -1.4f, .68f, -1.08f); cubicTo(.72f, -1.2f, .76f, -1.3f, .82f, -1.36f); close() } }

/** Setzt dem Bild an [at] mit Radius [r] eine Weihnachtsmütze auf, leicht schief. Der Bommel pendelt mit [t]. */
internal fun DrawScope.santaHat(at: Offset, r: Float, alpha: Float, t: Float) {
    if (alpha <= 0f) return
    val canvas = drawContext.canvas
    // Als Ganzes blenden, sonst scheint die Mütze durch ihren Rand.
    if (alpha < .995f) canvas.saveLayer(Rect(at, r * 2.6f), Paint().apply { this.alpha = alpha })
    withTransform({ translate(at.x, at.y); scale(r, r, Offset.Zero); rotate(12f, Offset.Zero) }) {
        drawPath(HAT, Felt); drawPath(CREASE, Fold)
        // Der Pelzrand liegt auf der Rundung des Bilds.
        drawArc(FurShade, 212f, 116f, false, Offset(-.95f, -.93f), Size(1.9f, 1.9f), style = Stroke(.34f, cap = StrokeCap.Round))
        drawArc(Fur, 212f, 116f, false, Offset(-.97f, -.99f), Size(1.94f, 1.94f), style = Stroke(.31f, cap = StrokeCap.Round))
        withTransform({ rotate(7f * sin(t * 2.4f), Offset(1.2f, -1.5f)) }) { drawCircle(FurShade, .25f, Offset(1.41f, -1.08f)); drawCircle(Fur, .23f, Offset(1.40f, -1.11f)) }
    }
    if (alpha < .995f) canvas.restore()
}
