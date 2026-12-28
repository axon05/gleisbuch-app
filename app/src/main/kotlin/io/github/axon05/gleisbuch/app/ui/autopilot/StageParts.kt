package io.github.axon05.gleisbuch.app.ui.autopilot

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Pending
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.autopilot.CheckInProblem
import io.github.axon05.gleisbuch.app.autopilot.CandidateTrip
import io.github.axon05.gleisbuch.app.autopilot.JourneyState
import io.github.axon05.gleisbuch.app.autopilot.Leg
import io.github.axon05.gleisbuch.app.autopilot.TripStop
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics

/** Noch nicht sicher, oder etwas klemmt. Nie Rot: Verloren ist dann noch nichts. */
internal val AMBER = Color(0xFFFFB300)

/**
 * Was auf der Bühne gerade passiert ist, damit jede Wendung genau einmal groß erscheint. Kommt man nur auf die Seite
 * zurück, war alles schon: Dann bleibt es still. Wird beim Zeichnen gefragt, nicht beobachtet.
 */
internal class StageCues(private val clock: () -> Long = SystemClock::elapsedRealtime) {
    private var last: JourneyState? = null
    private var ride: Pair<Int, CandidateTrip>? = null
    private var wasTunnel = false
    private var foundAt = NEVER
    private var backAt = NEVER
    private var leftAt = NEVER
    private var stationAt = NEVER
    private var stationId: Long? = null
    private var settledId: String? = null
    private var settledAt = NEVER

    /** Die Linie, für die der Autopilot den Check-in hielt, bevor er sich berichtigt hat. */
    var corrected: String? = null
        private set
    /** Die Fahrt, aus der man gerade ausgestiegen ist: Sie fährt auf der Karte ohne einen weiter. */
    var left: Leg? = null
        private set

    val sinceFound: Long get() = clock() - foundAt
    val sinceBack: Long get() = clock() - backAt
    val sinceLeft: Long get() = clock() - leftAt
    val sinceStation: Long get() = clock() - stationAt

    fun see(state: JourneyState?) {
        val before = last
        if (state === before) return
        last = state
        if (state == null) { ride = null; left = null; stationId = null; wasTunnel = false; return }
        val leg = (state as? JourneyState.OnTrain)?.leg ?: (state as? JourneyState.WhichExit)?.leg
        if (leg != null && leg.trip.departure.id != ride?.second?.departure?.id) {
            if (before != null) {
                foundAt = clock()
                // Derselbe Abschnitt, andere Fahrt: Er lag daneben und hat es gemerkt.
                corrected = ride?.takeIf { it.first == state.legs.size }?.second?.departure?.line
            }
            ride = state.legs.size to leg.trip
        }
        if (state is JourneyState.Changing && (before is JourneyState.OnTrain || before is JourneyState.WhichExit)) { left = state.legs.lastOrNull(); leftAt = clock() }
        val tunnel = (state as? JourneyState.OnTrain)?.inTunnel == true
        if (wasTunnel && !tunnel && state is JourneyState.OnTrain) backAt = clock()
        wasTunnel = tunnel
        val station = (state as? JourneyState.Waiting)?.station?.id
        if (station != null && station != stationId && before != null) stationAt = clock()
        if (station != null) stationId = station
    }

    /** Seit wann feststeht, dass [id] stimmt und eingecheckt ist, in Millisekunden. War es beim Öffnen schon so: längst. */
    fun settled(id: String): Long {
        if (settledId != id) { settledId = id; settledAt = if (foundAt == NEVER) NEVER else clock() }
        return clock() - settledAt
    }

    private companion object { const val NEVER = -1_000_000_000L }
}

/* ---------------------------------------------------------------- Text */

/** Warum Träwelling den Check-in nicht genommen hat, so genau wie bekannt. */
@Composable
private fun reason(problem: CheckInProblem): String = when (problem) {
    is CheckInProblem.Overlap -> if (problem.lines.isEmpty()) stringResource(R.string.say_overlap_unknown)
        else stringResource(R.string.say_overlap, problem.lines.joinToString(", "))
    CheckInProblem.Offline -> stringResource(R.string.say_check_in_offline)
    CheckInProblem.Pause -> stringResource(R.string.checkin_error_rate)
    CheckInProblem.SignedOut -> stringResource(R.string.say_check_in_signed_out)
    is CheckInProblem.Down -> stringResource(R.string.say_check_in_down, problem.status)
    is CheckInProblem.Refused -> stringResource(R.string.say_check_in_refused, problem.status)
    CheckInProblem.Unknown -> stringResource(R.string.say_check_in_failed)
}

