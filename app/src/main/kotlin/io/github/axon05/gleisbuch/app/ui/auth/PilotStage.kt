package io.github.axon05.gleisbuch.app.ui.auth

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.QuestionAnswer
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.ui.autopilot.beat
import io.github.axon05.gleisbuch.app.ui.autopilot.inkOn
import io.github.axon05.gleisbuch.app.ui.autopilot.rememberMovingTime
import io.github.axon05.gleisbuch.app.ui.autopilot.roundedLine
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing

/** Was er kann, je ein Satz. Nur, was es wirklich gibt. */
private val POINTS = listOf(
    Icons.Filled.DirectionsBus to R.string.pilot_point_find,
    Icons.Filled.CheckCircle to R.string.pilot_point_checkin,
    Icons.Filled.Route to R.string.pilot_point_along,
    Icons.Filled.Flag to R.string.pilot_point_exit,
    Icons.Filled.QuestionAnswer to R.string.pilot_point_ask,
)

/** So lange steht ein Satz. */
private const val POINT_MS = 2_300

/** Zarte Linien im Grün, Einheit: Bildschirmbreite. */
private val NET_LINES = listOf(
    listOf(Offset(-0.1f, 0.34f), Offset(0.30f, 0.34f), Offset(0.72f, -0.08f), Offset(0.72f, -0.3f)),
    listOf(Offset(1.1f, 0.62f), Offset(0.86f, 0.62f), Offset(0.62f, 0.86f), Offset(0.62f, 2.4f)),
    listOf(Offset(0.16f, -0.1f), Offset(0.16f, 0.92f), Offset(0.42f, 1.18f), Offset(1.1f, 1.18f)),
    listOf(Offset(-0.1f, 1.62f), Offset(0.52f, 1.62f), Offset(0.88f, 1.98f), Offset(0.88f, 2.4f)),
)

/**
 * Der Autopilot stellt sich vor, ganz in seinem Grün: sein Zeichen, sein Name, ein Satz nach dem anderen, was er kann. Unten
 * die eine Frage: [now] einrichten oder [later]. Das Grün selbst malt der Film dahinter.
 */
