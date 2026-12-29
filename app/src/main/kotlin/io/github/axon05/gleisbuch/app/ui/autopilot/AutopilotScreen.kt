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
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.MyLocation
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

/** Was der Kern gerade ausdrückt. Jede Stimmung hat ihre eigene Form, Farbe und ihren eigenen Puls. */
private enum class Mood { Idle, Listening, Asking, Riding, Done }

private fun moodOf(state: JourneyState?, last: JourneyState.Finished?): Mood = when (state) {
    null -> if (last != null) Mood.Done else Mood.Idle
    is JourneyState.Waiting, is JourneyState.Changing -> if (state.missed != null) Mood.Asking else Mood.Listening
    // Das Modell sammelt noch: kein Fragen, sondern Hinhören.
    is JourneyState.WhichTrain -> if (state.quiet) Mood.Listening else Mood.Asking
    is JourneyState.WhichExit -> Mood.Asking
    is JourneyState.OnTrain -> Mood.Riding
    is JourneyState.Finished -> Mood.Done
}

/**
 * Der Autopilot als Tab. In der Mitte ein Ausschnitt aus einem Liniennetzplan: Beim Lauschen leuchten die Linien
 * der Reihe nach auf, bei einer Frage bleiben die Kandidaten hell, während der Fahrt fährt dein Punkt eine Linie entlang.
 * Darunter steht immer nur das, was gerade zählt. Gestartet und beendet wird mit Gedrückthalten: Ein Autopilot
 * ist nichts, was man aus Versehen einschaltet (anders als die Klimaanlage im ICE, die schaltet sich selbst ab).
 */
@Composable
fun AutopilotScreen(viewModel: AutopilotViewModel = hiltViewModel(), setup: io.github.axon05.gleisbuch.app.ui.settings.SettingsViewModel = hiltViewModel()) {
    // Die Seite bringt ihr eigenes Netz mit.
    io.github.axon05.gleisbuch.app.ui.theme.QuietBackdrop()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val last by viewModel.lastJourney.collectAsStateWithLifecycle()
    val plan by viewModel.plan.collectAsStateWithLifecycle()
    val mood = moodOf(state, last)
    val cues = remember { StageCues() }
    cues.see(state)
    val haptics = rememberHaptics()
    var denied by remember { mutableStateOf(false) }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val location = result[Manifest.permission.ACCESS_FINE_LOCATION] == true || result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        denied = !location
        if (location) viewModel.chat { it.copy(launching = true) }
    }
    val start = rememberLocationNotice(io.github.axon05.gleisbuch.app.data.LocationPurpose.Autopilot) {
        val wanted = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissions.launch(wanted.toTypedArray())
    }
    // Neue Stimmung: kurzes Klopfen in der Hand, damit man es auch merkt, ohne hinzusehen.
    LaunchedEffect(mood) {
        when {
            mood == Mood.Asking -> haptics.threshold()
            mood == Mood.Riding && cues.sinceFound < 1_000 -> haptics.confirm()
            // Das Fazit klopft selbst an.
            mood != Mood.Idle && mood != Mood.Done -> haptics.select()
        }
    }
    val station = (state as? JourneyState.Waiting)?.station?.id
    LaunchedEffect(station) { if (station != null && cues.sinceStation < 1_000) haptics.threshold() }

    val chat by viewModel.chat.collectAsStateWithLifecycle()
    val points by viewModel.points.collectAsStateWithLifecycle()
    var leaving by remember { mutableStateOf<Leaving?>(null) }
    val overlay = LocalOverlayHost.current
    val pageScroll = rememberScrollState()
    // Das Fazit beginnt oben, dort wächst die Linie aus dem Plan.
    LaunchedEffect(mood) { if (mood == Mood.Done) pageScroll.animateScrollTo(0, tween(500, easing = NavMorphEasing)) }
    androidx.activity.compose.BackHandler(enabled = chat.open && !chat.launching) { viewModel.chatBack() }
    // Unterwegs gehört dem Autopiloten der ganze Bildschirm: Die Karte wächst aus der Seite, die Navigation weicht.
    val active = state != null && mood != Mood.Done && mood != Mood.Idle && !chat.open
    val scene = remember { CinemaFrame() }
    androidx.compose.runtime.DisposableEffect(active || mood == Mood.Done || chat.open) {
        overlay.cinema = active || mood == Mood.Done || chat.open
        onDispose { overlay.cinema = false }
    }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        val bar = androidx.compose.foundation.layout.WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        // Du stehst immer in dem Teil, den der Text unten frei lässt; bei einer Frage weiter oben, damit die Weiche Platz hat.
        val focus by androidx.compose.animation.core.animateDpAsState(
            when {
                active -> (height - TITLE - scene.panel).coerceAtLeast(120.dp).let { free -> height - TITLE - free * (if (scene.fork) 0.5f else 0.66f) }
                mood == Mood.Done -> height * (1f - FINALE_DOT)
                else -> height - bar - 12.dp - IDLE_PLAN / 2
            },
            tween(1_100, easing = NavMorphEasing), label = "focus",
        )
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
        val screen = maxWidth
        val position by viewModel.position.collectAsStateWithLifecycle()
        // Nur eine frische Ortung zählt: Im Tunnel übernimmt der Fahrplan, wo der Zug jetzt sein müsste.
        val here: () -> io.github.axon05.gleisbuch.app.autopilot.LatLon? = {
            position?.takeIf { (viewModel.now() - it.time).absoluteValue < 90.seconds }?.at
        }
        val avatar by viewModel.avatar.collectAsStateWithLifecycle()
        // Eine Karte für alles, immer über den ganzen Bildschirm. Nur im Fazit übernimmt die Karte der eigenen Reise.
        val journey = mood == Mood.Done && last?.legs?.isNotEmpty() == true
        val stage by animateFloatAsState(if (journey) 0f else 1f, tween(900), label = "stage")
        if (stage > 0f) Core(
            mood, plan, state, viewModel::now, here, { position }, cues, avatar,
            Modifier.fillMaxSize().graphicsLayer { alpha = stage; translationY = if (active) 0f else -pageScroll.value.toFloat() },
            exit = if (mood == Mood.Done) firstColor(last, plan) else if (mood == Mood.Idle) MaterialTheme.colorScheme.primary else null,
            bright = mood == Mood.Idle, screen = screen, full = 1f, flat = scene.fork && active,
            focus = focus, panel = if (active) scene.panel else height * 0.6f, height = height,
        )
        if (journey) JourneyMap(last!!.legs, plan, height * FINALE_DOT, height, leaving != null, Modifier.fillMaxSize().graphicsLayer { translationY = -pageScroll.value.toFloat() })
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(pageScroll, enabled = !chat.open)
                .padding(bottom = if (mood == Mood.Done) 32.dp else 132.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedContent(
                targetState = mood to chat.open,
                transitionSpec = {
                    // Ins Gespräch und wieder heraus ohne Schieben: Die Linie wächst aus dem Plan, sie darf nicht wandern.
                    if (initialState.second || targetState.second || targetState.first == Mood.Done || initialState.first == Mood.Done) {
                        (fadeIn(tween(360, delayMillis = 160)) togetherWith fadeOut(tween(220))).using(androidx.compose.animation.SizeTransform(clip = false))
                    } else (fadeIn(tween(420, delayMillis = 120)) + slideInVertically(tween(520, easing = NavMorphEasing)) { it / 6 } + scaleIn(tween(520), initialScale = 0.97f)) togetherWith
                        (fadeOut(tween(200)) + slideOutVertically(tween(260)) { -it / 10 })
                },
                contentAlignment = Alignment.TopCenter,
                label = "mood",
            ) { (shown, talking) ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!talking) when (shown) {
                        Mood.Idle -> {
                            // Hier liegt der Umsteigepunkt der Karte dahinter; der Auftritt landet in ihm.
                            Spacer(Modifier.padding(top = bar + 2.dp).size(IDLE_PLAN).onGloballyPositioned { overlay.autopilotPlan = it.boundsInRoot() })
                            Column(Modifier.fillMaxWidth().veil().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) { IdlePanel(denied, onStart = viewModel::openChat) }
                        }
                        Mood.Done -> {
                            // Die Linie der Seite beginnt genau am ersten Halt der Karte.
                            Spacer(Modifier.height(height * FINALE_DOT + FINALE_PLAN * PLAN_FADE + 13.dp))
                            Column(Modifier.fillMaxWidth().veil().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            JourneyFinale(plan, last, points, leaving, onLeft = { act -> leaving = null; if (act == Leaving.Home) viewModel.dismissJourney() else viewModel.openChat() }, onStart = { leaving = Leaving.Again })
                            if (leaving == null) Corrections(last?.legs.orEmpty(), viewModel) { name, _ -> lineTint(plan, name) }
                            HistoryButton(visible = leaving == null)
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }
        // Unter der Navigationsleiste läuft die Seite ins Schwarze, damit kein Text hinter ihr steckt.
        if (mood == Mood.Idle && !chat.open) Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(116.dp)
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.3f to MaterialTheme.colorScheme.surface)),
        )
        // Das Gespräch vor der Fahrt ist ein eigener Film: Er öffnet sich aus dem Startknopf und endet in deinem Punkt.
        AnimatedVisibility(chat.open, enter = fadeIn(tween(1)), exit = fadeOut(tween(420))) { StartChat(viewModel, chat, denied, onStart = start) }
        // Beim Start spielt zuerst die Karte, dann kommt der Text.
        AnimatedVisibility(active, enter = fadeIn(tween(600, delayMillis = 900)), exit = fadeOut(tween(250))) {
            // Beim Ausblenden den letzten Stand weiterzeigen.
            var shown by remember { mutableStateOf(state) }
            if (state != null && state !is JourneyState.Finished) shown = state
            shown?.let { Cinema(it, viewModel, cues, scene, focus, height) { name, _ -> lineTint(plan, name) } }
        }
        // Das Kreuz bleibt beim Scrollen in der Ecke stehen.
        AnimatedVisibility(
            visible = mood == Mood.Done && !chat.open,
            enter = fadeIn(tween(300, delayMillis = 700)) + scaleIn(tween(300, delayMillis = 700), initialScale = 0.6f),
            exit = fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            CornerButton(Icons.Filled.Close, stringResource(R.string.finale_close)) { haptics.select(); leaving = Leaving.Home }
        }
        // Einführung und Einrichtung noch einmal ansehen.
        AnimatedVisibility(
            visible = mood == Mood.Idle && !chat.open,
            enter = fadeIn(tween(300, delayMillis = 350)) + scaleIn(tween(300, delayMillis = 350), initialScale = 0.6f),
            exit = fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HistoryButton(visible = true, corner = true)
                CornerButton(Icons.Outlined.Info, stringResource(R.string.welcome_again)) { haptics.select(); setup.showAutopilotWelcome() }
            }
        }
        AnimatedVisibility(
            visible = chat.open && !chat.launching,
            enter = fadeIn(tween(300, delayMillis = 350)) + scaleIn(tween(300, delayMillis = 350), initialScale = 0.6f),
            exit = fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            CornerButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) { haptics.select(); viewModel.chatBack() }
        }
    }
}

