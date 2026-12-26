package io.github.axon05.gleisbuch.app.ui.auth

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material.icons.filled.Transgender
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material.icons.filled.Weekend
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import io.github.axon05.gleisbuch.app.ui.autopilot.beat
import io.github.axon05.gleisbuch.app.ui.autopilot.rememberMovingTime
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import io.github.axon05.gleisbuch.app.ui.settings.themeNames
import io.github.axon05.gleisbuch.app.ui.theme.GleisbuchTheme
import io.github.axon05.gleisbuch.app.ui.theme.Motif
import io.github.axon05.gleisbuch.app.ui.theme.Palette
import io.github.axon05.gleisbuch.app.ui.theme.ThemeChoice
import io.github.axon05.gleisbuch.app.ui.theme.drawMotif
import io.github.axon05.gleisbuch.app.ui.theme.paletteFor
import kotlin.math.abs
import kotlin.math.floor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Das Zeichen eines Designs auf seinem Knopf. */
private fun signOf(choice: ThemeChoice): ImageVector = when (choice) {
    ThemeChoice.NACHTGLEIS -> Icons.Filled.Route
    ThemeChoice.MORGENROT -> Icons.Filled.WbTwilight
    ThemeChoice.TAGESLICHT -> Icons.Filled.LightMode
    ThemeChoice.SAISONAL -> when (java.time.LocalDate.now().monthValue) {
        12, 1, 2 -> Icons.Filled.AcUnit
        3, 4, 5 -> Icons.Filled.LocalFlorist
        6, 7, 8 -> Icons.Filled.WbSunny
        else -> Icons.Filled.Eco
    }
    ThemeChoice.MATERIAL_YOU -> Icons.Filled.Wallpaper
    ThemeChoice.SCHLICHT -> Icons.Filled.RadioButtonChecked
    ThemeChoice.PRIDE -> Icons.Filled.Favorite
    ThemeChoice.FUEHRERSTAND -> Icons.Filled.Speed
    ThemeChoice.NACHTZUG -> Icons.Filled.Bedtime
    ThemeChoice.SALONWAGEN -> Icons.Filled.Weekend
    ThemeChoice.KIRSCHBLUETE -> Icons.Filled.Spa
    ThemeChoice.SIGNAL -> Icons.Filled.Traffic
    ThemeChoice.TRANS -> Icons.Filled.Transgender
}

/** Höhe des Knopfs auf der ganzen Seite. */
internal const val DESIGN_EYE = 0.42f

/**
 * Die Designwahl: ein großer Knopf in der Mitte, durch den die Linien des Designs laufen. Wischen dreht zum nächsten, und
 * das ganze Bild nimmt seine Farben an. Rastet einer ein, drückt er sich kurz ein, und Licht läuft über die Linien.
 * Was in der Mitte liegen bleibt, gilt sofort. Mit [tour] dreht es von selbst, bis man es anfasst.
 * [backdrop]: Das Design füllt den Hintergrund. Ohne malt es nur Knopf und Linien, und die Schrift bleibt in den Farben der Seite.
 */
