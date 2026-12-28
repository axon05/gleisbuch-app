package io.github.axon05.gleisbuch.app.ui.checkin

import io.github.axon05.gleisbuch.app.ui.posts.lineLabel
import io.github.axon05.gleisbuch.app.ui.components.rememberFace
import io.github.axon05.gleisbuch.app.ui.components.face
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.currentCoroutineContext
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.ui.draw.clipToBounds
import io.github.axon05.gleisbuch.app.ui.autopilot.CornerButton
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.ui.autopilot.Fork
import io.github.axon05.gleisbuch.app.ui.autopilot.GUTTER
import io.github.axon05.gleisbuch.app.ui.autopilot.Track
import io.github.axon05.gleisbuch.app.ui.autopilot.beat
import io.github.axon05.gleisbuch.app.ui.autopilot.halt
import io.github.axon05.gleisbuch.app.ui.autopilot.lineColor
import io.github.axon05.gleisbuch.app.ui.autopilot.rememberMovingTime
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.rememberFilmCamera
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import io.github.axon05.gleisbuch.app.ui.posts.Avatar
import io.github.axon05.gleisbuch.app.ui.posts.LineBadge
import io.github.axon05.gleisbuch.app.ui.posts.clockOf
import io.github.axon05.gleisbuch.app.ui.posts.parseTime
import io.github.axon05.gleisbuch.shared.TrwlCheckinResult
import io.github.axon05.gleisbuch.shared.TrwlDeparture
import io.github.axon05.gleisbuch.shared.TrwlStopover
import io.github.axon05.gleisbuch.shared.toSummary
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/*
 * Einchecken von Hand, gemacht wie der Autopilot: Am Bahnhof zweigen die Abfahrten als Gleise ab, die gewählte Linie fährt
 * man bis zum Ausstieg selbst entlang, und am Ende läuft die Fahrt noch einmal als Film durch.
 */

/** Neigung der Strecke, wie die Karte im Autopiloten, nur flacher: Hier wird gelesen. */
private const val TILT = 16f
private val ROW = 92.dp
private val RoundCap = androidx.compose.ui.graphics.StrokeCap.Round
private val TRACK_X = 44.dp
/** So lange fährt das Licht über das gewählte Gleis, bevor es weitergeht. */
private const val PICK_MS = 430L

