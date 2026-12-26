package io.github.axon05.gleisbuch.app.ui.ride

import io.github.axon05.gleisbuch.app.ui.components.softEdges
import io.github.axon05.gleisbuch.app.ui.components.rememberFace
import io.github.axon05.gleisbuch.app.ui.components.face
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.autopilot.LatLon
import io.github.axon05.gleisbuch.app.ui.autopilot.halt
import io.github.axon05.gleisbuch.app.ui.autopilot.meters
import io.github.axon05.gleisbuch.app.ui.autopilot.simplify
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.legible
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import io.github.axon05.gleisbuch.app.ui.posts.clockOf
import io.github.axon05.gleisbuch.app.ui.posts.parseTime
import io.github.axon05.gleisbuch.shared.TrwlStopover
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/*
 * Die Strecke als Bühne statt als Karte: die echte Lage der Gleise, sonst nichts. Norden ist oben, die Linie leuchtet in
 * ihrer Farbe, die Halte stehen als weiße Punkte darauf. Wischen fährt von Halt zu Halt, Tippen fliegt weiter.
 */

/** Ein Halt auf der Bühne. [at] fehlt, wenn Träwelling die Lage nicht kennt. */
internal data class StageStop(
    val name: String,
    val at: LatLon? = null,
    val time: Instant? = null,
    val late: Int = 0,
    val platform: String? = null,
    val moved: Boolean = false,
    val cancelled: Boolean = false,
)

/** [departure]: Am Einstieg zählt die Abfahrt, sonst die Ankunft. */
internal fun TrwlStopover.stageStop(departure: Boolean): StageStop {
    val planned = parseTime(if (departure) departurePlanned ?: arrivalPlanned else arrivalPlanned ?: departurePlanned)
    val real = parseTime(if (departure) departureReal ?: arrivalReal else arrivalReal ?: departureReal)
    val was = if (departure) departurePlatformPlanned else arrivalPlatformPlanned
    val now = (if (departure) departurePlatformReal else arrivalPlatformReal) ?: was ?: platform
    return StageStop(
        station.name, station.latitude?.let { lat -> station.longitude?.let { LatLon(lat, it) } }, real ?: planned,
        if (planned != null && real != null) (real - planned).inWholeMinutes.toInt() else 0, now, was != null && now != was, cancelled,
    )
}

/** Die Strecke in Metern. [cum] ist der Weg bis zu jedem Punkt, [stopAt] der Weg bis zu jedem Halt. */
internal class RouteShape(
    val origin: LatLon, val points: List<Offset>, val cum: FloatArray, val stopAt: FloatArray,
    /** Davor und danach fährt der Zug ohne einen weiter: nur von Halt zu Halt verbunden. */
    val before: List<Offset>, val after: List<Offset>,
    /** Echte Gleislage; sonst sind Entfernungen geschätzt. */
    val real: Boolean,
    /** Gar keine Lage bekannt: nur ein Schema, ohne Maßstab, Norden und Orte. */
    val drawnOnly: Boolean,
) {
    /** Der Punkt nach [way] Metern. */
    fun at(way: Float): Offset {
        if (way <= 0f) return points.first()
        if (way >= cum.last()) return points.last()
        val k = cum.binarySearch(way).let { if (it >= 0) it else -it - 1 }.coerceIn(1, cum.lastIndex)
        val span = cum[k] - cum[k - 1]
        return androidx.compose.ui.geometry.lerp(points[k - 1], points[k], if (span > 0f) (way - cum[k - 1]) / span else 0f)
    }

    /** Weg an der Stelle [pos] in Halten: 1.5 ist auf halbem Weg vom zweiten zum dritten. */
    fun way(pos: Float): Float {
        val i = pos.toInt().coerceIn(0, stopAt.lastIndex)
        val j = (i + 1).coerceAtMost(stopAt.lastIndex)
        return lerp(stopAt[i], stopAt[j], (pos - i).coerceIn(0f, 1f))
    }
}

/** Die Punkte aus dem GeoJSON von Träwelling. */
internal fun routePoints(geoJson: String?): List<LatLon> = runCatching {
    Json.parseToJsonElement(geoJson ?: return emptyList()).jsonObject.getValue("features").jsonArray.flatMap { f ->
        val g = f.jsonObject["geometry"]?.jsonObject ?: return@flatMap emptyList()
        if (g["type"]?.jsonPrimitive?.content != "LineString") return@flatMap emptyList()
        g.getValue("coordinates").jsonArray.map { p -> LatLon(p.jsonArray[1].jsonPrimitive.double, p.jsonArray[0].jsonPrimitive.double) }
    }
}.getOrDefault(emptyList())

