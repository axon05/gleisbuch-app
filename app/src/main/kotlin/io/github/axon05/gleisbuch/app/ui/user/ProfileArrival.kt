package io.github.axon05.gleisbuch.app.ui.user

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import io.github.axon05.gleisbuch.app.ui.checkin.LineRush
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.OverlayHost
import io.github.axon05.gleisbuch.app.ui.components.legible
import io.github.axon05.gleisbuch.app.ui.posts.Avatar
import io.github.axon05.gleisbuch.shared.UserSummary

/*
 * Die Kamerafahrt zu einem Menschen, ohne Schnitt: Sein Bild kommt auf der Linie entgegen, unter dem Film öffnet sich sein
 * Profil, und dann landen Bild und Name genau dort, wo sie auf der Seite stehen. Dahinter wächst das Netz hervor.
 */

/** Eine Ankunft. Das Profil meldet, wo Bild und Name liegen, und hält beide zurück, bis sie gelandet sind. */
class ProfileArrival(val user: UserSummary, val color: Color, /** Kurzer Sprung aus der Navigation statt des ganzen Films; der Name steht dann schon da. */ val hop: Boolean = false) {
    var face: LayoutCoordinates? = null
    var name: LayoutCoordinates? = null
    /** 0: noch unterwegs, 1: gelandet. */
    val landing = Animatable(0f)
    fun isFor(handle: String) = user.handle.equals(handle, ignoreCase = true)
}

/** Fährt zu [user]; [open] öffnet sein Profil, sobald der Film das Bild ganz füllt. */
fun OverlayHost.arriveAt(user: UserSummary, color: Color, open: () -> Unit) {
    if (arrival != null) return
    val a = ProfileArrival(user, color)
    arrival = a
    content = { Flight(a, open) { arrival = null; content = null } }
}

/** Öffnet man das eigene Profil in der Navigation: Das Bild hebt dort ab und landet an seinem Platz im Kopf der Seite. */
fun OverlayHost.hopTo(user: UserSummary) {
    val from = myFace ?: return
    if (arrival != null || content != null) return
    val a = ProfileArrival(user, Color.Unspecified, hop = true)
    arrival = a
    content = { Hop(a, from) { arrival = null; content = null } }
}

private fun LayoutCoordinates?.rect(): Rect? = this?.takeIf { it.isAttached }?.boundsInWindow()?.takeIf { it.width > 0f && it.height > 0f }

/** So groß ist das Bild auf dem Höhepunkt der Fahrt, mit Ring; das Verhältnis der Ringe ist dasselbe wie im Profil. */
private val BIG = 168.dp
private const val APPROACH_MS = 850
private const val LAND_MS = 900
private const val HOP_MS = 720

