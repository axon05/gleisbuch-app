package io.github.axon05.gleisbuch.app.ui.auth

import io.github.axon05.gleisbuch.app.ui.autopilot.ChipIcon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Visibility
import io.github.axon05.gleisbuch.app.ui.components.LocalMyAvatar
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Commute
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.filled.Park
import io.github.axon05.gleisbuch.app.data.RidePeople
import io.github.axon05.gleisbuch.app.ui.sightings.StopProgress
import io.github.axon05.gleisbuch.app.live.clock
import io.github.axon05.gleisbuch.app.live.minutesUntil
import io.github.axon05.gleisbuch.app.live.railArgb
import io.github.axon05.gleisbuch.app.widget.sampleRide
import kotlin.time.Duration.Companion.minutes
import io.github.axon05.gleisbuch.app.autopilot.Followed
import io.github.axon05.gleisbuch.app.autopilot.TripStop
import io.github.axon05.gleisbuch.app.autopilot.BoardDeparture
import io.github.axon05.gleisbuch.app.autopilot.CandidateTrip
import io.github.axon05.gleisbuch.app.ui.autopilot.lineColor
import io.github.axon05.gleisbuch.app.ui.autopilot.Race
import io.github.axon05.gleisbuch.app.ui.checkin.DepartureRow
import io.github.axon05.gleisbuch.app.ui.posts.LineBadge
import io.github.axon05.gleisbuch.app.ui.posts.LocalRideActions
import io.github.axon05.gleisbuch.app.ui.posts.RideActions
import io.github.axon05.gleisbuch.app.ui.posts.RideCard
import io.github.axon05.gleisbuch.shared.TrwlDepartures
import io.github.axon05.gleisbuch.shared.TrwlDeparture
import io.github.axon05.gleisbuch.shared.TrwlUser
import io.github.axon05.gleisbuch.shared.TrwlData
import io.github.axon05.gleisbuch.shared.TrwlPage
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.app.data.DemoData
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlinx.serialization.json.Json
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.togetherWith
import io.github.axon05.gleisbuch.app.ui.autopilot.railPalette
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import io.github.axon05.gleisbuch.app.ui.autopilot.lens
import io.github.axon05.gleisbuch.app.ui.components.rememberCrowd
import io.github.axon05.gleisbuch.app.ui.components.crowdFace
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.ui.autopilot.beat
import io.github.axon05.gleisbuch.app.ui.autopilot.halt
import io.github.axon05.gleisbuch.app.ui.autopilot.rememberMovingTime
import io.github.axon05.gleisbuch.app.ui.autopilot.roundedLine
import io.github.axon05.gleisbuch.app.ui.components.GleisCard
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.face
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import io.github.axon05.gleisbuch.app.ui.settings.themeNames
import io.github.axon05.gleisbuch.app.ui.theme.GleisbuchTheme
import io.github.axon05.gleisbuch.app.ui.theme.ThemeChoice
import io.github.axon05.gleisbuch.app.ui.theme.gleisbuchBackground
import io.github.axon05.gleisbuch.app.ui.theme.paletteFor
import io.github.axon05.gleisbuch.app.ui.theme.pilotGreen
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Die Bausteine für Anmeldung und erste Fahrt: eine Linie von Halt zu Halt, über die die Kamera fährt, und die kleinen
 * Szenen, die an den Halten spielen.
 */

private class FilmTrack(points: List<Offset>, unit: Float) {
    val path: Path = roundedLine(points.map { it * unit }, unit * 0.09f)
    val measure = PathMeasure().apply { setPath(path, false) }
    fun at(f: Float) = measure.getPosition(measure.length * f)
}

/** Ein Abschnitt: beide Gleise, je einmal zum nächsten Halt und einmal aus dem Bild hinaus, dazu die Linien, die ihn kreuzen. */
private class FilmLeg(val taken: List<FilmTrack>, val away: List<FilmTrack>, val cross: List<FilmTrack>)

/** Wo die Kamera steht: 1.5 ist auf halbem Weg vom zweiten zum dritten Halt. [far] geht bei Sprüngen über mehrere Halte auf 1. */
internal class FilmWay(start: Int) {
    val at = Animatable(start.toFloat())
    val far = Animatable(0f)
    suspend fun go(to: Int, ms: Int): Unit = kotlinx.coroutines.coroutineScope {
        // Über mehrere Halte hinweg bleibt die Kamera oben, sonst würde sie bei jedem wackeln.
        if (abs(to - at.value) > 1.2f) launch { far.animateTo(1f, tween(ms / 3)); far.animateTo(0f, tween(ms / 2, ms / 6)) }
        at.animateTo(to.toFloat(), tween(ms, easing = NavMorphEasing))
    }
}

