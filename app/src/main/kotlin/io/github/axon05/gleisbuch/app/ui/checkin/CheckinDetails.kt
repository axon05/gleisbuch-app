package io.github.axon05.gleisbuch.app.ui.checkin

import io.github.axon05.gleisbuch.app.ui.components.rememberFace
import io.github.axon05.gleisbuch.app.ui.components.face
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.lerp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.data.mayToot
import io.github.axon05.gleisbuch.app.ui.autopilot.StopChip
import io.github.axon05.gleisbuch.app.ui.autopilot.halt
import io.github.axon05.gleisbuch.app.ui.autopilot.lineColor
import io.github.axon05.gleisbuch.app.ui.autopilot.rememberMovingTime
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import io.github.axon05.gleisbuch.app.ui.components.shake
import io.github.axon05.gleisbuch.app.ui.posts.Avatar
import io.github.axon05.gleisbuch.app.ui.posts.clockOf
import io.github.axon05.gleisbuch.app.ui.posts.parseTime
import io.github.axon05.gleisbuch.app.ui.posts.tagText
import io.github.axon05.gleisbuch.app.data.EventChoice
import io.github.axon05.gleisbuch.shared.TrwlStopover
import io.github.axon05.gleisbuch.shared.TrwlTag
import io.github.axon05.gleisbuch.shared.TrwlTrip
import io.github.axon05.gleisbuch.shared.toSummary
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.currentCoroutineContext

/*
 * Die Angaben zur Fahrt als Kamerafahrt: Jede Angabe ist ein Halt der eigenen Linie. Offen und groß ist nur der, an dem der
 * Zug steht; an den anderen steht kurz, was gilt. Nach einer Antwort fährt er weiter. Einchecken geht jederzeit.
 */

private class Detail(val icon: ImageVector, val title: String, val value: String?, val content: @Composable ColumnScope.(next: () -> Unit) -> Unit)