@Composable
internal fun DesignStage(
    current: ThemeChoice, tour: Boolean, onPick: (ThemeChoice) -> Unit, modifier: Modifier = Modifier,
    backdrop: Boolean = true, eye: Float = DESIGN_EYE, button: Dp = 76.dp,
    above: @Composable () -> Unit = {}, below: @Composable () -> Unit = {},
) {
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val all = ThemeChoice.entries
    val palettes = all.map { paletteFor(it) }
    val signs = all.map { rememberVectorPainter(signOf(it)) }
    val pager = rememberPagerState(all.indexOf(current)) { all.size }
    val time = rememberMovingTime()
    var touring by remember { mutableStateOf(tour) }
    var touches by remember { mutableIntStateOf(0) }
    LaunchedEffect(pager) { pager.interactionSource.interactions.collect { if (it is DragInteraction.Start) { touring = false; touches++ } } }
    // Fünf Sekunden nach der letzten Berührung geht es von selbst weiter.
    if (tour) LaunchedEffect(touches) { if (touches > 0) { delay(RESUME); touring = true } }
    LaunchedEffect(touring) {
        if (!touring || currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        while (true) { beat(1_700); pager.animateScrollToPage((pager.currentPage + 1) % all.size, animationSpec = tween(720, easing = NavMorphEasing)) }
    }
    /** Der Knopf gibt nach und federt zurück; [pulse] ist das Licht, das dabei über die Linien läuft. */
    val press = remember { Animatable(0f) }
    val pulse = remember { Animatable(1f) }
    val pick by rememberUpdatedState(onPick)
    val chosen by rememberUpdatedState(current)
    // Beim Öffnen ist das geltende Design oft noch nicht gelesen: Dann rückt der Knopf nach, bis jemand ihn anfasst.
    LaunchedEffect(current) { if (!tour && touches == 0 && pager.settledPage != all.indexOf(current)) pager.scrollToPage(all.indexOf(current)) }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.drop(1).collect {
            if (all[it] == chosen && touches == 0) return@collect
            if (!touring) { haptics.confirm(); pick(all[it]) }
            launch { press.animateTo(1f, tween(110)); press.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = 320f)) }
            launch { pulse.snapTo(0f); pulse.animateTo(1f, tween(900, easing = LinearEasing)) }
        }
    }
    fun at() = pager.currentPage + pager.currentPageOffsetFraction

    BoxWithConstraints(modifier) {
        val tall = maxHeight
        val tight = backdrop && tall < SMALL
        @Suppress("NAME_SHADOWING") val eye = if (tight) 0.34f else eye
        @Suppress("NAME_SHADOWING") val button = if (tight) button * 0.8f else button
        Canvas(Modifier.fillMaxSize()) {
            val pos = at().coerceIn(0f, all.lastIndex.toFloat())
            val a = floor(pos).toInt().coerceIn(0, all.lastIndex)
            val b = (a + 1).coerceAtMost(all.lastIndex)
            val f = pos - a
            val w = size.width
            val hub = Offset(w / 2, size.height * eye)
            if (backdrop) {
                drawRect(palettes[a].canvas)
                // Das nächste Design zieht mit weicher Kante herein. Überblendet würde aus Hell und Dunkel ein Grau.
                if (f > 0f) {
                    val soft = w * 0.35f
                    val edge = lerp(w + soft, -soft, f)
                    val next = palettes[b].canvas
                    drawRect(Brush.horizontalGradient(listOf(next.copy(alpha = 0f), next), edge - soft, edge + soft))
                }
                val glow = lerp(palettes[a].accent, palettes[b].accent, f)
                val lit = 1f + 0.25f * (1f - pulse.value)
                drawRect(Brush.radialGradient(listOf(glow.copy(alpha = (0.30f * lit).coerceAtMost(1f)), glow.copy(alpha = 0.10f), Color.Transparent), hub, w * 0.95f))
                // Das Motiv zieht langsamer mit als der Knopf: Es liegt weiter hinten.
                translate(left = -f * w * 0.45f) { drawMotif(palettes[a], (1f - f * 1.5f).coerceAtLeast(0f) * 1.7f, reach = 1.2f) }
                if (b != a) translate(left = (1f - f) * w * 0.45f) { drawMotif(palettes[b], (f * 1.5f - 0.5f).coerceAtLeast(0f) * 1.7f, reach = 1.2f) }
            }
            val gap = w * 0.43f
            val r = button.toPx()
            for (i in (a - 2).coerceAtLeast(0)..(b + 2).coerceAtMost(all.lastIndex)) lanes(palettes[i], hub.x + (i - pos) * gap, hub.y, gap, i == 0, i == all.lastIndex, time(), if (i == pager.settledPage) pulse.value else 1f)
            for (i in (a - 1).coerceAtLeast(0)..(b + 1).coerceAtMost(all.lastIndex)) {
                val p = palettes[i]
                val near = NavMorphEasing.transform((1f - abs(i - pos)).coerceIn(0f, 1f))
                val c = Offset(hub.x + (i - pos) * gap, hub.y)
                val s = lerp(r * 0.36f, r, near) * (1f - 0.09f * press.value * near)
                if (near > 0f) drawCircle(Brush.radialGradient(listOf(p.accent.copy(alpha = 0.55f * near), Color.Transparent), c, s * 1.7f), s * 1.7f, c)
                // Weißer Ring wie an jedem Halt, innen der Knopf mit etwas Wölbung.
                if (backdrop && !p.dark) drawCircle(p.ink.copy(alpha = 0.85f), s * 1.04f, c)
                drawCircle(Color.White, s, c)
                val face = s * lerp(0.62f, 0.90f, near)
                drawCircle(Brush.verticalGradient(listOf(lerp(p.accent, Color.White, 0.22f), p.accent, lerp(p.accent, Color.Black, 0.16f)), c.y - face, c.y + face), face, c)
                val sign = face * 1.05f
                translate(c.x - sign / 2, c.y - sign / 2) { with(signs[i]) { draw(Size(sign, sign), alpha = lerp(0.7f, 1f, near), colorFilter = ColorFilter.tint(p.onAccent)) } }
            }
        }
        HorizontalPager(
            pager, Modifier.fillMaxSize().pointerInput(Unit) {
                detectTapGestures { o ->
                    touring = false
                    touches++
                    val to = pager.currentPage + if (o.x < size.width * 0.28f) -1 else if (o.x > size.width * 0.72f) 1 else 0
                    if (to == pager.currentPage) scope.launch {
                        haptics.confirm()
                        pick(all[to])
                        launch { pulse.snapTo(0f); pulse.animateTo(1f, tween(900, easing = LinearEasing)) }
                        press.animateTo(1f, tween(110)); press.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = 320f))
                    } else if (to in all.indices) scope.launch { pager.animateScrollToPage(to, animationSpec = tween(620, easing = NavMorphEasing)) }
                }
            },
        ) { page ->
            val name = stringResource(themeNames.getValue(all[page]).first)
            Box(Modifier.fillMaxSize().semantics { contentDescription = name; selected = page == pager.settledPage })
        }
        // Name und Satz ziehen mit dem Finger mit, schneller als der Hintergrund.
        val middle = pager.currentPage
        Box(Modifier.fillMaxWidth().offset(y = tall * eye + button + if (tight) 20.dp else if (backdrop) 34.dp else 14.dp)) {
            for (i in (middle - 1).coerceAtLeast(0)..(middle + 1).coerceAtMost(all.lastIndex)) {
                val p = palettes[i]
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 32.dp).graphicsLayer {
                        val d = i - at()
                        alpha = (1f - 2.2f * abs(d)).coerceAtLeast(0f)
                        translationX = d * size.width * 0.8f
                    }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val (name, text) = themeNames.getValue(all[i])
                    Text(stringResource(name), style = if (backdrop) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, color = if (backdrop) p.ink else MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center, maxLines = 1)
                    Text(stringResource(text), style = MaterialTheme.typography.bodyLarge, color = if (backdrop) p.muted else MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, minLines = 2)
                }
            }
        }
        val ground = MaterialTheme.colorScheme.onBackground
        // Überschrift und Knöpfe tragen die Farben des Designs, das gerade in der Mitte liegt.
        GleisbuchTheme(palettes[middle]) {
            Column(Modifier.align(Alignment.TopCenter).fillMaxWidth()) { above() }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Marks(all.size, ::at, palettes, if (backdrop) palettes[middle].ink else ground)
                below()
            }
        }
    }
}

