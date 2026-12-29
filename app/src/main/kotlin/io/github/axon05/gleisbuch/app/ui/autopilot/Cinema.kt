package io.github.axon05.gleisbuch.app.ui.autopilot

import io.github.axon05.gleisbuch.app.ui.posts.lineLabel
import io.github.axon05.gleisbuch.app.ui.components.rememberFace
import io.github.axon05.gleisbuch.app.ui.components.face
import androidx.compose.ui.layout.layout
import io.github.axon05.gleisbuch.app.ui.components.LocalOverlayHost
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import io.github.axon05.gleisbuch.app.ui.components.rememberLocationNotice
import io.github.axon05.gleisbuch.app.ui.components.railColor
import io.github.axon05.gleisbuch.app.live.unitsAt
import io.github.axon05.gleisbuch.app.live.liveRide
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.Crossfade
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Pending
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.LocationSearching
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.asImageBitmap
import coil3.toBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.axon05.gleisbuch.app.R
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import io.github.axon05.gleisbuch.app.autopilot.CheckInProblem
import io.github.axon05.gleisbuch.app.autopilot.vehicle
import io.github.axon05.gleisbuch.app.autopilot.LatLon
import io.github.axon05.gleisbuch.app.autopilot.NetStop
import io.github.axon05.gleisbuch.app.autopilot.NetLine
import io.github.axon05.gleisbuch.app.autopilot.NetworkPlan
import io.github.axon05.gleisbuch.app.autopilot.Followed
import io.github.axon05.gleisbuch.app.autopilot.JourneyState
import io.github.axon05.gleisbuch.app.autopilot.Leg
import io.github.axon05.gleisbuch.app.autopilot.progressAt
import io.github.axon05.gleisbuch.app.autopilot.RideModel
import io.github.axon05.gleisbuch.app.autopilot.TripStop
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import io.github.axon05.gleisbuch.app.ui.components.rememberStagger
import io.github.axon05.gleisbuch.app.ui.components.staggerIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Duration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.foundation.layout.heightIn

/*
 * Der Autopilot unterwegs, gemacht wie sein Vorspann: Die Karte füllt den Bildschirm, davor steht immer genau eine Szene.
 * Die Szenen und ihre Übergänge folgen dem Drehbuch.
 */

/** Was die Szene der Kamera sagt: wie viel sie unten verdeckt und ob gerade eine Weiche gestellt wird. */
internal class CinemaFrame {
    var panel by mutableStateOf(300.dp)
    var fork by mutableStateOf(false)
}

/** Die Szenen in der Reihenfolge einer Reise. Bei [fork] liegt die Karte flach, und die Antworten sind Gleise. */
internal enum class Scene(val fork: Boolean = false) { Search, Race, WhichTrain(true), Found, Riding, ExitCheck(true), WhichExit(true), Left, Review(true), Missed(true) }

/** So lange stehen die großen Sätze. */
private const val FOUND_MS = 3_200L
private const val LEFT_MS = 4_000L

/** Welche Szene zu welchem Zustand gehört. Große Momente gehen vor, danach zählt, was gerade gefragt ist. */
internal fun sceneOf(s: JourneyState, sinceFound: Long, sinceLeft: Long): Scene = when (s) {
    is JourneyState.Waiting -> if (s.missed != null) Scene.Missed else if (s.prospects.isEmpty()) Scene.Search else Scene.Race
    is JourneyState.WhichTrain -> if (s.quiet) Scene.Race else Scene.WhichTrain
    is JourneyState.OnTrain -> when {
        s.exitCheck?.visible == true -> Scene.ExitCheck
        sinceFound < FOUND_MS -> Scene.Found
        else -> Scene.Riding
    }
    is JourneyState.WhichExit -> Scene.WhichExit
    is JourneyState.Changing -> when {
        sinceLeft < LEFT_MS -> Scene.Left
        s.missed != null -> Scene.Missed
        s.legs.any { it.review.isNotEmpty() } -> Scene.Review
        s.prospects.isEmpty() -> Scene.Search
        else -> Scene.Race
    }
    is JourneyState.Finished -> Scene.Search
}