private const val DRIVE_MS = 720f
private val LINE_X = 32.dp
private val TEXT_X = 68.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CheckinDetails(
    trip: TrwlTrip,
    boarding: TrwlStopover,
    exit: TrwlStopover,
    state: TripState,
    onDraft: ((CheckinDraft) -> CheckinDraft) -> Unit,
    onSend: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val ground = colors.background
    val haptics = rememberHaptics()
    val color = lineColor(trip.lineName)
    val draft = state.draft
    var events by remember { mutableStateOf(false) }
    val next = stringResource(R.string.checkin_next)
    val details = buildList {
        add(Detail(Icons.Filled.Visibility, stringResource(R.string.checkin_visibility), visibilityLook(draft.visibility)?.let { stringResource(it.label) }) { go ->
            val toot = state.mastodon && mayToot(draft.visibility ?: 3)
            VisibilityChoice(draft.visibility, color) { v -> onDraft { it.copy(visibility = v) }; if (!state.mastodon) go() }
            if (toot) StopChip(stringResource(R.string.checkin_toot), color, { haptics.select(); onDraft { it.copy(toot = !it.toot) } }, selected = draft.toot) { LineIcon(Icons.Filled.Share) }
        })
        add(Detail(Icons.Filled.Work, stringResource(R.string.checkin_purpose), PURPOSES.firstOrNull { it.first == draft.business }?.let { stringResource(it.second) }) { go ->
            PurposeChoice(draft.business, color) { v -> onDraft { it.copy(business = v) }; go() }
        })
        state.friends?.let { friends ->
            add(Detail(Icons.Filled.Group, stringResource(R.string.friends_title), friends.filter { it.id in draft.friends }.joinToString { it.displayName }) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    friends.forEach { f -> StopChip(f.displayName, color, { haptics.select(); onDraft { it.copy(friends = it.friends.toggleFriend(f.id)) } }, selected = f.id in draft.friends) { Avatar(f.toSummary(), size = 30) } }
                }
                Text(stringResource(if (friends.isEmpty()) R.string.friends_none else R.string.friends_hint), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            })
        }
        add(Detail(Icons.Filled.Event, stringResource(R.string.event_title), draft.event?.name) { go ->
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                draft.event?.let { e -> StopChip(e.name, color, { events = true }, selected = true) { LineIcon(Icons.Filled.Event) } }
                (state.events as? Loadable.Ready)?.value.orEmpty().filter { it.name != draft.event?.name }.take(3).forEach { e ->
                    StopChip(e.name, color, { haptics.select(); onDraft { it.copy(event = EventChoice.Traewelling(e)) }; go() }) { LineIcon(Icons.Filled.Event) }
                }
                StopChip(stringResource(R.string.event_choose), color, { events = true }) { LineIcon(Icons.Filled.Search) }
            }
        })
        val tags = draft.tags.map { (k, v) -> tagText(TrwlTag(k, v)) }
        add(Detail(Icons.Filled.Sell, stringResource(R.string.tags_title), tags.joinToString()) { TagChoice(draft.tags, state.tagSuggestions, color) { t -> onDraft { it.copy(tags = t) } } })
        add(Detail(Icons.Filled.Edit, stringResource(R.string.checkin_body), draft.body) {
            OutlinedTextField(
                value = draft.body, onValueChange = { t -> onDraft { it.copy(body = t.take(CHECKIN_BODY_MAX)) } },
                supportingText = { Text("${draft.body.length} / $CHECKIN_BODY_MAX") }, minLines = 3, textStyle = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth(),
            )
        })
    }
    if (events) EventPickerSheet(state.events, draft.event, onPick = { e -> events = false; onDraft { it.copy(event = e) } }, onDismiss = { events = false })

    var active by rememberSaveable { mutableIntStateOf(0) }
    if (active > details.lastIndex) active = details.lastIndex
    val ys = remember { mutableStateMapOf<Int, Float>() }
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val time = rememberMovingTime()
    val intro = remember { Animatable(0f) }
    // Wo der Zug steht (als Nummer des Halts) und wie weit die Fahrt dorthin ist.
    val train = remember { Animatable(active.toFloat()) }
    val drive = remember { Animatable(1f) }
    LaunchedEffect(Unit) { intro.animateTo(1f, tween(900, easing = NavMorphEasing)) }
    LaunchedEffect(active) {
        fun target() = ((ys[active] ?: 0f) - with(density) { 60.dp.toPx() }).toInt().coerceAtLeast(0)
        if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) {
            train.snapTo(active.toFloat()); repeat(3) { withFrameNanos {} }; scroll.scrollTo(target())
            return@LaunchedEffect
        }
        if (train.value == active.toFloat()) return@LaunchedEffect
        haptics.swoosh()
        val from = train.value
        val top = scroll.value
        val began = withFrameNanos { it }
        var p = 0f
        // Der vorige Halt klappt zu, der neue auf: Das Ziel wandert, also wird es in jedem Bild neu genommen.
        while (p < 1f) {
            p = ((withFrameNanos { it } - began) / 1e6f / DRIVE_MS).coerceIn(0f, 1f)
            val e = NavMorphEasing.transform(p)
            drive.snapTo(p)
            train.snapTo(from + (active - from) * e)
            scroll.scrollTo((top + (target() - top) * e).toInt())
        }
        haptics.tab()
    }
    // Ein Fehler: Die Szene schüttelt den Kopf, das Handy brummt zweimal. Wie der Fahrkartenautomat.
    var shakes by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.error, state.sending) { if (!state.sending && state.error != null && state.error != 409) { shakes++; haptics.reject() } }
    BackHandler { if (active > 0) active-- else onBack() }

    CompositionLocalProvider(LocalContentColor provides colors.onBackground) {
        BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { alpha = (intro.value * 2.5f).coerceAtMost(1f) }.background(ground).clickable(remember { MutableInteractionSource() }, indication = null) {}.imePadding()) {
            val room = maxHeight
            Column(
                Modifier.fillMaxSize()
                    .graphicsLayer {
                        // Bei jedem Halt: leicht heraus, hinfahren, wieder hinein.
                        val away = sin(drive.value * PI.toFloat())
                        val z = (1f + 0.25f * (1f - intro.value)) * (1f - 0.08f * away)
                        scaleX = z
                        scaleY = z
                        rotationX = 11f * away + 14f * (1f - intro.value)
                        transformOrigin = TransformOrigin(0.3f, 0.3f)
                        cameraDistance = 9f * this.density
                    }
                    .shake(shakes).verticalScroll(scroll),
            ) {
                Spacer(Modifier.statusBarsPadding().height(104.dp))
                val me = rememberFace()
                Column(
                    Modifier.fillMaxWidth().drawBehind {
                        val x = LINE_X.toPx()
                        val w = 11.dp.toPx()
                        fun y(i: Int) = ys[i] ?: 0f
                        val a = train.value.toInt().coerceIn(details.indices)
                        val b = (a + 1).coerceAtMost(details.lastIndex)
                        val at = y(a) + (y(b) - y(a)) * (train.value - a)
                        val end = y(details.lastIndex) * intro.value
                        val up = -300.dp.toPx()
                        drawLine(color.copy(alpha = 0.35f), Offset(x, at), Offset(x, maxOf(end, at)), w, androidx.compose.ui.graphics.StrokeCap.Round)
                        drawLine(color.copy(alpha = 0.16f), Offset(x, up), Offset(x, at), w * 3.2f, androidx.compose.ui.graphics.StrokeCap.Round)
                        drawLine(color, Offset(x, up), Offset(x, at), w, androidx.compose.ui.graphics.StrokeCap.Round)
                        details.indices.forEach { i ->
                            val near = (1f - kotlin.math.abs(i - train.value)).coerceIn(0f, 1f)
                            if (y(i) <= end + 1f || near > 0f) halt(Offset(x, y(i)), 8.dp.toPx() + 4.dp.toPx() * near, ground)
                        }
                        val p = (time() * 0.45f) % 1f
                        drawCircle(color.copy(alpha = 0.55f * (1f - p)), 13.dp.toPx() + 26.dp.toPx() * p, Offset(x, at), style = Stroke(2.5.dp.toPx()))
                        if (me != null) face(me, Offset(x, at), 13.dp.toPx(), color)
                        else if (drive.value < 1f) { drawCircle(Color.White.copy(alpha = 0.28f), 18.dp.toPx(), Offset(x, at)); drawCircle(Color.White, 7.dp.toPx(), Offset(x, at)) }
                        else drawCircle(color, 5.dp.toPx(), Offset(x, at))
                    },
                ) {
                    details.forEachIndexed { i, d ->
                        val open by animateFloatAsState(if (i == active) 1f else 0f, tween(520, easing = NavMorphEasing), label = "open")
                        val head = 60.dp
                        val middle = with(density) { (head / 2).toPx() }
                        Column(Modifier.fillMaxWidth().onPlaced { ys[i] = it.positionInParent().y + middle }) {
                            Row(
                                Modifier.fillMaxWidth().clickable(enabled = i != active, role = Role.Button) { active = i }.heightIn(min = head).padding(start = TEXT_X, end = 20.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(d.icon, null, Modifier.size(22.dp), tint = if (i == active) color else colors.onSurfaceVariant)
                                Text(d.title, style = lerp(MaterialTheme.typography.titleMedium, MaterialTheme.typography.headlineSmall, open), fontWeight = FontWeight.Bold)
                                if (i != active && !d.value.isNullOrBlank()) Text(
                                    d.value, style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f),
                                )
                            }
                            AnimatedVisibility(i == active, enter = expandVertically(tween(520, easing = NavMorphEasing)) + fadeIn(tween(420, delayMillis = 140)), exit = shrinkVertically(tween(520, easing = NavMorphEasing)) + fadeOut(tween(160))) {
                                Column(Modifier.fillMaxWidth().padding(start = TEXT_X, end = 20.dp, bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    val go = { if (active == i && i < details.lastIndex) active = i + 1 }
                                    d.content(this, go)
                                    if (i < details.lastIndex) StopChip(next, colors.onSurfaceVariant, go) { LineIcon(Icons.AutoMirrored.Filled.ArrowForward) }
                                }
                            }
                        }
                    }
                }
                // Platz, damit auch der letzte Halt oben stehen kann.
                Spacer(Modifier.height(room * 0.55f))
            }
            val dep = parseTime(boarding.departurePlanned)
            val arr = parseTime(exit.arrivalPlanned ?: exit.departurePlanned)
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(0.8f to ground, 1f to Color.Transparent)).statusBarsPadding().padding(bottom = 28.dp)) {
                FilmHeader(
                    trip.lineName, color, "${boarding.station.name} → ${exit.station.name}",
                    if (dep != null && arr != null) "${clockOf(dep)} – ${clockOf(arr)} · " + stringResource(R.string.checkin_minutes, (arr - dep).inWholeMinutes.toInt()) else null, onBack,
                )
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(0f to Color.Transparent, 0.3f to ground)).padding(horizontal = 20.dp).padding(top = 40.dp, bottom = 20.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val problem = when {
                    state.refused.isNotEmpty() -> stringResource(R.string.friends_refused, state.refused.joinToString())
                    state.error == null || state.error == 409 -> null
                    else -> state.errorMessage ?: when (state.error) {
                        0 -> stringResource(R.string.checkin_error_offline)
                        429 -> stringResource(R.string.checkin_error_rate)
                        else -> stringResource(R.string.checkin_error_generic, state.error)
                    }
                }
                if (problem != null) Text(problem, color = colors.error, style = MaterialTheme.typography.bodyLarge)
                Button(
                    onClick = { haptics.press(); onSend() }, enabled = !state.sending, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(60.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = if (color.luminance() > 0.35f) Color.Black else Color.White),
                ) { Text(stringResource(R.string.checkin_send), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}
