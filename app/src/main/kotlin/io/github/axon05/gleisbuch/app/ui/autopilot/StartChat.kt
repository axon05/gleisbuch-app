package io.github.axon05.gleisbuch.app.ui.autopilot

import androidx.compose.ui.graphics.drawscope.rotate
import io.github.axon05.gleisbuch.app.ui.components.rememberFace
import io.github.axon05.gleisbuch.app.ui.components.face
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Commute
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalActivity
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.compositeOver
import io.github.axon05.gleisbuch.app.ui.posts.Avatar
import io.github.axon05.gleisbuch.shared.toSummary
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.data.EventChoice
import io.github.axon05.gleisbuch.app.ui.checkin.EventPickerSheet
import io.github.axon05.gleisbuch.app.ui.checkin.Loadable
import io.github.axon05.gleisbuch.app.ui.checkin.PURPOSES
import io.github.axon05.gleisbuch.app.ui.checkin.toggleFriend
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import io.github.axon05.gleisbuch.app.ui.components.rememberStagger
import io.github.axon05.gleisbuch.app.ui.components.staggerIn
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sin

/*
 * Das Startgespräch, gemacht wie der Vorspann: Die Kamera hält an einem Halt, dort steht die Frage. Jede Antwort stellt die
 * Weiche nach links oder rechts, und es geht auf dem gewählten Gleis zur nächsten.
 */

/** So weit liegen zwei Fragen auseinander, in Bildschirmbreiten. */
private const val CHAT_LEG = 2.4f

/** So lange zieht eine Antwort von letztem Mal vorbei. */
private const val RECAP_MS = 1_050

private class ChatTrack(val path: Path) { val measure = PathMeasure().apply { setPath(path, false) }; val length = measure.length }

/** Farben der beiden Gleise nach Frage [leg] und der Linie, die sie kreuzen, als Platz in der Palette. */
private fun chatColor(leg: Int, right: Boolean) = (leg + if (right) 2 else 1) % 4

