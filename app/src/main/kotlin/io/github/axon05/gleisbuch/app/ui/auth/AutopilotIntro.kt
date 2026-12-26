package io.github.axon05.gleisbuch.app.ui.auth

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.BoxWithConstraints
import io.github.axon05.gleisbuch.app.ui.theme.AutopilotGreen
import androidx.compose.ui.graphics.drawscope.rotate
import io.github.axon05.gleisbuch.app.ui.components.rememberFace
import io.github.axon05.gleisbuch.app.ui.components.face
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.DirectionsBoat
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.ui.autopilot.ChipIcon
import io.github.axon05.gleisbuch.app.ui.autopilot.HUB
import io.github.axon05.gleisbuch.app.ui.autopilot.Spoken
import io.github.axon05.gleisbuch.app.ui.autopilot.StopChip
import io.github.axon05.gleisbuch.app.ui.autopilot.beat
import io.github.axon05.gleisbuch.app.ui.autopilot.lens
import io.github.axon05.gleisbuch.app.ui.autopilot.planPalette
import io.github.axon05.gleisbuch.app.ui.autopilot.roundedLine
import io.github.axon05.gleisbuch.app.ui.components.LocalOverlayHost
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.rememberCrowd
import io.github.axon05.gleisbuch.app.ui.autopilot.CornerButton
import androidx.compose.ui.graphics.ImageBitmap
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.sin

// Der Ablauf des Vorspanns in Millisekunden. An seinem Ende wartet die erste Frage.
private const val NET = 700f
private const val BOARD = 2_900f
private const val FIND = 4_500f
private const val CHOSEN = 5_600f
private const val RIDE = 6_500f
private const val ALONG = 8_300f
private const val ARRIVE = 17_000f
private const val ASK = 21_300f

/** Der Schluss: Grün flutet das Bild, der Name erscheint. */
private const val FINALE = 2_300f

/** Wie stark sich die Ränder bei voller Fahrt verziehen. */
private const val LENS = 0.12f

/** Hier steht man, und hier hält die Fahrt zum ersten Mal. Einheit: Bildschirmbreite, y nach unten. */
private val START = Offset(0.50f, 0.50f)
private val GOAL = Offset(0.66f, -5.60f)

/** Die eigene Linie: durch den Startpunkt nach oben, mit ein paar Kurven für die Fahrt. */
private val RIDE_POINTS = listOf(
    Offset(0.50f, 3f), Offset(0.50f, 0.38f), Offset(0.64f, 0.24f), Offset(0.64f, -0.40f), Offset(0.36f, -0.68f),
    Offset(0.36f, -1.30f), Offset(0.66f, -1.60f), Offset(0.66f, -2.30f), Offset(0.24f, -2.72f), Offset(0.24f, -3.50f),
    Offset(0.80f, -4.06f), Offset(0.80f, -4.46f), Offset(0.66f, -4.60f), GOAL,
)

/** Umsteigen auf der Fahrt: erst in den Bus, dann auf die Fähre. Beide Punkte liegen dort, wo die Linie in der neuen Farbe kreuzt. */
private val TO_BUS = Offset(0.66f, -1.95f)
private val TO_FERRY = Offset(0.80f, -4.26f)
private const val BUS_COLOR = 3
private const val FERRY_COLOR = 2

/** Wann die Fahrt an [stop] vorbeikommt, in Millisekunden des Films. */
private fun passing(stop: Offset): Float {
    var sum = 0f
    var here = 0f
    RIDE_POINTS.drop(1).dropWhile { it.y > START.y }.fold(START) { a, b ->
        if (stop.y <= a.y && stop.y >= b.y) here = sum + (stop - a).getDistance()
        sum += (b - a).getDistance()
        b
    }
    val share = here / sum
    val t = (0..1000).first { FastOutSlowInEasing.transform(it / 1000f) >= share } / 1000f
    return RIDE + t * (ARRIVE - RIDE)
}
private val BUS = passing(TO_BUS)
private val FERRY = passing(TO_FERRY)
/** Ab hier schaut er auf den Ausstieg. */
private val EXIT = FERRY + 2_000f

/** Die anderen Linien mit ihrer Farbe (Platz in der Palette). Weiter oben liegen die, an denen man vorbeifährt. */
private val OTHER_LINES = listOf(
    1 to listOf(Offset(-1.5f, 0.64f), Offset(0.26f, 0.64f), Offset(0.40f, 0.50f), Offset(2.5f, 0.50f)),
    2 to listOf(Offset(-1.2f, -1.2f), Offset(0.68f, 0.68f), Offset(0.68f, 3f)),
    3 to listOf(Offset(-1.5f, 0.84f), Offset(0.74f, 0.84f), Offset(2.5f, -0.92f)),
    1 to listOf(Offset(-1.5f, -0.22f), Offset(2.5f, -0.22f)),
    2 to listOf(Offset(-1.5f, -0.98f), Offset(0.60f, -0.98f), Offset(2.5f, -2.88f)),
    3 to listOf(Offset(-1.5f, -1.95f), Offset(2.5f, -1.95f)),
    1 to listOf(Offset(-1.5f, -3.10f), Offset(2.5f, -3.10f)),
    2 to listOf(Offset(-1.5f, -4.26f), Offset(2.5f, -4.26f)),
    3 to listOf(Offset(-1.5f, -5.05f), Offset(2.5f, -5.05f)),
)

