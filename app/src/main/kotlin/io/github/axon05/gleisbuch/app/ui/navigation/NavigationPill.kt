package io.github.axon05.gleisbuch.app.ui.navigation

import io.github.axon05.gleisbuch.app.ui.components.LocalMyAvatar
import io.github.axon05.gleisbuch.app.ui.components.LocalOverlayHost
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.animation.core.snap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import io.github.axon05.gleisbuch.app.ui.sightings.rememberSpeed
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.unit.TextUnit
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.widthIn
import io.github.axon05.gleisbuch.app.ui.posts.readableOn
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.Column
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedContent
import kotlinx.coroutines.delay
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.Text
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import android.content.Context
import io.github.axon05.gleisbuch.app.ui.components.popSpring
import io.github.axon05.gleisbuch.app.ui.components.slideSpring
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FloatingActionButton
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R

/** Ein Eintrag der Pille: ein Haupt-Tab mit [route], oder ohne Route eine Aktion (das Plus zum Einchecken). */
data class Tab(val route: TopLevelRoute?, val icon: ImageVector, val label: Int)

/**
 * Die Navigation als schwebende Pille aus Milchglas: Was dahinter durchscrollt, verschwimmt (Haze, [haze] kommt
 * von der Navigation darunter). Feste Tabs mit Symbol; eine Markierung gleitet zum aktiven Tab. Ein Eintrag ohne
 * Route ist das Plus: Es öffnet das Einchecken und wird nie markiert.
 * Daneben der runde Autopilot-Knopf, siehe [AutopilotBadge].
 */
@Composable
fun NavigationPill(
    tabs: List<Tab>,
    current: TopLevelRoute,
    onSelect: (TopLevelRoute) -> Unit,
    onCreate: () -> Unit,
    onAutopilot: () -> Unit,
    autopilotSelected: Boolean,
    autopilot: AutopilotBadge,
    haze: HazeState,
    modifier: Modifier = Modifier,
    /** Halte in der Nähe, der nächste zuerst; leer ohne Standort. Für die Sprechblase. */
    nearby: suspend () -> List<NearStop> = { emptyList() },
) {
    val colors = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    val glass = remember(colors.surfaceContainerHighest) {
        HazeBlurStyle {
            blurRadius(24.dp)
            backgroundColor(colors.surface)
            // Leicht getönt, damit Symbole auch über hellen Fotos lesbar bleiben. Ein Hauch Rauschen gegen Banding.
            colorEffects(listOf(HazeColorEffect.tint(colors.surfaceContainerHighest.copy(alpha = 0.55f))))
            noiseFactor(0.06f)
        }
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier
                .shadow(6.dp, CircleShape)
                .clip(CircleShape)
                .hazeBlur(HazeInput.Sources(haze), glass)
                .border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape)
                .padding(8.dp),
        ) {
            PillTabs(tabs, current) { route ->
                haptics.tab()
                if (route == null) onCreate() else onSelect(route)
            }
        }
        AutopilotButton(autopilotSelected, autopilot, home = current == FeedRoute && !autopilotSelected, nearby) {
            haptics.press()
            onAutopilot()
        }
    }
}

/** Was der Autopilot gerade tut, so knapp, dass es auf seinen Knopf passt. */
sealed interface AutopilotBadge {
    data object Idle : AutopilotBadge
    /** Wartet oder erkennt die Fahrt. */
    data object Listening : AutopilotBadge
    /** Braucht eine Antwort. */
    data object Asking : AutopilotBadge
    /** Fährt: Linie, ihre Farbe, wie weit es bis zum nächsten Halt ist (0 bis 1) und die Minuten bis dorthin. */
    data class Riding(val line: String, val color: Int, val progress: Float, val minutes: Int?) : AutopilotBadge
}

/**
 * Der Autopilot wägt ab und wechselt dabei manchmal im Sekundentakt zwischen "hört zu" und "fragt". Der Knopf folgt
 * ruhiger: Fragen und das Losgehen sofort, alles andere erst, wenn es kurz so geblieben ist.
 */
@Composable
private fun rememberCalm(latest: AutopilotBadge): AutopilotBadge {
    var shown by remember { mutableStateOf(latest) }
    LaunchedEffect(latest::class) {
        if (latest::class != shown::class && latest != AutopilotBadge.Asking && shown != AutopilotBadge.Idle) delay(900)
        shown = latest
    }
    // Neue Minuten oder Farbe derselben Art gelten gleich.
    return if (latest::class == shown::class) latest else shown
}