/** Farbe des Gleises, das von Halt [i] nach links oder rechts führt. Die Antworten dort tragen dieselbe. */
internal fun turnColor(rail: List<Color>, i: Int, right: Boolean) = rail[(i + if (right) 2 else 1) % rail.size]

/** An der Frage, wer deine Fahrten sieht, ist links immer grün, in jedem Design. Rechts steht dann nie ein zweites Grün. */
internal fun askColor(rail: List<Color>, green: Color, i: Int, right: Boolean): Color =
    if (!right) green else rail.indices.map { rail[(i + 1 + it) % rail.size] }.firstOrNull { !(it.green > it.red * 1.12f && it.green > it.blue * 1.08f) } ?: rail[i % rail.size]

/**
 * Eine Linie mit [stops] Halten und einer Weiche nach jedem, gebaut wie der erste Auftritt des Autopiloten: dieselben
 * Gleise, dieselbe Kamera, dieselbe Linse. [turns]: welche Weichen nach rechts stehen, ein Bit je Halt.
 * [ask], [pilot]: An diesen Halten führt links immer Grün ([askColor]).
 * An der Stelle der Kamera steht [me], sonst ein Lichtpunkt. [focus] ist seine Höhe im Bild; mit [open] (0 bis 1) rückt
 * er unterwegs in die Mitte, und das Netz füllt den ganzen Schirm.
 */