/** Ein Punkt je Design in seiner Farbe; der gewählte zieht sich in die Länge. */
@Composable
private fun Marks(count: Int, at: () -> Float, palettes: List<Palette>, ink: Color) = Canvas(Modifier.padding(vertical = 10.dp).fillMaxWidth().padding(vertical = 4.dp)) {
    val dot = 7.dp.toPx()
    val gap = 7.dp.toPx()
    val long = 22.dp.toPx()
    val pos = at()
    val here = palettes[pos.toInt().coerceIn(0, count - 1)]
    var x = (size.width - (count * dot + (count - 1) * gap + long - dot)) / 2
    for (i in 0 until count) {
        val near = (1f - abs(i - pos)).coerceIn(0f, 1f)
        val w = lerp(dot, long, near)
        drawRoundRect(lerp(ink.copy(alpha = 0.28f), here.accent, near), Offset(x, -dot / 2), Size(w, dot), CornerRadius(dot / 2))
        x += w + gap
    }
}

/** Die Linien eines Designs nebeneinander, von der Mitte zum linken bis zur Mitte zum rechten Nachbarn; dort gehen sie weich über. */
private fun DrawScope.lanes(p: Palette, x: Float, y: Float, gap: Float, first: Boolean, last: Boolean, time: Float, pulse: Float) {
    // Das ruhigste Design bleibt bei einer Linie.
    val colors = if (p.motif == Motif.SINGLE) p.rail.take(1) else p.rail
    val wide = 6.dp.toPx()
    val step = 10.5.dp.toPx()
    val left = if (first) x - gap * 2 else x - gap * 0.68f
    val right = if (last) x + gap * 2 else x + gap * 0.68f
    if (right < 0f || left > size.width) return
    colors.forEachIndexed { i, c ->
        val at = y + (i - (colors.size - 1) / 2f) * step
        val soft = 0.36f * gap / (right - left)
        val brush = Brush.horizontalGradient(0f to if (first) c else c.copy(alpha = 0f), soft to c, 1f - soft to c, 1f to if (last) c else c.copy(alpha = 0f), startX = left, endX = right)
        drawLine(brush, Offset(left, at), Offset(right, at), wide)
        // Beim Einrasten läuft Licht vom Knopf nach außen.
        if (pulse < 1f) for (side in listOf(-1f, 1f)) {
            val h = Offset(x + side * gap * 1.2f * pulse, at)
            drawCircle(Color.White.copy(alpha = 0.9f * (1f - pulse)), wide * 0.75f, h)
            drawLine(Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.8f * (1f - pulse))), minOf(h.x, h.x - side * gap * 0.3f), maxOf(h.x, h.x - side * gap * 0.3f)).takeIf { side > 0f }
                ?: Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.8f * (1f - pulse)), Color.White.copy(alpha = 0f)), h.x, h.x + gap * 0.3f), h, Offset(h.x - side * gap * 0.3f, at), wide)
        }
        // Und dazwischen ist immer jemand unterwegs.
        val run = ((time / 5f + i * 0.37f) % 1f)
        val v = lerp(left, right, if (i % 2 == 0) run else 1f - run)
        drawCircle(Color.White.copy(alpha = (minOf(run, 1f - run) * 5f).coerceIn(0f, 1f)), wide * 0.36f, Offset(v, at))
    }
}