/**
 * Der runde Autopilot-Knopf. Bereit: ruhig, nur das Zeichen. Lauscht: Ein Ring breitet sich langsam aus. Fragt: Farbe
 * wechselt, Fragezeichen, kurzes Kopfwiegen. Fährt: Knopf in Linienfarbe, außen der Fortschritt der Fahrt, innen
 * abwechselnd Linie und Minuten. So weiß man auf jedem Tab, was er macht.
 */
@Composable
private fun AutopilotButton(selected: Boolean, latest: AutopilotBadge, home: Boolean, nearby: suspend () -> List<NearStop>, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val badge = rememberCalm(latest)
    val riding = badge as? AutopilotBadge.Riding
    val spec = tween<Color>(500)
    val container by animateColorAsState(
        when {
            riding != null -> Color(riding.color)
            badge == AutopilotBadge.Asking -> colors.tertiary
            selected -> colors.primary
            else -> colors.primaryContainer
        }, spec, label = "fab",
    )
    val content by animateColorAsState(
        when {
            riding != null -> Color(readableOn(riding.color.toLong() and 0xFFFFFFFF))
            badge == AutopilotBadge.Asking -> colors.onTertiary
            selected -> colors.onPrimary
            else -> colors.onPrimaryContainer
        }, spec, label = "fabIcon",
    )
    val hint = rememberAutopilotHint(home && badge == AutopilotBadge.Idle, nearby)
    // Kleiner Hüpfer: wenn er etwas sagt oder sich sein Zustand ändert.
    val hop = remember { Animatable(1f) }
    LaunchedEffect(hint != null, badge::class) {
        if (hint == null && badge == AutopilotBadge.Idle) return@LaunchedEffect
        hop.animateTo(1.09f, tween(130))
        hop.animateTo(1f, popSpring())
    }
    val tilt = remember { Animatable(0f) }
    LaunchedEffect(badge == AutopilotBadge.Asking) {
        tilt.animateTo(0f, tween(110))
        while (badge == AutopilotBadge.Asking) {
            delay(2_800)
            for (a in listOf(-14f, 11f, -7f, 0f)) tilt.animateTo(a, tween(110))
        }
    }
    val label = when (badge) {
        AutopilotBadge.Idle -> stringResource(R.string.header_autopilot)
        AutopilotBadge.Listening -> stringResource(R.string.a11y_autopilot_listening)
        AutopilotBadge.Asking -> stringResource(R.string.a11y_autopilot_asking)
        is AutopilotBadge.Riding -> badge.minutes?.let { stringResource(R.string.a11y_autopilot_riding, badge.line, it) } ?: stringResource(R.string.a11y_autopilot_riding_open, badge.line)
    }
    Box(contentAlignment = Alignment.Center) {
        AutopilotBubble(hint, onClick)
        // Der Puls blendet ein und aus, statt mitten in der Welle abzureißen.
        val listening by animateFloatAsState(if (badge == AutopilotBadge.Listening) 1f else 0f, tween(500), label = "listening")
        if (listening > 0f) {
            val pulse by rememberInfiniteTransition(label = "ring").animateFloat(0f, 1f, infiniteRepeatable(tween(2_400, easing = LinearEasing)), label = "pulse")
            Box(
                Modifier.size(64.dp).graphicsLayer {
                    scaleX = 1f + 0.35f * pulse
                    scaleY = scaleX
                    alpha = 0.5f * (1f - pulse) * listening
                }.border(2.dp, colors.primary, CircleShape),
            )
        }
        // Die letzte Fahrt merken: Beim Ausblenden bleiben Ring, Linie und Minuten stehen, statt auf null zu springen.
        var lastRide by remember { mutableStateOf(riding) }
        if (riding != null) lastRide = riding
        // Neuer Abschnitt: Der Ring fängt vorne an, statt rückwärts leerzulaufen.
        val ringAt = lastRide?.progress ?: 0f
        val filled = remember { Animatable(0f) }
        LaunchedEffect(ringAt) { if (ringAt < filled.value - 0.3f) filled.snapTo(0f); filled.animateTo(ringAt, tween(900)) }
        val outline by animateFloatAsState(if (selected && badge != AutopilotBadge.Idle) 1f else 0f, tween(300), label = "outline")
        val ring by animateFloatAsState(if (riding != null) 1f else 0f, tween(500), label = "ringIn")
        // Fährt er, macht der Knopf außen Platz für den Ring; die Gesamtgröße bleibt.
        val overlay = io.github.axon05.gleisbuch.app.ui.components.LocalOverlayHost.current
        Box(
            Modifier.size(64.dp).onGloballyPositioned { overlay.autopilotButton = it.boundsInRoot() }.drawBehind {
                if (ring <= 0f) return@drawBehind
                val w = 4.dp.toPx()
                val o = Offset(w / 2, w / 2)
                val s = Size(size.width - w, size.height - w)
                drawCircle(colors.surface.copy(alpha = ring), size.minDimension / 2 + 1.dp.toPx())
                drawArc(container.copy(alpha = 0.3f * ring), 0f, 360f, false, o, s, style = Stroke(w))
                drawArc(container.copy(alpha = ring), -90f, 360f * filled.value, false, o, s, style = Stroke(w, cap = StrokeCap.Round))
            },
        )
        FloatingActionButton(
            onClick = onClick,
            shape = CircleShape,
            containerColor = container,
            contentColor = content,
            elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
            modifier = Modifier.size(64.dp).graphicsLayer {
                // Nur gezeichnet kleiner, nicht neu vermessen: Sonst ruckelt die Schrift bei jedem Bild mit.
                val s = hop.value * (1f - 14f / 64f * ring)
                scaleX = s
                scaleY = s
                shape = CircleShape
                shadowElevation = 6.dp.toPx() * (1f - ring)
            }
                .drawWithContent {
                    drawContent()
                    if (outline > 0f) drawCircle(colors.onSurface.copy(alpha = outline), size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
                }
                .clearAndSetSemantics { contentDescription = label; role = Role.Button; this.selected = selected; onClick { onClick(); true } },
        ) {
            // Reihum: Linie, Tempo, Minuten bis zum nächsten Halt. Ohne GPS (Tunnel) fällt das Tempo weg.
            val kmh = rememberSpeed(riding != null)
            val speed by rememberUpdatedState(kmh)
            var lastKmh by remember { mutableIntStateOf(0) }
            if (kmh != null) lastKmh = kmh
            val exit by rememberUpdatedState(riding?.minutes)
            var turn by remember { mutableIntStateOf(FACE_LINE) }
            LaunchedEffect(riding != null) {
                turn = FACE_LINE
                while (riding != null) {
                    delay(if (turn == FACE_SPEED) 6_000 else 4_000)
                    turn = when (turn) {
                        FACE_LINE -> if (speed != null) FACE_SPEED else if (exit != null) FACE_MINUTES else FACE_LINE
                        FACE_SPEED -> if (exit != null) FACE_MINUTES else FACE_LINE
                        else -> FACE_LINE
                    }
                }
            }
            AnimatedContent(
                if (riding != null) turn else if (badge == AutopilotBadge.Asking) 1 else 0,
                modifier = Modifier.fillMaxSize(),
                // Erst geht das Alte, dann kommt das Neue; der Platz bleibt dabei immer gleich groß.
                transitionSpec = { (fadeIn(tween(240, 140)) + scaleIn(tween(240, 140), initialScale = 0.85f)) togetherWith fadeOut(tween(140)) using null },
                contentAlignment = Alignment.Center, label = "face",
            ) { face ->
                Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = if (face == 1) tilt.value else 0f }, contentAlignment = Alignment.Center) {
                    when (face) {
                        0 -> Icon(Icons.Filled.AutoMode, contentDescription = null)
                        1 -> Text("?", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        FACE_LINE -> Text(lastRide?.line.orEmpty().replace(" ", ""), fontWeight = FontWeight.Bold, maxLines = 1, autoSize = TextAutoSize.StepBased(11.sp, 21.sp), modifier = Modifier.padding(horizontal = 5.dp))
                        FACE_SPEED -> Figure("$lastKmh", stringResource(R.string.ride_kmh))
                        else -> lastRide?.minutes?.let { Figure("$it min", stringResource(R.string.button_stop), 17.sp) }
                    }
                }
            }
        }
    }
}