@Composable
internal fun PilotStage(green: Color, question: Question, now: () -> Unit, later: () -> Unit) {
    val ink = inkOn(green)
    // Uhr und Akku lesbar auf dem Grün, danach wieder wie im Design.
    val view = androidx.compose.ui.platform.LocalView.current
    val light = !io.github.axon05.gleisbuch.app.ui.theme.LocalPalette.current.dark
    androidx.compose.runtime.DisposableEffect(ink) {
        val bars = (view.context as? android.app.Activity)?.window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        bars?.isAppearanceLightStatusBars = ink != Color.White
        onDispose { bars?.isAppearanceLightStatusBars = light }
    }
    val time = rememberMovingTime(full = true)
    val pop = remember { Animatable(0f) }
    /** Auftritt: Name, dann Sätze, dann Frage. */
    var act by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        beat(260)
        act = 1
        pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 200f))
        act = 2
        beat(1_100)
        act = 3
    }
    var point by remember { mutableIntStateOf(0) }
    val ride = remember { Animatable(0f) }
    LaunchedEffect(act >= 2) {
        if (act < 2) return@LaunchedEffect
        while (true) { beat(POINT_MS.toLong()); kotlinx.coroutines.delay(1); if (kotlinx.coroutines.currentCoroutineContext()[androidx.compose.ui.MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect; point = (point + 1) % POINTS.size }
    }
    LaunchedEffect(point) { ride.animateTo(point.toFloat(), tween(620, easing = NavMorphEasing)) }

    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = pop.value.coerceIn(0f, 1f) }) {
        val t = time()
        NET_LINES.forEachIndexed { i, points ->
            val path = roundedLine(points.map { it * size.width }, size.width * 0.1f)
            drawPath(path, ink.copy(alpha = 0.09f), style = Stroke(size.width * 0.034f, cap = StrokeCap.Round))
            val m = PathMeasure().apply { setPath(path, false) }
            for (v in 0..1) drawCircle(Color.White.copy(alpha = 0.32f), size.width * 0.009f, m.getPosition(m.length * ((t / 13f + v * 0.5f + i * 0.23f) % 1f)))
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).shrink(maxHeight).heightIn(min = maxHeight).padding(horizontal = 28.dp).padding(top = 44.dp, bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.AutoMode, contentDescription = null, tint = ink, modifier = Modifier.size(132.dp).graphicsLayer { scaleX = 0.5f + 0.5f * pop.value; scaleY = scaleX; alpha = pop.value.coerceIn(0f, 1f) })
                val name = stringResource(R.string.header_autopilot)
                val flip by animateFloatAsState(if (act >= 1) 1f else 0f, tween(1_000, easing = LinearEasing), label = "flip")
                Row(Modifier.padding(top = 14.dp)) {
                    name.forEachIndexed { i, ch ->
                        Text("$ch", style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Black, color = ink, maxLines = 1, modifier = Modifier.graphicsLayer {
                            val p = ((flip - 0.05f * i) / 0.45f).coerceIn(0f, 1f)
                            rotationX = 90f * (1f - NavMorphEasing.transform(p)); alpha = if (p > 0f) 1f else 0f
                            cameraDistance = 12f * density
                        })
                    }
                }
                val claim by animateFloatAsState(if (act >= 2) 1f else 0f, tween(420), label = "claim")
                Text(stringResource(R.string.intro_claim), Modifier.graphicsLayer { alpha = claim }, style = MaterialTheme.typography.titleLarge, color = ink.copy(alpha = 0.78f))
            }
            val told by animateFloatAsState(if (act >= 2) 1f else 0f, tween(520), label = "told")
            Column(Modifier.fillMaxWidth().padding(vertical = 18.dp).graphicsLayer { alpha = told }, horizontalAlignment = Alignment.CenterHorizontally) {
                AnimatedContent(
                    point, Modifier.fillMaxWidth(),
                    transitionSpec = { (fadeIn(tween(380, delayMillis = 140)) + slideInHorizontally(tween(560, easing = NavMorphEasing)) { it / 3 }) togetherWith (fadeOut(tween(220)) + slideOutHorizontally(tween(420, easing = NavMorphEasing)) { -it / 3 }) },
                    label = "point",
                ) { i ->
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(POINTS[i].first, contentDescription = null, tint = ink, modifier = Modifier.size(44.dp))
                        Text(stringResource(POINTS[i].second), style = MaterialTheme.typography.headlineMedium.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading), fontWeight = FontWeight.Bold, color = ink, textAlign = TextAlign.Center, minLines = 2, maxLines = 2)
                    }
                }
                // Eine Strecke mit einem Halt je Satz; der weiße Punkt fährt mit.
                Canvas(Modifier.padding(top = 14.dp).widthIn(max = 260.dp).fillMaxWidth().height(24.dp)) {
                    val r = 5.dp.toPx()
                    val a = 12.dp.toPx()
                    val span = size.width - 2 * a
                    fun x(p: Float) = a + span * p / POINTS.lastIndex
                    val y = size.height / 2
                    drawLine(ink.copy(alpha = 0.25f), Offset(x(0f), y), Offset(x(POINTS.lastIndex.toFloat()), y), 6.dp.toPx(), StrokeCap.Round)
                    drawLine(ink, Offset(x(0f), y), Offset(x(ride.value), y), 6.dp.toPx(), StrokeCap.Round)
                    for (i in POINTS.indices) { drawCircle(green, r * 1.7f, Offset(x(i.toFloat()), y)); drawCircle(if (ride.value >= i - 0.05f) ink else ink.copy(alpha = 0.35f), r, Offset(x(i.toFloat()), y)) }
                    drawCircle(ink, r * 2.3f, Offset(x(ride.value), y)); drawCircle(Color.White, r * 1.6f, Offset(x(ride.value), y))
                }
            }
            val asked by animateFloatAsState(if (act >= 3) 1f else 0f, tween(520, easing = NavMorphEasing), label = "asked")
            Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().graphicsLayer { alpha = asked; translationY = (1f - asked) * 28.dp.toPx() }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(question.text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = ink, textAlign = TextAlign.Center)
                question.hint?.let { Text(it, Modifier.padding(top = 6.dp, bottom = 16.dp), style = MaterialTheme.typography.bodyMedium, color = ink.copy(alpha = 0.8f), textAlign = TextAlign.Center) }
                Button(now, modifier = Modifier.fillMaxWidth().height(60.dp), enabled = act >= 3, colors = ButtonDefaults.buttonColors(ink, green, ink, green), shapes = ButtonDefaults.shapes()) {
                    Text(question.options[0].label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                TextButton(later, modifier = Modifier.fillMaxWidth().height(52.dp), enabled = act >= 3, colors = ButtonDefaults.textButtonColors(contentColor = ink, disabledContentColor = ink)) {
                    Text(question.options[1].label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