/* ---------------------------------------------------------------- Hintergrund */

/**
 * Polarlicht: zwei weiche Farbwolken, die langsam über den Bildschirm wandern. Fast nicht zu sehen, aber ohne sie
 * wirkt der Bildschirm wie ein Bahnsteig um drei Uhr nachts.
 */
@Composable
private fun Aurora(mood: Mood, modifier: Modifier) {
    val time = rememberTime()
    val colors = MaterialTheme.colorScheme
    val a by animateColorAsState(if (mood == Mood.Asking) colors.tertiary else colors.primary, tween(900), label = "a")
    val b by animateColorAsState(if (mood == Mood.Riding) colors.primary else colors.tertiary, tween(900), label = "b")
    val strength by animateFloatAsState(if (mood == Mood.Idle) 0.16f else 0.22f, tween(900), label = "strength")
    Canvas(modifier) {
        val t = time()
        val p1 = Offset(size.width * (0.5f + 0.35f * sin(t * 0.13f)), size.height * (0.22f + 0.08f * cos(t * 0.17f)))
        val p2 = Offset(size.width * (0.5f + 0.4f * cos(t * 0.11f + 1f)), size.height * (0.5f + 0.12f * sin(t * 0.09f)))
        drawRect(Brush.radialGradient(listOf(a.copy(alpha = strength), Color.Transparent), p1, size.width * 0.9f))
        drawRect(Brush.radialGradient(listOf(b.copy(alpha = strength * 0.7f), Color.Transparent), p2, size.width * 0.8f))
    }
}

/** Das ruhige Polarlicht für die übrigen Seiten ([RailPage]). */
@Composable
internal fun CalmAurora(modifier: Modifier) = Aurora(Mood.Idle, modifier)

/** Der stilisierte Plan im Ruhezustand; [exit] ist die Farbe der Linie, die unten hinausführt. */
@Composable
internal fun CalmPlan(exit: Color, modifier: Modifier, bright: Boolean = false) = StylizedPlan(Mood.Idle, modifier, exit = exit, bright = bright)

/** Sekunden seit dem ersten Bild, jedes Bild neu. Für alles, was endlos weiterläuft. */
@Composable
internal fun rememberTime(): () -> Float {
    var seconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        lightFrames { seconds = (it - start) / 1e9f }
    }
    return { seconds }
}

/* ---------------------------------------------------------------- Der Kern */

/**
 * Linien des Netzplans in Einheitskoordinaten (0..1), nur waagrecht, senkrecht und 45°, wie auf jedem
 * Liniennetzplan. Bus, Tram, S-Bahn oder Zug: Auf dem Plan sind sie alle eine Linie. Drei Umsteigepunkte,
 * der mittlere ist "hier".
 */
internal val LINES = listOf(
    listOf(Offset(0.02f, 0.64f), Offset(0.26f, 0.64f), Offset(0.40f, 0.50f), Offset(0.98f, 0.50f)),
    listOf(Offset(0.64f, 0.02f), Offset(0.64f, 0.24f), Offset(0.50f, 0.38f), Offset(0.50f, 0.98f)),
    listOf(Offset(0.06f, 0.06f), Offset(0.50f, 0.50f), Offset(0.68f, 0.68f), Offset(0.68f, 0.98f)),
    listOf(Offset(0.02f, 0.84f), Offset(0.74f, 0.84f), Offset(0.98f, 0.60f)),
)
/** Dieselben Linien, über den Plan hinaus verlängert: So reichen sie bis an den Bildschirmrand. */
internal val STAGE_LINES = LINES.mapIndexed { i, l ->
    fun beyond(end: Offset, before: Offset) = end + (end - before).let { it / it.getDistance() } * 5f
    listOf(beyond(l.first(), l[1])) + l.drop(1).dropLast(1) + beyond(l.last(), l[l.lastIndex - 1])
}
/** Weiter hinten kreuzen noch mehr Linien, bis zum Horizont. Mit ihrer Farbe (Platz in der Palette). */
private val FAR_LINES = listOf(
    3 to listOf(Offset(-5f, -0.35f), Offset(0.1f, -0.35f), Offset(0.5f, -0.75f), Offset(6f, -0.75f)),
    0 to listOf(Offset(-5f, -1.3f), Offset(6f, -1.3f)),
    2 to listOf(Offset(1.5f, 0.9f), Offset(1.5f, -0.9f), Offset(0.9f, -1.5f), Offset(0.9f, -5f)),
    3 to listOf(Offset(-0.7f, 1f), Offset(-0.7f, -1.7f), Offset(-0.2f, -2.2f), Offset(-0.2f, -5f)),
    1 to listOf(Offset(-5f, -2.3f), Offset(6f, -2.3f)),
)
internal val HUB = Offset(0.50f, 0.50f)
internal val INTERCHANGES = listOf(HUB, Offset(0.50f, 0.84f), Offset(0.68f, 0.84f))

/** Die Linien, für die sich der Autopilot gerade interessiert: bei einer Frage die beiden Kandidaten, bei der Fahrt eine. */
private const val RIDE_LINE = 0
/** Die Linie, die unten aus dem Plan führt: Aus ihr wachsen Gespräch und Fazit. */
private const val EXIT_LINE = 1
private val CANDIDATE_LINES = setOf(0, 1)

/** Linienbreite und weicher Rand des stilisierten Plans, als Anteil seiner Kantenlänge. */
internal const val LINE_WIDTH = 0.032f
internal const val PLAN_FADE = 0.12f
/** Kantenlänge des Plans über Gespräch und Fazit. */
internal val CHAT_PLAN = 190.dp
internal val FINALE_PLAN = 240.dp
/** Und auf der Startseite. */
internal val IDLE_PLAN = 200.dp

/** Welche Linie zu welcher Frage gehört. Zuerst die senkrechte: Aus ihr wächst unten die Linie des Gesprächs. */
internal val CHAT_LINES = listOf(EXIT_LINE, 2, 3, RIDE_LINE)

/** Die vier Linienfarben des stilisierten Plans, in der Reihenfolge von [LINES]. */
@Composable
internal fun planPalette(): List<Color> = io.github.axon05.gleisbuch.app.ui.theme.LocalPalette.current.lines

/** Farben entlang einer Strecke, Halt für Halt: die Linien des Designs, bei Pride und Trans die Flagge der Reihe nach. */
@Composable
internal fun railPalette(): List<Color> = io.github.axon05.gleisbuch.app.ui.theme.LocalPalette.current.rail

/**
 * Der Kern: ein Ausschnitt aus einem Liniennetzplan, an den Rändern weich ausgeblendet.
 * - Beim ersten Öffnen zeichnen sich die Linien eine nach der anderen.
 * - Bereit: alle Linien halb hell, kleine Fahrzeuge gleiten darüber.
 * - Lauschen: Die Linien leuchten der Reihe nach auf, als würde jede Abfahrt einzeln verglichen. "Hier" pulsiert.
 * - Frage: Nur die Kandidaten bleiben hell und wechseln sich ab; der Rest tritt zurück.
 * - Fahrt: eine Linie, auf der dein Punkt mit Schweif fährt.
 * - Ende: Die gefahrene Linie bleibt stehen, der Punkt am Ziel.
 * Beim Gedrückthalten bleibt der Plan ruhig: Alles gleichzeitig aufleuchten zu lassen flackert zu sehr.
 */
