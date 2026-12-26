package io.github.axon05.gleisbuch.app.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first

/*
 * Die Listen stehen beim Scrollen gerade und ruhig. Nur ein Licht läuft die Linie entlang, und bleibt die Liste stehen,
 * fährt es einmal durch die Fahrt, die gerade im Blick ist.
 */

/** Die Kamera einer Liste. [speed] ist das geglättete Tempo von -1 (nach oben) bis 1 (nach unten), im Stand 0. */
class FilmCamera(internal val list: LazyListState) {
    var speed by mutableFloatStateOf(0f)
        internal set
    /** Wie stark die Kamera gerade unterwegs ist, 0 bis 1. */
    val motion: Float get() = abs(speed)
    /** Der Eintrag im Blick, sobald die Liste steht; beim Scrollen null. */
    var front by androidx.compose.runtime.mutableStateOf<Any?>(null)
        internal set
}

/** Die Kamera der Liste ringsum, für ihre Einträge. */
val LocalFilmCamera = staticCompositionLocalOf<FilmCamera?> { null }

/** Ab diesem Tempo (dp je Sekunde) fährt die Kamera voll. */
private const val FULL_SPEED = 2_600f
/** So lange steht die Liste, bevor das Licht losfährt. */
private const val REST_MS = 650L

@Composable
fun rememberFilmCamera(list: LazyListState): FilmCamera {
    val camera = remember(list) { FilmCamera(list) }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    LaunchedEffect(camera, density) {
        // Animationen ausgeschaltet: Dann scrollt die Liste einfach.
        if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        while (true) {
            // Steht die Liste einen Augenblick, ist die Fahrt im oberen Drittel dran.
            kotlinx.coroutines.withTimeoutOrNull(REST_MS) { snapshotFlow { list.isScrollInProgress }.first { it } } ?: run {
                val info = list.layoutInfo
                val eye = info.viewportStartOffset + info.viewportSize.height * 0.4f
                camera.front = info.visibleItemsInfo.filter { (it.key as? String)?.startsWith("ride-") == true }.minByOrNull { abs(it.offset + it.size / 2 - eye) }?.key
            }
            snapshotFlow { list.isScrollInProgress }.first { it }
            camera.front = null
            var last = withFrameNanos { it }
            var seen = list.layoutInfo.visibleItemsInfo.associate { it.key to it.offset }
            while (list.isScrollInProgress || camera.motion > 0.004f) withFrameNanos { now ->
                val dt = ((now - last) / 1e9f).coerceIn(0.001f, 0.1f)
                last = now
                val items = list.layoutInfo.visibleItemsInfo
                // Gemessen an einem Eintrag, der in beiden Bildern da ist.
                val moved = items.firstOrNull { it.key in seen }?.let { seen.getValue(it.key) - it.offset } ?: 0
                seen = items.associate { it.key to it.offset }
                val target = if (list.isScrollInProgress) (moved / dt / density / FULL_SPEED).coerceIn(-1f, 1f) else 0f
                // Schnell in Fahrt, weich zum Stehen.
                camera.speed += (target - camera.speed) * (1f - exp(-dt * if (abs(target) > camera.motion) 9f else 4.5f))
            }
            camera.speed = 0f
        }
    }
    return camera
}

/**
 * Das Licht auf der Linie, solange gescrollt wird: Es steht im Bild, die Linie zieht darunter durch, mit einem Schweif in
 * Fahrtrichtung. [x] ist die Linie, [stopAt] die Höhe des Halts in seinem Eintrag, [isStop] sagt, welche Einträge einen haben.
 */
fun Modifier.filmLight(camera: FilmCamera, x: Dp, stopAt: Dp, from: Any? = null, isStop: (Any) -> Boolean): Modifier = drawWithContent {
    drawContent()
    val m = camera.motion
    if (m < 0.01f) return@drawWithContent
    val info = camera.list.layoutInfo
    val at = Offset(x.toPx(), size.height * 0.42f)
    fun top(offset: Int) = (offset - info.viewportStartOffset).toFloat()
    // Die Linie beginnt erst unter dem Eintrag [from].
    val start = info.visibleItemsInfo.firstOrNull { it.key == from }?.let { top(it.offset + it.size) } ?: 0f
    if (at.y < start) return@drawWithContent
    val on = (m * 5f).coerceAtMost(1f)
    val tail = 190.dp.toPx() * m * sign(camera.speed)
    val end = (at.y - tail).coerceAtLeast(start)
    drawLine(Brush.verticalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.85f * on)), startY = end, endY = at.y), Offset(at.x, end), at, 6.dp.toPx())
    var near = 0f
    info.visibleItemsInfo.forEach {
        if (!isStop(it.key)) return@forEach
        val y = top(it.offset) + stopAt.toPx()
        val close = exp(-((y - at.y) / 46.dp.toPx()).let { d -> d * d })
        if (close < 0.02f) return@forEach
        near = maxOf(near, close)
        drawCircle(Color.White.copy(alpha = 0.8f * close * on), 19.dp.toPx() + 11.dp.toPx() * (1f - close), Offset(at.x, y), style = Stroke(3.dp.toPx() * close))
    }
    // Im Halt verschwindet das Licht unter dem Bild, wie ein Zug im Bahnhof.
    val a = on * (1f - near)
    drawCircle(Color.White.copy(alpha = 0.22f * a), 15.dp.toPx(), at)
    drawCircle(Color.White.copy(alpha = a), 5.5.dp.toPx(), at)
}

/** Die Linienfarbe als Schrift: So weit zur Schriftfarbe hin aufgehellt (oder abgedunkelt), dass man sie gut lesen kann. */
fun Color.legible(ground: Color, ink: Color, contrast: Float = 6f): Color {
    fun ratio(c: Color): Float { val a = c.luminance() + 0.05f; val b = ground.luminance() + 0.05f; return maxOf(a, b) / minOf(a, b) }
    for (k in 0..10) lerp(this, ink, k / 10f).let { if (ratio(it) >= contrast) return it }
    return ink
}

/** [legible] mit den Farben des Designs. */
@Composable
fun legibleLine(color: Color): Color = color.legible(androidx.compose.material3.MaterialTheme.colorScheme.background, androidx.compose.material3.MaterialTheme.colorScheme.onBackground)