/** Die Gesichter des Knopfs während der Fahrt; 0 ist sein Zeichen, 1 das Fragezeichen. */
private const val FACE_LINE = 2
private const val FACE_MINUTES = 3
private const val FACE_SPEED = 4

/** Eine Zahl mit einem Wort darunter, eng genug für den runden Knopf. Der wird während der Fahrt kleiner gezeichnet, daher die Größen. */
@Composable
private fun Figure(value: String, unit: String, size: TextUnit = 23.sp) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(value, fontWeight = FontWeight.Bold, fontSize = size, lineHeight = size, maxLines = 1)
    Text(unit, fontSize = 11.sp, lineHeight = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
}

/** Bei jedem wievielten Start sich der Autopilot meldet, und wie lange. */
private const val HINT_EVERY = 3
private const val HINT_AFTER_MS = 2_600L
private const val HINT_MS = 6_000L

/** Einmal pro Prozess: Wer die App nur kurz verlässt, wird nicht noch einmal angesprochen. */
private var hintDone = false

/** Ein kurzer Satz des Autopiloten, bei etwa jedem dritten Start, sonst null. Der erste ist immer sein Name. */
@Composable
private fun rememberAutopilotHint(may: Boolean, nearby: suspend () -> List<NearStop>): String? {
    val context = LocalContext.current
    var hint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(may) {
        hint = null
        if (!may || hintDone) return@LaunchedEffect
        delay(HINT_AFTER_MS)
        hintDone = true
        val prefs = context.getSharedPreferences("hints", Context.MODE_PRIVATE)
        val starts = prefs.getInt("starts", 0)
        prefs.edit().putInt("starts", starts + 1).apply()
        if (starts % HINT_EVERY != 0) return@LaunchedEffect
        val turn = starts / HINT_EVERY
        // Jedes zweite Mal ein Hinweis auf Halte in der Nähe; ohne Standort oder Halte einer der festen Sätze.
        val stops = if (turn % 2 == 1) runCatching { nearby() }.getOrDefault(emptyList()) else emptyList()
        hint = when (val near = nearHint(turn, stops)) {
            is NearHint.Name -> context.getString(R.string.hint_near_name, near.stop.name, near.stop.meters)
            is NearHint.Count -> context.getString(R.string.hint_near_count, near.count)
            null -> context.getString(autopilotHint(turn, java.time.LocalTime.now().hour))
        }
        delay(HINT_MS)
        hint = null
    }
    return hint
}