@Composable
private fun Flight(a: ProfileArrival, open: () -> Unit, onLanded: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val near = remember { Animatable(0f) }
    var to by remember { mutableStateOf<Rect?>(null) }
    var nameTo by remember { mutableStateOf<Rect?>(null) }
    BackHandler {}
    LaunchedEffect(a) {
        near.animateTo(1f, tween(APPROACH_MS, easing = NavMorphEasing))
        open()
        // Die Seite schiebt sich noch herein: warten, bis der Platz des Bildes stillsteht. Kommt sie nicht, löst sich der Film auf.
        var last: Rect? = null
        var still = 0
        var waited = 0
        while (still < 4 && waited < 150) {
            withFrameNanos {}
            val r = a.face.rect()
            if (r != null && r == last) still++ else still = 0
            last = r
            waited++
        }
        to = last
        nameTo = a.name.rect()
        a.landing.animateTo(1f, tween(LAND_MS, easing = NavMorphEasing))
        onLanded()
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val w = constraints.maxWidth.toFloat()
        val big = with(density) { BIG.toPx() }
        val from = Offset(w / 2, (constraints.maxHeight - big) * 0.59f + big / 2)
        // Der Film steigt auf und gibt die Seite frei.
        Box(Modifier.fillMaxSize().graphicsLayer { val p = a.landing.value; alpha = (1f - p * 2.6f).coerceAtLeast(0f); val z = 1f + 0.35f * p; scaleX = z; scaleY = z; transformOrigin = TransformOrigin(0.5f, 0.55f) }) {
            LineRush(a.color, " ", "@${a.user.handle}")
        }
        // Der Name startet groß oben links und landet in der Zeile unter dem Bild. Er zieht hinter dem Gesicht vorbei.
        val style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Black)
        val measured = rememberTextMeasurer().measure(a.user.displayName, style, maxLines = 1, softWrap = false).size
        val display = MaterialTheme.typography.displayLarge.fontSize
        Box(
            Modifier.graphicsLayer {
                val p = a.landing.value
                val goal = nameTo
                val left = 24.dp.toPx()
                val start = minOf(display.toPx() / style.fontSize.toPx(), (w - 2 * left) / measured.width)
                val z = if (goal == null) start else lerp(start, 1f, p)
                scaleX = z
                scaleY = z
                transformOrigin = TransformOrigin(0f, 0f)
                val top = 40.dp.toPx()
                translationX = if (goal == null) left else lerp(left, goal.center.x - measured.width / 2f, p)
                translationY = if (goal == null) top else lerp(top, goal.center.y - measured.height / 2f, p)
                alpha = near.value * if (goal == null) 1f - p else 1f
            }.wrapContentSize(Alignment.TopStart, unbounded = true),
        ) { Text(a.user.displayName, style = style, color = lerp(a.color.legible(colors.background, colors.onBackground), colors.onBackground, a.landing.value), maxLines = 1, softWrap = false) }
        Box(
            Modifier.size(BIG).graphicsLayer {
                val p = a.landing.value
                val q = near.value
                val goal = to
                val center = if (goal == null) from else androidx.compose.ui.geometry.lerp(from, goal.center, p)
                // Das Bild selbst ist 144 breit; so groß wie im Profil ist es, wenn der Maßstab stimmt.
                val z = (0.15f + 0.85f * q) * if (goal == null) 1f else lerp(1f, goal.width / 144.dp.toPx(), p)
                scaleX = z
                scaleY = z
                translationX = center.x - big / 2
                translationY = center.y - big / 2 - (1f - q) * 170.dp.toPx()
                alpha = (q * 3f).coerceAtMost(1f) * if (goal == null) 1f - p else 1f
            }.clip(CircleShape).background(lerp(a.color, colors.background, a.landing.value)).padding(7.dp).clip(CircleShape).background(Color.White).padding(5.dp),
        ) { Avatar(a.user, size = 144) }
    }
}

/** Kurz genug für einen Weg, den man oft geht. Berührungen gehen durch, die Seite ist sofort bedienbar. */
@Composable
private fun Hop(a: ProfileArrival, from: Rect, onLanded: () -> Unit) {
    val line = MaterialTheme.colorScheme.primary
    var goal by remember { mutableStateOf<Rect?>(null) }
    LaunchedEffect(a) {
        // Die Seite muss einmal gelegt sein; kommt ihr Bild nicht, löst sich das fliegende einfach auf.
        var waited = 0
        while (goal == null && waited++ < 30) { withFrameNanos {}; goal = a.face.rect() }
        if (goal != null) a.landing.animateTo(1f, tween(HOP_MS, easing = NavMorphEasing))
        onLanded()
    }
    Box(
        Modifier.fillMaxSize().drawBehind {
            // Die Linie, auf der das Bild fährt: Sie wächst mit und löst sich beim Ankommen auf.
            val to = goal ?: return@drawBehind
            val p = a.landing.value
            val path = Path().apply { hopPath(from.center, to.center) }
            val measure = PathMeasure().apply { setPath(path, false) }
            val part = Path().also { measure.getSegment(measure.length * (p * 1.6f - 0.6f).coerceAtLeast(0f), measure.length * p, it, true) }
            drawPath(part, line.copy(alpha = 0.18f), style = Stroke(19.dp.toPx(), cap = StrokeCap.Round))
            drawPath(part, line, style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
        },
    ) {
        Box(
            Modifier.size(BIG).graphicsLayer {
                val p = a.landing.value
                val to = goal ?: a.face.rect()
                val center = if (to == null) from.center else {
                    val measure = PathMeasure().apply { setPath(Path().apply { hopPath(from.center, to.center) }, false) }
                    measure.getPosition(measure.length * p)
                }
                val z = lerp(from.width, to?.width ?: from.width, p) / 144.dp.toPx()
                scaleX = z
                scaleY = z
                translationX = center.x - size.width / 2
                translationY = center.y - size.height / 2
            }.clip(CircleShape).background(MaterialTheme.colorScheme.background).padding(7.dp).clip(CircleShape).background(Color.White).padding(5.dp),
        ) { Avatar(a.user, size = 144) }
    }
}

/** Erst nach oben, dann in einem Bogen zur Mitte. */
private fun Path.hopPath(from: Offset, to: Offset) {
    moveTo(from.x, from.y)
    cubicTo(from.x, from.y + (to.y - from.y) * 0.55f, to.x, from.y + (to.y - from.y) * 0.6f, to.x, to.y)
}
