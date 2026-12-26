package io.github.axon05.gleisbuch.app.ui.autopilot

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.StatusBarScrim
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/**
 * Eine Seite in der Sprache des Autopiloten: oben der Netzplan, daraus wächst eine Linie, und jeder Abschnitt der
 * Seite ist ein Halt daran. Anmeldung und "Einchecken" sind so gebaut; der Autopilot selbst zeichnet mit denselben Teilen.
 */
internal class RailPageScope(
    private val rail: Rail,
    private val reached: (Int) -> Float,
    private val atButton: () -> Float,
) {
    /** Ein Halt. [key] ist seine Nummer in der Liste der Seite; der Inhalt erscheint, wenn das Licht ankommt. */
    @Composable
    fun Stop(key: Int, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
        Row(modifier.fillMaxWidth().padding(bottom = 22.dp)) {
            Box(Modifier.size(GUTTER, 28.dp).onGloballyPositioned { rail.station(key, it) })
            Column(
                Modifier.weight(1f).graphicsLayer {
                    val p = reached(key)
                    alpha = p
                    translationX = (1f - p) * 14.dp.toPx()
                },
                content = content,
            )
        }
    }

    /** Die eigene Antwort rechts am Halt [key], mit ihrem Zweig der Linie. Ein Tipp ändert sie. */
    @Composable
    fun Answer(key: Int, text: String, line: androidx.compose.ui.graphics.Color, icon: @Composable () -> Unit, onClick: () -> Unit) = Reply(text, line, rail, key, icon, onClick)

    /** Endstation: ein gefüllter Knopf, in den die Linie mündet. */
    @Composable
    fun Terminus(label: String, busy: Boolean, onClick: () -> Unit) {
        val haptics = rememberHaptics()
        Spacer(Modifier.height(FINALE - 22.dp))
        Box(Modifier.fillMaxWidth().onGloballyPositioned { rail.button = rail.top(it) }, contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .graphicsLayer { val p = atButton(); alpha = p; scaleX = 0.88f + 0.12f * p; scaleY = scaleX }
                    .widthIn(max = 420.dp).fillMaxWidth().height(64.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(enabled = !busy, role = Role.Button) { haptics.confirm(); onClick() },
                contentAlignment = Alignment.Center,
            ) {
                if (busy) LoadingIndicator(Modifier.size(30.dp), color = MaterialTheme.colorScheme.onPrimary)
                else Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}

/**
 * [stops] sind die Nummern der sichtbaren Halte in Reihenfolge, die Nummer bestimmt auch die Farbe. [planSize] ist die
 * Größe des Plans; 0 klappt ihn weg (z. B. beim Tippen). [header] steht neben der Linie über dem ersten Halt.
 */
@Composable
internal fun RailPage(
    stops: List<Int>,
    planSize: Dp,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    toButton: Boolean = false,
    /** Alle Linien des Plans in voller Farbe statt nur der, die in die Seite führt. */
    bright: Boolean = false,
    /** Schwarzer Grund wie im Autopiloten unterwegs, ohne Polarlicht. */
    dark: Boolean = false,
    scroll: ScrollState = rememberScrollState(),
    header: @Composable ColumnScope.() -> Unit,
    footer: @Composable ColumnScope.() -> Unit = {},
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable RailPageScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val palette = railPalette()
    // Die Linie, die aus dem Plan kommt, trägt schon die Farbe des ersten Halts.
    val tint = { key: Int -> palette[key.coerceAtLeast(0) % palette.size] }
    val rail = remember { Rail(CHAT_PLAN) }
    rail.keys = stops
    rail.toButton = toButton
    val density = LocalDensity.current
    val shape by remember(density) { derivedStateOf { rail.shape(density) } }
    val progress = remember { Animatable(0f) }
    val soft = with(density) { 44.dp.toPx() }
    var grown by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (grown) progress.snapTo(snapshotFlow { shape?.target }.filterNotNull().first()) else beat(260)
        grown = true
        val ms = (900 + 220 * rail.keys.size).coerceAtMost(2_200)
        snapshotFlow { shape?.target }.distinctUntilChanged().collectLatest { target ->
            if (target != null) progress.animateTo(target, tween(if (progress.value == 0f) ms else 420, easing = NavMorphEasing))
        }
    }
    val scope = remember {
        RailPageScope(
            rail,
            reached = { key -> shape?.reached(key, progress.value, soft) ?: 0f },
            atButton = { shape?.let { ((progress.value - it.target + soft * 2) / (soft * 2)).coerceIn(0f, 1f) } ?: 0f },
        )
    }
    val time = rememberMovingTime()
    val height by animateDpAsState(planSize, tween(420, easing = NavMorphEasing), label = "plan")

    Box(modifier.fillMaxSize()) {
        if (!dark) CalmAurora(Modifier.fillMaxSize())
        Column(
            Modifier.fillMaxSize().imePadding().verticalScroll(scroll).statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(12.dp))
            // Der Plan schrumpft als Ganzes; in der Breite bleibt er in der Mitte, damit die Linie anschließt.
            Box(Modifier.height(height.coerceAtLeast(if (onBack != null) 40.dp else 0.dp)), contentAlignment = Alignment.BottomCenter) {
                if (height > 24.dp) CalmPlan(palette[stops.firstOrNull() ?: 0], Modifier.size(height).graphicsLayer { alpha = (height / CHAT_PLAN).coerceIn(0f, 1f) }.clip(RoundedCornerShape(22)), bright)
            }
            Box(
                Modifier.fillMaxWidth().onGloballyPositioned { rail.root = it }
                    .drawBehind { shape?.let { drawRail(it, progress.value, tint, colors.surface, colors.onSurface, time(), false, 1f) } },
            ) {
                Column(Modifier.fillMaxWidth().padding(top = LEAD)) {
                    Column(Modifier.padding(start = GUTTER, bottom = 20.dp), content = header)
                    scope.content()
                }
            }
            footer()
        }
        // Beim Scrollen läuft der Inhalt unter der Uhrzeit weich aus.
        StatusBarScrim(Modifier.align(Alignment.TopCenter))
        if (onBack != null) {
            Box(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
                CornerButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onClick = onBack)
            }
        }
        overlay()
    }
}