@Composable
private fun StylizedPlan(mood: Mood, modifier: Modifier, chat: ChatStep? = null, exit: Color? = null, bright: Boolean = false, wide: Float = 0f, tilt: Float = 0f, full: Float = 0f, focus: androidx.compose.ui.unit.Dp = 0.dp, screen: androidx.compose.ui.unit.Dp = 0.dp) {
    val time = rememberTime()
    val me = rememberFace()
    val colors = MaterialTheme.colorScheme
    // Fazit: Die senkrechte Linie, aus der unten die Reise wächst, trägt schon deren erste Farbe. Die Fahrlinie weicht
    // auf die Farbe aus, die weiter davon weg ist, sonst sähen zwei Linien gleich aus.
    val palette = planPalette().let { p ->
        if (exit == null) p else listOf(listOf(p[0], p[1]).maxBy { distance(it, exit) }, exit, p[2], p[3])
    }.mapIndexed { i, c -> androidx.compose.animation.animateColorAsState(c, tween(600), label = "tint$i").value }
    val casing = colors.surface
    // Lauschen: welche Linie gerade verglichen wird. Wechselt ruhig, nicht hektisch.
    var scan by remember { mutableStateOf(0) }
    LaunchedEffect(mood) {
        while (mood == Mood.Listening) {
            delay(1_100)
            scan = (scan + 1) % LINES.size
        }
    }
    val emphasis = LINES.indices.map { i ->
        val target = if (chat != null) {
            // Im Gespräch: Jede Antwort schaltet eine Linie voll ein, die laufende Frage glimmt.
            val at = CHAT_LINES.indexOf(i)
            when {
                chat == ChatStep.Ready || (at in 0 until chat.ordinal) -> 1f
                // Die Linie, die ins Gespräch führt, ist immer voll hell, sonst sähe man an der Naht einen Sprung.
                i == EXIT_LINE -> 1f
                at == chat.ordinal -> 0.6f
                else -> 0.5f
            }
        } else if (exit != null) {
            if (bright || i == EXIT_LINE) 1f else 0.4f
        } else when (mood) {
            Mood.Idle, Mood.Listening -> 1f
            Mood.Asking -> if (i in CANDIDATE_LINES) 1f else 0.5f
            Mood.Riding, Mood.Done -> if (i == RIDE_LINE) 1f else 0.5f
        }
        animateFloatAsState(target, tween(700, easing = NavMorphEasing), label = "line$i").value
    }
    val vehicles by animateFloatAsState(if (mood == Mood.Idle || mood == Mood.Listening) 1f else 0f, tween(800), label = "vehicles")
    val you by animateFloatAsState(if (mood == Mood.Idle || exit != null) 0f else 1f, tween(800), label = "you")
    val riding by animateFloatAsState(if (mood == Mood.Riding) 1f else 0f, tween(800), label = "riding")
    // Linien zeichnen sich beim ersten Öffnen nacheinander.
    // Kommt man auf die Seite zurück, steht der Plan schon.
    var built by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val reveal = remember { LINES.map { Animatable(if (built) 1f else 0f) } }
    LaunchedEffect(Unit) {
        // Das allererste Bild einer Seite dauert am längsten. Erst danach losfahren, sonst fehlt der Anfang.
        if (!built) repeat(3) { withFrameNanos {} }
        built = true
        reveal.forEachIndexed { i, a -> launch { delay(i * 160L); a.animateTo(1f, tween(1_300, easing = NavMorphEasing)) } }
    }

    val ink = remember { RibbonInk() }
    androidx.compose.foundation.layout.Spacer(
        modifier
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithCache {
                // Das Quadrat des Plans steht unten in der Mitte, was darüber hinausragt, füllen die verlängerten Linien.
                // Auf dem ganzen Bildschirm liegt sein Mittelpunkt dort, wo man selbst steht.
                val side = androidx.compose.ui.util.lerp(minOf(size.width, size.height - (60.dp + 420.dp * tilt).toPx() * wide), screen.toPx() * 1.15f, full)
                val origin = Offset((size.width - side) / 2, androidx.compose.ui.util.lerp(size.height - side, size.height - focus.toPx() - side / 2, full))
                fun map(p: Offset) = origin + p * side
                val paths = STAGE_LINES.map { pts -> roundedLine(pts.map(::map), side * 0.07f) }
                val measures = paths.map { p -> androidx.compose.ui.graphics.PathMeasure().apply { setPath(p, false) } }
                val lengths = measures.map { it.length }
                // Wo "hier" auf der Fahrlinie liegt: Von dort fährt der Punkt los.
                val hubAt = run {
                    val m = measures[RIDE_LINE]
                    (0..600).minBy { k -> (m.getPosition(lengths[RIDE_LINE] * k / 600f) - map(HUB)).getDistance() } / 600f
                }
                val stroke = side * LINE_WIDTH
                val far = if (wide > 0f) FAR_LINES.map { (c, pts) -> c to roundedLine(pts.map(::map), side * 0.07f) } else emptyList()
                onDrawBehind {
                    val t = time()
                    val seen = reveal.minOf { it.value } * wide
                    if (seen > 0f) far.forEach { (c, path) ->
                        ribbon(ink, path, casing.copy(alpha = seen), stroke * 2.8f)
                        ribbon(ink, path, palette[c].let { it.copy(alpha = it.alpha * seen) }, stroke * 1.9f)
                    }
                    paths.forEachIndexed { i, path ->
                        val m = measures[i]
                        val len = lengths[i]
                        // Fertig gezeichnete Linien nicht in jedem Bild neu ausschneiden.
                        val color = palette[i].copy(alpha = 0.18f + 0.82f * emphasis[i])
                        // Umrandung in Hintergrundfarbe: Kreuzungen bleiben lesbar, wie auf gedruckten Plänen.
                        ribbon(ink, path, casing, stroke * 1.7f, to = reveal[i].value)
                        ribbon(ink, path, color, stroke, to = reveal[i].value)
                        // Fahrzeuge: kleine Lichter, die auf der Linie entlanggleiten, jede Linie in eigenem Takt.
                        if (vehicles > 0f && reveal[i].value >= 1f) {
                            repeat(6) { v ->
                                val speed = 0.016f + i * 0.004f
                                val p = ((t * speed + v / 6f + i * 0.21f) % 1f)
                                val fade = sin(p * PI.toFloat()).coerceAtLeast(0f)
                                val pos = m.getPosition(len * p)
                                drawCircle(Color.White.copy(alpha = 0.25f * fade * vehicles), stroke * 1.1f, pos)
                                drawCircle(Color.White.copy(alpha = 0.95f * fade * vehicles), stroke * 0.38f, pos)
                            }
                        }
                    }
                    // Umsteigepunkte: weiße Ringe, wie man sie kennt.
                    // Erst wenn alle Linien stehen, ploppen sie auf: Ein Umsteigepunkt ohne Linien ist nur ein Kreis.
                    val built = ((reveal.minOf { it.value } - 0.6f) / 0.4f).coerceIn(0f, 1f)
                    if (built > 0f) INTERCHANGES.forEach { p ->
                        val c = map(p)
                        val k = 0.6f + 0.4f * built
                        halt(c, stroke * 1.05f * k, casing, built)
                    }
                    // Dein Punkt: am Umsteigepunkt pulsierend, während der Fahrt unterwegs auf der Linie, mit Schweif.
                    if (you > 0f) {
                        val m = measures[RIDE_LINE]
                        val len = lengths[RIDE_LINE]
                        val ride = if (mood == Mood.Done) 1f else ((t * 0.07f) % 1f)
                        val along = hubAt + (1f - hubAt) * ride * maxOf(riding, if (mood == Mood.Done) 1f else 0f)
                        val pos = m.getPosition(len * along)
                        val tint = palette[RIDE_LINE]
                        if (riding > 0f) {
                            for (k in 1..10) {
                                val back = (along - k * 0.012f).coerceAtLeast(hubAt)
                                drawCircle(tint.copy(alpha = 0.5f * riding * (1f - k / 11f)), stroke * (0.75f - k * 0.04f), m.getPosition(len * back))
                            }
                        }
                        val pulse = (t % 1.8f) / 1.8f
                        drawCircle(tint.copy(alpha = 0.45f * (1f - pulse) * you), stroke * (1.2f + 2.6f * pulse), pos)
                        drawCircle(tint.copy(alpha = 0.35f * you), stroke * 2.3f, pos)
                        if (me != null) face(me, pos, stroke * 1.6f, tint, you) else drawCircle(Color.White.copy(alpha = you), stroke * 1.05f, pos)
                    }
                    // Ränder weich ausblenden: ein Ausschnitt aus einem größeren Netz.
                    fadeEdges(wide)
                }
            },
    )
}

private fun distance(a: Color, b: Color): Float = kotlin.math.abs(a.red - b.red) + kotlin.math.abs(a.green - b.green) + kotlin.math.abs(a.blue - b.blue)

/** Linienzug mit abgerundeten Ecken, damit die Linien wie gedruckt aussehen und nicht wie Geodreieck. */
internal fun roundedLine(points: List<Offset>, radius: Float): Path = Path().apply {
    moveTo(points[0].x, points[0].y)
    for (i in 1 until points.lastIndex) {
        val p = points[i]
        val a = points[i - 1] - p
        val b = points[i + 1] - p
        val ra = minOf(radius, a.getDistance() / 2)
        val rb = minOf(radius, b.getDistance() / 2)
        val p1 = p + a / a.getDistance() * ra
        val p2 = p + b / b.getDistance() * rb
        lineTo(p1.x, p1.y)
        quadraticTo(p.x, p.y, p2.x, p2.y)
    }
    lineTo(points.last().x, points.last().y)
}

/* ---------------------------------------------------------------- Echter Netzplan */

/**
 * Der Kern: während der Fahrt der echte Netzplan, sobald er da ist, sonst der stilisierte. Beide blenden
 * ineinander über, damit nichts springt, wenn Träwelling antwortet.
 */