/** Baut die Bühne: echte Strecke, sonst die Halte verbunden, sonst ein Schema. */
internal fun routeShape(geo: List<LatLon>, stops: List<StageStop>, before: List<LatLon> = emptyList(), after: List<LatLon> = emptyList()): RouteShape? {
    if (stops.size < 2) return null
    val known = stops.mapNotNull { it.at }
    val real = geo.size >= 2
    val drawnOnly = !real && known.size < 2
    val origin = geo.firstOrNull() ?: known.firstOrNull() ?: LatLon(51.0, 10.0)
    val raw = when {
        real -> geo.let { g -> val step = (g.size / 2_500).coerceAtLeast(1); g.filterIndexed { i, _ -> i % step == 0 || i == g.lastIndex } }.map { meters(origin, it) }
        !drawnOnly -> known.map { meters(origin, it) }
        // Schema: gleich weite Halte auf einer leicht geschwungenen Linie nach oben.
        else -> stops.indices.map { Offset(2_600f * sin(it * 0.9f), -4_000f * it) }
    }.fold(ArrayList<Offset>()) { l, p -> if (l.isEmpty() || (p - l.last()).getDistance() > 1f) l += p; l }
    if (raw.size < 2) return null
    val extent = bounds(raw).let { maxOf(it.width, it.height) }
    val pts = if (real) simplify(raw, extent / 900f) else raw
    val cum = FloatArray(pts.size)
    for (k in 1 until pts.size) cum[k] = cum[k - 1] + (pts[k] - pts[k - 1]).getDistance()
    // Jeder Halt sucht die nächste Stelle der Strecke, nie vor dem vorigen.
    val at = FloatArray(stops.size) { Float.NaN }
    at[0] = 0f
    at[at.lastIndex] = cum.last()
    if (drawnOnly) for (i in at.indices) at[i] = cum[i.coerceAtMost(cum.lastIndex)]
    else {
        var min = 0f
        for (i in 1 until at.lastIndex) {
            val p = stops[i].at?.let { meters(origin, it) } ?: continue
            at[i] = nearestWay(pts, cum, p, min)
            min = at[i]
        }
        // Halte ohne Lage gleichmäßig zwischen ihre Nachbarn.
        for (i in at.indices) if (at[i].isNaN()) {
            val j = (i + 1..at.lastIndex).first { !at[it].isNaN() }
            at[i] = at[i - 1] + (at[j] - at[i - 1]) / (j - i + 1)
        }
    }
    return RouteShape(origin, pts, cum, at, before.map { meters(origin, it) }, after.map { meters(origin, it) }, real, drawnOnly)
}

private fun nearestWay(pts: List<Offset>, cum: FloatArray, p: Offset, min: Float): Float {
    var best = Float.MAX_VALUE
    var way = min
    for (k in 1 until pts.size) {
        if (cum[k] < min) continue
        val a = pts[k - 1]
        val ab = pts[k] - a
        val len2 = ab.x * ab.x + ab.y * ab.y
        val f = if (len2 == 0f) 0f else (((p.x - a.x) * ab.x + (p.y - a.y) * ab.y) / len2).coerceIn(0f, 1f)
        val w = lerp(cum[k - 1], cum[k], f)
        if (w < min) continue
        val d = (a + ab * f - p).getDistance()
        if (d < best) { best = d; way = w }
    }
    return way
}

private fun bounds(p: List<Offset>) = Rect(p.minOf { it.x }, p.minOf { it.y }, p.maxOf { it.x }, p.maxOf { it.y })

/** Die Kamera über der Strecke: Mitte in Metern, Pixel je Meter, nach hinten gekippt. */
private class StageCamera(val center: Offset, val scale: Float, val size: Size) {
    private val eye = size.height * 2.6f
    fun project(p: Offset): Offset {
        val x = (p.x - center.x) * scale
        val y = (p.y - center.y) * scale
        val f = eye / (eye - y * TILT_SIN).coerceAtLeast(eye * 0.35f)
        return Offset(size.width / 2 + x * f, size.height * 0.52f + y * TILT_COS * f)
    }
}

private val TILT_COS = cos(34 * PI / 180).toFloat()
private val TILT_SIN = sin(34 * PI / 180).toFloat()