@Composable
internal fun Cinema(state: JourneyState, viewModel: AutopilotViewModel, cues: StageCues, frame: CinemaFrame, focus: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp, tint: (String, String?) -> Color) {
    val colors = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    val overlay = LocalOverlayHost.current
    val failed by viewModel.checkInFailed.collectAsStateWithLifecycle()
    val problem by viewModel.checkInProblem.collectAsStateWithLifecycle()
    val online = io.github.axon05.gleisbuch.app.ui.components.rememberOnline()
    val doubtful = rememberDoubt(viewModel::now)
    // Uhr des Autopiloten: In der Simulation rast sie, sonst tickt sie normal. Sie blättert auch die großen Momente weiter.
    var now by remember { mutableStateOf(viewModel.now()) }
    LaunchedEffect(Unit) { while (true) { now = viewModel.now(); delay(250) } }
    val scene = now.let { sceneOf(state, cues.sinceFound, cues.sinceLeft) }
    androidx.compose.runtime.SideEffect { frame.fork = scene.fork }
    val leg = (state as? JourneyState.OnTrain)?.leg ?: (state as? JourneyState.WhichExit)?.leg
    val line = leg?.let { tint(it.trip.departure.line, it.trip.departure.product) } ?: colors.primary
    val density = androidx.compose.ui.platform.LocalDensity.current

    Box(Modifier.fillMaxSize()) {
        // Von dir hinunter zur Frage: Die Weiche wächst aus deinem Punkt.
        val stem by animateFloatAsState(if (scene.fork) 1f else 0f, tween(if (scene.fork) 700 else 250, easing = NavMorphEasing), label = "stem")
        val stemColor = when (state) {
            is JourneyState.WhichTrain -> state.options.firstOrNull { it.ruledOut == null }?.let { tint(it.trip.departure.line, it.trip.departure.product) }
            is JourneyState.OnTrain -> colors.primary
            else -> null
        } ?: state.missed?.options?.first()?.let { tint(it.trip.departure.line, it.trip.departure.product) } ?: (state.legs.lastOrNull { it.review.isNotEmpty() } ?: leg)?.let { tint(it.trip.departure.line, it.trip.departure.product) } ?: colors.primary
        // Gefunden: Ein Ring in der Farbe der Linie läuft einmal von dir aus durchs ganze Bild.
        val flash = remember { Animatable(0f) }
        LaunchedEffect(leg?.trip?.departure?.id) { if (leg != null && cues.sinceFound < 1_000) { flash.snapTo(1f); flash.animateTo(0f, tween(1_300)) } }

        // Der Text steht auf Dunkel, das nach oben weich in die Karte ausläuft, wie im Vorspann.
        val veil = 76.dp
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .onSizeChanged { frame.panel = with(density) { it.height.toDp() } }
                .drawBehind { drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to colors.surface.copy(alpha = 0.94f), endY = veil.toPx())) }
                .heightIn(max = height * 0.74f)
                .padding(horizontal = 22.dp)
                .navigationBarsPadding()
                .padding(bottom = overlay.banner + 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedContent(
                targetState = state to scene, contentKey = { it.second },
                transitionSpec = {
                    // Ein Satz geht nach oben weg, der nächste kommt von unten nach, nie beide zugleich lesbar.
                    ((fadeIn(tween(420, delayMillis = 220)) + slideInVertically(tween(640, delayMillis = 160, easing = NavMorphEasing)) { it / 5 }) togetherWith
                        (fadeOut(tween(200)) + slideOutVertically(tween(260)) { -it / 8 })).using(androidx.compose.animation.SizeTransform(clip = false) { _, _ -> tween(600, easing = NavMorphEasing) })
                },
                contentAlignment = Alignment.BottomCenter, modifier = Modifier.weight(1f, fill = false), label = "scene",
            ) { (s, shown) ->
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = if (shown.fork) 24.dp else veil - 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (shown == Scene.Missed) s.missed?.let { Missed(it, tint, onPick = viewModel::pick, onNone = viewModel::otherTrain) } else when (s) {
                        is JourneyState.Waiting -> {
                            if (shown == Scene.Race) Say(stringResource(R.string.say_checking), s.station?.name) else Say(
                                s.station?.let { stringResource(R.string.say_at_station, it.name) } ?: stringResource(R.string.say_waiting),
                                // In der Simulation kommt der Fahrplan vom Handy selbst, da fehlt kein Netz.
                                stringResource(if (online) R.string.say_listening else R.string.say_offline),
                            )
                            if (s.prospects.isNotEmpty()) Race(s.prospects.take(4), tint)
                        }
                        is JourneyState.WhichTrain -> WhichTrain(s, tint, onPick = viewModel::pick, onOther = viewModel::otherTrain)
                        is JourneyState.OnTrain -> when (shown) {
                            Scene.ExitCheck -> {
                                // Beim Ausblenden den letzten Stand weiterzeigen.
                                var check by remember { mutableStateOf(s.exitCheck) }
                                if (s.exitCheck != null) check = s.exitCheck
                                check?.let { ExitChecking(it, tint(s.leg.trip.departure.line, s.leg.trip.departure.product), stringResource(io.github.axon05.gleisbuch.app.autopilot.Vehicle.of(s.leg.trip.departure.product).stillAboard), viewModel::exitAt, viewModel::stillOnBoard) }
                            }
                            Scene.Found -> Say(
                                if (cues.corrected != null) stringResource(R.string.say_corrected, lineLabel(s.leg.trip.departure.line))
                                else stringResource(if (s.recognized) R.string.say_recognized else R.string.say_probably, lineLabel(s.leg.trip.departure.line)), null,
                            )
                            else -> Ride(s, now, line, cues, doubtful, (problem ?: CheckInProblem.Unknown).takeIf { s.leg.statusId == null && failed?.trip?.departure?.id == s.leg.trip.departure.id }, viewModel::retryCheckIn)
                        }
                        is JourneyState.WhichExit -> WhichExit(s, line, onExit = viewModel::exitAt, onAboard = viewModel::stillOnBoard)
                        is JourneyState.Changing -> when (shown) {
                            Scene.Left -> Say(stringResource(R.string.say_left, s.station.name), null)
                            Scene.Review -> Corrections(s.legs, viewModel, fromPlan = true, tint)
                            else -> {
                                Say(stringResource(R.string.say_changing, s.station.name), stringResource(R.string.say_waiting_next))
                                Corrections(s.legs, viewModel, fromPlan = false, tint)
                                if (s.prospects.isNotEmpty()) Race(s.prospects.take(4), tint)
                            }
                        }
                        is JourneyState.Finished -> Unit
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            HoldButton(stringResource(R.string.autopilot_hold_end), viewModel::finish, danger = true, small = true)
            // Der eine Eingriff während der Fahrt, selten gebraucht: leise, aber da.
            if (scene == Scene.Riding && leg != null) TextButton(onClick = { viewModel.wrongTrip(leg.trip.departure.id) }) {
                Text(stringResource(R.string.autopilot_wrong_trip), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            if (flash.value > 0f) {
                val at = Offset(size.width / 2, size.height - focus.toPx())
                drawCircle(line, size.height * (1f - flash.value), at, alpha = 0.7f * flash.value, style = androidx.compose.ui.graphics.drawscope.Stroke(26.dp.toPx() * flash.value))
            }
            if (stem > 0f) {
                val from = Offset(size.width / 2, size.height - focus.toPx() + 22.dp.toPx())
                val to = Offset(size.width / 2, size.height - frame.panel.toPx() + 25.dp.toPx())
                if (to.y > from.y) {
                    val end = from + (to - from) * stem
                    drawLine(colors.surface, from, end, 10.dp.toPx(), StrokeCap.Round)
                    drawLine(stemColor, from, end, 6.dp.toPx(), StrokeCap.Round)
                }
            }
        }
        // Oben: womit und wohin. Das Schild springt beim Finden von deinem Punkt auf der Karte hierher.
        AnimatedVisibility(leg != null, Modifier.align(Alignment.TopCenter), enter = fadeIn(tween(300)), exit = fadeOut(tween(300))) {
            var last by remember { mutableStateOf(leg) }
            if (leg != null) last = leg
            last?.let { Heading(it, tint(it.trip.departure.line, it.trip.departure.product), cues, failed?.trip?.departure?.id == it.trip.departure.id, height - focus) }
        }
        val back = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
        Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            // Nur wegklappen: Der Autopilot fährt im Hintergrund weiter.
            CornerButton(Icons.Filled.KeyboardArrowDown, stringResource(R.string.cinema_minimize)) { haptics.select(); back?.onBackPressedDispatcher?.onBackPressed() }
            HistoryButton(visible = true, corner = true)
        }
    }
}

/** Ein großer Satz, wie im Vorspann, darunter höchstens eine leise Zeile. */
@Composable
private fun Say(title: String, detail: String?) {
    Spoken(title, Modifier.fillMaxWidth(), MaterialTheme.typography.headlineLarge, FontWeight.Bold)
    if (detail != null) Text(detail, Modifier.fillMaxWidth().padding(top = 6.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    Spacer(Modifier.height(18.dp))
}

@Composable
private fun Heading(leg: Leg, line: Color, cues: StageCues, failed: Boolean, you: androidx.compose.ui.unit.Dp) {
    val colors = MaterialTheme.colorScheme
    val time = rememberTime()
    val fly = remember(leg.trip.departure.id) { Animatable(if (cues.sinceFound < 1_200) 0f else 1f) }
    LaunchedEffect(leg.trip.departure.id) { if (fly.value < 1f) { beat(250); fly.animateTo(1f, tween(1_100, easing = NavMorphEasing)) } }
    val d = leg.trip.departure
    val ride = leg.liveRide()
    Column(
        Modifier.fillMaxWidth()
            .drawBehind { drawRect(Brush.verticalGradient(0f to colors.surface.copy(alpha = 0.9f), 0.6f to colors.surface.copy(alpha = 0.6f), 1f to Color.Transparent)) }
            .statusBarsPadding().padding(start = 68.dp, end = 68.dp, top = 14.dp, bottom = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.graphicsLayer {
                val q = 1f - fly.value
                translationY = q * (you - 70.dp).toPx()
                scaleX = 1.35f + 1.1f * sin(fly.value * PI.toFloat())
                scaleY = scaleX
            }.pendingRing(leg.statusId == null, failed && leg.statusId == null, time),
        ) { io.github.axon05.gleisbuch.app.ui.posts.LineBadge(d.line, "#%06X".format(line.toArgb() and 0xFFFFFF), null, ride.category, ride.operator) }
        val exit = leg.exit ?: leg.plannedExit
        Text(
            exit?.name ?: stringResource(R.string.live_towards, leg.trip.last.name), Modifier.padding(top = 10.dp).graphicsLayer { alpha = fly.value },
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Unterwegs: ein Satz, falls es etwas zu sagen gibt, groß die Minuten bis zum nächsten Halt und ein Gleis quer über den
 * Bildschirm, auf dem das Fahrzeug von Halt zu Halt fährt. Wo man aussteigt, weiß der Autopilot nicht, also behauptet er es nicht.
 */
@Composable
private fun Ride(s: JourneyState.OnTrain, now: Instant, line: Color, cues: StageCues, doubtful: Boolean, failed: CheckInProblem?, onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val trip = s.leg.trip
    val view = trip.progressAt(s.progress, now)
    val prev = trip.stops[view.prev]
    val next = trip.stops[view.next]
    // Neuer Abschnitt: vorne anfangen, statt das Gleis rückwärts zu fahren.
    val at by key(view.prev) { animateFloatAsState(view.fraction, tween(900, easing = LinearEasing), label = "train") }
    val exitAt = s.leg.plannedExit?.arrival?.plus(s.progress?.delay ?: Duration.ZERO)
    RideLine(s, cues, doubtful, failed, onRetry)
    val target = exitAt ?: view.arrival
    if (target != null) Row(verticalAlignment = Alignment.CenterVertically) {
        if (s.inTunnel) Text(stringResource(R.string.ride_about_time), Modifier.padding(end = 8.dp), style = MaterialTheme.typography.titleLarge, color = AMBER)
        io.github.axon05.gleisbuch.app.ui.components.FlapText("${io.github.axon05.gleisbuch.app.live.minutesUntil(target, now)}", MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Black, fontSize = 76.sp, lineHeight = 84.sp))
        Text(
            if (exitAt != null) stringResource(R.string.autopilot_until_exit, clock(exitAt)) else stringResource(R.string.ride_until_next, next.name, clock(target)),
            Modifier.weight(1f, fill = false).padding(start = 14.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis,
        )
    } else Text(next.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    val time = rememberTime()
    val me = rememberFace()
    Canvas(Modifier.fillMaxWidth().padding(top = 14.dp).height(30.dp)) {
        val y = size.height / 2
        val w = 6.dp.toPx()
        // Die Linie läuft über beide Ränder hinaus: Davor und danach geht es weiter.
        val bleed = 30.dp.toPx()
        val a = w * 1.6f
        val b = size.width - w * 1.6f
        val x = a + (b - a) * at
        drawLine(line.copy(alpha = 0.35f), Offset(x, y), Offset(size.width + bleed, y), w)
        drawLine(line, Offset(-bleed, y), Offset(x, y), w)
        for (stop in listOf(a, b)) { drawCircle(colors.surface, w * 1.5f, Offset(stop, y)); drawCircle(Color.White, w * 1.15f, Offset(stop, y)) }
        // Im Tunnel ist auch hier kein Punkt, sondern ein Bereich.
        if (s.inTunnel) drawLine(Color.White.copy(alpha = 0.55f), Offset((x - w * 6).coerceAtLeast(a), y), Offset((x + w * 6).coerceAtMost(b), y), w * 1.8f, StrokeCap.Round)
        else {
            for (i in 14 downTo 1) drawCircle(Color.White.copy(alpha = 0.4f * (1f - i / 15f)), w * (1f - 0.04f * i), Offset((x - i * w * 0.9f).coerceAtLeast(a), y))
            drawCircle(line.copy(alpha = 0.4f), w * 2.2f * (1f + 0.15f * sin(time() * 5f)), Offset(x, y))
            if (me != null) face(me, Offset(x, y), w * 1.85f, line)
            else {
                drawCircle(Color.White, w * 1.25f, Offset(x, y))
                drawCircle(line, w * 0.7f, Offset(x, y))
            }
        }
    }
    val late = view.arrival?.let { t -> next.arrivalPlanned?.let { (t - it).inWholeSeconds / 60 } }?.toInt() ?: 0
    Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(prev.name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            next.name + if (late >= 1) "  +$late" else "", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
            color = if (late >= 1) colors.tertiary else colors.onSurface, textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
    // Kurz vor dem Halt sagt er, worauf er gerade achtet.
    AnimatedVisibility(s.progress?.let { it.remainingM <= 500 } == true && !s.inTunnel && exitAt == null) {
        Text(stringResource(R.string.ride_exit_here), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleSmall, color = colors.primary)
    }
}

/** Die Fahrt ist vorbei, aber zwei Linien passen gleich gut: Welche war es? Aufgebaut wie jede andere Frage. */
@Composable
internal fun Missed(m: io.github.axon05.gleisbuch.app.autopilot.MissedRide, tint: (String, String?) -> Color, onPick: (String) -> Unit, onNone: () -> Unit) {
    Fork(
        stringResource(R.string.missed_title), stringResource(R.string.missed_text),
        m.options.map { o ->
            val color = tint(o.trip.departure.line, o.trip.departure.product)
            Track(o.trip.departure.id, color, onPick = { onPick(o.trip.departure.id) }) {
                Box(Modifier.clip(RoundedCornerShape(8.dp)).background(color).padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Text(lineLabel(o.trip.departure.line), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = inkOn(color))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(o.exit.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(R.string.missed_from, o.trip.stops[o.trip.boardIndex].name, clock(o.trip.departure.time)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
    ) { TextButton(onClick = onNone) { Text(stringResource(R.string.missed_none)) } }
}

@Composable
internal fun WhichTrain(s: JourneyState.WhichTrain, tint: (String, String?) -> Color, onPick: (String) -> Unit, onOther: () -> Unit) {
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val alive = s.options.filter { it.ruledOut == null }.take(5)
    val departed = stringResource(R.string.autopilot_departed, s.station.name, clock(s.departedAt))
    if (!s.quiet) {
        // Eine echte Frage: Die Karte liegt flach, die Strecke teilt sich, jede Fahrt ist ein Gleis.
        Fork(
            s.likely?.let { stringResource(R.string.autopilot_likely, lineLabel(it.trip.departure.line)) } ?: stringResource(s.vehicle.which), departed,
            alive.map { o ->
                val color = tint(o.trip.departure.line, o.trip.departure.product)
                Track(o.trip.departure.id, color, o.confidence.toFloat(), onPick = { onPick(o.trip.departure.id) }) {
                    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(color).padding(horizontal = 10.dp, vertical = 4.dp)) {
                        Text(lineLabel(o.trip.departure.line), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = inkOn(color))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(o.trip.last.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(clock(o.trip.departure.time), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("${(o.confidence * 100).toInt().coerceIn(0, 100)} %", style = MaterialTheme.typography.labelLarge)
                }
            },
        ) { TextButton(onClick = onOther) { Text(stringResource(R.string.autopilot_other_train)) } }
        return
    }
    // Wer ausscheidet, klappt sichtbar zu, und der Autopilot sagt es. Höchstens alle 6 Sekunden, sonst plappert er.
    val known = remember { HashSet<String>() }
    var leaving by remember { mutableStateOf(emptySet<String>()) }
    var said by remember { mutableStateOf<String?>(null) }
    val saidAt = remember { longArrayOf(-10_000) }
    val ids = alive.map { it.trip.departure.id }
    LaunchedEffect(ids) {
        val out = s.options.filter { it.ruledOut != null && it.trip.departure.id in known }
        known.clear(); known += ids
        if (out.isEmpty()) return@LaunchedEffect
        val gone = out.map { it.trip.departure.id }.toSet()
        leaving = leaving + gone
        scope.launch { delay(650); leaving = leaving - gone }
        val now = android.os.SystemClock.elapsedRealtime()
        if (ids.isNotEmpty() && now - saidAt[0] > 6_000) {
            saidAt[0] = now
            said = out.first().trip.departure.line
            haptics.select()
            scope.launch { delay(2_600); said = null }
        }
    }
    Spoken(
        // Eine Fahrt bei 99 % oder mehr: Das ist erkannt, nicht "erkennt noch". Sonst sieht es aus, als warte die App
        // auf einen Tipp, während sie in Wahrheit nur noch die paar Meter vom Bahnsteig abwartet.
        alive.firstOrNull { it.confidence >= io.github.axon05.gleisbuch.app.autopilot.Autopilot.RECOGNIZED }?.let { stringResource(R.string.say_recognized, lineLabel(it.trip.departure.line)) }
            ?: said?.let { stringResource(R.string.say_not_this, it) }
            ?: stringResource(R.string.say_detecting),
        Modifier.fillMaxWidth(), MaterialTheme.typography.headlineLarge, FontWeight.Bold,
    )
    Text(departed, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    Spacer(Modifier.height(16.dp))
    Race(alive + s.options.filter { it.trip.departure.id in leaving && it.trip.departure.id !in ids }, tint, leaving - ids.toSet())
}

private val RaceRow = 52.dp
private val RaceGap = 8.dp

/**
 * Das Rennen: Balken, Reihenfolge und ganze Prozente kommen vom Modell und gleiten weich dorthin, wo es sie sieht.
 * Nur die Nachkommastelle zappelt, wie Nerven auf der Zielgeraden; an der Wertung ändert sie nichts. Die
 * Reihenfolge wird nur alle anderthalb Sekunden neu sortiert, sonst flackert ein Kopf-an-Kopf-Rennen.
 * Präziser als jede Verspätungsprognose, zumindest vor dem Komma.
 */
@android.annotation.SuppressLint("RememberInComposition") // [real] merkt sich jede Animation selbst.
@Composable
internal fun Race(options: List<Followed>, tint: (String, String?) -> Color, leaving: Set<String> = emptySet()) {
    val colors = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    // Uhr für das Zittern: läuft mit jedem Bild, solange das Rennen zu sehen ist.
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        lightFrames { t = (it - start) / 1e9f }
    }
    // Echte Anteile, weich animiert: Eine neue Ortung schiebt, sie springt nicht.
    val real = remember { mutableStateMapOf<String, Animatable<Float, *>>() }
    // Trend aus den echten Werten: wohin das Modell mit der letzten Ortung geschoben hat.
    val pushed = remember { mutableStateMapOf<String, Float>() }
    val scope = rememberCoroutineScope()
    val total = options.filter { it.ruledOut != RideModel.MISSED }.sumOf { it.confidence }.takeIf { it > 0 } ?: 1.0
    options.forEach { o ->
        val id = o.trip.departure.id
        val target = (o.confidence / total).toFloat()
        val a = real.getOrPut(id) { Animatable(target) }
        LaunchedEffect(id, target) {
            pushed[id] = target - a.value
            a.animateTo(target, spring(dampingRatio = 0.8f, stiffness = 40f))
        }
    }
    val now = options.associate { it.trip.departure.id to (real[it.trip.departure.id]?.value ?: 0f) }
    // Die Nachkommastelle tickt achtmal pro Sekunde, wie eine Anzeigetafel. Bei 100 % zappelt nichts mehr.
    val tick by remember { androidx.compose.runtime.derivedStateOf { kotlin.math.floor(t * 8) / 8 } }
    // Zehntel: die echte Stelle, plus bis zu zwei Zehntel Zappeln. Die ganze Zahl bleibt, wie das Modell sie sieht.
    fun tenths(id: String): Int {
        val p = now[id] ?: 0f
        val whole = (p * 100).toInt().coerceIn(0, 100)
        if (whole >= 100) return 1000
        val real = ((p * 1000).toInt() - whole * 10).coerceIn(0, 9)
        val phase = (id.hashCode() and 0xffff) / 0xffff.toFloat() * 6.283f
        val noise = 0.5f * sin(tick * 0.9f + phase) + 0.3f * sin(tick * 2.3f + 2 * phase) + 0.2f * sin(tick * 0.37f + 3 * phase)
        return whole * 10 + (real + kotlin.math.round(noise * 2).toInt()).coerceIn(0, 9)
    }

    // Reihenfolge nur alle 1,5 s neu: Überholen ja, Flackern nein.
    val slot by remember { androidx.compose.runtime.derivedStateOf { kotlin.math.floor(t / 1.5f) } }
    val order = remember(slot, options.map { it.trip.departure.id }) {
        options.sortedWith(compareBy<Followed> { it.ruledOut == RideModel.MISSED }.thenByDescending { now[it.trip.departure.id] ?: 0f })
            .map { it.trip.departure.id }
    }
    // Was angezeigt wird, passt immer zur Reihenfolge: Platz 2 zeigt nie mehr als Platz 1.
    val display = HashMap<String, Int>()
    order.fold(Int.MAX_VALUE) { cap, id ->
        val gone = options.firstOrNull { it.trip.departure.id == id }?.ruledOut == RideModel.MISSED
        if (gone) cap else minOf(cap, tenths(id)).also { display[id] = it }
    }
    val leader = order.firstOrNull()
    var lastLeader by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(leader) {
        if (lastLeader != null && leader != null && leader != lastLeader) haptics.tab()
        lastLeader = leader
    }
    val rows by androidx.compose.animation.core.animateDpAsState((RaceRow + RaceGap) * options.count { it.trip.departure.id !in leaving }, tween(600, easing = NavMorphEasing), label = "rows")
    Box(Modifier.fillMaxWidth().height(rows)) {
        options.forEach { o ->
            val id = o.trip.departure.id
            key(id) {
                val rank = order.indexOf(id).coerceAtLeast(0)
                val y by androidx.compose.animation.core.animateDpAsState(
                    (RaceRow + RaceGap) * rank, spring(dampingRatio = 0.72f, stiffness = 180f), label = "rank",
                )
                val share = now[id] ?: 0f
                val shown = display[id] ?: 0
                val trend = pushed[id] ?: 0f
                val gone = o.ruledOut == RideModel.MISSED
                val departing = o.ruledOut == RideModel.DEPARTING
                val own = tint(o.trip.departure.line, o.trip.departure.product)
                // Ausgeschieden: Der Balken klappt zu und gleitet nach rechts hinaus.
                val out by animateFloatAsState(if (id in leaving) 1f else 0f, tween(600, easing = NavMorphEasing), label = "out")
                val lead = rank == 0 && !gone
                val fade by animateFloatAsState(if (gone) 0.45f else 1f, tween(700), label = "gone")
                val bar by animateColorAsState(own.copy(alpha = if (lead) 1f else 0.7f), label = "bar")
                Box(
                    Modifier
                        .offset { androidx.compose.ui.unit.IntOffset(0, y.roundToPx()) }
                        .graphicsLayer { alpha = fade * (1f - out); scaleY = 1f - 0.8f * out; translationX = out * size.width * 0.3f }
                        .fillMaxWidth()
                        .height(RaceRow)
                        // Kein Kasten: ein Gleis je Fahrt, so weit gebaut, wie sie wahrscheinlich ist, vorn das Licht.
                        .drawBehind {
                            val w = 5.dp.toPx()
                            val y0 = size.height - w
                            val head = Offset(w + (size.width - 2 * w) * share.coerceIn(0f, 1f), y0)
                            drawLine(own.copy(alpha = 0.22f), Offset(w, y0), Offset(size.width - w, y0), w, StrokeCap.Round)
                            drawLine(bar, Offset(w, y0), head, w, StrokeCap.Round)
                            drawCircle(own.copy(alpha = 0.35f), w * (1.7f + 0.3f * sin(t * 4f)), head)
                            drawCircle(Color.White, w * 0.95f, head)
                        }
                        .padding(bottom = 9.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.clip(RoundedCornerShape(8.dp)).background(own).padding(horizontal = 10.dp, vertical = 4.dp)) {
                            Text(
                                lineLabel(o.trip.departure.line),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = inkOn(own),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                o.trip.last.name,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    textDecoration = if (gone) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            // Fährt gerade ab: pulsiert, solange der Autopilot prüft, ob man drin sitzt.
                            Text(
                                clock(o.trip.departure.time) + when {
                                    gone -> " · " + stringResource(R.string.autopilot_not_taken)
                                    departing -> " · " + stringResource(R.string.autopilot_departing_check)
                                    else -> ""
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (departing) colors.primary else colors.onSurfaceVariant,
                                modifier = Modifier.graphicsLayer { alpha = if (departing) 0.55f + 0.45f * (0.5f + 0.5f * sin(t * 5f)) else 1f },
                            )
                        }
                        // Pfeil wie an der Börse: wohin die letzte Ortung geschoben hat.
                        Text(
                            when {
                                gone -> " "
                                trend > 0.003f -> "▲"
                                trend < -0.003f -> "▼"
                                else -> " "
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (trend > 0) colors.primary else colors.error,
                            modifier = Modifier.width(16.dp),
                        )
                        Text(
                            if (gone) "–"
                            else if (shown >= 1000) "100 %"
                            else "${shown / 10}${java.text.DecimalFormatSymbols.getInstance().decimalSeparator}${shown % 10} %",
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = if (lead) FontWeight.Bold else FontWeight.Medium,
                            color = if (lead) colors.primary else colors.onSurface,
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(72.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * "Bist du ausgestiegen?" als Weiche: beide Gleise so breit, wie sie wahrscheinlich sind, mit den Gründen dafür. Tippen kürzt ab,
 * muss man aber nicht: Ab 90 % checkt der Autopilot selbst aus.
 */
@Composable
internal fun ExitChecking(check: io.github.axon05.gleisbuch.app.autopilot.ExitCheck, line: Color, aboard: String, onExit: (Long?) -> Unit, onAboard: () -> Unit) {
    val p by animateFloatAsState(check.probability.toFloat(), tween(900, easing = LinearEasing), label = "exit")
    val why = check.reasons.map {
        stringResource(
            when (it) {
                io.github.axon05.gleisbuch.app.autopilot.ExitReason.Walking -> R.string.autopilot_exit_walking
                io.github.axon05.gleisbuch.app.autopilot.ExitReason.Steps -> R.string.autopilot_exit_steps
                io.github.axon05.gleisbuch.app.autopilot.ExitReason.OffRoute -> R.string.autopilot_exit_off_route
                io.github.axon05.gleisbuch.app.autopilot.ExitReason.VehicleLeft -> R.string.autopilot_exit_vehicle_left
            },
        )
    }
    @Composable
    fun androidx.compose.foundation.layout.RowScope.Chance(text: String, share: Float) {
        Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Text("${Math.round(share * 100).coerceIn(1, 99)} %", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
    Fork(
        stringResource(R.string.say_checking_exit), why.joinToString(" · ").ifEmpty { stringResource(R.string.autopilot_exit_standing) },
        listOf(
            Track("off", MaterialTheme.colorScheme.primary, p, { onExit(check.stop.stationId) }) { Chance(stringResource(R.string.autopilot_got_off_at, check.stop.name), p) },
            Track("on", line, 1f - p, onAboard) { Chance(aboard, 1f - p) },
        ),
    )
}

@Composable
internal fun WhichExit(s: JourneyState.WhichExit, line: Color, onExit: (Long?) -> Unit, onAboard: () -> Unit) {
    val palette = trackColors(line)
    Fork(
        s.likely?.let { stringResource(R.string.autopilot_exit_question, it.name) } ?: stringResource(R.string.autopilot_which_exit), null,
        s.options.take(4).mapIndexed { i, stop ->
            Track(stop.stationId, palette[i % palette.size], onPick = { onExit(stop.stationId) }) {
                Text(stop.name, style = if (i == 0) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall, fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Medium, modifier = Modifier.weight(1f))
                stop.arrival?.let { Text(clock(it), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        },
    ) { TextButton(onClick = onAboard) { Text(stringResource(s.vehicle.stillAboard)) } }
}