@Composable
private fun Core(mood: Mood, plan: NetworkPlan?, state: JourneyState?, now: () -> Instant, here: () -> io.github.axon05.gleisbuch.app.autopilot.LatLon?, fix: () -> io.github.axon05.gleisbuch.app.autopilot.Fix?, cues: StageCues, avatar: String?, modifier: Modifier, chat: ChatStep? = null, exit: Color? = null, bright: Boolean = false, screen: androidx.compose.ui.unit.Dp,
    /** Ganzer Bildschirm (1) oder Ausschnitt auf der Seite (0); [flat]: Bei einer Frage liegt die Karte flach. */
    full: Float, flat: Boolean,
    /** So weit über der Unterkante steht man selbst, so viel deckt der Text unten ab, so hoch ist der Bildschirm. */
    focus: androidx.compose.ui.unit.Dp, panel: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp,
) {
    // Echter Plan nur, solange der Autopilot fährt. Davor und danach der stilisierte: Er zeigt, was der Autopilot kann,
    // ohne zu verraten, wo man gerade sitzt.
    val active = mood == Mood.Listening || mood == Mood.Asking || mood == Mood.Riding
    val real by animateFloatAsState(if (plan != null && active) 1f else 0f, tween(1_200), label = "real")
    // Startseite und Fahrt füllen die ganze Breite bis unter die Statusleiste; im Gespräch und im Fazit ist der Plan ein
    // Quadrat. Unterwegs kippt er nach hinten, wie eine flache Karte auf dem Tisch. Unten bleibt er stehen: Dort schließt
    // die Linie der Seite an.
    val wide by animateFloatAsState(if (full > 0f || active || mood == Mood.Idle && chat == null) 1f else 0f, tween(900, easing = NavMorphEasing), label = "wide")
    val tilt by animateFloatAsState(if (flat) 0f else if (active) 1f else 0.9f, tween(1_500, easing = NavMorphEasing), label = "tilt")
    // Start: Die Kamera kommt aus dem Lichtpunkt zurück, während die Bühne kippt, und drei Wellen laufen durchs Netz.
    // Kommt man nur auf die Seite zurück, ist er schon unterwegs.
    val launch = remember { Animatable(1f) }
    var running by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(active) }
    LaunchedEffect(active) {
        if (active && !running) { launch.snapTo(0f); running = true; launch.animateTo(1f, tween(2_200, easing = LinearEasing)) }
        running = active
    }
    val green = MaterialTheme.colorScheme.primary
    val lift = remember { mutableFloatStateOf(0f) }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val top = 60.dp + 420.dp * tilt
    val away = androidx.compose.ui.unit.lerp(STAGE_FOCUS, focus, full)
    Box(
        modifier.layout { measurable, c ->
            val w = androidx.compose.ui.util.lerp(c.maxWidth.toFloat(), screen.toPx() * (1f + (0.5f + 0.1f * full) * tilt), wide).toInt()
            val up = (top.toPx() * wide).toInt()
            val placed = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(w, c.maxHeight + up))
            layout(c.maxWidth, c.maxHeight) { placed.place((c.maxWidth - w) / 2, -up) }
        }
    ) {
        // In Ruhe atmet die Kamera: ein wenig heran, ein wenig zurück.
        val breath by androidx.compose.animation.core.rememberInfiniteTransition(label = "breath").animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(tween(7_000, easing = androidx.compose.animation.core.FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "breath")
        fun zoom() = 1f + (if (mood == Mood.Idle) 0.12f * breath else 0f) + 1.6f * (1f - NavMorphEasing.transform((launch.value / 0.7f).coerceAtMost(1f)))
        // Die Augenhöhe hängt an der Pixeldichte, sonst kippte die Karte auf jedem Handy anders.
        val eye = androidx.compose.ui.util.lerp(CAMERA, 11f, full) * density
        // Nur der Boden kippt und wölbt sich; Schilder und Profilbild stehen davor, aufrecht und lesbar.
        val ground = Modifier.fillMaxSize().graphicsLayer {
            // Auf dem ganzen Bildschirm kippt die Karte um dich herum, auf der Seite um ihre Unterkante.
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, if (size.height > 0f) 1f - away.toPx() * full / size.height else 1f)
            rotationX = TILT * tilt
            cameraDistance = eye
            scaleX = zoom()
            scaleY = scaleX
        }.lens { 0.1f * maxOf(lift.floatValue, 1f - launch.value) }
        if (real < 1f) StylizedPlan(mood, ground.graphicsLayer { alpha = 1f - real }, chat, exit, bright, wide, tilt, full, away, screen)
        if (plan != null && real > 0f) RealPlan(
            plan, mood, state, now, here, fix, cues, avatar, ground.graphicsLayer { alpha = real }, Modifier.fillMaxSize().graphicsLayer { alpha = real }, screen, away, panel, height,
            tilt = { size -> Tilt(Offset(size.width / 2, size.height - away.value * density * full), TILT * tilt, eye * 72f, zoom()) },
        ) { lift.floatValue = it }
        if (launch.value < 1f) Canvas(ground) {
            val c = Offset(size.width / 2, size.height - away.toPx())
            for (i in 0..2) {
                val q = ((launch.value - i * 0.16f) / 0.6f).coerceIn(0f, 1f)
                if (q > 0f && q < 1f) drawCircle(green.copy(alpha = 0.7f * (1f - q)), size.width * 0.6f * q, c, style = Stroke(6.dp.toPx() * (1f - 0.6f * q)))
            }
        }
    }
}

/** So weit liegt die Karte nach hinten, in Grad: genug für einen Horizont, wenig genug, dass Halte rund bleiben. */
private const val TILT = 26f

/** Ein Halt wie im Vorspann: weiße Scheibe mit Rand in Hintergrundfarbe, auf hellem Grund zusätzlich ein Ring. */
internal fun DrawScope.halt(at: Offset, r: Float, ground: Color, alpha: Float = 1f) {
    drawCircle(ground, r * 1.3f, at, alpha)
    drawCircle(Color.White, r, at, alpha)
    if (ground.luminance() > 0.5f) drawCircle(Color.Black, r, at, alpha, style = Stroke(r * 0.3f))
}

/** Abstand des Auges von der gekippten Karte, je Pixeldichte. */
private const val CAMERA = 6.9f

/** Die Farbe einer Linie, überall auf der Bühne dieselbe: die echte aus dem Netzplan, sonst [lineColor]. */
internal fun lineTint(plan: NetworkPlan?, name: String): Color =
    readable(plan?.lines?.firstOrNull { it.name == name }?.color?.let { Color(it) }) ?: lineColor(name)

/** Sehr dunkle Linienfarben (Marineblau, Schwarz) gehen auf dunklem Grund unter: etwas aufhellen. */
private fun readable(c: Color?): Color? = c?.let { if (it.luminance() < 0.18f) androidx.compose.ui.graphics.lerp(it, Color.White, 0.35f) else it }

/** Hier, von oben gemessen, steht im Fazit der Halt, an dem die Reise begann. */
internal const val FINALE_DOT = 0.40f

/** Schrift auf der Karte: Nach unten wird es dunkel, der Übergang ist weich. */
@Composable
private fun Modifier.veil(): Modifier {
    val ground = MaterialTheme.colorScheme.surface
    // Weit über das Ende der Seite hinaus, sonst tauchen die Linien darunter wieder auf.
    return drawBehind { drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to ground, endY = 70.dp.toPx()), size = Size(size.width, size.height + 3_000.dp.toPx())) }
}

/** So viel nimmt oben die Zeile mit Linie und Richtung ein. */
private val TITLE = 132.dp

/** So weit über dem unteren Rand der Bühne ist man selbst: weit unten, damit viel Strecke voraus zu sehen ist. */
private val STAGE_FOCUS = 120.dp

/**
 * Ring um den runden Plan, nur solange der Autopilot fährt: ein dünner Kreis, auf dem ein weicher Lichtbogen ruhig
 * herumläuft. Eine Runde in sechs Sekunden, kein Blinken, kein Flackern: Er soll sagen "ich bin dabei", nicht
 * "Achtung, Zugdurchfahrt".
 */
/** Ecken der Anzeige oben, in Prozent der Seite. */
private const val CORE_CORNER = 22

