package io.github.axon05.gleisbuch.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import kotlin.math.roundToInt

/*
 * Du auf der Strecke: Überall, wo die App dich selbst auf einer Linie zeigt, steht dein Profilbild von Träwelling.
 * Ohne Bild, oder solange es lädt, bleibt das bisherige Zeichen stehen.
 */

/** Die Adresse des eigenen Profilbilds; null ohne Konto oder ohne Bild. */
val LocalMyAvatar = staticCompositionLocalOf<String?> { null }

/** Bilder der Leute, denen du folgst oder die dir folgen; leer ohne Konto oder solange sie laden. */
val LocalFriendFaces = staticCompositionLocalOf<List<String>> { emptyList() }

/** Ein Gesicht für Animationen: ein echtes aus deinem Kreis, sonst ein erfundenes aus dem Demo-Modus. */
@Composable
fun crowdFace(i: Int): String = LocalFriendFaces.current.getOrNull(i) ?: "file:///android_asset/demo/${i % 5 + 2}.webp"

/** [count] Gesichter zum Zeichnen; was noch lädt, ist null. */
@Composable
fun rememberCrowd(count: Int): List<ImageBitmap?> = List(count) { androidx.compose.runtime.key(it) { rememberFace(crowdFace(it)) } }

/** Das Bild zum Zeichnen auf einer Leinwand, null bis es geladen ist. */
@Composable
fun rememberFace(url: String? = LocalMyAvatar.current): ImageBitmap? {
    val context = LocalContext.current
    val face by produceState<ImageBitmap?>(null, url) {
        value = url?.let {
            // Kein Hardware-Bitmap: Es wird auf Leinwände mit eigener Ebene gezeichnet.
            val r = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(it).size(256).build())
            (r as? SuccessResult)?.image?.toBitmap()?.asImageBitmap()
        }
    }
    return face
}

/** Zeichnet das Profilbild rund um [at], mit weißem Rand und einem Ring in der Farbe der Linie. */
fun DrawScope.face(img: ImageBitmap, at: Offset, r: Float, ring: Color, alpha: Float = 1f) {
    drawCircle(Color.Black, r * 1.3f, at + Offset(0f, r * 0.08f), 0.35f * alpha)
    drawCircle(ring, r * 1.24f, at, alpha)
    drawCircle(Color.White, r * 1.1f, at, alpha)
    clipPath(Path().apply { addOval(Rect(at, r)) }) {
        // Nicht quadratische Bilder mittig beschneiden statt zu stauchen.
        val s = minOf(img.width, img.height)
        drawImage(
            img, IntOffset((img.width - s) / 2, (img.height - s) / 2), IntSize(s, s),
            IntOffset((at.x - r).roundToInt(), (at.y - r).roundToInt()), IntSize((2 * r).roundToInt(), (2 * r).roundToInt()), alpha,
        )
    }
}

/** Dasselbe als eigenes Element, für Stellen ohne Leinwand. */
@Composable
fun FaceMarker(url: String, line: Color, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).background(Color.White, CircleShape).border(2.dp, line, CircleShape).padding(3.dp)) {
        AsyncImage(url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize().clip(CircleShape))
    }
}

/** Schein einer senkrechten Linie. Rund, wo sie endet; gerade, wo sie im nächsten Stück weitergeht. */
fun DrawScope.verticalGlow(color: Color, x: Float, top: Float, bottom: Float, width: Float, roundTop: Boolean = false, roundBottom: Boolean = false) {
    if (bottom <= top) return
    val r = width / 2
    val a = if (roundTop) androidx.compose.ui.geometry.CornerRadius(r) else androidx.compose.ui.geometry.CornerRadius.Zero
    val b = if (roundBottom) androidx.compose.ui.geometry.CornerRadius(r) else androidx.compose.ui.geometry.CornerRadius.Zero
    // Wie eine runde Strichkappe: Das Ende ragt um die halbe Breite über den Halt hinaus.
    val box = Rect(x - r, top - if (roundTop) r else 0f, x + r, bottom + if (roundBottom) r else 0f)
    drawPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(box, a, a, b, b)) }, color)
}

/** Was [block] zeichnet, läuft an allen vier Rändern auf [edge] Pixeln weich aus. */
fun DrawScope.softEdges(edge: Float, block: DrawScope.() -> Unit) {
    val all = Rect(Offset.Zero, size)
    drawContext.canvas.saveLayer(all, Paint())
    block()
    val x = (edge / size.width).coerceIn(0f, 0.5f)
    val y = (edge / size.height).coerceIn(0f, 0.5f)
    drawRect(Brush.horizontalGradient(0f to Color.Transparent, x to Color.Black, 1f - x to Color.Black, 1f to Color.Transparent), Offset.Zero, Size(size.width, size.height), blendMode = BlendMode.DstIn)
    drawRect(Brush.verticalGradient(0f to Color.Transparent, y to Color.Black, 1f - y to Color.Black, 1f to Color.Transparent), Offset.Zero, Size(size.width, size.height), blendMode = BlendMode.DstIn)
    drawContext.canvas.restore()
}
