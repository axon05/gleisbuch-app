package io.github.axon05.gleisbuch.app.ui.autopilot

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.draw.drawWithContent
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.exp

/*
 * Die Bühne des Autopiloten: was sein Auftritt, seine Startseite und die laufende Fahrt gemeinsam haben.
 */

/**
 * Eine Linse über dem Film: Die Mitte bleibt, zum Rand hin wird das Bild nach außen gezogen, mit einem Hauch
 * Farbsaum. Erst ab Android 13, davor bleibt das Bild einfach gerade.
 */
private const val LENS_SHADER = """
uniform shader content;
uniform float2 size;
uniform float k;
half4 main(float2 c) {
    float2 q = (c / size - 0.5) * 2.0;
    float e = k * smoothstep(0.1, 1.0, dot(q, q) * 0.5);
    float2 d = c - size * 0.5;
    half4 g = content.eval(size * 0.5 + d * (1.0 - e));
    half r = content.eval(size * 0.5 + d * (1.0 - e * 1.12)).r;
    half b = content.eval(size * 0.5 + d * (1.0 - e * 0.88)).b;
    return half4(r, g.g, b, g.a);
}
"""

/** Zieht die Ränder nach außen, [strength] 0 (aus) bis etwa 0,12. Wird in jedem Bild neu gefragt. */
@Composable
internal fun Modifier.lens(strength: () -> Float): Modifier {
    if (Build.VERSION.SDK_INT < 33) return this
    val shader = remember { RuntimeShader(LENS_SHADER) }
    return graphicsLayer {
        val k = strength()
        renderEffect = if (k > 0.002f && size.width > 0f) {
            shader.setFloatUniform("size", size.width, size.height)
            shader.setFloatUniform("k", k)
            RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
        } else null
    }
}

/** Wie nah man einem Halt ist, 1 genau dort, 0 auf freier Strecke. Danach richten sich Zoom und Linse. */
internal fun nearStop(meters: Float): Float = exp(-(meters / 350f).let { it * it })

/** Kamera während der Fahrt: an jedem Halt etwas zurück, dazwischen wieder heran. */
internal fun rideZoom(near: Float): Float = 1.45f - 0.6f * near

/** Gesprochen, nicht hingestellt: Der Text schreibt sich Buchstabe für Buchstabe, der Platz dafür steht von Anfang an fest. */
@Composable
internal fun Spoken(text: String, modifier: Modifier, style: TextStyle, fontWeight: FontWeight, textAlign: TextAlign = TextAlign.Center, onSpoken: () -> Unit = {}) {
    val at = remember(text) { Animatable(0f) }
    val done by rememberUpdatedState(onSpoken)
    LaunchedEffect(text) { at.animateTo(text.length + 4f, tween(text.length * 24 + 120, easing = LinearEasing)); done() }
    val ink = MaterialTheme.colorScheme.onSurface
    // Der Satz wird einmal gesetzt und dann nur aufgedeckt. Ihn für jeden Buchstaben neu zu setzen, kostet Bilder.
    var set by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text,
        modifier.drawWithContent {
            val l = set?.takeIf { it.layoutInput.text.text == text }
            if (at.value >= text.length + 4) drawContent()
            else if (l != null) {
                val n = at.value.toInt().coerceAtMost(text.length); val full = (n - 4).coerceAtLeast(0)
                if (full > 0) clipPath(l.getPathForRange(0, full)) { drawText(l) }
                // Die letzten vier Buchstaben blenden gerade ein, alles danach ist noch unsichtbar.
                for (i in full until n) l.getBoundingBox(i).let { box -> if (box.width > 0f) clipRect(box.left, box.top, box.right, box.bottom) { drawText(l, ink.copy(alpha = ((at.value - i) / 4f).coerceIn(0f, 1f))) } }
            }
        },
        color = ink, style = style, fontWeight = fontWeight, textAlign = textAlign, onTextLayout = { set = it },
    )
}