/** Ränder weich ausblenden (ein Ausschnitt aus einem größeren Netz): waagrecht und senkrecht, passend zum Quadrat. */
private fun DrawScope.fadeEdges(wide: Float = 0f) {
    // Füllt der Plan die Breite, laufen die Linien über den Rand hinaus; nur oben und unten blendet er aus.
    val edge = Color.Black.copy(alpha = wide)
    drawRect(Brush.horizontalGradient(0f to edge, PLAN_FADE to Color.Black, 1f - PLAN_FADE to Color.Black, 1f to edge), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
    drawRect(Brush.verticalGradient(0f to Color.Transparent, PLAN_FADE + 0.16f * wide to Color.Black, 1f - PLAN_FADE to Color.Black, 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
}

/** Eine Linie, fertig zum Zeichnen: Pfad in Metern um den Mittelpunkt, Halte, Farbe. */
private class DrawnLine(
    val name: String,
    val color: Color,
    val path: Path,
    val measure: androidx.compose.ui.graphics.PathMeasure,
    /** Halte in Metern mit der Richtung der Linie dort (für die Haltestellen-Striche). */
    val stops: List<Pair<Offset, Offset>>,
    val stopNames: List<String>,
    /** Der Linienzug in Metern, aus dem [path] entstanden ist. */
    val points: List<Offset>,
)

/** Kräftige Linienfarben wie im Vorspann, für Linien, deren echte Farbe Träwelling nicht kennt. */
private val LINE_COLORS = listOf(0xFF4BE38C, 0xFFFFC84A, 0xFF8AB4F8, 0xFFF28B82, 0xFFC792F5, 0xFF5FD7E6, 0xFFFFA25C).map { Color(it) }

/** Aus dem Namen gerechnet: Dieselbe Linie hat immer und überall dieselbe Farbe, Nachbarlinien meist verschiedene. */
internal fun lineColor(name: String): Color =
    LINE_COLORS[(name.filter { it.isLetter() }.sumOf { it.code } * 3 + (name.filter { it.isDigit() }.takeLast(4).toIntOrNull() ?: 0)) % LINE_COLORS.size]

/** Meter östlich/südlich von [o]: flache Näherung, genau genug für ein paar Kilometer Netzplan. */
internal fun meters(o: LatLon, p: LatLon): Offset = Offset(
    ((p.lon - o.lon) * cos(o.lat * PI / 180) * 111_320).toFloat(),
    (-(p.lat - o.lat) * 110_540).toFloat(),
)

/**
 * Der echte Netzplan: alle Linien, die hier abfahren, von Halt zu Halt, vereinfacht und mit runden Ecken,
 * wie auf dem Plan im Wartehäuschen. Umsteigepunkte sind Halte, die sich mindestens zwei Linien teilen.
 * Die Stimmungen wie beim stilisierten Plan: Lauschen geht die Linien durch, Frage hebt die Kandidaten hervor,
 * Fahrt zeigt nur die eigene Linie, und die Kamera fährt mit.
 */
@Composable
private fun RealPlan(
    plan: NetworkPlan, mood: Mood, state: JourneyState?, now: () -> Instant,
    position: () -> io.github.axon05.gleisbuch.app.autopilot.LatLon?, fix: () -> io.github.axon05.gleisbuch.app.autopilot.Fix?, cues: StageCues, avatarUrl: String?,
    /** Der gekippte Boden und, davor und aufrecht, die Ebene für Schilder und Profilbild. */
    modifier: Modifier, front: Modifier, screen: androidx.compose.ui.unit.Dp,
    focus: androidx.compose.ui.unit.Dp, panel: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp, tilt: (Size) -> Tilt,
    /** Wie zügig es gerade vorangeht, 0 am Halt bis 1 auf freier Strecke: für die Linse der Bühne. */
    onPace: (Float) -> Unit,
) {
    val time = rememberTime()
    // Dein Profilbild von Träwelling als Marker. Bis es geladen ist (oder ohne Bild): der grüne Punkt.
    val avatar = rememberFace(avatarUrl)
    val casing = MaterialTheme.colorScheme.surface
    val ring = MaterialTheme.colorScheme.onSurface
    val origin = plan.center
    // Fahrten aus dem Autopiloten kommen dazu, falls sie nicht schon auf dem Plan sind (z. B. ein Bus zwei Ecken weiter).
    val stateTrips = when (state) {
        is JourneyState.WhichTrain -> state.options.map { it.trip }
        is JourneyState.OnTrain -> listOf(state.leg.trip)
        is JourneyState.WhichExit -> listOf(state.leg.trip)
        else -> emptyList()
    }
    val extra = stateTrips.filter { t -> plan.lines.none { it.name == t.departure.line } }.map { t ->
        NetLine(t.departure.line, t.departure.product, null, t.stops.mapNotNull { s -> s.at?.let { NetStop(s.stationId, s.name, it) } })
    }.filter { it.stops.size >= 2 }
    val all = plan.lines + extra
    // Ausschnitt: so groß, dass knapp die Hälfte aller Halte drin ist. Dorf: weit, Großstadt: eng.
    val radius = remember(plan) {
        val d = plan.lines.flatMap { it.stops }.map { meters(origin, it.at).getDistance() }.sorted()
        (d.getOrNull(d.size * 45 / 100) ?: 3_000f).coerceIn(1_200f, 9_000f)
    }
    val lines = remember(all.map { it.name }, plan) {
        all.map { l ->
            val pts = l.stops.map { meters(origin, it.at) }
            val simple = simplify(pts, radius * 0.012f)
            val path = roundedLine(simple, radius * 0.035f)
            val stops = pts.mapIndexed { i, p ->
                val a = pts.getOrElse(i - 1) { p }
                val b = pts.getOrElse(i + 1) { p }
                val dir = (b - a).let { d -> if (d.getDistance() > 0f) d / d.getDistance() else Offset(1f, 0f) }
                p to dir
            }
            val color = readable(l.color?.let { Color(it) }) ?: lineColor(l.name)
            DrawnLine(l.name, color, path, androidx.compose.ui.graphics.PathMeasure().apply { setPath(path, false) }, stops, l.stops.map { it.name }, simple)
        }
    }
    val interchanges = remember(lines) {
        // Umsteigepunkt nur, wo Linien auseinandergehen: Fahren alle Linien eines Halts davor und danach dieselben
        // Halte an, ist das Stammstrecke, und dort malt kein Netzplan eine Perlenkette aus weißen Kreisen.
        val neighbours = HashMap<String, MutableList<Set<String>>>()
        val at = HashMap<String, Offset>()
        lines.forEach { l ->
            l.stopNames.forEachIndexed { i, n ->
                neighbours.getOrPut(n) { mutableListOf() } += setOfNotNull(l.stopNames.getOrNull(i - 1), l.stopNames.getOrNull(i + 1))
                at.putIfAbsent(n, l.stops[i].first)
            }
        }
        neighbours.filter { (_, sets) -> sets.size >= 2 && sets.distinct().size > 1 }.keys.mapNotNull { at[it] }
    }
    // Linien zeichnen sich nacheinander, wenn ein neuer Plan kommt.
    // Nur der erste Plan baut sich auf. Unterwegs nachgeladene Pläne erscheinen gleich, sonst flackert es alle 3 km.
    var hadPlan by remember { mutableStateOf(false) }
    val reveal = remember(plan) { Animatable(if (hadPlan) 1f else 0f) }
    LaunchedEffect(plan) { hadPlan = true }
    LaunchedEffect(plan) { reveal.animateTo(1f, tween(1_800, easing = NavMorphEasing)) }
    var scan by remember { mutableStateOf(0) }
    LaunchedEffect(mood, lines.size) {
        while (mood == Mood.Listening && lines.isNotEmpty()) {
            delay(1_100)
            scan = (scan + 1) % lines.size
        }
    }
    val candidates = (state as? JourneyState.WhichTrain)?.options?.map { it.trip.departure.line }?.toSet().orEmpty()
    val rideTrip = (state as? JourneyState.OnTrain)?.leg?.trip ?: (state as? JourneyState.WhichExit)?.leg?.trip
    val rideLeg = (state as? JourneyState.OnTrain)?.leg ?: (state as? JourneyState.WhichExit)?.leg
    val options = (state as? JourneyState.WhichTrain)?.options.orEmpty()
    // Wahrnehmung wie im Auto mit Autopilot: Hypothesen als Bänder, Geisterzüge, die Entscheidung als Einrasten.
    val geos = remember(plan) { HashMap<String, TripGeo?>() }
    fun geoOf(trip: io.github.axon05.gleisbuch.app.autopilot.CandidateTrip, until: io.github.axon05.gleisbuch.app.autopilot.TripStop?, maxStops: Int): TripGeo? =
        geos.getOrPut("${trip.departure.id}|${until?.stationId}|$maxStops") { tripGeo(origin, trip, until, maxStops, radius) }
    val bands = remember(plan) { HashMap<String, FloatArray>() }
    var lockAt by remember { mutableFloatStateOf(-10f) }
    // Was beim Einrasten wegschnellt: die übrigen Bänder, bei einer Korrektur das alte Gleis.
    val shownBands = remember(plan) { ArrayList<Triple<String, TripGeo, Color>>() }
    var retract by remember(plan) { mutableStateOf<List<Triple<String, TripGeo, Color>>>(emptyList()) }
    LaunchedEffect(rideTrip?.departure?.id) {
        val id = rideTrip?.departure?.id
        if (id != null && cues.sinceFound < 1_500) { lockAt = time(); retract = shownBands.filter { it.first != id } }
    }
    // Wie unscharf man gerade ist: 0 mit Empfang, 1 im Tunnel. Und die Kamera dieses Bildes, für die Ebene davor.
    val tunnel = remember { floatArrayOf(0f) }
    val view = remember(plan) { arrayOfNulls<PlanView>(1) }
    val hereNow = remember(plan) { arrayOf(Offset.Zero) }
    val frame = remember { floatArrayOf(0f) }
    // Zweifel: der Autopilot prüft gerade, ob er im falschen Zug sitzt. Bernstein, bis er sich sicher ist.
    val doubtful = rememberDoubt(now)
    // Hervorhebung wird pro Bild weich nachgeführt; so blendet jede Linie für sich über.
    val emphasis = remember(lines) { FloatArray(lines.size) { 0.6f } }
    val camera = remember(plan) { floatArrayOf(0f, 0f) }
    val zoom = remember { floatArrayOf(1f) }
    val turn = remember { floatArrayOf(0f) }
    val me = remember(plan) { floatArrayOf(Float.NaN, Float.NaN, 0f, 0f, 0f, 1f) }
    var lastT by remember { mutableFloatStateOf(0f) }
    // Jedes Schild gibt es mit und ohne Fragezeichen: Alle müssen in den Speicher passen, sonst misst jedes Bild neu.
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 128)
    val labelStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = Color.White)
    // Linienschilder: mögliche Plätze einmal je Plan, die Verteilung merkt sich, wo welches Schild steht.
    val spots = remember(lines) { labelSpots(lines.map { it.points }, radius * 0.06f, radius * 3f) }
    val bandSpots = remember(lines) { HashMap<TripGeo, List<LabelSpot>>() }
    val labels = remember(plan) { LineLabelLayout() }

    val ink = remember(plan) { RibbonInk() }
    Canvas(modifier.graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen; clip = true }) {
        val t = time()
        val dt = (t - lastT).coerceIn(0f, 0.1f)
        lastT = t
        val side = minOf(size.minDimension, 380.dp.toPx())
        frame[0] = dt
        val center = Offset(size.width / 2, size.height - focus.toPx())
        // Wo du bist: die echte Ortung. Ohne frische (Tunnel) laut Fahrplan auf der Strecke, sonst der Mittelpunkt.
        // Vorher war es nur der Fahrplan, und saß der Autopilot im falschen Zug, blieb die Karte stur am falschen Ort.
        val target = (position() ?: rideTrip?.expectedAt(now()))?.let { meters(origin, it) } ?: Offset.Zero
        // Gleiten statt springen, so gleichmäßig wie der Fortschrittsbalken: Kommt eine neue Ortung, läuft der Marker
        // mit festem Tempo von da, wo er gerade ist, dorthin, und braucht dafür so lange, wie die Ortungen auseinander
        // liegen. So kommt er an, wenn die nächste eintrifft, und steht nie still. Sehr weite Sprünge: gleich hin.
        // me: [von x, von y, nach x, nach y, Start, Dauer]
        val was = Offset(me[0], me[1]) + (Offset(me[2], me[3]) - Offset(me[0], me[1])) * ((t - me[4]) / me[5]).coerceIn(0f, 1f)
        if (me[0].isNaN() || (target - was).getDistance() > radius) {
            me[0] = target.x; me[1] = target.y; me[2] = target.x; me[3] = target.y; me[4] = t; me[5] = 1f
        } else if (target.x != me[2] || target.y != me[3]) {
            me[5] = (t - me[4]).coerceIn(0.9f, 6f)
            me[0] = was.x; me[1] = was.y; me[2] = target.x; me[3] = target.y; me[4] = t
        }
        val here = Offset(me[0], me[1]) + (Offset(me[2], me[3]) - Offset(me[0], me[1])) * ((t - me[4]) / me[5]).coerceIn(0f, 1f)
        camera[0] += (here.x - camera[0]) * (dt * 1.5f).coerceAtMost(1f)
        camera[1] += (here.y - camera[1]) * (dt * 1.5f).coerceAtMost(1f)
        // Kamera: an jedem Halt etwas zurück, dazwischen heran; beim Erkennen ein kurzer Ruck auf dich zu.
        val near = rideTrip?.stops?.mapNotNull { st -> st.at?.let { (meters(origin, it) - here).getDistance() } }?.minOrNull()?.let(::nearStop)
        val wanted = near?.let(::rideZoom) ?: 1f
        zoom[0] += (wanted - zoom[0]) * (dt * 0.9f).coerceAtMost(1f)
        onPace(if (near == null) 0f else ((zoom[0] - 0.85f) / 0.6f).coerceIn(0f, 1f))
        // In Fahrtrichtung gedreht: Was kommt, liegt oben. Dreht ruhig nach, immer den kürzeren Weg.
        val heading = rideTrip?.let { geoOf(it, rideLeg?.exit ?: rideLeg?.plannedExit, 60) }?.let { g ->
            val len = g.measure.length
            val ahead = g.measure.getPosition((g.lengthAt(here) * len + radius * 0.5f).coerceAtMost(len)) - here
            if (ahead.getDistance() > radius * 0.05f) -kotlin.math.atan2(ahead.x, -ahead.y) * 180f / PI.toFloat() else turn[0]
        } ?: 0f
        turn[0] += ((heading - turn[0] + 540f).mod(360f) - 180f) * (dt * 0.8f).coerceAtMost(1f)
        val punch = ((t - lockAt) / 1.4f).let { if (it in 0f..1f) 0.8f * sin(it * PI.toFloat()) else 0f }
        val base = side * 0.62f / radius
        val k = base * (zoom[0] + punch)
        lines.forEachIndexed { i, l ->
            val target = if (rideTrip != null && l.name != rideTrip.departure.line) 0.75f else 1f
            emphasis[i] += (target - emphasis[i]) * (dt * 4f).coerceAtMost(1f)
        }
        view[0] = PlanView(center, Offset(camera[0], camera[1]), k, turn[0], tilt(size))
        hereNow[0] = here
        val dark = (state as? JourneyState.OnTrain)?.inTunnel == true
        tunnel[0] += ((if (dark) 1f else 0f) - tunnel[0]) * (dt * 1.6f).coerceAtMost(1f)
        val tun = tunnel[0]
        val stroke = side * 0.034f / base
        val px = 1f / base
        withTransform({
            translate(center.x, center.y)
            rotate(turn[0], Offset.Zero)
            scale(k, k, Offset.Zero)
            translate(-camera[0], -camera[1])
        }) {
            // Erst alle Umrandungen, dann alle Linien: Kreuzungen sehen aus wie gedruckt, nicht wie übereinandergeklebt.
            val order = lines.indices.sortedBy { emphasis[it] }
            order.forEach { i -> ribbon(ink, lines[i].path, casing, stroke * 1.7f, px, to = reveal.value) }
            order.forEach { i ->
                val l = lines[i]
                // Im Tunnel sieht man kein Netz, nur das eigene Gleis.
                val color = l.color.copy(alpha = (0.15f + 0.85f * emphasis[i]) * (1f - 0.9f * tun))
                ribbon(ink, l.path, color, stroke, px, to = reveal.value)
                // Fahrzeuge auf den Linien, solange gelauscht oder gewartet wird.
                if ((mood == Mood.Idle || mood == Mood.Listening) && reveal.value >= 1f) {
                    val len = l.measure.length
                    repeat(2) { v ->
                        val p2 = ((t * (0.03f + (i % 4) * 0.008f) + v * 0.5f + i * 0.17f) % 1f)
                        val fade = sin(p2 * PI.toFloat()).coerceAtLeast(0f) * emphasis[i]
                        val pos = l.measure.getPosition(len * p2)
                        drawCircle(Color.White.copy(alpha = 0.22f * fade), stroke * 1.1f, pos)
                        drawCircle(Color.White.copy(alpha = 0.95f * fade), stroke * 0.38f, pos)
                    }
                }
            }
            val fast = (dt * 2.5f).coerceAtMost(1f)
            // Suchen wie im Vorspann: Wellen laufen von dir durchs Netz.
            if (mood == Mood.Listening) for (n in 0..2) {
                val p = (t / 3.6f + n / 3f) % 1f
                drawCircle(Color(0xFF4BE38C).copy(alpha = 0.5f * (1f - p)), radius * 1.1f * p, here, style = Stroke(stroke * 0.45f))
            }
            // Prüfen: jeder Kandidat ein leuchtendes Band, breiter und heller, je wahrscheinlicher. Ausgeschiedene
            // lösen sich auf. Auf jedem Band ein Geisterzug, wo er laut Fahrplan gerade wäre.
            if (options.isNotEmpty() || rideTrip != null) shownBands.clear()
            options.forEachIndexed { idx, o ->
                val g = geoOf(o.trip, null, 8) ?: return@forEachIndexed
                val f = bands.getOrPut(o.trip.departure.id) { floatArrayOf(0f, 0f) }
                val alive = o.ruledOut == null
                f[0] += ((if (alive) 1f else 0f) - f[0]) * fast
                f[1] += ((if (alive) 0.3f + 0.7f * o.confidence.toFloat() else 0.15f) - f[1]) * fast
                if (f[0] < 0.01f) return@forEachIndexed
                val color = lines.firstOrNull { it.name == o.trip.departure.line }?.color ?: lineColor(o.trip.departure.line)
                shownBands += Triple(o.trip.departure.id, g, color)
                val len = g.measure.length
                val drawn = 0.25f + 0.75f * f[0]
                ribbon(ink, g.path, color.copy(alpha = 0.16f * f[0]), stroke * 5f * f[1], px, to = drawn)
                ribbon(ink, g.path, color.copy(alpha = f[0]), stroke * 1.7f * f[1], px, to = drawn)
                if (alive) {
                    val p = (t * (0.25f + 0.35f * o.confidence.toFloat()) + idx * 0.23f) % 1f
                    ribbon(ink, g.path, Color.White.copy(alpha = (0.35f + 0.6f * o.confidence.toFloat()) * f[0]), stroke * 0.55f * f[1], px, p, p + 0.1f)
                }
                o.trip.expectedAt(now())?.let { at ->
                    val m = meters(origin, at)
                    drawCircle(color.copy(alpha = 0.25f * f[0]), stroke * (1.6f + 1.4f * f[1]), m)
                    drawCircle(color.copy(alpha = f[0]), stroke * 0.85f, m)
                    drawCircle(Color.White.copy(alpha = f[0]), stroke * 0.38f, m)
                }
            }
            // Gefunden: Alle anderen Bänder schnellen von dir weg nach vorn aus dem Bild.
            val snap = (t - lockAt) / 0.6f
            if (snap in 0f..1f) retract.forEach { (_, g, color) ->
                val len = g.measure.length
                ribbon(ink, g.path, color, stroke * (1.1f - 0.6f * snap), px, from = snap * snap)
            }
            // Ausgestiegen: Deine Strecke bleibt als Spur liegen, das Fahrzeug fährt ohne dich weiter.
            val gone = cues.left?.takeIf { state is JourneyState.Changing }
            if (gone != null) geoOf(gone.trip, null, 60)?.let { g ->
                val color = lines.firstOrNull { it.name == gone.trip.departure.line }?.color ?: lineColor(gone.trip.departure.line)
                val len = g.measure.length
                val at = (g.stops.firstOrNull { it.second.stationId == gone.exit?.stationId }?.let { g.lengthAt(it.first) } ?: g.lengthAt(here)) * len
                ribbon(ink, g.path, color, stroke * 0.8f, px, to = at / len)
                val q = (cues.sinceLeft - 400) / 4_000f
                if (q in 0f..1f) {
                    val pos = g.measure.getPosition((at + radius * 2.2f * q * q).coerceAtMost(len))
                    drawCircle(color.copy(alpha = 0.35f * (1f - q)), stroke * 2f, pos)
                    drawCircle(color.copy(alpha = 1f - q), stroke * 1.1f, pos)
                    drawCircle(Color.White.copy(alpha = 1f - q), stroke * 0.5f, pos)
                }
            }
            // Fahrt: die geplante Strecke als Band vor dir, Licht fließt bis zum Ausstieg. Gefahrenes wird blass.
            if (rideTrip != null) {
                val exitStop = rideLeg?.exit ?: rideLeg?.plannedExit
                val g = geoOf(rideTrip, exitStop, 60)
                if (g != null) {
                    val base = lines.firstOrNull { it.name == rideTrip.departure.line }?.color ?: lineColor(rideTrip.departure.line)
                    val amber = Color(0xFFFFB300)
                    val color = if (doubtful) androidx.compose.ui.graphics.lerp(base, amber, 0.6f + 0.4f * sin(t * 4f)) else base
                    shownBands += Triple(rideTrip.departure.id, g, base)
                    val len = g.measure.length
                    val at = g.lengthAt(here) * len
                    // Wie im Vorspann: Die eigene Linie ist breit und leuchtet, vor dir und hinter dir.
                    ribbon(ink, g.path, color.copy(alpha = 0.22f), stroke * 5f, px)
                    ribbon(ink, g.path, casing, stroke * 2.5f, px)
                    ribbon(ink, g.path, color, stroke * 1.7f, px)
                    // Der Lichtschweif hinter dir, je schneller, desto länger.
                    val rush = ((zoom[0] - 0.85f) / 0.6f).coerceIn(0f, 1f) * (1f - tun)
                    if (rush > 0.05f) for (n in 24 downTo 1) drawCircle(Color.White.copy(alpha = 0.3f * rush * (1f - n / 25f)), stroke * (1.15f - n * 0.03f), g.measure.getPosition((at - n * stroke * 0.65f * rush).coerceAtLeast(0f)))
                    // Geschätzt statt gewusst: kein Punkt, sondern das Stück Strecke, auf dem man irgendwo ist. Es wächst,
                    // solange nichts kommt, und zieht sich wieder zusammen.
                    if (tun > 0.02f) {
                        val age = fix()?.let { (now() - it.time).inWholeSeconds.toFloat() } ?: 120f
                        val half = (120f + 3f * age).coerceAtMost(1_200f) * tun
                        for (n in 3 downTo 1) {
                            ribbon(ink, g.path, Color.White.copy(alpha = 0.3f * tun * (0.85f + 0.15f * sin(t * 1.6f))), stroke * (2.6f - 0.5f * n), px, (at - half * n / 3f) / len, (at + half * n / 3f) / len)
                        }
                    }
                    // Lichter fahren von dir zum Ziel.
                    val rest = (len - at).coerceAtLeast(1f)
                    repeat(4) { n ->
                        val p = (t * 0.1f + n / 4f) % 1f
                        val pos = g.measure.getPosition(at + rest * p)
                        drawCircle(Color.White.copy(alpha = 0.28f * sin(p * PI.toFloat())), stroke * 0.9f, pos)
                        drawCircle(Color.White.copy(alpha = sin(p * PI.toFloat())), stroke * 0.32f, pos)
                    }
                    // Halte voraus: der nächste deutlich, das Ziel mit pulsierendem Zielring.
                    var next = true
                    g.stops.forEach { (pos, stop) ->
                        if (g.lengthAt(pos) < g.lengthAt(here) - 0.002f) return@forEach
                        val isExit = exitStop != null && stop.stationId == exitStop.stationId
                        // Im Tunnel ein offener Ring: Ob man dort schon vorbei ist, weiß gerade niemand.
                        if (next && dark) { drawCircle(casing, stroke * 1.2f, pos); drawCircle(Color.White, stroke * 0.95f, pos, style = Stroke(stroke * 0.3f)) }
                        else halt(pos, stroke * (if (next) 1.15f else 0.8f), casing)
                        if (isExit) {
                            val q = (t % 1.6f) / 1.6f
                            drawCircle(color.copy(alpha = 1f - q), stroke * (1.4f + 2.4f * q), pos, style = Stroke(stroke * 0.35f))
                            drawCircle(color, stroke * 1.5f, pos, style = Stroke(stroke * 0.4f))
                        }
                        next = false
                    }
                }
            }
            // Halt gefunden: Ein weißer Ring ploppt unter dir auf.
            val pop = cues.sinceStation / 900f
            if (pop in 0f..1f) drawCircle(Color.White.copy(alpha = 1f - pop), stroke * (1f + 7f * NavMorphEasing.transform(pop)), here, style = Stroke(stroke * 0.7f * (1f - pop) + 1f))
            // Schlechter Empfang: ein weicher Hof, so groß wie die Ungenauigkeit.
            val blur = fix()?.accuracyM ?: 0f
            if (blur > 25f && !dark) drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.3f), Color.Transparent), here, blur.coerceAtMost(radius)), blur.coerceAtMost(radius), here)
            // Entscheidung: eine Schockwelle von dir aus, das Band rastet ein.
            val since = t - lockAt
            if (since in 0f..1.4f) {
                val q = since / 1.4f
                val tint = lines.firstOrNull { it.name == rideTrip?.departure?.line }?.color ?: Color(0xFF4BE38C)
                drawCircle(tint.copy(alpha = 0.7f * (1f - q)), stroke * (1.5f + 16f * q), here, style = Stroke(stroke * 0.5f * (1f - q) + 1f))
                drawCircle(Color.White.copy(alpha = 0.5f * (1f - q)), stroke * (1.2f + 9f * q), here, style = Stroke(stroke * 0.3f * (1f - q) + 1f))
            }
            if (reveal.value > 0.7f) {
                val a = ((reveal.value - 0.7f) / 0.3f).coerceIn(0f, 1f)
                interchanges.forEach { c ->
                    halt(c, stroke * 1.05f, casing, a)
                }
            }
            // Du: ein Punkt mit Puls, in der Farbe deiner Linie, sonst in Gleisbuch-Grün. Mit Profilbild malt sich
            // der Marker ganz zum Schluss, über allem (siehe unten); hier bleibt nur der Puls.
            val tint = lines.firstOrNull { it.name == rideTrip?.departure?.line }?.color ?: Color(0xFF4BE38C)
            val pulse = (t % 1.8f) / 1.8f
            drawCircle(tint.copy(alpha = 0.45f * (1f - pulse) * (1f - tun)), stroke * (1.8f + 3f * pulse), here)
        }
        // Tunnelwände schieben sich von beiden Seiten an die Strecke.
        if (tun > 0.01f) {
            val w = size.width * 0.42f * tun
            drawRect(Brush.horizontalGradient(0f to Color.Black, 0.75f to Color.Black, 1f to Color.Transparent, startX = 0f, endX = w), size = Size(w, size.height))
            drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.25f to Color.Black, 1f to Color.Black, startX = size.width - w, endX = size.width), topLeft = Offset(size.width - w, 0f), size = Size(w, size.height))
        }
        fadeEdges(1f)
    }
    Canvas(front) {
        time()
        val view = view[0] ?: return@Canvas
        val here = hereNow[0]
        val side = minOf(size.minDimension, 380.dp.toPx())
        // Sichtbar ist nur die Bildschirmbreite; die Bühne ist breiter, damit gekippt keine Ecken fehlen.
        val out = ((size.width - screen.toPx()) / 2).coerceAtLeast(0f)
        val horizon = tilt(size).project(Offset(size.width / 2, size.height * 0.2f)).y
        val safe = androidx.compose.ui.geometry.Rect(out + 10.dp.toPx(), maxOf(horizon, size.height - height.toPx() + TITLE.toPx()), size.width - out - 10.dp.toPx(), size.height - panel.toPx())
        // Ein Schild an jeder sichtbaren Linie, nach dem Randverlauf, damit keins verblasst. Sie überdecken weder einander noch
        // dein Profilbild, siehe LineLabelLayout. Während der Autopilot prüft, tragen alle Kandidaten ein
        // Fragezeichen: Noch ist keiner sicher, auch wenn einer vorne liegt.
        if (reveal.value >= 1f) {
            val pad = Offset(side * 0.02f, side * 0.008f)
            val texts = lines.map { l -> measurer.measure(lineLabel(l.name).let { if (mood == Mood.Asking && l.name in candidates) "$it ?" else it }, labelStyle) }
            // Eigene Linie und Kandidaten: das Schild gehört auf das leuchtende Band, denn das folgt der echten Strecke.
            val exit = rideLeg?.exit ?: rideLeg?.plannedExit
            fun matters(i: Int) = lines[i].name == rideTrip?.departure?.line || lines[i].name in candidates
            val requests = lines.indices.sortedByDescending(::matters).map { i ->
                val name = lines[i].name
                val band = if (rideTrip?.departure?.line == name) geoOf(rideTrip, exit, 60)
                else options.firstOrNull { it.ruledOut == null && it.trip.departure.line == name }?.let { geoOf(it.trip, null, 8) }
                val onBand = band?.let { g -> bandSpots.getOrPut(g) { labelSpots(listOf(g.points), radius * 0.06f, radius * 3f).single() } }
                    ?.takeIf { all -> all.any { safe.contains(view.toScreen(it.at)) } }
                LabelRequest(name, Size(texts[i].size.width + pad.x * 2, texts[i].size.height + pad.y * 2), onBand ?: spots[i])
            }
            val placed = labels.place(
                requests, view, safe,
                marker = view.toScreen(here), markerRadius = if (avatar != null) side * 0.045f * 1.35f else side * 0.035f,
                avoid = (interchanges + listOfNotNull(exit?.at?.let { meters(origin, it) })).map(view::toScreen),
                gap = 2.dp.toPx(), fadeStep = frame[0] * 5f,
            )
            val index = lines.indices.associateBy { lines[it].name }
            // Striche zuerst, damit keiner über ein Schild läuft.
            placed.filter { it.leader }.forEach { p ->
                drawLine(lines[index.getValue(p.key)].color.copy(alpha = p.alpha), p.anchor, p.rect.center, 1.5.dp.toPx(), cap = StrokeCap.Round)
            }
            placed.forEach { p ->
                val i = index.getValue(p.key)
                val h = p.rect.height
                val edge = 1.dp.toPx()
                // Deckender Grund: Die Linien darunter dürfen nicht durch die Schrift scheinen.
                val fill = androidx.compose.ui.graphics.lerp(casing, lines[i].color, if (matters(i)) 1f else 0.6f + 0.4f * emphasis[i])
                drawRoundRect(casing, p.rect.topLeft - Offset(edge, edge), Size(p.rect.width + 2 * edge, h + 2 * edge), androidx.compose.ui.geometry.CornerRadius(h / 2 + edge), alpha = p.alpha)
                drawRoundRect(fill, p.rect.topLeft, p.rect.size, androidx.compose.ui.geometry.CornerRadius(h / 2), alpha = p.alpha)
                drawText(texts[i], color = if (fill.luminance() > 0.4f) Color.Black else Color.White, topLeft = p.rect.topLeft + pad, alpha = p.alpha)
            }
        }
        // Dein Punkt, aufrecht und kreisrund vor der Karte: weiß mit leuchtendem Hof, wie im Vorspann.
        run {
            val tint = lines.firstOrNull { it.name == rideTrip?.departure?.line }?.color ?: Color(0xFF4BE38C)
            val r = side * 0.034f * 1.15f
            val pos = view.toScreen(here)
            val seen = 1f - 0.8f * tunnel[0]
            drawCircle(tint.copy(alpha = 0.35f * seen), r * 2.2f * (1f + 0.1f * sin(time() * 6f)), pos)
            if (avatar == null) { drawCircle(casing, r * 1.3f, pos, alpha = seen); drawCircle(Color.White, r, pos, alpha = seen) }
        }
        // Immer obenauf: dein Profilbild, nach Linien, Schildern und Randverlauf. Ring in der Farbe deiner Linie.
        avatar?.let { img ->
            val tint = lines.firstOrNull { it.name == rideTrip?.departure?.line }?.color ?: Color(0xFF4BE38C)
            val pos = view.toScreen(here)
            val r = side * 0.05f
            face(img, pos, r, tint)
        }
    }
}