/** Ein Halt in der Nähe mit Entfernung in Metern. */
data class NearStop(val name: String, val meters: Int)

internal sealed interface NearHint {
    data class Name(val stop: NearStop) : NearHint
    data class Count(val count: Int) : NearHint
}

/** Abwechselnd den nächsten Halt beim Namen nennen oder sagen, wie viele es sind. Weiter als 600 m ist nicht "in der Nähe". */
internal fun nearHint(turn: Int, stops: List<NearStop>): NearHint? {
    val near = stops.filter { it.meters <= 600 }.distinctBy { it.name }.sortedBy { it.meters }
    return when {
        near.isEmpty() -> null
        turn % 4 == 3 && near.size > 1 -> NearHint.Count(near.size)
        // Auf 10 m genau: Genauer weiß es das GPS auch nicht.
        else -> NearHint.Name(near[0].let { it.copy(meters = (it.meters / 10 * 10).coerceAtLeast(10)) })
    }
}

/** Reihum, damit sich nichts zweimal hintereinander wiederholt; morgens und abends mischt sich ein passender Satz dazu. */
internal fun autopilotHint(turn: Int, hour: Int): Int {
    val always = listOf(R.string.hint_name, R.string.hint_take_over, R.string.hint_just_ride, R.string.hint_hands_free)
    val now = when (hour) {
        in 5..9 -> R.string.hint_morning
        in 16..19 -> R.string.hint_evening
        in 22..23, in 0..4 -> R.string.hint_night
        else -> null
    }
    return if (turn == 0) always[0] else (listOfNotNull(now) + always.drop(1) + always[0]).let { it[(turn - 1) % it.size] }
}

