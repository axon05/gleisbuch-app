package io.github.axon05.gleisbuch.app.ui.start

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.ui.auth.AppIcon
import io.github.axon05.gleisbuch.app.ui.auth.Farewell
import io.github.axon05.gleisbuch.app.ui.autopilot.RibbonInk
import io.github.axon05.gleisbuch.app.ui.autopilot.Spoken
import io.github.axon05.gleisbuch.app.ui.autopilot.beat
import io.github.axon05.gleisbuch.app.ui.autopilot.halt
import io.github.axon05.gleisbuch.app.ui.autopilot.railPalette
import io.github.axon05.gleisbuch.app.ui.autopilot.rememberMovingTime
import io.github.axon05.gleisbuch.app.ui.autopilot.ribbon
import io.github.axon05.gleisbuch.app.ui.autopilot.roundedLine
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.face
import io.github.axon05.gleisbuch.app.ui.components.railColor
import io.github.axon05.gleisbuch.app.ui.components.rememberFace
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import io.github.axon05.gleisbuch.app.ui.posts.FEED_X
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Hier im Bild hält die Kamera; darunter steht der Satz. */
private const val EYE = 0.40f

/** Halte und Knicke der eigenen Linie, in Bildschirmbreiten. Nach dem letzten Halt geht es gerade weiter: Daraus wird die Linie des Feeds. */
private val WAY = listOf(
    Offset(0f, 2.6f), Offset(0f, -0.55f), Offset(0.42f, -0.97f), Offset(0.42f, -2.25f), Offset(-0.1f, -2.77f), Offset(-0.1f, -6.4f),
)
private val STOPS = listOf(Offset(0f, 0f), Offset(0.42f, -1.65f), Offset(-0.1f, -3.3f))

/** Was das Bild kreuzt: Farbe, Verlauf. */
private val NET = listOf(
    1 to listOf(Offset(-2.4f, 0.55f), Offset(-0.55f, 0.55f), Offset(0f, 0f), Offset(0.9f, -0.9f), Offset(2.4f, -0.9f)),
    2 to listOf(Offset(2.4f, 0.35f), Offset(0.35f, 0.35f), Offset(0f, 0f), Offset(-0.5f, -0.5f), Offset(-0.5f, -7f)),
    3 to listOf(Offset(-2.4f, -1.65f), Offset(2.4f, -1.65f)),
    1 to listOf(Offset(1.15f, 2f), Offset(1.15f, -2.2f), Offset(0.05f, -3.3f), Offset(-2.4f, -3.3f)),
    2 to listOf(Offset(2.4f, -2.3f), Offset(0.9f, -2.3f), Offset(-0.1f, -3.3f), Offset(-1.2f, -4.4f)),
)

/** Licht und Betrieb einer Tageszeit. Die Farben der Linien bleiben die des Designs. */
private class Light(val sky: Color, val strength: Float, val trains: Int, val trail: Int, val pace: Float)

private fun lightOf(part: DayPart) = when (part) {
    DayPart.Morning -> Light(Color(0xFFFFB45E), 0.30f, 4, 2, 1f)
    DayPart.Day -> Light(Color(0xFFBFE3FF), 0.16f, 7, 0, 1f)
    DayPart.Evening -> Light(Color(0xFFC65BCF), 0.30f, 5, 9, 1f)
    DayPart.Night -> Light(Color(0xFF5B6CFF), 0.10f, 2, 4, 1.18f)
}

/**
 * Der Film beim Öffnen, etwa sieben Sekunden: Das App-Icon wird zum ersten Halt, die App begrüßt dich, die Kamera fährt an
 * deinen Leuten vorbei. Am Ende wird die Linie zur Linie des Feeds, die Gesichter landen auf ihren Beiträgen und der
 * Schriftzug im Titel. Dahinter lädt die Startseite von Anfang an. Ein Tipp überspringt.
 */