/** Zweifel: Der Autopilot prüft gerade, ob er in der falschen Fahrt sitzt. */
@Composable
internal fun rememberDoubt(now: () -> Instant): Boolean {
    val history by io.github.axon05.gleisbuch.app.autopilot.AutopilotHistory.entries.collectAsStateWithLifecycle()
    return history.lastOrNull()?.let { e ->
        e.kind == io.github.axon05.gleisbuch.app.autopilot.AutopilotHistory.Kind.Doubt && now().toEpochMilliseconds() - e.at < 120_000
    } == true
}

/** Fahrtverlauf in Metern: Band, Längenmaß und Halte, fürs Zeichnen der Wahrnehmung. */
private class TripGeo(
    val points: List<Offset>,
    private val cum: FloatArray,
    val path: Path,
    val measure: androidx.compose.ui.graphics.PathMeasure,
    val stops: List<Pair<Offset, io.github.axon05.gleisbuch.app.autopilot.TripStop>>,
) {
    /** Wie weit [p] auf dem Band liegt, 0..1 (nächster Punkt). */
    fun lengthAt(p: Offset): Float {
        val total = cum.last().coerceAtLeast(1f)
        var best = 0
        var bestD = Float.MAX_VALUE
        points.forEachIndexed { i, q -> val d = (q - p).getDistanceSquared(); if (d < bestD) { bestD = d; best = i } }
        return cum[best] / total
    }
}