/** Die Sprechblase über dem Knopf. Sie nimmt keinen Platz weg; antippen führt zum Autopiloten. */
@Composable
private fun AutopilotBubble(hint: String?, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    // Beim Ausblenden den letzten Satz weiterzeigen.
    var last by remember { mutableStateOf(hint) }
    if (hint != null) last = hint
    Box(
        Modifier.layout { measurable, _ ->
            val p = measurable.measure(Constraints())
            // Rechts bündig mit dem Knopf, direkt darüber.
            layout(0, 0) { p.place(32.dp.roundToPx() - p.width, -(40.dp.roundToPx() + p.height)) }
        },
    ) {
        AnimatedVisibility(
            hint != null,
            enter = scaleIn(spring(dampingRatio = 0.55f, stiffness = 380f), initialScale = 0.2f, transformOrigin = TransformOrigin(0.82f, 1f)) + fadeIn(tween(140)),
            exit = scaleOut(tween(200), targetScale = 0.4f, transformOrigin = TransformOrigin(0.82f, 1f)) + fadeOut(tween(180)),
        ) {
            Row(
                Modifier.padding(6.dp)
                    .drawBehind {
                        val r = 18.dp.toPx()
                        val tip = 9.dp.toPx()
                        val x = size.width - 26.dp.toPx()
                        val body = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height - tip, CornerRadius(r))) }
                        val tail = Path().apply { moveTo(x - tip, size.height - tip - 1f); lineTo(x, size.height); lineTo(x + tip, size.height - tip - 1f); close() }
                        val shape = Path.combine(PathOperation.Union, body, tail)
                        drawPath(shape, colors.primary)
                    }
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
                    .padding(start = 14.dp, end = 16.dp, top = 9.dp, bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Filled.AutoMode, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(18.dp))
                Text(last.orEmpty(), style = MaterialTheme.typography.titleSmall, color = colors.onPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 230.dp))
            }
        }
    }
}

@Composable
private fun PillTabs(tabs: List<Tab>, current: TopLevelRoute, onSelect: (TopLevelRoute?) -> Unit) {
        // Kein Tab passt (Autopilot ist offen): Markierung blendet aus und bleibt, wo sie war.
        val found = tabs.indexOfFirst { it.route == current }
        var index by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(found.coerceAtLeast(0)) }
        if (found >= 0) index = found
        val visible by androidx.compose.animation.core.animateFloatAsState(if (found >= 0) 1f else 0f, label = "indicatorAlpha")
        // Die Markierung gleitet mit Federung zum neuen Tab und schwingt kurz nach. Wie ein Stromabnehmer am Fahrdraht.
        val offset by animateDpAsState(
            targetValue = (TAB_WIDTH + TAB_GAP) * index,
            animationSpec = slideSpring(),
            label = "indicator",
        )
        Box {
            Box(
                Modifier
                    .offset(x = offset)
                    .graphicsLayer { alpha = visible }
                    .size(width = TAB_WIDTH, height = TAB_HEIGHT)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(TAB_GAP)) {
                tabs.forEach { tab -> PillTab(tab, selected = tab.route != null && tab.route == current, onClick = { onSelect(tab.route) }) }
            }
        }
}

private val TAB_WIDTH = 64.dp
private val TAB_HEIGHT = 48.dp
private val TAB_GAP = 4.dp

/**
 * Ein Tab mit fester Größe; die Markierung dahinter zeichnet [NavigationPill].
 * Beim Auswählen hüpft das Symbol kurz, die Farbe blendet über.
 */
@Composable
private fun PillTab(tab: Tab, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val content by animateColorAsState(if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant, label = "icon")
    val scale = remember { Animatable(1f) }
    LaunchedEffect(selected) {
        if (selected) {
            scale.snapTo(0.7f)
            scale.animateTo(1f, popSpring())
        }
    }
    Box(
        modifier = Modifier
            .size(width = TAB_WIDTH, height = TAB_HEIGHT)
            .clip(CircleShape)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        val face = LocalMyAvatar.current.takeIf { tab.route == ProfileRoute }
        val overlay = LocalOverlayHost.current
        // Solange das Bild ins Profil fliegt, ist sein Platz hier leer; danach springt es zurück.
        val away = tab.route == ProfileRoute && overlay.arrival?.hop == true
        val here by animateFloatAsState(if (away) 0f else 1f, if (away) snap() else popSpring(), label = "face")
        val ring by animateColorAsState(if (selected) colors.primary else Color.White.copy(alpha = 0.55f), label = "ring")
        // Das Profil ist man selbst: das eigene Bild statt eines Männchens.
        if (face != null) coil3.compose.AsyncImage(
            face, contentDescription = stringResource(tab.label), contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.onGloballyPositioned { overlay.myFace = it.boundsInWindow() }.graphicsLayer { scaleX = scale.value * here; scaleY = scale.value * here }.size(32.dp).border(2.dp, ring, CircleShape).padding(3.dp).clip(CircleShape),
        )
        else Icon(
            tab.icon,
            contentDescription = stringResource(tab.label),
            tint = content,
            modifier = Modifier.graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            },
        )
    }
}