/** Der eine Satz, den der Autopilot unterwegs zu sagen hat. Hat sich nichts geändert, schweigt er. */
private data class Line(val text: String, val tint: Color, val icon: ImageVector, val detail: String? = null, val retry: Boolean = false)

@Composable
internal fun RideLine(s: JourneyState.OnTrain, cues: StageCues, doubtful: Boolean, failed: CheckInProblem?, onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val name = s.leg.trip.departure.line
    val booked = s.leg.statusId != null
    val settled = booked && s.recognized
    val line = when {
        failed != null -> Line(reason(failed), AMBER, Icons.Filled.Error, retry = true)
        cues.sinceFound < 3_200 -> Line(
            cues.corrected?.let { stringResource(R.string.say_corrected, name) }
                ?: stringResource(if (s.recognized) R.string.say_recognized else R.string.say_probably, name),
            if (s.recognized) colors.primary else AMBER, if (s.recognized) Icons.Filled.CheckCircle else Icons.Filled.Pending,
        )
        // "Eingecheckt" heißt es erst, wenn Träwelling geantwortet hat.
        !booked -> Line(stringResource(R.string.say_checking_in), AMBER, Icons.Filled.Pending)
        doubtful -> Line(stringResource(R.string.say_doubt), AMBER, Icons.Filled.Pending)
        s.inTunnel -> Line(stringResource(R.string.say_tunnel), AMBER, Icons.Filled.Pending)
        cues.sinceBack < 3_500 -> Line(stringResource(R.string.say_back), colors.primary, Icons.Filled.CheckCircle)
        !s.recognized -> Line(
            stringResource(R.string.autopilot_provisional, (s.confidence * 100).toInt().coerceIn(0, 98)), AMBER, Icons.Filled.Pending,
            s.passed.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.autopilot_passed_on_time, it.takeLast(2).joinToString(", ")) },
        )
        settled && cues.settled(s.leg.trip.departure.id) < 7_000 -> Line(stringResource(R.string.say_checked_in), colors.primary, Icons.Filled.CheckCircle)
        else -> null
    }
    // Beim Zuklappen den letzten Satz stehen lassen, sonst klappt eine leere Zeile zu.
    var shown by remember { mutableStateOf(line) }
    if (line != null) shown = line
    AnimatedVisibility(line != null, enter = fadeIn(tween(500)) + expandVertically(tween(500)), exit = fadeOut(tween(400)) + shrinkVertically(tween(500))) {
        val l = shown ?: return@AnimatedVisibility
        // Bestätigt: Das Bernstein füllt sich von links mit Grün.
        val green by animateFloatAsState(if (l.tint == AMBER) 0f else 1f, tween(900, easing = NavMorphEasing), label = "sure")
        val brush = Brush.horizontalGradient(0f to colors.primary, (green - 0.001f).coerceAtLeast(0f) to colors.primary, green to AMBER, 1f to if (green >= 1f) colors.primary else AMBER)
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
            Icon(l.icon, contentDescription = null, tint = if (green > 0.05f) colors.primary else AMBER, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f, fill = false)) {
                Text(l.text, style = MaterialTheme.typography.titleSmall.copy(brush = brush), fontWeight = FontWeight.Bold)
                l.detail?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant) }
                if (l.retry) TextButton(onClick = onRetry, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text(stringResource(R.string.say_try_again)) }
            }
        }
    }
}