private fun tripGeo(
    origin: LatLon,
    trip: io.github.axon05.gleisbuch.app.autopilot.CandidateTrip,
    until: io.github.axon05.gleisbuch.app.autopilot.TripStop?,
    maxStops: Int,
    radius: Float,
): TripGeo? {
    val ahead = trip.ahead.filter { it.at != null }
    if (ahead.size < 2) return null
    val end = until?.let { u -> ahead.indexOfFirst { it.stationId == u.stationId }.takeIf { it > 0 } } ?: (ahead.size - 1)
    val stops = ahead.take(minOf(end, maxStops) + 1)
    val stopPts = stops.map { meters(origin, it.at!!) }
    val route = trip.route?.takeIf { it.size >= 2 }?.map { meters(origin, it) }
    val raw = if (route != null) {
        val i = route.indices.minBy { (route[it] - stopPts.first()).getDistanceSquared() }
        val j = route.indices.minBy { (route[it] - stopPts.last()).getDistanceSquared() }
        if (j > i) route.subList(i, j + 1) else stopPts
    } else stopPts
    val pts = simplify(raw, radius * 0.006f)
    if (pts.size < 2) return null
    val cum = FloatArray(pts.size)
    for (k in 1 until pts.size) cum[k] = cum[k - 1] + (pts[k] - pts[k - 1]).getDistance()
    val path = roundedLine(pts, radius * 0.03f)
    return TripGeo(pts, cum, path, androidx.compose.ui.graphics.PathMeasure().apply { setPath(path, false) }, stopPts.zip(stops))
}