@Composable
internal fun StartChat(viewModel: AutopilotViewModel, chat: StartChatState, denied: Boolean, onStart: () -> Unit) {
    val friends by viewModel.friends.collectAsStateWithLifecycle()
    val events by viewModel.events.collectAsStateWithLifecycle()
    val last by viewModel.lastSetup.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    val me = rememberFace()
    val colors = MaterialTheme.colorScheme
    val palette = planPalette()
    val overlay = io.github.axon05.gleisbuch.app.ui.components.LocalOverlayHost.current
    // Welche Weichen nach rechts stehen, ein Bit je Frage.
    var switches by rememberSaveable { mutableIntStateOf(0) }
    // „Wie letztes Mal“: Die Fahrt geht ohne Halt durch alle Fragen, und die Antworten von damals ziehen kurz vorbei.
    var recap by remember { mutableStateOf(false) }
    val birth = remember { Animatable(0f) }
    val way = remember { Animatable(chat.step.ordinal.toFloat()) }
    val dive = remember { Animatable(0f) }
    LaunchedEffect(Unit) { birth.animateTo(1f, tween(900, easing = NavMorphEasing)) }
    LaunchedEffect(chat.step) {
        val to = chat.step.ordinal.toFloat()
        if (way.value == to) return@LaunchedEffect
        haptics.swoosh()
        if (recap) {
            // Jede Antwort bekommt gleich viel Zeit; an jedem Halt wird die Kamera kurz ruhig.
            while (way.value < to) {
                way.animateTo((way.value.toInt() + 1f).coerceAtMost(to), tween(RECAP_MS, easing = LinearEasing))
                haptics.select()
            }
            recap = false
        } else way.animateTo(to, tween(if (to > way.value) (1_900 + 700 * (to - way.value)).toInt() else 1_300, easing = FastOutSlowInEasing))
        haptics.threshold()
    }
    LaunchedEffect(chat.launching) {
        if (chat.launching) {
            // Die Kamera stürzt in deinen Punkt. Dort übernimmt die echte Karte und zieht wieder auf.
            haptics.swoosh()
            dive.animateTo(1f, tween(820, easing = FastOutLinearInEasing))
            viewModel.start()
        }
    }
    val asking by remember(chat.step, chat.launching) { derivedStateOf { way.value == chat.step.ordinal.toFloat() && !chat.launching && birth.value > 0.5f } }
    val panel by animateFloatAsState(if (asking) 1f else 0f, tween(520, easing = NavMorphEasing), label = "panel")
    val time = rememberTime()
    fun pace(): Float = maxOf((sin(way.value % 1f * PI.toFloat()) * 1.6f).coerceIn(0f, 1f), dive.value)

    Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { }) {
        Spacer(
            Modifier.fillMaxSize().lens { 0.12f * pace() }.drawWithCache {
                val unit = size.width
                fun line(points: List<Offset>) = ChatTrack(roundedLine(points.map { it * unit }, unit * 0.09f))
                fun at(leg: Int) = Offset(0f, -CHAT_LEG * leg)
                // Beide Gleise führen zum nächsten Halt; das nicht gewählte zweigt am Ende aus dem Bild.
                fun side(leg: Int, s: Int, taken: Boolean) = line(
                    (listOf(Offset(0f, 0f), Offset(0f, -0.22f), Offset(s * 0.26f, -0.48f), Offset(s * 0.26f, -1f)) +
                        if (taken) listOf(Offset(0f, -1.26f), Offset(0f, -CHAT_LEG)) else listOf(Offset(s * 2.5f, -3.24f))).map { at(leg) + it },
                )
                val n = ChatStep.Ready.ordinal
                val taken = List(n) { k -> listOf(side(k, -1, true), side(k, 1, true)) }
                val away = List(n) { k -> listOf(side(k, -1, false), side(k, 1, false)) }
                val cross = List(n + 2) { k -> line(listOf(at(k) + Offset(-2.4f, 0.55f - 0.5f * (k % 2)), at(k) + Offset(-0.5f, 0.55f - 0.5f * (k % 2)), at(k) + Offset(0.6f, 0.78f), at(k) + Offset(2.4f, 0.78f))) }
                val lead = line(listOf(Offset(0f, 3f), Offset(0f, 0f)))
                val onward = line(listOf(at(n), at(n) + Offset(0f, -4f)))
                val stroke = unit * 0.034f
                val dark = Brush.verticalGradient(0.36f to Color.Transparent, 0.46f to colors.surface)
                onDrawBehind {
                    val t = time()
                    val button = overlay.autopilotStart?.center ?: Offset(size.width / 2, size.height * 0.8f)
                    clipPath(Path().apply { addOval(Rect(button, size.height * 1.15f * birth.value)) }) {
                        drawRect(colors.surface)
                        val k = way.value.toInt().coerceIn(0, n)
                        val ride = way.value - k
                        val right = if (switches shr k and 1 == 1) 1 else 0
                        val rail = if (k < n) taken[k][right] else onward
                        val along = rail.length * ride
                        val rush = sin(ride * PI.toFloat()).coerceAtLeast(0f)
                        val pos = rail.measure.getPosition(along)
                        val ahead = rail.measure.getPosition((along + unit * 0.22f).coerceAtMost(rail.length))
                        val behind = rail.measure.getPosition((along - unit * 0.22f).coerceAtLeast(0f))
                        val eye = pos + (ahead - pos) * rush
                        val heading = (ahead - behind).let { if (it.getDistance() < 1f) 0f else atan2(it.x, -it.y) * 180f / PI.toFloat() }
                        val center = Offset(size.width / 2, size.height * lerp(0.46f, 0.27f, panel))
                        val zoom = lerp(2.4f, 1f, birth.value) + 0.75f * pace() * (1f - dive.value) + 7f * dive.value * dive.value
                        fun draw(track: ChatTrack, c: Color, wide: Float, glow: Boolean = false, seam: Boolean = true) {
                            if (glow) drawPath(track.path, c.copy(alpha = 0.22f), style = Stroke(wide * 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            if (seam) drawPath(track.path, colors.surface, style = Stroke(wide * 1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            drawPath(track.path, c, style = Stroke(wide, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                        fun lights(track: ChatTrack, count: Int, shift: Float) {
                            for (v in 0 until count) {
                                val p = track.measure.getPosition(((t / 9f + v / count.toFloat() + shift) % 1f) * track.length)
                                drawCircle(Color.White.copy(alpha = 0.28f), stroke * 0.9f, p)
                                drawCircle(Color.White, stroke * 0.32f, p)
                            }
                        }
                        fun stop(p: Offset) { drawCircle(colors.surface, stroke * 1.35f, p * unit); drawCircle(Color.White, stroke * 1.05f, p * unit) }
                        withTransform({
                            translate(center.x - eye.x, center.y - eye.y)
                            rotate(-heading * 0.6f * rush, eye)
                            scale(zoom, zoom, eye)
                        }) {
                            for (i in (k - 1).coerceAtLeast(0)..(k + 1)) { draw(cross[i], palette[(i + 3) % 4], stroke); lights(cross[i], 4, i * 0.21f) }
                            if (k == 0) draw(lead, palette[0], stroke * 1.7f, true)
                            if (k >= n - 1) draw(onward, palette[0], stroke * 1.7f, true)
                            for (leg in (k + 1).coerceAtMost(n - 1) downTo (k - 1).coerceAtLeast(0)) {
                                val decided = way.value > leg
                                val r = if (switches shr leg and 1 == 1) 1 else 0
                                // Erst beide Säume, dann beide Farben: So schneidet kein Gleis das andere an der Weiche ab.
                                for (s in 0..1) (if (decided && s == r) taken else away)[leg][s].let { drawPath(it.path, colors.surface, style = Stroke(stroke * (if (decided && s == r) 2.7f else 1.6f), cap = StrokeCap.Round, join = StrokeJoin.Round)) }
                                for (s in if (r == 0) listOf(1, 0) else listOf(0, 1)) {
                                    val chosen = decided && s == r
                                    val track = if (chosen) taken[leg][s] else away[leg][s]
                                    draw(track, palette[chatColor(leg, s == 1)], if (chosen) stroke * 1.7f else stroke, chosen, seam = false)
                                    lights(track, 4, s * 0.1f)
                                }
                            }
                            for (i in (k - 1).coerceAtLeast(0)..(k + 1).coerceAtMost(n)) stop(at(i))
                            if (rush > 0.01f) for (i in 24 downTo 1) drawCircle(
                                Color.White.copy(alpha = 0.32f * rush * (1f - i / 25f)), stroke * (1.15f - i * 0.03f), rail.measure.getPosition((along - i * unit * 0.022f * rush).coerceAtLeast(0f)),
                            )
                            val own = if (k < n && ride > 0f) palette[chatColor(k, right == 1)] else palette[0]
                            drawCircle(own.copy(alpha = 0.35f), stroke * 2.3f * (1f + 0.12f * sin(t * 6f)), pos)
                            // Die Karte dreht sich mit der Fahrt, dein Bild bleibt aufrecht.
                            if (me != null) rotate(heading * 0.6f * rush, pos) { face(me, pos, stroke * 1.55f, own) } else drawCircle(Color.White, stroke, pos)
                        }
                        if (panel > 0f) drawRect(dark, alpha = panel)
                    }
                }
            },
        )
        // Unterwegs zur nächsten Frage sagt er groß, was er verstanden hat.
        val before = chat.asked.getOrNull(chat.asked.lastIndex - 1)
        val passing by remember { derivedStateOf { ChatStep.entries[way.value.toInt().coerceIn(0, ChatStep.Event.ordinal)] } }
        val said = if (recap && chat.step == ChatStep.Ready) recapLine(passing, chat, friends.orEmpty().filter { it.id in chat.friends }.map { it.displayName }) else if (before != null && !asking && !chat.launching) reflection(before, chat, friends?.size ?: 0) else if (chat.launching) stringResource(R.string.chat_go) else null
        AnimatedContent(
            said,
            transitionSpec = { (fadeIn(tween(320)) + slideInVertically(spring(dampingRatio = 0.72f, stiffness = 260f)) { it / 2 }) togetherWith (fadeOut(tween(180)) + slideOutVertically(tween(240)) { -it / 3 }) },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(start = 28.dp, end = 28.dp, bottom = 96.dp), contentAlignment = Alignment.Center, label = "said",
        ) { text -> if (text == null) Spacer(Modifier.fillMaxWidth()) else Spoken(text, Modifier.fillMaxWidth(), MaterialTheme.typography.headlineLarge, FontWeight.Bold) }

        androidx.compose.animation.AnimatedVisibility(
            asking, Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.58f).navigationBarsPadding(),
            enter = fadeIn(tween(300)) + slideInVertically(spring(dampingRatio = 0.8f, stiffness = 260f)) { it / 5 }, exit = fadeOut(tween(160)),
        ) {
            // Beim Ausblenden steht noch die alte Frage da, nicht schon die nächste.
            val step = remember { chat.step }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                var spoken by remember { mutableStateOf(false) }
                Spoken(question(step), Modifier.fillMaxWidth(), MaterialTheme.typography.headlineLarge, FontWeight.Bold) { spoken = true }
                Spacer(Modifier.height(18.dp))
                val rest by animateFloatAsState(if (spoken) 1f else 0f, tween(420, easing = NavMorphEasing), label = "rest")
                Column(Modifier.fillMaxWidth().graphicsLayer { alpha = rest; translationY = (1f - rest) * 18.dp.toPx() }, horizontalAlignment = Alignment.CenterHorizontally) {
                    if (step == ChatStep.Ready) {
                        HoldButton(stringResource(R.string.autopilot_hold_start), onStart, onLine = true)
                        StartHint(denied, Modifier.fillMaxWidth().padding(12.dp))
                    } else {
                        Answers(
                            step, chat, friends.orEmpty(), friends == null && chat.hasFriends == null, events, last != null, spoken && asking,
                            listOf(palette[chatColor(step.ordinal, false)], palette[chatColor(step.ordinal, true)]),
                            onLast = {
                                last?.let { l ->
                                    haptics.confirm()
                                    // Die Weichen so, wie sie bei diesen Antworten stünden.
                                    switches = (if (l.business != 1) 1 else 0) or (if (l.friends.isEmpty()) 0 else 2) or (if (l.choice == null) 0 else 4)
                                    recap = true
                                    viewModel.chat { it.use(l) }
                                }
                            },
                            onChat = { right, change -> haptics.select(); switches = if (right) switches or (1 shl step.ordinal) else switches and (1 shl step.ordinal).inv(); viewModel.chat(change) },
                        )
                        TextButton(onClick = { viewModel.chat { it.skip() } }) {
                            Text(stringResource(R.string.chat_skip), color = colors.onSurfaceVariant)
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

/* ---------------------------------------------------------------- Fragen und Antworten */

@Composable
private fun question(step: ChatStep): String = stringResource(
    when (step) {
        ChatStep.Purpose -> R.string.chat_purpose
        ChatStep.Friends -> R.string.chat_friends
        ChatStep.Event -> R.string.chat_event
        ChatStep.Ready -> R.string.chat_ready
    },
)

/** Die Antwort in seinen Worten, nicht der Text vom Knopf. */
@Composable
private fun reflection(step: ChatStep, chat: StartChatState, known: Int): String = when (step) {
    ChatStep.Purpose -> stringResource(when (chat.purpose) { 1 -> R.string.chat_said_work; 2 -> R.string.chat_said_commute; else -> R.string.chat_said_private })
    ChatStep.Friends -> if (chat.friends.isEmpty() || known == 0) stringResource(R.string.chat_said_alone) else pluralStringResource(R.plurals.chat_said_with, chat.friends.size, chat.friends.size)
    else -> chat.event?.let { stringResource(R.string.chat_said_event, it.name) } ?: stringResource(R.string.chat_said_no_event)
}

/** Eine Antwort von letztem Mal, so kurz, dass man sie im Vorbeifahren liest. */
@Composable
private fun recapLine(step: ChatStep, chat: StartChatState, names: List<String>): String = when (step) {
    ChatStep.Purpose -> stringResource(R.string.recap_purpose, stringResource(PURPOSES.first { it.first == (chat.purpose ?: 0) }.second))
    ChatStep.Friends -> when {
        chat.friends.isEmpty() -> stringResource(R.string.recap_alone)
        names.isEmpty() -> pluralStringResource(R.plurals.chat_with, chat.friends.size, chat.friends.size)
        names.size == 1 -> stringResource(R.string.recap_with, names[0])
        names.size == 2 -> stringResource(R.string.recap_with_two, names[0], names[1])
        else -> stringResource(R.string.recap_with_more, names[0], names.size - 1)
    }
    else -> chat.event?.name ?: stringResource(R.string.event_none)
}

/** Text, der Wort für Wort erscheint, sobald die Linie am Halt angekommen ist. */
@Composable
internal fun Speech(text: String) {
    val words = remember(text) { text.split(" ") }
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        beat(520)
        p.animateTo(words.size + 2f, tween(words.size * 55 + 160, easing = LinearEasing))
    }
    val ink = MaterialTheme.colorScheme.onSurface
    Text(
        buildAnnotatedString {
            words.forEachIndexed { i, word ->
                withStyle(SpanStyle(color = ink.copy(alpha = ((p.value - i) / 2f).coerceIn(0f, 1f)))) { append(if (i == 0) word else " $word") }
            }
        },
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Answers(
    step: ChatStep,
    chat: StartChatState,
    friends: List<io.github.axon05.gleisbuch.shared.TrwlLightUser>,
    loadingFriends: Boolean,
    events: Loadable<List<io.github.axon05.gleisbuch.shared.TrwlEvent>>,
    hasLast: Boolean,
    /** Erst wenn die Frage steht, kommen die Antworten. */
    ready: Boolean,
    /** Die Farben der beiden Gleise: Antworten links im Raster stellen die Weiche nach links, die anderen nach rechts. */
    lines: List<Color>,
    onLast: () -> Unit,
    onChat: (right: Boolean, (StartChatState) -> StartChatState) -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    val stagger = rememberStagger(ready)
    if (step == ChatStep.Ready) return
    FlowRow(
        // Viele Freunde: Die Chips scrollen für sich, denn die Seite selbst bewegt nur das Gespräch.
        Modifier.fillMaxWidth().padding(bottom = 10.dp).then(if (step == ChatStep.Friends && friends.size > 8) Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()) else Modifier),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        @Composable
        fun chip(index: Int, label: String, selected: Boolean = false, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) = StopChip(
            label, lines[index % 2], onClick,
            Modifier.staggerIn(stagger, "$step-$index", index),
            selected = selected, enabled = ready, leading = { ChipIcon(icon) },
        )
        when (step) {
            ChatStep.Purpose -> {
                if (hasLast) chip(0, stringResource(R.string.chat_last_time), icon = Icons.Filled.History, onClick = onLast)
                PURPOSES.forEachIndexed { i, (value, label) ->
                    chip(i + 1, stringResource(label), chat.purpose == value, purposeIcon(value)) { onChat((i + 1) % 2 == 1) { it.answerPurpose(value) } }
                }
            }
            ChatStep.Friends -> if (loadingFriends) LoadingIndicator(Modifier.size(36.dp)) else {
                friends.forEachIndexed { i, f ->
                    StopChip(
                        f.displayName, lines[i % 2], { onChat(i % 2 == 1) { it.copy(friends = it.friends.toggleFriend(f.id)) } },
                        Modifier.staggerIn(stagger, "friend-${f.id}", i),
                        selected = f.id in chat.friends, enabled = ready, leading = { Avatar(f.toSummary(), size = 30) },
                    )
                }
                val n = chat.friends.size
                chip(friends.size, if (n == 0) stringResource(R.string.chat_alone) else pluralStringResource(R.plurals.chat_with, n, n), n > 0, if (n == 0) Icons.Filled.Person else Icons.Filled.Group) { onChat(friends.size % 2 == 1) { it.next() } }
            }
            ChatStep.Event -> {
                chip(0, stringResource(R.string.event_none), icon = Icons.Filled.EventBusy) { onChat(false) { it.copy(event = null).next() } }
                val near = (events as? Loadable.Ready)?.value.orEmpty().take(3).map { EventChoice.Traewelling(it) }
                val chosen = chat.event
                (if (chosen == null || near.any { it.name == chosen.name }) near else listOf(chosen) + near).forEachIndexed { i, e ->
                    chip(i + 1, e.name, e.name == chosen?.name, Icons.Filled.LocalActivity) { onChat((i + 1) % 2 == 1) { it.copy(event = e).next() } }
                }
                chip(5, stringResource(R.string.chat_other_event), icon = Icons.Filled.Search) { picking = true }
            }
            ChatStep.Ready -> Unit
        }
    }
    if (picking) EventPickerSheet(events, chat.event, onPick = { e -> picking = false; onChat(true) { it.copy(event = e).next() } }, onDismiss = { picking = false })
}

private fun purposeIcon(value: Int) = when (value) {
    1 -> Icons.Filled.Work
    2 -> Icons.Filled.Commute
    else -> Icons.Filled.Home
}

/** Die eigene Antwort rechts; ein Tipp ändert sie. */
@Composable
internal fun Reply(text: String, line: Color, rail: Rail, key: Int, icon: @Composable () -> Unit, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val branch = remember { Animatable(0f) }
    LaunchedEffect(Unit) { beat(120); branch.animateTo(1f, tween(620, easing = NavMorphEasing)) }
    androidx.compose.runtime.DisposableEffect(key) {
        rail.branches[key] = branch
        onDispose { rail.branches.remove(key); rail.bubbles.remove(key) }
    }
    Box(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 26.dp), contentAlignment = Alignment.CenterEnd) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .widthIn(max = 240.dp)
                .onGloballyPositioned { rail.bubble(key, it) }
                .clip(RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp))
                // In der Farbe ihrer Linie, damit Zweig und Antwort zusammengehören.
                .background(line.copy(alpha = 0.2f).compositeOver(colors.surface))
                .border(LINE_BORDER, line, RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp))
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.chat_change), onClick = onClick)
                .padding(start = 9.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        ) {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides line) { icon() }
            Text(text, style = MaterialTheme.typography.labelLarge, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