/** Der Bahnhof als Halt an der Linie der Seite, von dem die nächsten Abfahrten abzweigen. */
@Composable
internal fun StationFork(station: String, meters: Int, departures: List<TrwlDeparture>, now: kotlin.time.Instant, onDeparture: (TrwlDeparture) -> Unit, footer: @Composable () -> Unit) {
    var picked by remember { mutableStateOf<Any?>(null) }
    val scope = rememberCoroutineScope()
    val tracks = departures.map { d ->
        val key = d.tripId + d.plannedWhen
        Track(key, lineColor(d.line.name), onPick = {
            if (picked == null) {
                picked = key
                scope.launch { beat(PICK_MS); onDeparture(d); delay(700); picked = null }
            }
        }) { DepartureTrack(d, now) }
    }
    // Die Gleise liegen genau auf der Linie der Seite, darum ragt die Gabel nach links über den Text hinaus.
    Box(
        Modifier.fillMaxWidth().layout { m, c ->
            val left = GUTTER.roundToPx()
            val p = m.measure(Constraints.fixedWidth(c.maxWidth + left))
            layout(c.maxWidth, p.height) { p.place(-left, -3.dp.roundToPx()) }
        },
    ) {
        Fork(station, stringResource(R.string.checkin_you_are_at) + " · " + stringResource(R.string.checkin_meters, meters), tracks, fromPlan = false, big = true, picked = picked, footer = footer)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.DepartureTrack(d: TrwlDeparture, now: kotlin.time.Instant) {
    val planned = parseTime(d.plannedWhen)
    val left = (parseTime(d.`when`) ?: planned)?.let { (it - now).inWholeSeconds }
    val late = delayMinutes(d.plannedWhen, d.`when`) ?: 0
    val platform = d.platform?.ifBlank { null } ?: d.plannedPlatform?.ifBlank { null }
    val moved = !d.platform.isNullOrBlank() && !d.plannedPlatform.isNullOrBlank() && d.platform != d.plannedPlatform
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LineBadge(d.line.name, d.line.color, d.line.textColor, d.line.product, d.operator?.name)
            Text(planned?.let { clockOf(it) }.orEmpty() + if (late != 0) " ${if (late > 0) "+" else ""}$late" else "", style = MaterialTheme.typography.labelLarge, color = if (late >= 5) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(d.direction.orEmpty(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Column(horizontalAlignment = Alignment.End) {
        if (left != null && left in -60..3599) Text(if (left < 60) stringResource(R.string.checkin_leaving) else stringResource(R.string.checkin_in_minutes, left / 60), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (platform != null) Text(stringResource(R.string.checkin_platform, platform), style = MaterialTheme.typography.labelLarge, color = if (moved) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Ausstieg wählen: Scrollen heißt fahren. Der Zug steht fest im Bild, die Strecke zieht unter ihm durch, und der Halt, an
 * dem er steht, ist groß. [zoomed]: Der Ausstieg steht fest, die Kamera geht nah heran.
 */
@Composable
internal fun RideAlong(line: String, destination: String?, boarding: TrwlStopover, exits: List<TrwlStopover>, color: Color, zoomed: Boolean, onBack: () -> Unit, onPick: (TrwlStopover) -> Unit) {
    @Suppress("NAME_SHADOWING") val line = lineLabel(line)
    val colors = MaterialTheme.colorScheme
    val ground = colors.background
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val stops = remember(boarding, exits) { listOf(boarding) + exits }
    val list = rememberLazyListState()
    val camera = rememberFilmCamera(list)
    val time = rememberMovingTime()
    var started by rememberSaveable { mutableStateOf(false) }
    val intro = remember { Animatable(if (started) 1f else 0f) }
    val flash = remember { Animatable(1f) }
    // Gewählt: Der Ring in Linienfarbe schießt auf, die Kamera fährt heran, dann erst kommt das Formular.
    val choose: (Int) -> Unit = { i ->
        if (flash.value == 1f) scope.launch {
            list.animateScrollToItem(i)
            haptics.confirm()
            flash.snapTo(0f)
            launch { flash.animateTo(1f, tween(800, easing = NavMorphEasing)) }
            beat(420)
            onPick(stops[i])
        }
    }
    val zoom by animateFloatAsState(if (zoomed || flash.value < 1f) 1.35f else 1f, tween(700, easing = NavMorphEasing), label = "zoom")
    val here by remember(stops) { derivedStateOf { list.firstVisibleItemIndex + list.firstVisibleItemScrollOffset / (list.layoutInfo.visibleItemsInfo.firstOrNull()?.size?.toFloat() ?: 1f) } }
    val current by remember(stops) { derivedStateOf { here.roundToInt().coerceIn(0, stops.lastIndex) } }
    LaunchedEffect(Unit) {
        if (started) return@LaunchedEffect
        launch { intro.animateTo(1f, tween(1_100, easing = NavMorphEasing)) }
        // Der Zug fährt an, gleich bis zum ersten möglichen Ausstieg.
        beat(750)
        started = true
        if (list.firstVisibleItemIndex == 0 && !list.isScrollInProgress) list.animateScrollToItem(1)
    }
    LaunchedEffect(list) { snapshotFlow { current }.distinctUntilChanged().drop(1).collect { haptics.tab() } }
    val me = rememberFace()
    BoxWithConstraints(Modifier.fillMaxSize().background(ground).clipToBounds()) {
        val focus = maxHeight * 0.4f
        LazyColumn(
            state = list,
            flingBehavior = rememberSnapFlingBehavior(list, SnapPosition.Start),
            contentPadding = PaddingValues(top = focus - ROW / 2, bottom = maxHeight - focus - ROW / 2),
            modifier = Modifier.fillMaxSize()
                .graphicsLayer {
                    // Beim Hereinkommen fällt die Kamera aus der Höhe auf die Strecke.
                    val z = zoom * (0.55f + 0.45f * intro.value)
                    scaleX = z
                    scaleY = z
                    rotationX = TILT + 26f * (1f - intro.value)
                    transformOrigin = TransformOrigin(0.3f, focus.toPx() / size.height)
                    cameraDistance = 9f * density
                    clip = false
                }
                .drawBehind { track(here, stops.size, focus.toPx(), color, ground, camera.speed, time(), minOf(intro.value, flash.value), me) },
        ) {
            itemsIndexed(stops, key = { i, s -> "$i-${s.id}-${s.station.id}" }) { i, stop ->
                Row(
                    Modifier.fillMaxWidth().height(ROW)
                        .clickable(enabled = i > 0, role = Role.Button, interactionSource = remember { MutableInteractionSource() }, indication = null) { choose(i) }
                        .padding(start = 84.dp, end = 20.dp)
                        .graphicsLayer {
                            val near = exp(-(i - here).let { it * it } * 1.6f)
                            scaleX = 0.74f + 0.26f * near
                            scaleY = scaleX
                            alpha = (0.78f + 0.22f * near) * intro.value
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) { StopText(stop, boarding = i == 0) }
            }
        }
        // Oben und unten verliert sich die Strecke im Dunkeln; unter Uhrzeit und Überschrift ist nichts mehr von ihr zu sehen.
        Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(0.78f to ground, 1f to Color.Transparent)).statusBarsPadding().padding(bottom = 44.dp)) {
            FilmHeader(line, color, destination?.let { "→ $it" }.orEmpty(), null, onBack)
            Text(
                stringResource(R.string.checkin_where_off), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp).padding(top = 14.dp),
            )
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(0f to Color.Transparent, 0.4f to ground))
                .padding(horizontal = 20.dp).padding(top = 90.dp, bottom = 20.dp).navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val stop = stops[current.coerceAtLeast(1).coerceAtMost(stops.lastIndex)]
            val dep = parseTime(boarding.departureReal ?: boarding.departurePlanned)
            val arr = parseTime(stop.arrivalReal ?: stop.arrivalPlanned ?: stop.departurePlanned)
            if (dep != null && arr != null) Text(stringResource(R.string.checkin_ride_time, (arr - dep).inWholeMinutes.toInt()), style = MaterialTheme.typography.titleMedium, color = colors.onBackground)
            Button(
                onClick = { choose(current.coerceAtLeast(1).coerceAtMost(stops.lastIndex)) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(60.dp),
                colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = if (color.luminance() > 0.35f) Color.Black else Color.White),
            ) { Text(stringResource(R.string.checkin_exit_here), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
private fun StopText(stop: TrwlStopover, boarding: Boolean) {
    val planned = if (boarding) stop.departurePlanned else stop.arrivalPlanned ?: stop.departurePlanned
    val late = delayMinutes(planned, if (boarding) stop.departureReal else stop.arrivalReal ?: stop.departureReal) ?: 0
    val platform = (if (boarding) stop.departurePlatformReal ?: stop.departurePlatformPlanned else stop.arrivalPlatformReal ?: stop.arrivalPlatformPlanned) ?: stop.platform
    val details = listOfNotNull(
        if (boarding) stringResource(R.string.checkin_boarding) else null,
        parseTime(planned)?.let { clockOf(it) + if (late != 0) " ${if (late > 0) "+" else ""}$late" else "" },
        platform?.ifBlank { null }?.let { stringResource(R.string.checkin_platform, it) },
    )
    Column {
        Text(stop.station.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(details.joinToString(" · "), style = MaterialTheme.typography.titleMedium, color = if (late >= 5) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Die Strecke: gefahren hell mit Schein, was noch kommt gedämpft; runde Halte, und im Bild steht der Zug. */
private fun DrawScope.track(here: Float, count: Int, focus: Float, color: Color, ground: Color, speed: Float, t: Float, intro: Float, me: androidx.compose.ui.graphics.ImageBitmap?) {
    val x = TRACK_X.toPx()
    val row = ROW.toPx()
    val w = 13.dp.toPx()
    fun y(i: Float) = focus + (i - here) * row
    val end = minOf(y(count - 1f), size.height * 1.6f)
    drawLine(color.copy(alpha = 0.14f), Offset(x, -size.height), Offset(x, focus), w * 3.4f, RoundCap)
    drawLine(color.copy(alpha = 0.35f), Offset(x, focus), Offset(x, end), w, RoundCap)
    drawLine(color, Offset(x, -size.height), Offset(x, focus), w, RoundCap)
    val at = Offset(x, focus)
    // Schweif und Schein des Zugs.
    val tail = 260.dp.toPx() * abs(speed)
    if (tail > 1f) drawLine(Brush.verticalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.8f)), focus - tail, focus), Offset(x, focus - tail), at, w * 0.6f)
    for (i in 0 until count) {
        val sy = y(i.toFloat())
        if (sy < -row || sy > size.height * 1.6f) continue
        val near = exp(-(i - here).let { it * it } * 5f)
        halt(Offset(x, sy), (8.dp.toPx() + 5.dp.toPx() * near), ground)
    }
    for (k in 0..1) {
        val p = (t * 0.45f + k * 0.5f) % 1f
        drawCircle(color.copy(alpha = 0.55f * (1f - p)), 14.dp.toPx() + 34.dp.toPx() * p, at, style = Stroke(2.5.dp.toPx()))
    }
    // Du sitzt im Zug: dein Bild, sonst ein Punkt.
    if (me != null) face(me, at, 15.dp.toPx(), color) else drawCircle(color, 6.dp.toPx(), at)
    // Die gewählte Linie öffnet das Bild, derselbe Ring wie bei „Gefunden“ im Autopiloten.
    if (intro < 1f) drawCircle(color.copy(alpha = 0.8f * (1f - intro)), size.width * 1.3f * intro, at, style = Stroke(26.dp.toPx() * (1f - intro) + 1f))
}

/** Kopf jeder Szene: zurück, die Linie, wohin. */
@Composable
internal fun FilmHeader(line: String, color: Color, title: String, detail: String?, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    @Suppress("NAME_SHADOWING") val line = lineLabel(line)
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CornerButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onClick = onBack)
        Text(
            line, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = if (color.luminance() > 0.35f) Color.Black else Color.White, maxLines = 1,
            modifier = Modifier.background(color, CircleShape).padding(horizontal = 12.dp, vertical = 5.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        actions()
    }
}

/** So lange steht eine Zwischenszene mindestens; danach endet sie, sobald Träwelling geantwortet hat. */
internal const val RUSH_MS = 1_900L

/**
 * Die Zwischenszene: Kamerafahrt dicht über der Linie, Halte und kreuzende Gleise rasen vorbei, dazu groß [title] und [detail].
 * Sie ersetzt den Ladekreis, beim Laden der Fahrt wie beim Einchecken.
 */
@Composable
internal fun LineRush(color: Color, title: String, detail: String?) {
    @Suppress("NAME_SHADOWING") val title = if (title.isBlank()) title else lineLabel(title)
    val colors = MaterialTheme.colorScheme
    val ground = colors.background
    val haptics = rememberHaptics()
    val start = remember { Animatable(0f) }
    var way by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        haptics.swoosh()
        launch { start.animateTo(1f, tween(900, easing = NavMorphEasing)) }
        if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        var last = withFrameNanos { it }
        // Aus dem Stand auf volle Fahrt.
        while (true) withFrameNanos { now -> way += ((now - last) / 1e9f).coerceAtMost(0.1f) * 7.5f * start.value; last = now }
    }
    val cross = remember { planColors(color) }
    Box(Modifier.fillMaxSize().background(ground).clickable(remember { MutableInteractionSource() }, indication = null) {}) {
        Canvas(
            Modifier.fillMaxSize().graphicsLayer {
                rotationX = 20f + 32f * start.value
                val z = 1.5f - 0.2f * start.value
                scaleX = z
                scaleY = z
                transformOrigin = TransformOrigin(0.5f, 0.8f)
                cameraDistance = 7f * density
            },
        ) {
            val x = size.width / 2
            val gap = 190.dp.toPx()
            val w = 20.dp.toPx()
            val far = -size.height * 0.6f
            val near = size.height * 1.3f
            val train = Offset(x, size.height * 0.8f)
            val shift = (way % 1f) * gap
            val passed = way.toInt()
            val rows = ((near - far) / gap).toInt() + 1
            // Kreuzende Gleise, jedes zweite Feld eins, abwechselnd schräg.
            for (i in -1..rows) {
                val n = passed - i
                if (n % 2 != 0) continue
                val y = far + i * gap + shift + gap / 2
                val lean = if (n % 4 == 0) gap * 0.8f else -gap * 0.8f
                drawLine(cross[Math.floorMod(n / 2, cross.size)].copy(alpha = 0.55f), Offset(x - size.width * 1.4f, y - lean), Offset(x + size.width * 1.4f, y + lean), w * 0.55f)
            }
            drawLine(color.copy(alpha = 0.16f), Offset(x, far), Offset(x, near), w * 3.6f)
            drawLine(ground, Offset(x, far), Offset(x, near), w * 1.5f)
            drawLine(color, Offset(x, far), Offset(x, near), w)
            for (i in -1..rows) halt(Offset(x, far + i * gap + shift), 13.dp.toPx(), ground)
            // Der Zug: ein Licht mit langem Schweif.
            drawLine(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.9f * start.value), Color.Transparent), train.y, near), train, Offset(x, near), w * 0.6f)
            drawCircle(Color.White.copy(alpha = 0.22f), 44.dp.toPx(), train)
            drawCircle(Color.White, 15.dp.toPx(), train)
        }
        Box(Modifier.fillMaxWidth().height(330.dp).background(Brush.verticalGradient(0.55f to ground, 1f to Color.Transparent)))
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 40.dp).graphicsLayer { alpha = start.value; val z = 1.25f - 0.25f * start.value; scaleX = z; scaleY = z; transformOrigin = TransformOrigin(0f, 0f) }) {
            Text(title, style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Black, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            AnimatedContent(detail, transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(150)) }, label = "detail") {
                Text(it.orEmpty(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = colors.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Farben der kreuzenden Gleise: kräftig und nicht die eigene. */
private fun planColors(own: Color) = listOf("A1", "B2", "C3", "D4", "E5", "F6").map(::lineColor).distinct().filter { it != own }

/** Eingecheckt: Die Fahrt läuft einmal vom Einstieg zum Ausstieg durch, dann zählen die Punkte hoch. */
@Composable
internal fun CheckinFinale(result: TrwlCheckinResult, color: Color, from: String, to: String, eventFailed: Boolean, tagsFailed: Boolean, onDone: () -> Unit, onOpenRide: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val ground = colors.background
    val haptics = rememberHaptics()
    val points = result.points?.points ?: result.status.checkin.points
    var played by rememberSaveable(result.status.id) { mutableStateOf(false) }
    val ride = remember { Animatable(if (played) 1f else 0f) }
    val shown = remember { Animatable(if (played) 1f else 0f) }
    val counted = remember { Animatable(if (played) points.toFloat() else 0f) }
    val time = rememberMovingTime()
    BackHandler(onBack = onDone)
    LaunchedEffect(result.status.id) {
        if (played) return@LaunchedEffect
        haptics.swoosh()
        ride.animateTo(1f, tween(1_900, easing = NavMorphEasing))
        haptics.confirm()
        played = true
        launch { shown.animateTo(1f, tween(900, easing = LinearEasing)) }
        counted.animateTo(points.toFloat(), tween(900, delayMillis = 200, easing = NavMorphEasing))
    }
    fun Modifier.rise(i: Int) = graphicsLayer { val p = NavMorphEasing.transform(((shown.value - i * 0.14f) / 0.44f).coerceIn(0f, 1f)); alpha = p; translationY = (1f - p) * 26.dp.toPx() }
    CompositionLocalProvider(LocalContentColor provides colors.onBackground) {
        BoxWithConstraints(Modifier.fillMaxSize().background(ground).clickable(remember { MutableInteractionSource() }, indication = null) {}) {
            val top = maxHeight * 0.17f
            val bottom = maxHeight * 0.36f
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    // Nah am Zug los, unterwegs heraus, am Ziel wieder etwas heran.
                    val p = ride.value
                    val z = 1f + 0.9f * (1f - p) * (1f - p) + 0.06f * p
                    scaleX = z
                    scaleY = z
                    rotationX = 22f
                    transformOrigin = TransformOrigin(0.2f, (bottom + (top - bottom) * p).toPx() / size.height)
                    cameraDistance = 9f * density
                },
            ) {
                val me = rememberFace()
                Canvas(Modifier.fillMaxSize()) {
                    val x = 60.dp.toPx()
                    val w = 13.dp.toPx()
                    val a = Offset(x, bottom.toPx())
                    val b = Offset(x, top.toPx())
                    val at = a + (b - a) * ride.value
                    drawLine(Brush.verticalGradient(listOf(color, Color.Transparent), a.y, a.y + 52.dp.toPx()), a, Offset(x, a.y + 52.dp.toPx()), w)
                    drawLine(color.copy(alpha = 0.3f), a, b, w, RoundCap)
                    drawLine(color.copy(alpha = 0.16f), a, at, w * 3.4f, RoundCap)
                    drawLine(color, a, at, w, RoundCap)
                    halt(a, 10.dp.toPx(), ground)
                    halt(b, 13.dp.toPx(), ground)
                    if (ride.value < 1f && me == null) { drawCircle(Color.White.copy(alpha = 0.25f), 22.dp.toPx(), at); drawCircle(Color.White, 8.dp.toPx(), at) }
                    if (me != null) face(me, at, 16.dp.toPx(), color)
                    if (ride.value >= 1f) {
                        val s = shown.value
                        if (s < 1f) drawCircle(color.copy(alpha = 0.8f * (1f - s)), size.width * 1.2f * s, b, style = Stroke(24.dp.toPx() * (1f - s) + 1f))
                        val p = (time() * 0.45f) % 1f
                        drawCircle(color.copy(alpha = 0.5f * (1f - p)), 14.dp.toPx() + 32.dp.toPx() * p, b, style = Stroke(2.5.dp.toPx()))
                    }
                }
                Text(to, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.offset(y = top - 20.dp).padding(start = 96.dp, end = 20.dp).graphicsLayer { alpha = 0.35f + 0.65f * ride.value })
                Text(from, style = MaterialTheme.typography.titleLarge, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.offset(y = bottom - 15.dp).padding(start = 96.dp, end = 20.dp))
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(maxHeight * 0.53f).navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.checkin_done_title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.rise(0))
                    Text(pluralStringResource(R.plurals.checkin_points, counted.value.roundToInt(), counted.value.roundToInt()), style = MaterialTheme.typography.displayMedium, color = color, fontWeight = FontWeight.Black, modifier = Modifier.rise(1))
                    result.points?.calculation?.reason?.let { reason ->
                        val text = when (reason) {
                            0 -> R.string.checkin_reason_0
                            1 -> R.string.checkin_reason_1
                            2 -> R.string.checkin_reason_2
                            3 -> R.string.checkin_reason_3
                            4 -> R.string.checkin_reason_4
                            else -> R.string.checkin_reason_5
                        }
                        Text(stringResource(text), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, modifier = Modifier.rise(2))
                    }
                    if (eventFailed) Text(stringResource(R.string.event_save_failed), color = colors.error, style = MaterialTheme.typography.bodyMedium)
                    if (tagsFailed) Text(stringResource(R.string.tags_save_failed), color = colors.error, style = MaterialTheme.typography.bodyMedium)
                    if (result.alsoOnThisConnection.isNotEmpty()) Column(Modifier.rise(3).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.checkin_also_here), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        result.alsoOnThisConnection.take(10).forEach { other ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Avatar(other.user.toSummary(), size = 36)
                                Text(other.user.displayName, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.rise(4)) {
                    OutlinedButton(onClick = onOpenRide, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f).height(56.dp)) { Text(stringResource(R.string.checkin_open_ride)) }
                    Button(
                        onClick = onDone, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f).height(56.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = if (color.luminance() > 0.35f) Color.Black else Color.White),
                    ) { Text(stringResource(R.string.checkin_finish)) }
                }
            }
        }
    }
}