@Composable
internal fun RideFilm(way: FilmWay, stops: Int, me: ImageBitmap?, focus: Float, modifier: Modifier = Modifier, turns: Int = 0b0110, ask: Int = -1, pilot: Int = -1, open: () -> Float = { 0f }) {
    val colors = MaterialTheme.colorScheme
    val palette = railPalette().map { animateColorAsState(it, tween(500), label = "line").value }
    val ground by animateColorAsState(colors.background, tween(500), label = "ground")
    val green = pilotGreen()
    fun side(i: Int, right: Boolean) = if (i == ask || i == pilot) askColor(palette, green, i, right) else turnColor(palette, i, right)
    val time = rememberMovingTime(full = true)
    val crowd = rememberCrowd(4)
    val birth = remember { Animatable(0f) }
    LaunchedEffect(Unit) { birth.animateTo(1f, tween(1_600, easing = NavMorphEasing)) }
    val width = remember { mutableIntStateOf(0) }
    val legs = remember(width.intValue, stops) {
        val u = width.intValue.toFloat()
        if (u <= 0f) emptyList() else List(stops) { i ->
            val from = Offset(0f, -LEG * i)
            val s = if (i % 2 == 0) 1f else -1f
            fun both(shape: (Int) -> List<Offset>) = listOf(-1, 1).map { side -> FilmTrack(shape(side).map { it + from }, u) }
            FilmLeg(both(::branch), both(::away), listOf(
                FilmTrack(listOf(Offset(-2.2f * s, 0.17f), Offset(-0.32f * s, 0.17f), Offset(-0.15f * s, 0f), Offset(2.2f * s, 0f)).map { it + from }, u),
                FilmTrack(listOf(Offset(2.2f * s, -1.62f), Offset(-2.2f * s, -1.62f)).map { it + from }, u),
            ))
        }
    }
    fun pace(): Float = (sin(PI.toFloat() * (way.at.value % 1f)) * 1.8f).coerceIn(0f, 1f) * (1f - way.far.value)
    Box(modifier.fillMaxSize().clipToBounds()) {
    Canvas(Modifier.fillMaxSize().lens { 0.12f * pace() }) {
        if (width.intValue != size.width.roundToInt()) width.intValue = size.width.roundToInt()
        if (legs.isEmpty()) return@Canvas
        val u = size.width
        val w = u * 0.034f
        val at = way.at.value.coerceIn(0f, stops - 1f)
        val k = at.toInt().coerceAtMost(stops - 2)
        val f = at - k
        fun right(i: Int) = if (turns shr i and 1 == 1) 1 else 0
        val rail = legs[k].taken[right(k)]
        val len = rail.measure.length
        val here = rail.at(f)
        val rush = sin(PI.toFloat() * f).coerceAtLeast(0f) * (1f - way.far.value)
        val ahead = rail.measure.getPosition((len * f + u * 0.22f).coerceAtMost(len))
        val behind = rail.measure.getPosition((len * f - u * 0.22f).coerceAtLeast(0f))
        val eye = here + (ahead - here) * rush
        // Am Halt etwas zurück, dazwischen nah heran; bei weiten Sprüngen von oben.
        val zoom = lerp(lerp(4f, 1f, birth.value) + 0.6f * pace(), 0.5f, way.far.value)
        val turn = lerp(-24f, 0f, birth.value) - (ahead - behind).let { kotlin.math.atan2(it.x, -it.y) * 180f / PI.toFloat() } * 0.6f * rush
        val center = Offset(size.width / 2, size.height * lerp(focus, 0.46f, open()))
        val t = time()
        withTransform({ translate(center.x - eye.x, center.y - eye.y); rotate(turn, eye); scale(zoom, zoom, eye) }) {
            fun line(track: FilmTrack, color: Color, wide: Float, glow: Boolean) {
                if (glow) drawPath(track.path, color.copy(alpha = 0.22f), style = Stroke(wide * 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(track.path, ground, style = Stroke(wide * 1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(track.path, color, style = Stroke(wide, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            /** Auf jeder Linie fährt jemand aus deinem Kreis mit; sein Bild bleibt aufrecht. */
            fun vehicles(track: FilmTrack, color: Color, count: Int, shift: Float, who: ImageBitmap?) {
                for (v in 0 until count) {
                    val p = track.at((t / 11f + v / count.toFloat() + shift) % 1f)
                    if (v == 0 && who != null) rotate(-turn, p) { face(who, p, w * 1.05f, color) }
                    else { drawCircle(Color.White.copy(alpha = 0.28f), w * 0.9f, p); drawCircle(Color.White, w * 0.32f, p) }
                }
            }
            drawLine(palette[0], Offset(0f, 0f), Offset(0f, 2.4f * u), w * 1.7f, StrokeCap.Round)
            for (i in (k + 1).coerceAtMost(stops - 1) downTo (k - 1).coerceAtLeast(0)) {
                val leg = legs[i]
                val cross = palette[(i + 3) % palette.size]
                leg.cross.forEachIndexed { n, c -> line(c, cross, w, false); vehicles(c, cross, 5, i * 0.21f + n * 0.4f, crowd[(i * 2 + n) % crowd.size]) }
                if (i == stops - 1) continue
                // Unterwegs ist das gewählte Gleis breit und führt weiter, das andere zweigt ab.
                val decided = at > i
                // Erst beide Säume, dann beide Farben: So laufen die Gleise an der Weiche glatt zusammen.
                for (n in 0..1) drawPath(leg.away[n].path, ground, style = Stroke(w * 1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                for (which in listOf(1 - right(i), right(i))) {
                    val taken = decided && which == right(i)
                    val track = if (taken) leg.taken[which] else leg.away[which]
                    val color = side(i, which == 1)
                    if (taken) line(track, color, w * 1.7f, true) else drawPath(track.path, color, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    vehicles(track, color, 5, which * 0.1f, null)
                }
            }
            for (i in (k - 1).coerceAtLeast(0)..(k + 1).coerceAtMost(stops - 1)) {
                val c = Offset(0f, -LEG * i * u)
                for (p in listOf(c, c - Offset(0f, 1.62f * u))) { drawCircle(ground, w * 1.35f, p); drawCircle(Color.White, w * 1.05f, p) }
            }
            // Schweif in Fahrt.
            if (rush > 0.01f) for (n in 24 downTo 1) {
                val p = rail.measure.getPosition((len * f - n * u * 0.022f * rush).coerceAtLeast(0f))
                drawCircle(Color.White.copy(alpha = 0.32f * rush * (1f - n / 25f)), w * (1.15f - n * 0.03f), p)
            }
            val own = side(k, right(k) == 1)
            drawCircle(own.copy(alpha = 0.35f), w * 2.3f * (1f + 0.12f * sin(t * 6.2f)), here)
            if (me != null) rotate(-turn, here) { face(me, here, w * 1.55f, own) } else drawCircle(Color.White, w, here)
        }
    }
    // Unter dem Halt beginnt die Schrift: Dort läuft das Netz weich aus. Unterwegs reicht es bis unten.
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - open() }.background(Brush.verticalGradient(0f to ground.copy(alpha = 0.6f), 0.08f to ground.copy(alpha = 0f), focus + 0.03f to ground.copy(alpha = 0f), focus + 0.085f to ground, 1f to ground)))
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = open() }.background(Brush.verticalGradient(0.70f to ground.copy(alpha = 0f), 0.82f to ground.copy(alpha = 0.92f), 1f to ground)))
    }
}

@Composable
private fun Face(url: String, size: Dp, ring: Color, modifier: Modifier = Modifier) = Box(
    modifier.size(size).clip(CircleShape).background(Color.White).border(2.dp, ring, CircleShape).padding(3.dp).clip(CircleShape),
) { AsyncImage(url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }

/** Läuft in Schritten von 0 bis [steps] - 1, dann von vorn. Ohne Animationen steht der letzte Schritt. */
@Composable
private fun rememberScript(steps: Int, ms: Long, hold: Long = 1_800): Int {
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        if (kotlinx.coroutines.currentCoroutineContext()[androidx.compose.ui.MotionDurationScale]?.scaleFactor == 0f) { step = steps - 1; return@LaunchedEffect }
        while (true) { beat(if (step == steps - 1) hold else ms); step = (step + 1) % steps }
    }
    return step
}

/** Beispielfahrten für die Vorschauen: dieselben erfundenen wie im Demo-Modus, mit Bildern aus der App. */
private class Samples(german: Boolean) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val demo = DemoData(german)
    private inline fun <reified T> read(path: String): T =
        json.decodeFromString(demo.answer("https://demo.invalid/api/v1/$path".toHttpUrl()).replace("https://demo.invalid/avatars/", "file:///android_asset/demo/"))

    val rides: List<TrwlStatus> = read<TrwlPage<TrwlStatus>>("dashboard").data
    val board: List<TrwlDeparture> = read<TrwlDepartures>("station/1/departures").data
    val likers: List<TrwlUser> = read<TrwlData<List<TrwlUser>>>("status/103/likes").data
    val station: Long = board.first().station.id

    /** Die eigene Fahrt, so verschoben, dass sie zur ersten Zeile der Tafel passt: Sie fährt gleich erst ab. */
    val mine: TrwlStatus = run {
        val raw = demo.answer("https://demo.invalid/api/v1/status/101".toHttpUrl()).replace("https://demo.invalid/avatars/", "file:///android_asset/demo/")
        val first = json.decodeFromString<TrwlData<TrwlStatus>>(raw).data
        val by = kotlin.time.Instant.parse(board.first().plannedWhen!!) - kotlin.time.Instant.parse(first.checkin.origin.departurePlanned!!)
        val moved = Regex("\"\\d{4}-\\d\\d-\\d\\dT[^\"]+\"").replace(raw) { m -> "\"" + (kotlin.time.Instant.parse(m.value.trim('"')) + by) + "\"" }
        json.decodeFromString<TrwlData<TrwlStatus>>(moved).data.copy(body = null, tags = emptyList(), likes = 0, createdAt = kotlin.time.Clock.System.now().toString())
    }
}

@Composable
private fun rememberSamples(): Samples {
    val german = LocalConfiguration.current.locales[0].language == "de"
    return remember(german) { Samples(german) }
}

/** Zeigt einen echten Baustein der App, nur zum Ansehen: Tippen geht ins Leere, Wischen gehört weiter dem Bildschirm. [scale] macht ihn kleiner. */
@Composable
private fun Showcase(modifier: Modifier = Modifier, scale: Float = 1f, content: @Composable () -> Unit) {
    Box(
        modifier.clearAndSetSemantics { }.layout { m, c ->
            val p = m.measure(c.copy(minWidth = 0, maxWidth = (c.maxWidth / scale).roundToInt(), minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
            layout((p.width * scale).roundToInt(), (p.height * scale).roundToInt()) { p.placeWithLayer(0, 0) { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f) } }
        },
    ) {
        content()
        Box(Modifier.matchParentSize().pointerInput(Unit) { })
    }
}

/** Einchecken von Hand mit der echten Abfahrtstafel: Eine Zeile wird getippt, daraus wird die Fahrt im Feed. */
@Composable
internal fun CheckinScene(modifier: Modifier = Modifier) {
    val samples = rememberSamples()
    val step = rememberScript(6, 1_000, 2_600)
    val now = remember { kotlin.time.Clock.System.now() }
    val mine = samples.mine
    androidx.compose.animation.AnimatedContent(
        step >= 3, modifier.height(258.dp),
        transitionSpec = { (fadeIn(tween(420, delayMillis = 160)) + scaleIn(tween(520, easing = NavMorphEasing), 0.9f)) togetherWith androidx.compose.animation.fadeOut(tween(240)) }, contentAlignment = Alignment.Center, label = "checkin",
    ) { done ->
        if (done) Showcase(scale = 0.9f) { RideCard(mine, onAuthor = {}) }
        // Die Tafel rückt links um den Platz ihres Gleises ein; hier steht sie frei.
        else Showcase(Modifier.requiredWidth(LocalConfiguration.current.screenWidthDp.dp.coerceAtMost(500.dp)).offset(x = (-16).dp)) {
            Column {
                samples.board.take(3).forEachIndexed { i, d ->
                    val press by animateFloatAsState(if (step >= 1 && i == 0) 1f else 0f, tween(260), label = "press")
                    val rest by animateFloatAsState(if (step >= 1 && i != 0) 0.35f else 1f, tween(400), label = "rest")
                    Box(Modifier.graphicsLayer { alpha = rest; scaleX = 1f - 0.03f * press; scaleY = scaleX }) { DepartureRow(d, samples.station, now) { } }
                }
            }
        }
    }
}

/** Der Autopilot wägt ab: das echte Rennen der Kandidaten, bis einer übrig bleibt. */
@Composable
internal fun AutopilotScene(modifier: Modifier = Modifier, small: Boolean = false) {
    val step = rememberScript(6, 1_100, 2_400)
    val trips = remember {
        val now = kotlin.time.Clock.System.now()
        listOf(Triple("RE 5", "regional", "Koblenz Hbf"), Triple("S11", "suburban", "Düsseldorf Hbf"), Triple("ICE 847", "nationalExpress", "Berlin Hbf")).mapIndexed { i, (line, product, to) ->
            CandidateTrip(BoardDeparture(id = "film-$i", line = line, planned = now - (3 - i).minutes, product = product), listOf(TripStop(1, "Köln Hbf", null), TripStop(2, to, null)), 0)
        }
    }
    val shares = listOf(listOf(0.34, 0.46, 0.68, 1.0, 1.0, 1.0), listOf(0.36, 0.32, 0.22, 0.0, 0.0, 0.0), listOf(0.30, 0.22, 0.10, 0.0, 0.0, 0.0))
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Fester Platz: Fallen Kandidaten weg, rückt sonst alles darunter nach.
        Box(Modifier.fillMaxWidth().height(if (small) 142.dp else 206.dp), contentAlignment = Alignment.Center) {
            Showcase(scale = if (small) 0.7f else 1f) { Race(trips.mapIndexed { i, t -> Followed(t, 1.0, confidence = shares[i][step]) }, { line, _ -> lineColor(line) }, if (step >= 4) setOf("film-1", "film-2") else emptySet()) }
        }
        val said = when { step < 3 -> R.string.film_pilot_listens; step == 3 -> R.string.film_pilot_found; else -> R.string.film_checked_in }
        if (!small) Text(stringResource(said), Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = if (step >= 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
    }
}

/** Der Feed: eine echte Fahrtkarte, samt Text und Herzen. */
@Composable
internal fun FriendsScene(modifier: Modifier = Modifier) {
    val samples = rememberSamples()
    val step = rememberScript(4, 1_300, 2_600)
    val ride = remember(samples) { samples.rides.first { it.id == 103L } }
    val people = remember(samples) { RidePeople(likers = samples.likers) }
    val actions = remember(people) { RideActions(open = {}, like = { _, _ -> }, people = { people }, known = { people }, user = { error("preview") }, follow = { _, _ -> }, me = { null }) }
    CompositionLocalProvider(LocalRideActions provides actions) {
        // Das Herz geht an, wie wenn jemand es antippt.
        Showcase(modifier, scale = 0.8f) { RideCard(ride.copy(liked = step >= 2, likes = if (step >= 2) 12 else 11, tags = emptyList()), onAuthor = {}) }
    }
}

/** Wer zusieht: rund um den eigenen Halt stehen mehr oder weniger Leute, je nach Sichtbarkeit bei Träwelling. */
@Composable
internal fun AudienceScene(visibility: Int?, me: String?, modifier: Modifier = Modifier) = androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) {
    // Auf schmalen Handys rücken alle fünf zusammen, statt den Letzten zu quetschen.
    val k = (maxWidth / 346.dp).coerceAtMost(1f)
    val count = when (visibility) { 0 -> 4; 4 -> 3; 1, 2 -> 2; 5 -> 1; 3 -> 0; else -> 0 }
    val line = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        for (slot in listOf(2, 0, -1, 1, 3)) {
            if (slot < 0) { if (me != null) Face(me, 82.dp * k, line, Modifier.padding(horizontal = 4.dp * k)) else Box(Modifier.padding(horizontal = 10.dp).size(44.dp).background(line, CircleShape).padding(7.dp).background(Color.White, CircleShape)); continue }
            val on by animateFloatAsState(if (slot < count) 1f else 0f, tween(420, delayMillis = slot * 70, easing = NavMorphEasing), label = "guest")
            Face(crowdFace(slot), 56.dp * k, line, Modifier.padding(horizontal = 4.dp * k).graphicsLayer { alpha = 0.12f + 0.88f * on; scaleX = 0.8f + 0.2f * on; scaleY = scaleX })
        }
    }
}

/** Was andere mit dem Tag sehen: eine Fahrt im Feed, an der "Gleisbuch Autopilot" hängt. */
@Composable
internal fun TagScene() {
    val step = rememberScript(3, 900, 2_600)
    val on by animateFloatAsState(if (step >= 1) 1f else 0f, androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 300f), label = "tag")
    Showcase(Modifier.fillMaxWidth()) {
        GleisCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LineBadge("RE 5", null, null, "regional", null)
                    Text("Koblenz Hbf", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Row(
                    Modifier.graphicsLayer { alpha = on.coerceIn(0f, 1f); scaleX = 0.7f + 0.3f * on; scaleY = scaleX; transformOrigin = TransformOrigin(0f, 0.5f) }
                        .clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Icon(Icons.Filled.AutoMode, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                    Text("Gleisbuch Autopilot", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
    }
}

/** Eine Bahn voller Leute: Zwei fragen sich kurz, welche Linie das ist, und dann wissen es alle. */
@Composable
internal fun RidersScene() {
    val colors = MaterialTheme.colorScheme
    val time = rememberMovingTime(full = true)
    val step = rememberScript(4, 1_300, 2_600)
    val sure by animateColorAsState(if (step >= 3) colors.primary else colors.surfaceContainerHighest, tween(500), label = "sure")
    val me = LocalMyAvatar.current
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        // Was sie sich zurufen, über ihren Fenstern.
        Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.Bottom) {
            Call("S11?", step in 1..2, Modifier.weight(1f), Alignment.CenterStart)
            Call(stringResource(R.string.riders_yes), step == 2, Modifier.weight(1f), Alignment.CenterEnd)
        }
        Box(Modifier.fillMaxWidth().height(100.dp)) {
            Canvas(Modifier.matchParentSize()) {
                val body = size.height - 16.dp.toPx()
                val r = androidx.compose.ui.geometry.CornerRadius(28.dp.toPx())
                // Schwellen ziehen vorbei: Sie fahren.
                val gap = 26.dp.toPx()
                val shift = (time() * 70.dp.toPx()) % gap
                var x = -shift
                while (x < size.width) { drawLine(colors.outlineVariant, Offset(x, size.height - 4.dp.toPx()), Offset(x + 13.dp.toPx(), size.height - 4.dp.toPx()), 4.dp.toPx(), StrokeCap.Round); x += gap }
                drawRoundRect(sure, Offset.Zero, androidx.compose.ui.geometry.Size(size.width, body), r)
                for (at in listOf(0.16f, 0.27f, 0.73f, 0.84f)) { drawCircle(colors.background, 9.dp.toPx(), Offset(size.width * at, body)); drawCircle(colors.onSurfaceVariant, 6.dp.toPx(), Offset(size.width * at, body)) }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                for (i in 0..3) {
                    if (i == 2) Box(Modifier.width(62.dp).height(30.dp).clip(RoundedCornerShape(9.dp)).background(colors.background), contentAlignment = Alignment.Center) {
                        androidx.compose.animation.Crossfade(step >= 3, animationSpec = tween(400), label = "sign") { Text(if (it) "S11" else "…", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = colors.onBackground) }
                    }
                    // Wer gerade ruft, hüpft ein wenig.
                    val hop by animateFloatAsState(if (step == 1 && i == 0 || step == 2 && i == 3) 1f else 0f, androidx.compose.animation.core.spring(dampingRatio = 0.4f, stiffness = 300f), label = "hop")
                    Face(if (i == 0 && me != null) me else crowdFace(if (me != null) i - 1 else i), 52.dp, if (step >= 3) colors.primary else colors.outlineVariant, Modifier.graphicsLayer { translationY = -7.dp.toPx() * hop; scaleX = 1f + 0.06f * hop; scaleY = scaleX })
                }
            }
        }
    }
}

/** Eine kleine Sprechblase, die aufspringt. */
@Composable
private fun Call(text: String, shown: Boolean, modifier: Modifier, side: Alignment) = Box(modifier.fillMaxSize(), contentAlignment = side) {
    androidx.compose.animation.AnimatedVisibility(shown, enter = scaleIn(androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 380f), 0.3f) + fadeIn(tween(140)), exit = androidx.compose.animation.fadeOut(tween(240))) {
        Text(text, Modifier.clip(RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)).background(MaterialTheme.colorScheme.onBackground).padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.background)
    }
}

/** So geht es ab jetzt: einmal starten, einsteigen, aussteigen. */
@Composable
internal fun ReadyScene() {
    val colors = MaterialTheme.colorScheme
    val step = rememberScript(4, 900, 2_000)
    val reach by animateFloatAsState((step - 1).coerceIn(0, 2) / 2f, tween(800, easing = NavMorphEasing), label = "reach")
    Row(
        Modifier.fillMaxWidth().drawBehind {
            val y = 28.dp.toPx()
            val a = size.width / 6
            val b = size.width * 5 / 6
            drawLine(colors.primary.copy(alpha = 0.25f), Offset(a, y), Offset(b, y), 8.dp.toPx(), StrokeCap.Round)
            drawLine(colors.primary, Offset(a, y), Offset(a + (b - a) * reach, y), 8.dp.toPx(), StrokeCap.Round)
        },
    ) {
        listOf(Icons.Filled.PlayArrow to R.string.ready_start, Icons.Filled.Train to R.string.ready_ride, Icons.Filled.Flag to R.string.ready_exit).forEachIndexed { i, (icon, label) ->
            val on by animateColorAsState(if (step > i) colors.primary else colors.surfaceContainerHighest, tween(400), label = "on")
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(56.dp).background(colors.background, CircleShape).padding(4.dp).background(on, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = if (step > i) colors.onPrimary else colors.onSurfaceVariant, modifier = Modifier.size(26.dp))
                }
                Text(stringResource(label), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Das App-Icon wie auf dem Startbildschirm. */
@Composable
internal fun AppIcon(size: Dp, modifier: Modifier = Modifier) = Box(modifier.size(size).clip(RoundedCornerShape(size * 0.27f)), contentAlignment = Alignment.Center) {
    // Androids Symbole haben ringsum Rand für die Maske: Sichtbar sind 72 von 108 Teilen.
    for (layer in listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground)) {
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(layer), contentDescription = null, modifier = Modifier.requiredSize(size * 1.5f))
    }
}

/** Darunter ist ein Handy klein: Dann rückt alles etwas enger. */
internal val SMALL = 700.dp

/** Verkleinert den Inhalt, bis er in [room] passt, höchstens auf 62 %. Was dann noch fehlt, lässt sich scrollen. */
internal fun Modifier.shrink(room: Dp) = layout { measurable, constraints ->
    val p = measurable.measure(constraints)
    val s = if (p.height == 0) 1f else (room.toPx() / p.height).coerceIn(0.62f, 1f)
    layout(p.width, (p.height * s).roundToInt()) { p.placeWithLayer(0, 0) { scaleX = s; scaleY = s; transformOrigin = TransformOrigin(0.5f, 0f) } }
}

/** So lange wartet ein Karussell nach der letzten Berührung, bis es von selbst weiterdreht. */
internal const val RESUME = 5_000L