/** Wohin ein Tipp als Nächstes fliegt: ganze Strecke, Zug oder ein Halt. */
private const val WHOLE = -1f
private const val TRAIN = -2f

/**
 * @param stops der eigene Abschnitt, vom Einstieg bis zum Ausstieg.
 * @param position wo der Zug gerade ist, in Halten; null, wenn die Fahrt nicht läuft.
 * @param follow die Kamera beginnt beim Zug und fährt mit.
 * @param title liegt oben links über der Strecke.
 * @param focus ein Halt, den die Liste darunter anfliegen möchte; [onFocused] meldet, dass es losgeht.
 */
@Composable
internal fun RouteStage(
    geoJson: String?,
    stops: List<StageStop>,
    before: List<LatLon>,
    after: List<LatLon>,
    color: Color,
    position: Float?,
    modifier: Modifier = Modifier,
    follow: Boolean = false,
    height: Dp = 340.dp,
    focus: Int? = null,
    onFocused: () -> Unit = {},
    /** Profilbild, wenn man selbst im Zug sitzt; sonst fährt ein Punkt. */
    face: String? = null,
    /** Die Eröffnung abkürzen; [onLanded] meldet ihr Ende. */
    skip: Boolean = false,
    onLanded: () -> Unit = {},
    title: @Composable () -> Unit = {},
) {
    val shape by produceState<RouteShape?>(null, geoJson, stops, before, after) {
        // Kommt die Strecke gleich nach, soll die Bühne nicht erst mit dem Umriss anfangen.
        if (geoJson == null && value == null) delay(900)
        value = withContext(Dispatchers.Default) { routeShape(routePoints(geoJson), stops, before, after) }
    }
    val colors = MaterialTheme.colorScheme
    val ground = colors.background
    val ink = colors.onBackground
    val soft = colors.onSurfaceVariant
    val lineInk = color.legible(ground, ink)
    val type = MaterialTheme.typography
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val last = stops.lastIndex
    // Nah dran (1) oder ganze Strecke (0); an welchem Halt; wie viel der Linie schon gezeichnet ist.
    var opened by rememberSaveable { mutableStateOf(false) }
    val near = remember { Animatable(if (follow || !opened) 1f else 0f) }
    val pos = remember { Animatable(0f) }
    val drawn = remember { Animatable(if (opened) 1f else 0f) }
    var view by rememberSaveable { mutableFloatStateOf(if (follow) TRAIN else WHOLE) }
    val train = remember { Animatable(position ?: 0f) }
    LaunchedEffect(position) { if (position != null) { if (train.value == 0f) train.snapTo(position) else train.animateTo(position, tween(1_000, easing = LinearEasing)) } }
    val live by rememberUpdatedState(position != null)
    // Die Eröffnung: einmal die ganze Strecke entlang, dabei steigt die Kamera auf. Danach steht alles.
    LaunchedEffect(shape != null) {
        if (shape == null) return@LaunchedEffect
        if (opened) { onLanded(); return@LaunchedEffect }
        opened = true
        launch { drawn.animateTo(1f, tween(OPENING_MS, easing = NavMorphEasing)) }
        if (!follow) {
            launch { pos.animateTo(last.toFloat(), tween(OPENING_MS, easing = NavMorphEasing)) }
            near.animateTo(0f, tween(OPENING_MS + 300, easing = NavMorphEasing))
        }
        onLanded()
    }
    LaunchedEffect(skip, shape != null) {
        if (!skip || shape == null || follow) return@LaunchedEffect
        launch { drawn.animateTo(1f, tween(420, easing = NavMorphEasing)) }
        near.animateTo(0f, tween(520, easing = NavMorphEasing))
    }
    val me = rememberFace(face)
    suspend fun fly(to: Float) {
        view = to
        when (to) {
            WHOLE -> near.animateTo(0f, tween(1_100, easing = NavMorphEasing))
            TRAIN -> near.animateTo(1f, tween(1_100, easing = NavMorphEasing))
            else -> {
                if (near.value < 0.05f) pos.snapTo(to)
                scope.launch { near.animateTo(1f, tween(1_100, easing = NavMorphEasing)) }
                pos.animateTo(to, tween((500 + 260 * abs(to - pos.value)).toInt().coerceAtMost(1_800), easing = NavMorphEasing))
                haptics.select()
            }
        }
    }
    LaunchedEffect(focus) { if (focus != null) { onFocused(); scope.launch { fly(focus.toFloat().coerceIn(0f, last.toFloat())) } } }
    val at by remember(last) { derivedStateOf { if (view == TRAIN && live) train.value else pos.value.coerceIn(0f, last.toFloat()) } }

    val measurer = rememberTextMeasurer(96)
    val shadow = Shadow(ground, blurRadius = 14f)
    val big = type.titleLarge.copy(fontWeight = FontWeight.Bold, color = ink, shadow = shadow)
    val small = type.titleSmall.copy(color = ink, shadow = shadow)
    val faint = type.labelMedium.copy(color = soft.copy(alpha = 0.7f))
    val north = stringResource(R.string.stage_north)
    val hint = stringResource(R.string.stage_description, stops.firstOrNull()?.name.orEmpty(), stops.lastOrNull()?.name.orEmpty())

    fun DrawScope.camera(s: RouteShape): StageCamera {
        val b = bounds(s.points)
        val whole = minOf((size.width - 120.dp.toPx()) / b.width.coerceAtLeast(1f), (size.height - 128.dp.toPx()) / (b.height * TILT_COS).coerceAtLeast(1f))
        // Nah: Der Nachbarhalt steht immer etwa gleich weit weg, ob S-Bahn oder ICE.
        fun close(i: Int): Float {
            val gaps = listOfNotNull(if (i > 0) s.stopAt[i] - s.stopAt[i - 1] else null, if (i < s.stopAt.lastIndex) s.stopAt[i + 1] - s.stopAt[i] else null)
            return (165.dp.toPx() / gaps.average().toFloat().coerceAtLeast(150f)).coerceAtLeast(whole)
        }
        val i = at.toInt().coerceIn(0, s.stopAt.lastIndex)
        val f = at - i
        val c = exp(lerp(ln(close(i)), ln(close((i + 1).coerceAtMost(s.stopAt.lastIndex))), f)) * (1f - 0.28f * sin(PI.toFloat() * f))
        val n = near.value
        return StageCamera(androidx.compose.ui.geometry.lerp(b.center, s.at(s.way(at)), n), exp(lerp(ln(whole), ln(c), n)), size)
    }

    Column(modifier) {
        Box(Modifier.fillMaxWidth().height(height).clipToBounds().semantics { contentDescription = hint }) {
            Canvas(
                Modifier.fillMaxSize()
                    .pointerInput(last, follow) {
                        detectTapGestures {
                            haptics.tab()
                            val views = if (follow && live) listOf(TRAIN, WHOLE) else listOf(WHOLE, 0f, last.toFloat())
                            scope.launch { fly(views[(views.indexOf(view) + 1) % views.size]) }
                        }
                    }
                    .pointerInput(last) {
                        val speed = VelocityTracker()
                        fun settle() {
                            val aim = (pos.value - speed.calculateVelocity().x / 200.dp.toPx() * 0.22f).roundToInt().coerceIn(0, last)
                            scope.launch { fly(aim.toFloat()) }
                        }
                        detectHorizontalDragGestures(
                            onDragStart = {
                                speed.resetTracking()
                                val here = at
                                view = 0f
                                scope.launch { pos.snapTo(here); near.animateTo(1f, tween(700, easing = NavMorphEasing)) }
                            },
                            onDragEnd = ::settle, onDragCancel = ::settle,
                        ) { change, dx ->
                            change.consume()
                            speed.addPosition(change.uptimeMillis, change.position)
                            scope.launch { pos.snapTo((pos.value - dx / 200.dp.toPx()).coerceIn(0f, last.toFloat())) }
                        }
                    },
            ) {
                val s = shape ?: return@Canvas
                val cam = camera(s)
                val n = near.value
                fun path(points: List<Offset>) = Path().apply { points.forEachIndexed { k, p -> cam.project(p).let { if (k == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
                val way = s.cum.last() * drawn.value
                val focused = if (n > 0.5f) at.roundToInt() else -1
                val spots = stops.indices.map { cam.project(s.at(s.stopAt[it])) }
                fun radius(i: Int) = if (i == focused || i == 0 || i == last) 8.dp.toPx() else lerp(3.6f, 6f, n).dp.toPx()
                // An den Rändern läuft die Strecke weich aus, statt abgeschnitten zu werden.
                softEdges(28.dp.toPx()) {
                    // Der Rest der Fahrt: blass, denn da war man nicht dabei.
                    listOf(s.before, s.after).forEach { if (it.size > 1) drawPath(path(it), color, alpha = 0.22f, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)) }
                    val shown = if (drawn.value >= 1f) s.points else s.points.filterIndexed { k, _ -> s.cum[k] <= way } + s.at(way)
                    val line = path(shown)
                    drawPath(line, color, alpha = 0.10f, style = Stroke(34.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(line, color, alpha = 0.20f, style = Stroke(19.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(line, color, style = Stroke(8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    if (drawn.value < 1f) drawCircle(Color.White, 7.dp.toPx(), cam.project(s.at(way)))
                    spots.forEachIndexed { i, p ->
                        if (s.stopAt[i] > way + 1f) return@forEachIndexed
                        halt(p, radius(i), ground)
                        if (i == focused) drawCircle(color, radius(i) * 2.1f, p, style = Stroke(2.5f.dp.toPx()))
                    }
                }

                // Halte und Namen. Wichtige zuerst; wofür kein Platz ist, das bleibt namenlos, bis man näher kommt.
                val taken = ArrayList<Rect>()
                // Platz für Maßstab und Nordpfeil.
                taken += Rect(0f, size.height - 40.dp.toPx(), 146.dp.toPx(), size.height)
                // Punkte entlang der Linie: Ein Name soll nicht quer darüber liegen, solange es anders geht.
                val rail = (0..160).map { cam.project(s.at(s.cum.last() * it / 160)) }.filter { it.x in 0f..size.width && it.y in 0f..size.height }
                val order = stops.indices.sortedBy { i -> when (i) { focused -> 0; 0, last -> 1; else -> 2 + abs(i - at.roundToInt()) } }
                spots.forEachIndexed { i, p ->
                    if (s.stopAt[i] > way + 1f) return@forEachIndexed
                    taken += Rect(p, radius(i))
                }
                val inset = 10.dp.toPx()
                for (i in order) {
                    val p = spots[i]
                    if (s.stopAt[i] > way + 1f || p.x < -40f || p.x > size.width + 40f || p.y < 0f || p.y > size.height) continue
                    val style = (if (i == focused || focused < 0 && (i == 0 || i == last)) big else small).let { if (stops[i].cancelled) it.copy(textDecoration = TextDecoration.LineThrough) else it }
                    val text = measurer.measure(stops[i].name, style, overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = androidx.compose.ui.unit.Constraints(maxWidth = (size.width * 0.62f).toInt()))
                    val w = text.size.width.toFloat()
                    val h = text.size.height.toFloat()
                    val gap = (if (i == focused) 26 else 18).dp.toPx()
                    // Läuft die Linie steil, steht der Name daneben, sonst darüber oder darunter.
                    val along = spots[(i + 1).coerceAtMost(last)] - spots[(i - 1).coerceAtLeast(0)]
                    val side = listOf(Offset(p.x + gap, p.y - h / 2), Offset(p.x - gap - w, p.y - h / 2))
                    val stack = listOf(Offset(p.x - w / 2, p.y - gap - h), Offset(p.x - w / 2, p.y + gap))
                    val spot = (if (abs(along.y) > abs(along.x) * 0.7f) side + stack else (if (i % 2 == 0) stack else stack.reversed()) + side)
                        .map { Rect(Offset(if (it in stack) it.x.coerceIn(inset, (size.width - inset - w).coerceAtLeast(inset)) else it.x, it.y), Size(w, h)) }
                        .sortedBy { r -> if (rail.any { r.inflate(3.dp.toPx()).contains(it) }) 1 else 0 }
                        .firstOrNull { r -> r.left >= inset * 0.5f && r.right <= size.width - inset * 0.5f && r.top >= 0f && r.bottom <= size.height && taken.none { it.overlaps(r) } }
                        ?: continue
                    taken += spot
                    drawText(text, topLeft = spot.topLeft)
                }
                if (s.drawnOnly) return@Canvas
                // Große Städte ringsum, leise: Daran sieht man, wo im Land man ist.
                CITIES.forEach { (name, where) ->
                    val p = cam.project(meters(s.origin, where))
                    if (p.x < 0f || p.x > size.width || p.y < 0f || p.y > size.height) return@forEach
                    if (stops.any { it.name.startsWith(name) }) return@forEach
                    val text = measurer.measure(name, faint)
                    val r = Rect(Offset(p.x + 8.dp.toPx(), p.y - text.size.height / 2f), Size(text.size.width.toFloat(), text.size.height.toFloat()))
                    val room = r.inflate(4.dp.toPx())
                    if (r.right > size.width || taken.any { it.overlaps(room) }) return@forEach
                    taken += room
                    drawCircle(soft, 2.5f.dp.toPx(), p, 0.6f)
                    drawText(text, topLeft = r.topLeft)
                }
                // Maßstab und Norden. Der Maßstab gilt für die Bildmitte.
                val km = niceStep(92.dp.toPx() / cam.scale)
                val bar = km * cam.scale
                val base = Offset(18.dp.toPx(), size.height - 14.dp.toPx())
                drawLine(soft, base, base + Offset(bar, 0f), 2.dp.toPx(), StrokeCap.Round)
                val label = measurer.measure(if (km >= 1_000f) "${(km / 1_000f).roundToInt()} km" else "${km.roundToInt()} m", faint.copy(color = soft))
                drawText(label, topLeft = base - Offset(0f, label.size.height + 4.dp.toPx()))
                val up = Offset(base.x + bar + 20.dp.toPx(), size.height - 26.dp.toPx())
                drawPath(Path().apply { moveTo(up.x, up.y - 9.dp.toPx()); lineTo(up.x + 5.dp.toPx(), up.y); lineTo(up.x - 5.dp.toPx(), up.y); close() }, soft)
                val letter = measurer.measure(north, faint.copy(color = soft))
                drawText(letter, topLeft = up + Offset(-letter.size.width / 2f, 2.dp.toPx()))
            }
            // Der Zug auf einer eigenen Ebene: Sein Puls lässt die Strecke in Ruhe.
            if (position != null) {
                val beat by rememberInfiniteTransition(label = "train").animateFloat(0f, 1f, infiniteRepeatable(tween(1_700, easing = LinearEasing), RepeatMode.Restart), label = "beat")
                Canvas(Modifier.fillMaxSize()) {
                    val s = shape ?: return@Canvas
                    if (drawn.value < 1f) return@Canvas
                    val p = camera(s).project(s.at(s.way(train.value)))
                    drawCircle(Color.White, 12.dp.toPx() + 22.dp.toPx() * beat, p, 0.45f * (1f - beat), Stroke(2.5f.dp.toPx()))
                    if (me != null) face(me, p, 14.dp.toPx(), color)
                    else {
                        drawCircle(ground, 13.dp.toPx(), p)
                        drawCircle(Color.White, 11.dp.toPx(), p)
                        drawCircle(color, 7.dp.toPx(), p)
                    }
                }
            }
            title()
        }
        // Darunter der Halt, an dem die Kamera steht, oder die ganze Strecke.
        val shownStop by remember(last) { derivedStateOf { if (near.value > 0.5f && view >= 0f) at.roundToInt() else -1 } }
        AnimatedContent(
            shownStop, Modifier.fillMaxWidth().heightIn(min = 104.dp).padding(horizontal = 20.dp, vertical = 10.dp),
            transitionSpec = { fadeIn(tween(260, delayMillis = 90)) togetherWith fadeOut(tween(140)) }, contentAlignment = Alignment.TopStart, label = "stop",
        ) { i ->
            val stop = stops.getOrNull(i)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (stop == null) {
                    val a = stops.first()
                    val b = stops.last()
                    StageLine(a, type.titleLarge)
                    StageLine(b, type.titleLarge)
                    Text(stringResource(if (follow) R.string.stage_hint_live else R.string.stage_hint), style = type.bodyMedium, color = soft)
                } else {
                    StageLine(stop, type.headlineSmall)
                    val from = stops.getOrNull(i - 1)
                    val s = shape
                    if (from != null) {
                        val minutes = if (stop.time != null && from.time != null) (stop.time - from.time).inWholeMinutes.toInt().takeIf { it > 0 } else null
                        val km = s?.takeIf { !it.drawnOnly }?.let { (it.stopAt[i] - it.stopAt[i - 1]) / 1_000f }
                        val parts = listOfNotNull(
                            km?.let { (if (s.real) "" else stringResource(R.string.stage_about) + " ") + "%.1f km".format(it) },
                            minutes?.let { stringResource(R.string.ride_minutes_short, it.toLong()) },
                            if (km != null && minutes != null && s.real) stringResource(R.string.stage_average, (km / minutes * 60).roundToInt()) else null,
                        )
                        if (parts.isNotEmpty()) Text(parts.joinToString(" · "), style = type.titleMedium, color = lineInk)
                        Text(stringResource(R.string.stage_since, from.name), style = type.bodyMedium, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else Text(stringResource(R.string.stage_boarding), style = type.titleMedium, color = lineInk)
                }
            }
        }
    }
}

/** Name links, rechts Gleis und Zeit, Verspätung rot. */
@Composable
private fun StageLine(stop: StageStop, style: TextStyle) {
    val colors = MaterialTheme.colorScheme
    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stop.name, Modifier.weight(1f), style = style, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textDecoration = if (stop.cancelled) TextDecoration.LineThrough else null,
        )
        stop.platform?.ifBlank { null }?.let {
            Text(stringResource(R.string.live_platform, it), Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleSmall, color = if (stop.moved) colors.error else colors.onSurfaceVariant)
        }
        stop.time?.let {
            Text(clockOf(it) + if (stop.late > 0) " +${stop.late}" else "", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = if (stop.late > 0) colors.error else colors.onSurface)
        }
    }
}

private const val OPENING_MS = 2_400

/** Runde Länge für den Maßstab: 1, 2 oder 5 mal eine Zehnerpotenz, höchstens [meters]. */
internal fun niceStep(meters: Float): Float {
    val p = 10f.pow(kotlin.math.floor(log10(meters.coerceAtLeast(1f))))
    return listOf(5f, 2f, 1f).first { it * p <= meters * 1.0001f } * p
}

/** Städte zur Orientierung, auf etwa einen Kilometer genau. */
private val CITIES = listOf(
    "Berlin" to LatLon(52.52, 13.40), "Hamburg" to LatLon(53.55, 10.00), "München" to LatLon(48.14, 11.58), "Köln" to LatLon(50.94, 6.96),
    "Frankfurt" to LatLon(50.11, 8.68), "Stuttgart" to LatLon(48.78, 9.18), "Düsseldorf" to LatLon(51.23, 6.78), "Leipzig" to LatLon(51.34, 12.37),
    "Dortmund" to LatLon(51.51, 7.47), "Essen" to LatLon(51.46, 7.01), "Bremen" to LatLon(53.08, 8.80), "Dresden" to LatLon(51.05, 13.74),
    "Hannover" to LatLon(52.37, 9.73), "Nürnberg" to LatLon(49.45, 11.08), "Bonn" to LatLon(50.73, 7.10), "Münster" to LatLon(51.96, 7.63),
    "Karlsruhe" to LatLon(49.01, 8.40), "Mannheim" to LatLon(49.49, 8.47), "Augsburg" to LatLon(48.37, 10.90), "Kiel" to LatLon(54.32, 10.14),
    "Aachen" to LatLon(50.78, 6.08), "Magdeburg" to LatLon(52.13, 11.63), "Freiburg" to LatLon(48.00, 7.85), "Erfurt" to LatLon(50.98, 11.03),
    "Rostock" to LatLon(54.09, 12.10), "Kassel" to LatLon(51.31, 9.48), "Mainz" to LatLon(50.00, 8.27), "Saarbrücken" to LatLon(49.24, 7.00),
    "Bielefeld" to LatLon(52.02, 8.53), "Osnabrück" to LatLon(52.28, 8.05), "Würzburg" to LatLon(49.79, 9.95), "Regensburg" to LatLon(49.02, 12.10),
    "Ulm" to LatLon(48.40, 9.99), "Koblenz" to LatLon(50.36, 7.59), "Trier" to LatLon(49.76, 6.64), "Göttingen" to LatLon(51.54, 9.93),
    "Lübeck" to LatLon(53.87, 10.69), "Schwerin" to LatLon(53.63, 11.41), "Cottbus" to LatLon(51.76, 14.33), "Chemnitz" to LatLon(50.83, 12.92),
    "Siegen" to LatLon(50.87, 8.02), "Fulda" to LatLon(50.55, 9.68), "Passau" to LatLon(48.57, 13.46), "Konstanz" to LatLon(47.66, 9.18),
    "Garmisch" to LatLon(47.49, 11.10), "Salzburg" to LatLon(47.80, 13.04), "Basel" to LatLon(47.56, 7.59), "Straßburg" to LatLon(48.57, 7.75),
    "Utrecht" to LatLon(52.09, 5.12), "Flensburg" to LatLon(54.78, 9.44),
)