/** Umsteigepunkte dort, wo die eigene Linie andere kreuzt. */
private val STOPS = listOf(START, Offset(0.50f, 0.84f), Offset(0.68f, 0.84f), Offset(0.64f, -0.22f), Offset(0.36f, -0.98f), Offset(0.66f, -1.95f), Offset(0.24f, -3.10f), Offset(0.80f, -4.26f), Offset(0.66f, -5.05f), GOAL)

/** So weit liegen zwei Fragen auseinander. */
internal const val LEG = 2.4f

/** Gleis links (-1) oder rechts (1) zur nächsten Station. Beide führen dorthin zurück. */
internal fun branch(side: Int) = listOf(Offset(0f, 0f), Offset(0f, -0.22f), Offset(side * 0.26f, -0.48f), Offset(side * 0.26f, -1.0f), Offset(0f, -1.26f), Offset(0f, -LEG))

/** Das nicht gewählte Gleis: am Anfang gleich, dann führt es aus dem Bild. */
internal fun away(side: Int) = listOf(Offset(0f, 0f), Offset(0f, -0.22f), Offset(side * 0.26f, -0.48f), Offset(side * 0.26f, -1.0f), Offset(side * 2.5f, -3.24f))

/** Ein Abschnitt zwischen zwei Fragen: beide Gleise in beiden Verläufen und die Linie, die er kreuzt. */
private class Leg(val taken: List<Track>, val away: List<Track>, val cross: Track, val stop: Offset)

/** Farbe eines Gleises (Platz in der Palette). Links geht es immer auf Grün weiter. */
private fun legColor(leg: Int, right: Boolean) = if (!right) 0 else if (leg % 2 == 0) 2 else 1

/** Wo die Einrichtung steht: -1 im Vorspann, sonst die Nummer der Frage. [right]: welche Weichen nach rechts stehen, ein Bit je Frage. */
internal class IntroState(station: MutableIntState, right: MutableIntState) {
    var station by station
    private var switches by right
    fun right(leg: Int) = switches shr leg and 1 == 1
    fun turn(leg: Int, right: Boolean) { switches = if (right) switches or (1 shl leg) else switches and (1 shl leg).inv() }
}

private class Track(val color: Color, val path: Path, val origin: Offset, stops: List<Offset> = emptyList()) {
    val measure = PathMeasure().apply { setPath(path, false) }
    val length = measure.length
    fun nearest(p: Offset): Float = (0..600).minBy { (measure.getPosition(length * it / 600f) - p).getDistance() } * length / 600f
    val from = nearest(origin)
    private val halts = stops.map(::nearest)
    /** Wie nah der nächste Halt ist, 0..1: 1 genau dort. */
    fun nearStop(at: Float, reach: Float) = halts.maxOfOrNull { exp(-((at - it) / reach).let { d -> d * d }) } ?: 0f
}

/** Wie weit [now] zwischen [a] und [b] ist, 0..1. */
private fun part(now: Float, a: Float, b: Float) = ((now - a) / (b - a)).coerceIn(0f, 1f)

/**
 * Der große Auftritt des Autopiloten beim ersten Öffnen, über der ganzen App. Erst ein Vorspann: Aus einem Lichtpunkt
 * schießt ein Liniennetz, die eigene Linie wird erkannt, die Kamera fährt auf ihr mit. Dann hält sie an einer Station
 * nach der anderen: Jede stellt eine Frage, die Antwort stellt die Weiche, weiter geht es auf dem gewählten Gleis.
 * Er wächst aus dem Knopf des Autopiloten und
 * geht am Ende in dessen Startseite über: Grün flutet das Bild, zieht sich in den Netzplan zurück, und der Schriftzug
 * fliegt an seinen Platz. [onDone]: fertig eingerichtet.
 * Gesucht wird hier nichts. Ohne Animationen (Bedienungshilfe) steht sofort die erste Frage da.
 */