/** Douglas-Peucker: Punkte weglassen, die weniger als [tolerance] von der Linie abweichen. Aus Geografie wird Netzplan. */
internal fun simplify(points: List<Offset>, tolerance: Float): List<Offset> {
    if (points.size < 3) return points
    fun dist(p: Offset, a: Offset, b: Offset): Float {
        val ab = b - a
        val len = ab.getDistance()
        if (len == 0f) return (p - a).getDistance()
        return kotlin.math.abs((p.x - a.x) * ab.y - (p.y - a.y) * ab.x) / len
    }
    var index = 0
    var max = 0f
    for (i in 1 until points.lastIndex) {
        val d = dist(points[i], points.first(), points.last())
        if (d > max) { max = d; index = i }
    }
    if (max <= tolerance) return listOf(points.first(), points.last())
    val left = simplify(points.subList(0, index + 1), tolerance)
    val right = simplify(points.subList(index, points.size), tolerance)
    return left.dropLast(1) + right
}

/* ---------------------------------------------------------------- Bereit */

@Composable
private fun IdlePanel(denied: Boolean, onStart: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val overlay = LocalOverlayHost.current
    val rail = remember { Rail(IDLE_PLAN, 10.dp).apply { keys = listOf(0, 1, 2); toButton = true } }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val shape by remember(density) { androidx.compose.runtime.derivedStateOf { rail.shape(density) } }
    val soft = with(density) { 44.dp.toPx() }
    // Die grüne Linie wächst einmal aus dem Plan durch die drei Halte in den Knopf. Danach fahren nur noch Lichter darauf.
    val progress = remember { Animatable(0f) }
    var grown by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        androidx.compose.runtime.snapshotFlow { shape?.target }.collectLatest { target ->
            if (target == null) return@collectLatest
            if (grown) progress.snapTo(target) else {
                beat(260)
                progress.animateTo(target, tween(1_900, easing = NavMorphEasing))
                grown = true
            }
        }
    }
    val stops = remember {
        RailPageScope(
            rail,
            reached = { key -> shape?.reached(key, progress.value, soft) ?: 0f },
            atButton = { shape?.let { ((progress.value - it.target + soft * 2) / (soft * 2)).coerceIn(0f, 1f) } ?: 0f },
        )
    }
    val time = rememberTime()
    Column(
        Modifier.fillMaxWidth()
            .onGloballyPositioned { rail.root = it }
            .drawBehind { shape?.let { drawRail(it, progress.value, { colors.primary }, colors.surface, colors.onSurface, time(), false, 1f) } }
            .padding(top = LEAD),
    ) {
        Column(Modifier.padding(start = GUTTER, bottom = 12.dp)) {
            // Derselbe Schriftzug wie am Ende des Auftritts: Er landet genau hier.
            Text(
                stringResource(R.string.header_autopilot), style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold, maxLines = 1,
                modifier = Modifier.onGloballyPositioned { overlay.autopilotTitle = it.boundsInRoot() },
            )
            Text(stringResource(R.string.autopilot_tagline), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        stops.Stop(0) { Feature(Icons.Filled.MyLocation, R.string.autopilot_feature_detect, R.string.autopilot_feature_detect_text) }
        stops.Stop(1) { Feature(Icons.Filled.Train, R.string.autopilot_feature_checkin, R.string.autopilot_feature_checkin_text) }
        stops.Stop(2) { Feature(Icons.Filled.NotificationsActive, R.string.autopilot_feature_ask, R.string.autopilot_feature_ask_text) }
        Spacer(Modifier.height(FINALE - 22.dp))
        Box(Modifier.fillMaxWidth().onGloballyPositioned { rail.button = rail.top(it) }, contentAlignment = Alignment.Center) {
            HoldButton(
                stringResource(R.string.autopilot_hold_start), onStart,
                Modifier.onGloballyPositioned { overlay.autopilotStart = it.boundsInRoot() }.graphicsLayer { val p = shape?.let { ((progress.value - it.target + soft * 2) / (soft * 2)).coerceIn(0f, 1f) } ?: 0f; alpha = p; scaleX = 0.88f + 0.12f * p; scaleY = scaleX },
                onLine = true,
            )
        }
    }
    Spacer(Modifier.height(4.dp))
    StartHint(denied, Modifier.padding(horizontal = 12.dp))
    // Pflicht und Anstand: Die Fahrplandaten bei Träwelling stammen von DELFI e. V. (CC BY 4.0), über Transitous.
    // Der einzige Link nach draußen, den sich der Autopilot leistet.
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    Spacer(Modifier.height(8.dp))
    Text(
        stringResource(R.string.autopilot_attribution),
        style = MaterialTheme.typography.labelSmall,
        color = colors.onSurfaceVariant.copy(alpha = 0.8f),
        textAlign = TextAlign.Center,
        modifier = Modifier.clickable { uri.openUri("https://transitous.org/sources/") }.padding(8.dp),
    )
}

/** Unter dem Startknopf: was gleich passiert, oder warum es ohne Standort nicht geht, samt Weg dorthin. */
@Composable
internal fun StartHint(denied: Boolean, modifier: Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            stringResource(if (denied) R.string.autopilot_location_needed else R.string.autopilot_hint_real),
            style = if (denied) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
            color = if (denied) AMBER else MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        if (denied) TextButton(onClick = {
            context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null)))
        }) { Text(stringResource(R.string.say_open_settings)) }
    }
}

@Composable
private fun Feature(icon: ImageVector, title: Int, text: Int) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/* ---------------------------------------------------------------- Gedrückthalten */

/**
 * Knopf zum Gedrückthalten: Eine Füllung läuft von links nach rechts, die Hand spürt drei Rasten, am Ende ein
 * festes Klicken. Loslassen vorher: Die Füllung federt zurück, nichts passiert.
 */
@Composable
internal fun HoldButton(label: String, onComplete: () -> Unit, modifier: Modifier = Modifier, danger: Boolean = false, onLine: Boolean = false, small: Boolean = false) {
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val fill = remember { Animatable(0f) }
    val colors = MaterialTheme.colorScheme
    val tint = if (danger) colors.error else colors.primary
    val onTint = if (danger) colors.onError else colors.onPrimary
    Box(
        modifier
            .widthIn(max = if (small) 270.dp else 420.dp)
            .fillMaxWidth()
            .height(if (small) 48.dp else 64.dp)
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.16f))
            // Endstation einer Leitlinie: derselbe Rand wie bei den Antworten, dann mündet sie nahtlos in den Knopf.
            .border(if (onLine) LINE_BORDER else 1.dp, if (onLine) tint else tint.copy(alpha = 0.4f), CircleShape)
            .drawBehind {
                drawRoundRect(tint, size = Size(size.width * fill.value, size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    haptics.press()
                    var done = false
                    val job = scope.launch {
                        var notch = 1
                        fill.animateTo(1f, tween(((1f - fill.value) * HOLD_MS).toInt(), easing = LinearEasing)) {
                            if (value >= notch / 4f && notch < 4) { haptics.select(); notch++ }
                        }
                        done = true
                        haptics.confirm()
                        onComplete()
                        delay(400)
                        fill.animateTo(0f, tween(500))
                    }
                    waitForUpOrCancellation()
                    if (!done) {
                        job.cancel()
                        scope.launch { fill.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 300f)) }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.AutoMode, contentDescription = null, tint = if (fill.value > 0.5f) onTint else tint)
            Spacer(Modifier.width(10.dp))
            Text(label, style = if (small) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = if (fill.value > 0.5f) onTint else colors.onSurface)
        }
    }
}

private const val HOLD_MS = 1100

/* ---------------------------------------------------------------- Unterwegs */

/** Was an fertigen Abschnitten offen ist: ein Ausstieg, der nicht ankam, und der Halt, falls es knapp war. */
@Composable
internal fun Corrections(legs: List<Leg>, viewModel: AutopilotViewModel, fromPlan: Boolean = false, tint: (String, String?) -> Color) {
    val failed by viewModel.exitFailed.collectAsStateWithLifecycle()
    legs.forEach { leg -> failed[leg.statusId]?.let { stop -> ExitFailed(stop) { leg.statusId?.let(viewModel::retryExit) } } }
    // Immer nur eine Frage, die jüngste zuerst: Daran erinnert man sich am besten.
    val open = legs.lastOrNull { it.review.isNotEmpty() } ?: return
    key(open.trip.departure.id) {
        ExitReviewCard(open, tint(open.trip.departure.line, open.trip.departure.product), if (fromPlan) Modifier else Modifier.padding(top = 24.dp), fromPlan) { viewModel.correctExit(open.trip.departure.id, it.stationId) }
    }
}

/** Nur ein kleiner Knopf: Der Verlauf ist zum Nachsehen da und soll Fahrt und Fazit nicht die Bühne nehmen. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun HistoryButton(visible: Boolean, corner: Boolean = false) {
    val all by io.github.axon05.gleisbuch.app.autopilot.AutopilotHistory.entries.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    val haptics = rememberHaptics()
    if (all.isEmpty()) return
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(260), label = "history")
    if (corner) CornerButton(Icons.Filled.History, stringResource(R.string.autopilot_history)) { haptics.select(); open = true }
    else androidx.compose.material3.TextButton(onClick = { haptics.select(); open = true }, enabled = visible, modifier = Modifier.graphicsLayer { this.alpha = alpha }) {
        Icon(Icons.Filled.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.autopilot_history), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open) androidx.compose.material3.ModalBottomSheet(onDismissRequest = { open = false }, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.background) { LogbookPage(all) }
}

/* ---------------------------------------------------------------- Abschnitte und Ende */

/** Die Abschnitte der Reise als senkrechte Linie mit Haltepunkten: wo eingestiegen, womit, wohin. */
private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

internal fun clock(t: Instant): String = TIME.format(t.toJavaInstant().atZone(ZoneId.systemDefault()))