@Composable
internal fun GreetingFilm(greeting: Greeting, farewell: Farewell, icon: Rect?, onDone: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val palette = railPalette()
    val ground = colors.background
    val bright = ground.luminance() > 0.5f
    val look = remember(greeting) { greeting.feast?.let(::feastLook) }
    // Besondere Tage haben ihren eigenen Himmel und nur halb so viel Verkehr, damit das Motiv wirkt.
    val light = remember(greeting) { lightOf(greeting.part).let { l -> if (look == null) l else Light(look.sky, 0.30f, (l.trains + 1) / 2, l.trail, l.pace) } }
    val haptics = rememberHaptics()
    val time = rememberMovingTime(full = true)
    val me = rememberFace()
    var opener by remember { mutableStateOf<Line?>(null) }
    var lines by remember { mutableStateOf<List<Line>>(emptyList()) }
    /** Welcher Satz gerade steht, -1: noch keiner. */
    var shown by remember { mutableStateOf(-1) }
    var landing by remember { mutableStateOf(false) }
    val birth = remember { Animatable(0f) }
    val way = remember { Animatable(0f) }
    val land = remember { Animatable(0f) }
    val skip = remember { CompletableDeferred<Unit>() }
    var word by remember { mutableStateOf<Rect?>(null) }
    val faces = lines.mapIndexed { i, l -> key(i) { l.story.user?.avatarUrl?.let { rememberFace(it) } } }
    val tints = lines.map { l -> l.story.ride?.let { railColor(it.line, it.category, it.operator, it.color, it.textColor) } ?: colors.primary }

    LaunchedEffect(Unit) {
        farewell.watching = true
        launch { opener = greeting.opener.await() }
        launch { lines = greeting.lines.await() }
        if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) {
            // Ohne Animationen: kurz ein stehendes Bild mit dem Gruß.
            birth.snapTo(1f); shown = 0
            delay(1_200)
        } else {
            // Beim Start baut sich dahinter die Startseite auf. Erst losfahren, wenn die Bilder ruhig kommen; bis dahin steht das Icon.
            val opened = withFrameNanos { it }
            var before = opened; var calm = 0
            while (calm < 3 && before - opened < 600_000_000) withFrameNanos { calm = if (it - before < 20_000_000) calm + 1 else 0; before = it }
            val began = withFrameNanos { it }
            val tour = launch {
                launch { birth.animateTo(1f, tween(1_100, easing = NavMorphEasing)) }
                beat(550)
                shown = 0
                val told = greeting.lines.await()
                lines = told
                beat((2_500 - (withFrameNanos { it } - began) / 1_000_000).coerceAtLeast(0))
                told.take(STOPS.size - 1).forEachIndexed { i, _ ->
                    haptics.swoosh()
                    launch { beat(380); shown = i + 1 }
                    way.animateTo(i + 1f, tween((900 * light.pace).roundToInt(), easing = NavMorphEasing))
                    haptics.select()
                    // Jetzt steht die Kamera: Zeit für die Beiträge dahinter, einen nach dem anderen.
                    beat(200)
                    repeat(3) { farewell.cards = 3 * i + it + 1; beat(300) }
                    beat(50)
                }
            }
            val watch = launch { skip.await(); tour.cancel() }
            tour.join()
            watch.cancel()
            // Was jetzt noch fehlt, vor der Landung: Übersprungen oder nur wenige Geschichten.
            if (farewell.cards < 6) { farewell.cards = Int.MAX_VALUE; beat(260) }
            landing = true
            haptics.swoosh()
            land.animateTo(1f, tween(if (skip.isCompleted) 620 else 1_050, easing = LinearEasing))
        }
        farewell.watching = false
        farewell.cards = Int.MAX_VALUE
        farewell.posts.clear()
        onDone()
    }

    val skipLabel = stringResource(R.string.chat_skip)
    BoxWithConstraints(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null, onClickLabel = skipLabel) { skip.complete(Unit) }) {
        val tall = maxHeight
        val ink = remember { RibbonInk() }
        val width = constraints.maxWidth.toFloat()
        fun path(p: List<Offset>, r: Float): Path = roundedLine(p.map { it * width }, r * width)
        val own = remember(width) { path(WAY, 0.12f) }
        val measure = remember(own) { PathMeasure().apply { setPath(own, false) } }
        val at = remember(measure) { STOPS.map { s -> (0..1200).minBy { (measure.getPosition(measure.length * it / 1200f) - s * width).getDistanceSquared() } / 1200f } }
        val net = remember(width) { NET.map { (c, p) -> Triple(c, path(p, 0.1f), Unit) }.map { (c, p, _) -> Triple(c, p, PathMeasure().apply { setPath(p, false) }) } }

        // Ohne Symbol vom Systemstart beginnt der Film in der Mitte.
        val spot = icon ?: Rect(Offset(constraints.maxWidth / 2f, constraints.maxHeight / 2f), with(androidx.compose.ui.platform.LocalDensity.current) { 54.dp.toPx() })
        Canvas(Modifier.fillMaxSize()) {
            val u = size.width
            val w = u * 0.034f
            val l = land.value
            val q = NavMorphEasing.transform((l / 0.8f).coerceAtMost(1f))
            // Erst wenn die Linie links angekommen ist, wird der Boden durchsichtig.
            val solid = 1f - ((l - 0.45f) / 0.45f).coerceIn(0f, 1f)
            drawRect(ground, alpha = solid)
            val b = birth.value
            val glow = light.strength * b * (1f - q) * if (bright) 0.8f else 1f
            // Eine Lichtquelle hinter dem Horizont statt eines Schleiers: innen hell, nach außen schnell weg.
            val sun = Offset(u * 0.5f, -size.height * lerp(0.16f, 0.05f, b))
            drawCircle(Brush.radialGradient(0f to light.sky.copy(alpha = (glow * 2.4f).coerceAtMost(0.9f)), 0.35f to light.sky.copy(alpha = glow), 0.65f to light.sky.copy(alpha = glow * 0.28f), 1f to light.sky.copy(alpha = 0f), center = sun, radius = size.height * 0.52f), size.height * 0.52f, sun)
            val t = time()

            val k = way.value.toInt().coerceIn(0, STOPS.size - 2)
            val f = way.value - k
            val len = measure.length
            val along = len * lerp(at[k], at[k + 1], f)
            val here = measure.getPosition(along)
            val rush = sin(PI.toFloat() * f).coerceAtLeast(0f)
            val ahead = measure.getPosition((along + u * 0.24f).coerceAtMost(len))
            val behind = measure.getPosition((along - u * 0.24f).coerceAtLeast(0f))
            val eye = here + (ahead - here) * rush * 0.7f
            val turn = (lerp(-26f, 0f, b) - (ahead - behind).let { atan2(it.x, -it.y) * 180f / PI.toFloat() } * 0.55f * rush) * (1f - q)
            val zoom = lerp(lerp(3.6f, 1.05f, b) + 0.45f * rush, 6.dp.toPx() / (w * 1.7f), q)
            val rest = Offset(u / 2, lerp(spot.center.y, size.height * EYE, NavMorphEasing.transform((b / 0.7f).coerceAtMost(1f))))
            val center = Offset(lerp(rest.x, FEED_X.toPx(), q), rest.y)
            fun screen(p: Offset): Offset {
                val d = (p - eye) * zoom
                val r = turn * PI.toFloat() / 180f
                return center + Offset(d.x * cos(r) - d.y * sin(r), d.x * sin(r) + d.y * cos(r))
            }
            // Reicht eine wachsende Linie schon über den Bildrand, ist sie fertig: Ganze Linien liegen bereit, Teilstücke müsste jedes Bild neu bauen.
            fun grown(b: Float, reach: Float) = if (b * reach * zoom > 2f * u) 1f else b
            val net1 = (1f - l * 3.2f).coerceIn(0f, 1f)
            val last = tints.getOrNull(STOPS.size - 2)?.takeIf { lines.size > 1 } ?: palette[0]
            // Das Motiv des Tages: am Anfang ganz da, bei deinen Leuten etwas zurückhaltender.
            fun motif(front: Boolean) { if (look != null) feast(look, t, ((b - 0.35f) / 0.5f).coerceIn(0f, 1f) * net1 * when (look.motif) { Motif.Train -> 1f; Motif.March -> 1f - way.value.coerceAtMost(1f); else -> lerp(1f, 0.6f, way.value.coerceAtMost(1f)) }, eye * zoom, rest, bright, greeting.lit, greeting.candles, front) }
            motif(false)
            if (net1 > 0f) withTransform({ translate(center.x - eye.x, center.y - eye.y); rotate(turn, eye); scale(zoom, zoom, eye) }) {
                net.forEachIndexed { i, (c, p, m) ->
                    // Die Linien wachsen aus dem ersten Halt heraus.
                    val part = grown(b, 0.5f * m.length)
                    val from = 0.5f - 0.5f * part; val to = 0.5f + 0.5f * part
                    ribbon(ink, p, ground.copy(alpha = net1), w * 1.6f, 0.9f, from, to)
                    ribbon(ink, p, palette[c % palette.size].copy(alpha = net1), w, 0.9f, from, to)
                    if (b > 0.9f) for (v in 0 until light.trains) {
                        val pos = (t / (15f - i) + v / light.trains.toFloat() + i * 0.17f) % 1f
                        val fade = sin(PI.toFloat() * pos) * net1
                        for (n in light.trail downTo 1) drawCircle(Color.White.copy(alpha = 0.28f * fade * (1f - n / (light.trail + 1f))), w * (0.4f - n * 0.02f), m.getPosition(m.length * (pos - n * 0.006f).coerceAtLeast(0f)))
                        val at0 = m.getPosition(m.length * pos)
                        drawCircle(Color.White.copy(alpha = 0.28f * fade), w * 0.9f, at0)
                        drawCircle(Color.White.copy(alpha = fade), w * 0.34f, at0)
                    }
                }
                val part = grown(b, len * at[0]); val from = lerp(at[0], 0f, part); val to = lerp(at[0], 1f, part)
                val rainbow = look?.takeIf { it.motif == Motif.Rainbow }
                ribbon(ink, own, (rainbow?.sky ?: palette[0]).copy(alpha = 0.22f * net1), w * 5f, 0.9f, from, to)
                ribbon(ink, own, ground.copy(alpha = net1), w * 2.5f, 0.9f, from, to)
                if (rainbow == null) ribbon(ink, own, palette[0].copy(alpha = net1), w * 1.7f, 0.9f, from, to)
                else {
                    // Am CSD fließen alle Farben durch deine Linie. Nur das Stück im Bild wird gezeichnet.
                    val seen = 1.5f * u / len; val mid = along / len; val pieces = 72
                    for (n in 0 until pieces) {
                        val x0 = (mid - seen + 2 * seen * n / pieces).coerceIn(from, to); val x1 = (mid - seen + 2 * seen * (n + 1.15f) / pieces).coerceIn(from, to)
                        if (x1 > x0) ribbon(ink, own, flow(rainbow.colors, x0 * len / (u * 1.5f) - t * 0.22f).copy(alpha = net1), w * 1.9f, 0.9f, x0, x1)
                    }
                }
                if (rush > 0.02f) for (n in 24 downTo 1) drawCircle(Color.White.copy(alpha = 0.3f * rush * (1f - n / 25f)), w * (1.1f - n * 0.03f), measure.getPosition((along - n * u * 0.02f * rush).coerceAtLeast(0f)))
            }
            motif(true)
            // Was von ihr bleibt: die gerade Linie des Feeds, in der Farbe der letzten Fahrt.
            if (l > 0.05f) {
                val a = ((l - 0.05f) / 0.3f).coerceAtMost(1f) * (1f - ((l - 0.62f) / 0.25f).coerceIn(0f, 1f))
                val top = Offset(center.x, 150.dp.toPx() * q)
                drawLine(last.copy(alpha = 0.16f * a), top, Offset(center.x, size.height), w * 1.7f * zoom * 3.2f)
                drawLine(last.copy(alpha = a), top, Offset(center.x, size.height), w * 1.7f * zoom)
            }
            // Der Text steht auf Dunkel, das nach oben weich ausläuft.
            drawRect(Brush.verticalGradient(EYE + 0.05f to ground.copy(alpha = 0f), EYE + 0.2f to ground.copy(alpha = 0.9f * net1), 1f to ground.copy(alpha = net1)))

            // Halte und Gesichter, immer aufrecht.
            val s = zoom.coerceAtMost(1.7f)
            for (i in STOPS.indices) {
                val p = screen(STOPS[i] * u)
                val near = (1f - kotlin.math.abs(way.value - i)).coerceIn(0f, 1f)
                val a = net1 * if (i == 0) ((b - 0.55f) / 0.25f).coerceIn(0f, 1f) else 1f
                val img = if (i == 0) me else faces.getOrNull(i - 1)
                val r = w * s * lerp(1.3f, 2.5f, near)
                if (img == null) { if (a > 0f) halt(p, w * s * 1.15f, ground, a); continue }
                val color = if (i == 0) look?.takeIf { it.motif == Motif.Rainbow }?.let { flow(it.colors, t * 0.15f) } ?: palette[0] else tints[i - 1]
                val post = lines.getOrNull(i - 1)?.story?.ride?.id?.let { farewell.posts[it] }
                if (i > 0 && l > 0f && post != null) {
                    // Das Gesicht fliegt auf den eigenen Beitrag und übergibt dort an das echte Bild.
                    val go = Offset(lerp(p.x, post.center.x, q), lerp(p.y, post.center.y, q))
                    face(img, go, lerp(r, post.width / 2 * 0.92f, q), color, 1f - ((l - 0.88f) / 0.12f).coerceIn(0f, 1f))
                } else if (a > 0f) {
                    if (near > 0.5f) drawCircle(color.copy(alpha = 0.3f * a), r * 1.6f * (1f + 0.06f * sin(t * 5f)), p)
                    face(img, p, r, color, a)
                    if (i == 0 && greeting.hat) santaHat(p, r, a, t)
                }
            }
        }

        // Das Icon vom Systemstart steht genau da, wo Android es gelassen hat, und schrumpft in den ersten Halt.
        val iconic by remember { androidx.compose.runtime.derivedStateOf { birth.value < 0.8f } }
        if (iconic) Box(
            Modifier.graphicsLayer {
                val p = NavMorphEasing.transform((birth.value / 0.7f).coerceAtMost(1f))
                translationX = lerp(spot.center.x, constraints.maxWidth / 2f, p) - 60.dp.toPx()
                translationY = lerp(spot.center.y, constraints.maxHeight * EYE, p) - 60.dp.toPx()
                scaleX = lerp(spot.width / 120.dp.toPx(), 0.25f, p); scaleY = scaleX
                alpha = 1f - ((birth.value - 0.5f) / 0.25f).coerceIn(0f, 1f)
            },
        ) { AppIcon(120.dp) }

        Box(Modifier.fillMaxWidth().offset(y = tall * EYE + 96.dp).padding(horizontal = 26.dp).graphicsLayer { alpha = (1f - land.value * 4f).coerceAtLeast(0f) }.semantics { liveRegion = LiveRegionMode.Polite }, contentAlignment = Alignment.TopCenter) {
            AnimatedContent(shown, transitionSpec = { (fadeIn(tween(180)) togetherWith fadeOut(tween(180))).using(androidx.compose.animation.SizeTransform(clip = false)) }, label = "line") { i ->
                val text = if (i == 0) opener?.text else lines.getOrNull(i - 1)?.text
                if (text != null) Spoken(text, Modifier.fillMaxWidth(), MaterialTheme.typography.headlineLarge, FontWeight.Bold) else Box(Modifier.fillMaxWidth())
            }
        }

        // Der Schriftzug kommt kurz groß und landet dann genau im Titel der Startseite.
        if (landing) {
            val shrink = MaterialTheme.typography.titleLarge.fontSize.value / MaterialTheme.typography.displayMedium.fontSize.value
            Text(
                stringResource(R.string.app_name), color = colors.onBackground, style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold, maxLines = 1,
                modifier = Modifier.align(Alignment.TopCenter).offset(y = tall * EYE - 30.dp).onGloballyPositioned { if (word == null) word = it.boundsInRoot() }.graphicsLayer {
                    val l = land.value
                    val p = NavMorphEasing.transform(((l - 0.15f) / 0.7f).coerceIn(0f, 1f))
                    val to = farewell.title?.center ?: Offset(constraints.maxWidth / 2f, 80.dp.toPx())
                    // Steht oben gerade eine Fahrt, löst er sich vorher auf, sonst übergibt er an den echten Titel.
                    alpha = (l / 0.18f).coerceAtMost(1f) * (1f - if (farewell.titled) ((l - 0.9f) / 0.1f).coerceIn(0f, 1f) else ((l - 0.42f) / 0.2f).coerceIn(0f, 1f))
                    scaleX = lerp(1f, shrink, p); scaleY = scaleX
                    word?.let { translationX = (to.x - it.center.x) * p; translationY = (to.y - it.center.y) * p }
                },
            )
        }
    }
}