@Composable
internal fun AutopilotIntro(state: IntroState, questions: List<Question>, onDone: () -> Unit) {
    val host = LocalOverlayHost.current
    val asked = rememberUpdatedState(questions)
    val done by rememberUpdatedState(onDone)
    DisposableEffect(host) {
        var finished = false
        lateinit var content: @Composable () -> Unit
        content = { AutopilotGreen { IntroFilm(state, asked.value, { finished = true; done() }) { if (host.content === content) host.content = null } } }
        host.content = content
        // Ist alles beantwortet, verschwindet die Seite darunter zuerst; der Film räumt sich danach selbst weg.
        onDispose { if (!finished && host.content === content) host.content = null }
    }
}

@Composable
private fun IntroFilm(state: IntroState, questions: List<Question>, onDone: () -> Unit, onGone: () -> Unit) {
    val haptics = rememberHaptics()
    val me = rememberFace()
    val crowd = rememberCrowd(6)
    val last = questions.size
    // Vorspann, Fahrt von Frage zu Frage (1 = eine Frage weiter), Schluss und Öffnung.
    val clock = remember { Animatable(if (state.station < 0) 0f else ASK) }
    val way = remember { Animatable(state.station.coerceAtLeast(0).toFloat()) }
    val finale = remember { Animatable(0f) }
    /** Aufwachsen aus dem Knopf und Übergang in die Startseite, je 0..1. */
    val birth = remember { Animatable(0f) }
    val landing = remember { Animatable(0f) }
    val host = LocalOverlayHost.current
    // Kommt man aus der Einrichtung der App, steht der Punkt schon da: Der Übergang hat sich in ihn zurückgezogen.
    val farewell = LocalFarewell.current
    LaunchedEffect(Unit) { if (farewell.covering) birth.snapTo(1f) else birth.animateTo(1f, tween(780, easing = NavMorphEasing)) }
    var hurry by remember { mutableStateOf(false) }
    var ending by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    val station = state.station
    /** So viele Fragen sind schon beantwortet, auch wenn man zurückgefahren ist: Dort ist die eigene Antwort gefüllt. */
    var answered by remember { mutableIntStateOf(station.coerceAtLeast(0)) }
    LaunchedEffect(station, hurry, ending) {
        suspend fun until(ms: Float) = clock.animateTo(ms, tween((ms - clock.value).toInt().coerceAtLeast(0), easing = LinearEasing))
        when {
            ending -> {
                haptics.arrive()
                finale.animateTo(FINALE, tween(FINALE.toInt(), easing = LinearEasing))
                host.autopilotTitle = null
                host.autopilotPlan = null
                onDone()
                // Die Startseite muss einmal gemessen sein, sonst wüsste der Schriftzug nicht, wohin.
                for (i in 0 until 30) if (host.autopilotTitle == null || host.autopilotPlan == null) withFrameNanos { } else break
                haptics.swoosh()
                landing.animateTo(1f, tween(1_050, easing = LinearEasing))
                onGone()
            }
            // "Später" hat gerade zurückgesetzt; die Seite verschwindet schon.
            station < 0 && clock.value >= ASK -> Unit
            station < 0 -> {
                if (hurry) clock.animateTo(ASK, tween(900, easing = LinearEasing)) else {
                    if (clock.value == 0f) { if (farewell.covering) androidx.compose.runtime.snapshotFlow { farewell.covering }.first { !it } else beat(620) }
                    if (clock.value < NET) { until(NET); haptics.press() }
                    until(CHOSEN); haptics.confirm()
                    until(RIDE); haptics.swoosh()
                    until(BUS); haptics.threshold()
                    until(FERRY); haptics.threshold()
                    until(ARRIVE); haptics.arrive()
                    until(ASK)
                }
                state.station = 0
            }
            way.value != station.toFloat() -> {
                haptics.swoosh()
                way.animateTo(station.toFloat(), tween(if (station > way.value) 3_600 else 1_500, easing = FastOutSlowInEasing))
                haptics.threshold()
            }
        }
    }
    // Fahrzeuge auf allen Linien: Das Netz lebt auch, während man überlegt.
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        // Volle Rate: Hier fahren Züge durchs Bild.
        while (true) withFrameNanos { time = (it - start) / 1e6f }
    }
    val asking by remember { derivedStateOf { state.station >= 0 && !ending && way.value == state.station.toFloat() } }
    val back: () -> Unit = { haptics.select(); said = null; state.station -= 1 }
    // Im Vorspann springt "Zurück" zur ersten Frage. Bei der verlässt es den Autopiloten wie sonst auch.
    BackHandler(enabled = station != 0 || ending) { if (ending) Unit else if (station < 0) hurry = true else if (asking) back() }

    val colors = MaterialTheme.colorScheme
    val palette = planPalette()
    val panel = remember { Animatable(if (asking) 1f else 0f) }
    LaunchedEffect(asking) { panel.animateTo(if (asking) 1f else 0f, tween(520, easing = NavMorphEasing)) }
    val line by remember {
        derivedStateOf {
            if (state.station >= 0) null else when (clock.value) {
                in NET..BOARD -> R.string.intro_hello
                in BOARD..FIND -> R.string.intro_board
                in FIND..RIDE + 300 -> R.string.intro_found
                in RIDE + 300..ALONG -> R.string.intro_checked_in
                in ALONG..BUS - 200 -> R.string.intro_rides_along
                in BUS - 200..FERRY - 200 -> R.string.intro_change
                in FERRY - 200..EXIT -> R.string.intro_ferry
                in EXIT..ARRIVE + 500 -> R.string.intro_exit
                in ARRIVE + 500..ASK -> R.string.intro_questions
                else -> null
            }
        }
    }
    /** Die erste Frage ist sein großer Auftritt: Grün über allem. Danach zieht es sich in den Halt zurück, und die Fahrt geht los. */
    val stage = remember { Animatable(0f) }
    val onStage = asking && station == 0
    LaunchedEffect(onStage) { if (onStage) haptics.arrive(); stage.animateTo(if (onStage) 1f else 0f, tween(if (onStage) 760 else 900, easing = NavMorphEasing)) }
    fun pick(shown: Int, o: Option, right: Boolean) {
        if (state.station != shown || !asking) return
        haptics.select()
        o.choose()
        if (o.stay) return
        said = o.say
        state.turn(shown, right)
        state.station = shown + 1
        answered = maxOf(answered, shown + 1)
    }
    val arrived by remember { derivedStateOf { finale.value > 300f } }
    val knob = rememberVectorPainter(Icons.Filled.AutoMode)
    // Womit man gerade fährt, am Ende die Zielflagge.
    val signs = listOf(Icons.Filled.Train, Icons.Filled.DirectionsBus, Icons.Filled.DirectionsBoat, Icons.Filled.Flag).map { rememberVectorPainter(it) }
    /** Fahrt auf dem laufenden Abschnitt, 0 im Stand, 1 bei voller Fahrt. Bestimmt Zoom und Linse. */
    fun pace(): Float {
        val ride = if (state.station < 0) FastOutSlowInEasing.transform(part(clock.value, RIDE, ARRIVE)) else way.value % 1f
        return (sin(ride * PI.toFloat()) * 1.8f).coerceIn(0f, 1f)
    }
    var word by remember { mutableStateOf<Rect?>(null) }

    Box(
        Modifier.fillMaxSize()
            // Nichts darunter antippen, solange der Film läuft.
            .clickable(interactionSource = null, indication = null) { },
    ) {
        // Der Film liegt für sich: Die Linse verzieht nur ihn, die Schrift davor bleibt gerade.
        Spacer(Modifier.fillMaxSize()
            .lens { LENS * pace() }
            .drawWithCache {
                val unit = size.width
                fun track(color: Color, points: List<Offset>, from: Offset, stops: List<Offset> = emptyList()) =
                    Track(color, roundedLine(points.map { it * unit }, unit * 0.09f), from * unit, stops.map { it * unit })
                val own = track(palette[0], RIDE_POINTS, START, STOPS.filter { it.y < 0.4f })
                // Nach jedem Umstieg fährt man in der Farbe der neuen Linie weiter.
                val changes = listOf(own.nearest(TO_BUS * unit) to palette[BUS_COLOR], own.nearest(TO_FERRY * unit) to palette[FERRY_COLOR])
                val first = Path().also { own.measure.getSegment(0f, changes[0].first, it, true) }
                val changed = changes.mapIndexed { i, (from, color) -> Path().also { own.measure.getSegment(from, changes.getOrNull(i + 1)?.first ?: own.length, it, true) } to color }
                val others = OTHER_LINES.map { (c, points) -> track(palette[c], points, START) }
                fun at(leg: Int) = GOAL - Offset(0f, LEG * leg)
                val legs = List(last) { k ->
                    val from = at(k)
                    fun both(shape: (Int) -> List<Offset>) = listOf(-1, 1).map { side -> track(palette[legColor(k, side > 0)], shape(side).map { from + it }, from, listOf(from + Offset(0f, -1.62f))) }
                    Leg(both(::branch), both(::away), track(palette[3], listOf(from + Offset(-2.2f, -1.62f), from + Offset(1.8f, -1.62f)), from), from + Offset(0f, -1.62f))
                }
                val stroke = unit * 0.034f
                val reach = size.height * 1.1f
                val shade = Brush.verticalGradient(0.74f to Color.Transparent, 0.83f to colors.surface.copy(alpha = 0.92f), 1f to colors.surface)
                val behindText = Brush.verticalGradient(0.34f to Color.Transparent, 0.43f to colors.surface)
                onDrawBehind {
                    val now = clock.value
                    val center = Offset(size.width / 2, size.height * lerp(PILOT_EYE, 0.29f, panel.value))
                    val button = host.autopilotButton?.center ?: Offset(size.width / 2, size.height * 0.92f)
                    val knobSize = host.autopilotButton?.width ?: (unit * 0.16f)
                    val land = landing.value
                    if (land > 0f) {
                        // Das Grün zieht sich in den Umsteigepunkt des Netzplans zurück und gibt die Startseite frei.
                        val e = FastOutSlowInEasing.transform(land)
                        val hub = host.autopilotPlan?.let { it.topLeft + Offset(it.width * HUB.x, it.height * HUB.y) } ?: center
                        drawCircle(palette[0], reach * (1f - e), lerp(center, hub, e))
                        return@onDrawBehind
                    }
                    // Am Anfang ist der Film nur so groß wie der Knopf und wächst von dort über den ganzen Schirm.
                    val grow = birth.value
                    val seen = Path().apply { addOval(Rect(button, lerp(knobSize / 2, size.height * 1.15f, grow))) }
                    clipPath(seen) {
                    drawRect(colors.surface)

                    // Wo man gerade ist: im Vorspann auf der eigenen Linie, danach auf dem gewählten Gleis eines Abschnitts.
                    val k = way.value.toInt().coerceIn(0, last - 1)
                    val opening = state.station < 0 || (way.value == 0f && station == 0)
                    val rail = if (opening) own else legs[k].taken[if (state.right(k)) 1 else 0]
                    val ride = if (opening) FastOutSlowInEasing.transform(part(now, RIDE, ARRIVE)) else way.value - k
                    val at = lerp(rail.from, rail.length, ride)
                    val rush = sin(ride * PI.toFloat()).coerceAtLeast(0f)
                    val tint = if (opening) changes.lastOrNull { at >= it.first }?.second ?: own.color else rail.color

                    // Kamera: ganz nah am Punkt, dann zurück, bis das Netz zu sehen ist, und auf der Fahrt wieder heran.
                    val back = FastOutSlowInEasing.transform(part(now, NET, FIND))
                    val pos = rail.measure.getPosition(at)
                    val ahead = rail.measure.getPosition((at + unit * 0.22f).coerceAtMost(rail.length))
                    val behind = rail.measure.getPosition((at - unit * 0.22f).coerceAtLeast(0f))
                    val eye = pos + (ahead - pos) * rush
                    // An jedem Halt geht die Kamera etwas zurück, dazwischen wieder nah heran. Auch beim Abfahren und Ankommen.
                    val speed = pace()
                    val halt = rail.nearStop(at, unit * 0.2f)
                    val edge = sin(part(ride, 0f, 0.16f) * PI.toFloat()) + sin(part(ride, 0.84f, 1f) * PI.toFloat())
                    val zoom = lerp(5f, 1f, back) + speed * (0.85f - 0.5f * halt) - 0.16f * edge
                    val heading = (ahead - behind).let { atan2(it.x, -it.y) * 180f / PI.toFloat() }
                    val turn = lerp(-24f, 0f, back) - heading * 0.6f * rush

                    fun line(t: Track, path: Path, wide: Float, glow: Float) {
                        if (glow > 0f) drawPath(path, t.color.copy(alpha = 0.22f * glow), style = Stroke(wide * 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        drawPath(path, colors.surface, style = Stroke(wide * 1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        drawPath(path, t.color, style = Stroke(wide, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                    fun vehicles(t: Track, count: Int, shift: Float, who: ImageBitmap? = null) {
                        for (v in 0 until count) {
                            val p = t.measure.getPosition(((time / 9_000f + v / count.toFloat() + shift) % 1f) * t.length)
                            // Auf jeder fremden Linie fährt jemand aus deinem Kreis; sein Bild bleibt aufrecht.
                            if (v == 0 && who != null) { rotate(-turn, p) { face(who, p, stroke * 1.05f, t.color) }; continue }
                            drawCircle(Color.White.copy(alpha = 0.28f), stroke * 0.9f, p)
                            drawCircle(Color.White, stroke * 0.32f, p)
                        }
                    }
                    fun stop(p: Offset, grown: Float) {
                        drawCircle(colors.surface, stroke * 1.35f * grown, p * unit)
                        drawCircle(Color.White, stroke * 1.05f * grown, p * unit)
                    }

                    withTransform({
                        translate(center.x - eye.x, center.y - eye.y)
                        rotate(turn, eye)
                        scale(zoom, zoom, eye)
                    }) {
                        val chosen = FastOutSlowInEasing.transform(part(now, CHOSEN, CHOSEN + 500))
                        // Die Abschnitte liegen weit oben; gezeichnet wird nur, was ins Bild kommen kann.
                        if (now > RIDE) for (n in (k + 1).coerceAtMost(last - 1) downTo (k - 1).coerceAtLeast(0)) {
                            val leg = legs[n]
                            line(leg.cross, leg.cross.path, stroke, 0f)
                            vehicles(leg.cross, 5, n * 0.21f, crowd[n % crowd.size])
                            // Beantwortet und unterwegs: Das gewählte Gleis ist breit und führt weiter, das andere zweigt ab.
                            val decided = state.station > n || (n == k && way.value > n)
                            val right = if (state.right(n)) 1 else 0
                            // Erst beide Säume, dann beide Farben: So laufen die Gleise an der Weiche glatt zusammen.
                            for (t in leg.away) drawPath(t.path, colors.surface, style = Stroke(stroke * 1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            for (side in (if (right == 0) listOf(1, 0) else listOf(0, 1))) {
                                val taken = decided && side == right
                                val t = if (taken) leg.taken[side] else leg.away[side]
                                if (taken) line(t, t.path, stroke * 1.7f, 1f) else drawPath(t.path, t.color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                vehicles(t, 5, side * 0.1f)
                            }
                        }
                        if (k <= 1) (others + own).forEachIndexed { i, t ->
                            val grown = FastOutSlowInEasing.transform(part(now, NET + i * 90f, NET + i * 90f + 1_900f))
                            if (grown <= 0f) return@forEachIndexed
                            // Unterwegs endet die grüne Linie am ersten Umstieg, sonst schimmerte ihr Saum unter den anderen durch.
                            val shown = if (t === own && now > RIDE) first else if (grown >= 1f) t.path else Path().also { t.measure.getSegment(t.from * (1f - grown), lerp(t.from, t.length, grown), it, true) }
                            line(t, shown, if (t === own) stroke * (1f + 0.7f * chosen) else stroke, if (t === own) chosen else 0f)
                            if (t === own && now > RIDE) for ((piece, color) in changed) {
                                drawPath(piece, color.copy(alpha = 0.22f * chosen), style = Stroke(stroke * 5.4f, cap = StrokeCap.Butt, join = StrokeJoin.Round))
                                drawPath(piece, colors.surface, style = Stroke(stroke * 2.7f, cap = StrokeCap.Butt, join = StrokeJoin.Round))
                                // Am Ziel schließt der Schein rund ab; die Linie kommt dort gerade von unten an.
                                if (piece === changed.last().first) {
                                    val end = GOAL * unit
                                    fun cap(c: Color, r: Float) = drawArc(c, 180f, 180f, true, end - Offset(r, r), Size(r * 2, r * 2))
                                    cap(color.copy(alpha = 0.22f * chosen), stroke * 2.7f)
                                    cap(colors.surface, stroke * 1.35f)
                                }
                                drawPath(piece, color, style = Stroke(stroke * 1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                            if (grown >= 1f) vehicles(t, 6, i * 0.13f, if (t === own) null else crowd[i % crowd.size])
                        }
                        val stops = part(now, NET + 1_700, FIND)
                        if (stops > 0f && k <= 1) STOPS.forEach { stop(it, stops) }
                        if (now > RIDE) for (n in (k - 1).coerceAtLeast(0)..(k + 1).coerceAtMost(last)) {
                            stop(at(n), 1f)
                            if (n < last) stop(legs[n].stop, 1f)
                        }
                        // Suchen: Wellen laufen vom Standort durchs Netz. An einer Frage: ruhiges Pulsieren am Halt.
                        if (now in FIND - 300..RIDE) for (w in 0..3) {
                            val p = part(now, FIND - 300 + w * 420f, FIND + 700 + w * 420f)
                            if (p > 0f && p < 1f) drawCircle(own.color.copy(alpha = 0.7f * (1f - p)), unit * 0.75f * p, START * unit, style = Stroke(stroke * 0.5f))
                        }
                        // Der eigene Punkt mit Lichtschweif.
                        val born = part(now, 0f, 500f)
                        if (rush > 0.01f) for (n in 24 downTo 1) {
                            val p = rail.measure.getPosition((at - n * unit * 0.022f * rush).coerceAtLeast(rail.from))
                            drawCircle(Color.White.copy(alpha = 0.32f * rush * (1f - n / 25f)), stroke * (1.15f - n * 0.03f), p)
                        }
                        val beat = 1f + 0.12f * sin(time / 160f)
                        drawCircle(tint.copy(alpha = 0.35f * born), stroke * 2.3f * born * beat, pos)
                        // Die Karte dreht sich mit der Fahrt, dein Bild bleibt aufrecht.
                        if (me != null) { if (born > 0f) rotate(-turn, pos) { face(me, pos, stroke * 1.55f * born, tint) } } else drawCircle(Color.White, stroke * born, pos)
                        // Neben dir steht, womit du fährst. Bei jedem Umstieg springt das Zeichen kurz auf.
                        if (opening) {
                            val since = listOf(CHOSEN, BUS, FERRY, EXIT)
                            val n = since.indexOfLast { now >= it }
                            val shown = if (n < 0) 0f else (1f - part(now, ARRIVE + 200, ARRIVE + 700)) * (part(now, since[n], since[n] + 260f) * (1f + 0.35f * sin(part(now, since[n], since[n] + 520f) * PI.toFloat())))
                            if (shown > 0f) rotate(-turn, pos) {
                                val c = pos + Offset(stroke * 2.5f, -stroke * 1.9f)
                                val r = stroke * 1.25f * shown
                                drawCircle(colors.surface, r * 1.18f, c)
                                drawCircle(tint, r, c)
                                translate(c.x - r * 0.66f, c.y - r * 0.66f) { with(signs[n]) { draw(Size(r * 1.32f, r * 1.32f), colorFilter = ColorFilter.tint(colors.surface)) } }
                            }
                        }
                    }

                    drawRect(shade)
                    if (panel.value > 0f) drawRect(behindText, alpha = panel.value)
                    // Der Knopf selbst löst sich, rollt in die Mitte und wird dort zum Lichtpunkt.
                    val fade = if (state.station < 0) 1f - part(now, 0f, 450f) else 1f - grow
                    if (fade > 0f) {
                        val c = Offset(lerp(button.x, center.x, grow), lerp(button.y, center.y, grow * grow))
                        drawCircle(palette[0].copy(alpha = fade), knobSize / 2 * (1f + 0.5f * grow), c)
                        val side = knobSize * 0.42f * (1f + 0.5f * grow)
                        withTransform({ translate(c.x - side / 2, c.y - side / 2); rotate(-300f * grow, Offset(side / 2, side / 2)) }) {
                            with(knob) { draw(Size(side, side), alpha = fade, colorFilter = ColorFilter.tint(colors.onPrimary)) }
                        }
                    }
                    // Sein Auftritt: dasselbe Grün, aus dem Halt heraus und wieder hinein.
                    val green = stage.value
                    if (green > 0f) {
                        if (green < 1f) for (r in 1..2) drawCircle(palette[0].copy(alpha = 0.45f * (1f - green)), reach * green * (1f + r * 0.25f), center, style = Stroke(stroke))
                        drawCircle(palette[0], reach * green, center)
                    }
                    // Ankunft: Grün flutet das Bild, zwei Ringe voraus.
                    val flood = FastOutSlowInEasing.transform(part(finale.value, 0f, 700f))
                    if (flood > 0f) {
                        for (r in 1..2) drawCircle(palette[0].copy(alpha = 0.45f * (1f - flood)), reach * flood * (1f + r * 0.25f), center, style = Stroke(stroke))
                        drawCircle(palette[0], reach * flood, center)
                    }
                    }
                }
            },
        )
        AnimatedContent(
            targetState = if (station < 0) line?.let { stringResource(it) } else said.takeIf { !asking && !ending },
            transitionSpec = {
                (fadeIn(tween(320)) + slideInVertically(spring(dampingRatio = 0.72f, stiffness = 260f)) { it / 2 }) togetherWith
                    (fadeOut(tween(180)) + slideOutVertically(tween(240)) { -it / 3 }) using
                    // Ohne Beschneiden: Ein- und zweizeilige Sätze wechseln sich ab.
                    androidx.compose.animation.SizeTransform(clip = false)
            },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(start = 28.dp, end = 28.dp, bottom = 72.dp),
            contentAlignment = Alignment.Center,
            label = "line",
        ) { text ->
            if (text == null) Spacer(Modifier.fillMaxWidth())
            else Spoken(text, Modifier.fillMaxWidth(), style = if (text.length < 32) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = asking && station > 0,
            enter = fadeIn(tween(300)) + slideInVertically(spring(dampingRatio = 0.8f, stiffness = 260f)) { it / 5 },
            exit = fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.58f).navigationBarsPadding(),
        ) {
            // Beim Ausblenden steht noch die alte Frage da, nicht schon die nächste.
            // Ohne Animationen gibt es kein Ausblenden dazwischen: Dann rückt die Frage hier nach.
            val here = remember { mutableIntStateOf(state.station.coerceIn(0, last)) }
            if (asking) here.intValue = state.station.coerceIn(0, last)
            val shown = here.intValue
            // Oben die Frage, in der Mitte, was sie bedeutet, unten am Daumen die Antworten.
            BoxWithConstraints { val room = maxHeight; Column(Modifier.verticalScroll(rememberScrollState()).shrink(room).heightIn(min = maxHeight).padding(horizontal = 28.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
                val problem = questions.firstNotNullOfOrNull { it.problem }
                if (problem != null) Text(problem, style = MaterialTheme.typography.bodyMedium, color = colors.error, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 10.dp))
                val q = questions.getOrNull(shown)
                var spoken by remember(shown) { mutableStateOf(false) }
                val rest by animateFloatAsState(if (spoken) 1f else 0f, tween(320), label = "rest")
                Spoken(q?.text ?: stringResource(R.string.intro_ready), Modifier, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold) { spoken = true }
                Text(q?.hint ?: stringResource(R.string.intro_ready_text), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp, bottom = 14.dp).graphicsLayer { alpha = rest })
                Box(Modifier.fillMaxWidth().padding(bottom = 12.dp).graphicsLayer { alpha = rest }, contentAlignment = Alignment.Center) { (q?.scene ?: { ReadyScene() })() }
                if (q == null) Button(onClick = { ending = true }, Modifier.fillMaxWidth().height(60.dp).graphicsLayer { alpha = rest; scaleX = 0.9f + 0.1f * rest; scaleY = scaleX }, enabled = !ending) { Text(stringResource(R.string.welcome_autopilot_done), style = MaterialTheme.typography.titleMedium) }
                else AnswerChips(q.options, { palette[legColor(shown, it)] }, rest, shown < answered, asking && spoken) { o, right -> pick(shown, o, right) }
            } }
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = arrived,
            enter = fadeIn(tween(260)) + scaleIn(spring(dampingRatio = 0.55f, stiffness = 220f), initialScale = 0.6f),
            modifier = Modifier.align(Alignment.Center),
        ) {
            // Luft ringsum: Beim Aufploppen schneidet die Einblendung sonst am Rand ab.
            Column(Modifier.padding(horizontal = 24.dp, vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.AutoMode, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(96.dp).graphicsLayer {
                    alpha = 1f - part(landing.value, 0f, 0.3f)
                    rotationZ = 360f * NavMorphEasing.transform(part(finale.value, 300f, FINALE - 400))
                })
                // Fliegt an den Platz, an dem er auf der Startseite steht, und ist dort, bevor das Grün ihn freigibt.
                val flight = { FastOutSlowInEasing.transform(part(landing.value, 0f, 0.62f)) }
                Text(
                    stringResource(R.string.header_autopilot), style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold, maxLines = 1,
                    color = lerp(colors.onPrimary, colors.onSurface, part(landing.value, 0.55f, 0.72f)),
                    modifier = Modifier
                        .onGloballyPositioned { if (landing.value == 0f) word = it.boundsInRoot() }
                        .graphicsLayer {
                            val a = word
                            val b = host.autopilotTitle
                            val f = flight()
                            if (f > 0f && a != null) {
                                if (b == null) alpha = 1f - f else {
                                    scaleX = lerp(1f, b.width / a.width, f); scaleY = scaleX
                                    translationX = (b.center.x - a.center.x) * f
                                    translationY = (b.center.y - a.center.y) * f
                                }
                            }
                        },
                )
                Text(stringResource(R.string.intro_claim), style = MaterialTheme.typography.titleLarge, color = colors.onPrimary, modifier = Modifier.padding(top = 4.dp).graphicsLayer { alpha = 1f - part(landing.value, 0f, 0.3f) })
            }
        }
        androidx.compose.animation.AnimatedVisibility(onStage, enter = fadeIn(tween(200, delayMillis = 420)), exit = fadeOut(tween(200))) {
            questions.firstOrNull()?.let { q -> PilotStage(palette[0], q, now = { pick(0, q.options[0], false) }, later = { pick(0, q.options[1], true) }) }
        }
        if (asking && station > 0) Box(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp)) { CornerButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onClick = back) }
        // Mit Fläche: Dahinter fahren Linien vorbei.
        if (!ending && station != 0 && station < last) FilledTonalButton(onClick = { if (station < 0) hurry = true else ending = true }, Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp)) {
            Text(stringResource(R.string.chat_skip))
        }
    }
}

/**
 * Die Antworten einer Frage als Haltestellen, in beiden Einrichtungen gleich. Links im Raster stellt die Weiche nach
 * links, rechts nach rechts, in der Farbe des Gleises. [filled]: Die eigene Antwort ist gefüllt. [rest] lässt sie erscheinen.
 */
@Composable
internal fun AnswerChips(options: List<Option>, color: (Boolean) -> Color, rest: Float, filled: Boolean, enabled: Boolean, onPick: (Option, Boolean) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), maxItemsInEachRow = 2) {
        options.forEachIndexed { i, o ->
            val right = i % 2 == 1
            StopChip(
                o.label, color(right), { onPick(o, right) },
                Modifier.graphicsLayer { val p = ((rest * (options.size + 2) - i) / 3f).coerceIn(0f, 1f); alpha = p; translationY = (1f - p) * 14.dp.toPx() },
                selected = o.selected && filled, enabled = enabled,
            ) { ChipIcon(o.icon) }
        }
    }
}