/** Solange Träwelling nicht geantwortet hat, läuft ein Licht um das Linienschild; klemmt es, steht der Rand still in Bernstein. */
internal fun Modifier.pendingRing(pending: Boolean, failed: Boolean, time: () -> Float): Modifier = if (!pending && !failed) this else drawWithContent {
    drawContent()
    val gap = 3.dp.toPx()
    val outline = Path().apply { addRoundRect(RoundRect(size.toRect().inflate(gap), CornerRadius(7.dp.toPx()))) }
    if (failed) drawPath(outline, AMBER, style = Stroke(2.dp.toPx())) else {
        drawPath(outline, AMBER.copy(alpha = 0.25f), style = Stroke(2.dp.toPx()))
        val m = PathMeasure().apply { setPath(outline, true) }
        val at = (time() * 0.7f % 1f) * m.length
        val run = m.length * 0.28f
        val part = Path()
        m.getSegment(at, minOf(at + run, m.length), part, true)
        if (at + run > m.length) m.getSegment(0f, at + run - m.length, part, true)
        drawPath(part, AMBER, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}

/* ---------------------------------------------------------------- Weiche */

/** Ein Gleis der Weiche: eine Antwort in ihrer Farbe. [share]: wie wahrscheinlich, 0..1, danach richtet sich die Breite. */
internal class Track(val key: Any, val color: Color, val share: Float? = null, val onPick: () -> Unit, val content: @Composable RowScope.() -> Unit)

/**
 * Eine Entscheidung als Weiche: Die Linie kommt aus dem Plan (oder beginnt an der Frage, [fromPlan] false) und teilt sich
 * in ein Gleis je Antwort. Gleis und Antwort haben dieselbe Farbe, nichts ist vorausgewählt.
 */
@Composable
internal fun Fork(title: String, hint: String?, tracks: List<Track>, modifier: Modifier = Modifier, fromPlan: Boolean = true, big: Boolean = false, picked: Any? = null, footer: @Composable () -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    var root by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var station by remember { mutableStateOf(0f) }
    val rows = remember { mutableStateMapOf<Any, Offset>() }
    val grown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { beat(250); grown.animateTo(1f, tween(1_000, easing = NavMorphEasing)) }
    // Gewählt: Ein Licht fährt über das Gleis, die anderen treten zurück.
    val chosen = remember { Animatable(0f) }
    LaunchedEffect(picked) { if (picked == null) chosen.snapTo(0f) else chosen.animateTo(1f, tween(420, easing = NavMorphEasing)) }
    fun at(c: LayoutCoordinates): androidx.compose.ui.geometry.Rect? = root?.takeIf { it.isAttached && c.isAttached }?.localBoundingBoxOf(c, clipBounds = false)
    Box(modifier.fillMaxWidth().onGloballyPositioned { root = it }) {
        Canvas(Modifier.matchParentSize().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }) {
            if (station <= 0f) return@Canvas
            val x = 13.dp.toPx()
            val stroke = 6.dp.toPx()
            val turn = 16.dp.toPx()
            val bend = LEAD.toPx() * 0.42f
            val head = if (fromPlan) listOf(Offset(size.width / 2, 0f), Offset(size.width / 2, bend), Offset(x, bend)) else listOf(Offset(x, station))
            // Das fernste Gleis zuerst: So liegt oben auf dem gemeinsamen Stück immer das, was als Nächstes abzweigt.
            // Alle Säume vor allen Farben, sonst hätte jede Abzweigung eine schwarze Lücke.
            for (seam in listOf(true, false)) tracks.asReversed().forEach { t ->
                val end = rows[t.key] ?: return@forEach
                val path = roundedLine(head + listOf(Offset(x, end.y - turn), Offset(x + turn, end.y), end), turn * 0.8f)
                val m = PathMeasure().apply { setPath(path, false) }
                val part = Path().also { m.getSegment(0f, m.length * grown.value, it, true) }
                val w = stroke * (t.share?.let { 0.45f + 0.75f * it.coerceIn(0f, 1f) } ?: 1f)
                val dim = if (picked == null || t.key == picked) 1f else 1f - 0.85f * chosen.value
                if (seam) {
                    drawPath(part, colors.surface, style = Stroke(w + 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    return@forEach
                }
                if (picked != null && t.key == picked) drawPath(part, t.color.copy(alpha = 0.3f * chosen.value), style = Stroke(w * 3.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(part, t.color, alpha = dim, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
                if (grown.value in 0.01f..0.99f) drawCircle(Color.White, stroke * 0.8f, m.getPosition(m.length * grown.value))
            }
            rows[picked ?: Unit]?.takeIf { chosen.value in 0.01f..0.99f }?.let { end ->
                val m = PathMeasure().apply { setPath(roundedLine(head + listOf(Offset(x, end.y - turn), Offset(x + turn, end.y), end), turn * 0.8f), false) }
                val p = m.getPosition(m.length * chosen.value)
                drawCircle(Color.White.copy(alpha = 0.3f), stroke * 2f, p)
                drawCircle(Color.White, stroke, p)
            }
            val pop = (grown.value * 3f).coerceIn(0f, 1f)
            drawCircle(colors.surface, stroke * 1.7f * pop, Offset(x, station))
            drawCircle(Color.White, stroke * 1.25f * pop, Offset(x, station))
        }
        Column(Modifier.fillMaxWidth().padding(top = if (fromPlan) LEAD else 0.dp)) {
            Row {
                Box(Modifier.size(GUTTER, 34.dp).onGloballyPositioned { c -> at(c)?.let { station = it.center.y } })
                Column(Modifier.weight(1f).padding(bottom = 14.dp)) {
                    Spoken(title, Modifier.fillMaxWidth(), if (big) MaterialTheme.typography.headlineMedium else if (fromPlan) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium, FontWeight.Bold, TextAlign.Start)
                    if (hint != null) Text(hint, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
            tracks.forEachIndexed { i, t ->
                key(t.key) {
                    val share by animateFloatAsState(t.share ?: 0f, tween(900), label = "share")
                    val shape = RoundedCornerShape(18.dp)
                    Row(
                        Modifier.fillMaxWidth().padding(start = GUTTER, bottom = 10.dp)
                            .onGloballyPositioned { c -> at(c)?.let { rows[t.key] = Offset(it.left, it.center.y) } }
                            .graphicsLayer { val p = ((grown.value - 0.35f - i * 0.1f) / 0.3f).coerceIn(0f, 1f); alpha = p * if (picked == null || t.key == picked) 1f else 1f - 0.8f * chosen.value; translationX = (1f - p) * 18.dp.toPx() }
                            .clip(shape)
                            .background(t.color.copy(alpha = 0.12f).compositeOver(colors.surface))
                            .drawBehind { if (t.share != null) drawRect(t.color.copy(alpha = 0.2f), size = Size(size.width * share, size.height)) }
                            .border(LINE_BORDER, t.color, shape)
                            .clickable(role = Role.Button) { haptics.confirm(); t.onPick() }
                            .heightIn(min = 54.dp)
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        content = t.content,
                    )
                }
            }
            Box(Modifier.padding(start = GUTTER)) { footer() }
        }
    }
}

/** Farben für Gleise ohne eigene Linie: die des Plans, mit [first] vorneweg und ohne eine, die ihr zu ähnlich ist. */
@Composable
internal fun trackColors(first: Color): List<Color> {
    fun far(a: Color, b: Color) = kotlin.math.abs(a.red - b.red) + kotlin.math.abs(a.green - b.green) + kotlin.math.abs(a.blue - b.blue)
    return listOf(first) + planPalette().sortedByDescending { far(it, first) }
}

/**
 * Nach einem knappen Ausstieg: Wo war es wirklich? Erscheint nur, wenn [Leg.review] Halte nennt, und verschwindet mit der
 * Antwort. Wer nichts tippt, lässt es, wie es eingetragen ist.
 */
@Composable
internal fun ExitReviewCard(leg: Leg, line: Color, modifier: Modifier = Modifier, fromPlan: Boolean = false, onPick: (TripStop) -> Unit) {
    val exit = leg.exit
    val palette = trackColors(line)
    Fork(
        stringResource(if (exit != null) R.string.review_title else R.string.review_title_open),
        if (leg.statusId == null) stringResource(R.string.review_text_local) else stringResource(if (exit != null) R.string.review_text else R.string.review_text_open, (exit ?: leg.trip.last).name),
        leg.review.mapIndexed { i, stop ->
            Track(stop.stationId, palette[i % palette.size], onPick = { onPick(stop) }) {
                Column(Modifier.weight(1f)) {
                    Text(stop.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (stop.stationId == exit?.stationId) Text(stringResource(R.string.review_current), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                stop.arrival?.let { Text(clock(it), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        },
        modifier, fromPlan = fromPlan,
    )
}

/** Ein Ausstieg kam bei Träwelling nicht an: sagen, was ist, und einen Weg anbieten. */
@Composable
internal fun ExitFailed(stop: TripStop, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(stringResource(R.string.say_exit_failed, stop.name), style = MaterialTheme.typography.bodyMedium, color = AMBER)
        TextButton(onClick = onRetry, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text(stringResource(R.string.say_try_again)) }
    }
}
