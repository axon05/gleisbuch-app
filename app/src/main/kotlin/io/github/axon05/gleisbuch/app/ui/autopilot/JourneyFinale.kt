package io.github.axon05.gleisbuch.app.ui.autopilot

import io.github.axon05.gleisbuch.app.autopilot.NetworkPlan
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.autopilot.JourneyState
import io.github.axon05.gleisbuch.app.autopilot.JourneySummary
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import io.github.axon05.gleisbuch.app.ui.posts.LineBadge
import io.github.axon05.gleisbuch.app.ui.posts.clockOf
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.roundToInt

/** Die Farbe, mit der die Reise aus dem Plan kommt: die des ersten Verkehrsmittels, ohne Fahrt das Grün des Autopiloten. */
@Composable
internal fun firstColor(last: JourneyState.Finished?, plan: NetworkPlan?): androidx.compose.ui.graphics.Color =
    last?.legs?.firstOrNull()?.let { lineTint(plan, it.trip.departure.line) } ?: MaterialTheme.colorScheme.primary

/** Wohin es von der Abschlussseite geht. Erst zieht sich die Linie in den Plan zurück, dann wechselt die Seite. */
internal enum class Leaving { Home, Again }

/**
 * Das Fazit nach dem Autopiloten: Deine Reise fährt noch einmal vor. Die Linie kommt aus dem Plan, jeder Halt
 * erscheint, wenn das Licht ihn erreicht, die Zahlen zählen hoch. Am Ende mündet sie in den Knopf für die nächste.
 */
@Composable
internal fun JourneyFinale(plan: NetworkPlan?, last: JourneyState.Finished?, points: Map<Long, Int>, leaving: Leaving?, onLeft: (Leaving) -> Unit, onStart: () -> Unit) {
    val legs = last?.legs.orEmpty()
    val summary = remember(legs, points) { JourneySummary.of(legs, points) }
    // Unterwegs von Hand beendet: Wo man aussteigt, ist noch offen. Dann keine Zahlen bis zur Endhaltestelle behaupten.
    val openEnd = legs.lastOrNull()?.let { it.exit == null && it.plannedExit == null } == true
    val colors = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    // Jeder Abschnitt in der Farbe seines Verkehrsmittels, wie auf dem Plan während der Fahrt. Fußwege sind grau,
    // und das letzte Stück ist grün: Es führt zum Autopiloten.
    val tint = { i: Int ->
        val next = summary.stops.getOrNull(i)?.next?.let { legs.getOrNull(it) }
        when {
            next != null -> lineTint(plan, next.trip.departure.line)
            i >= summary.stops.lastIndex || legs.isEmpty() -> colors.primary
            else -> colors.outline
        }
    }

    val rail = remember { Rail(FINALE_PLAN, 10.dp) }
    // Ohne Fahrt bleibt ein einzelner Halt neben dem Text, damit die Linie trotzdem irgendwo ankommt.
    rail.keys = if (summary.stops.isEmpty()) listOf(0) else summary.stops.indices.toList()
    rail.toButton = true
    val density = LocalDensity.current
    val shape by remember(density) { derivedStateOf { rail.shape(density) } }
    val progress = remember { Animatable(0f) }
    val counted = remember { Animatable(0f) }
    val content by animateFloatAsState(if (leaving != null) 0f else 1f, tween(260), label = "content")
    val soft = with(density) { 44.dp.toPx() }

    LaunchedEffect(Unit) {
        haptics.arrive()
        beat(350)
        counted.animateTo(1f, tween(1_300, easing = NavMorphEasing))
    }
    LaunchedEffect(leaving) {
        if (leaving != null) {
            haptics.swoosh()
            progress.animateTo(0f, tween(520, easing = NavMorphEasing))
            onLeft(leaving)
        } else {
            beat(300)
            // Eine Reise mit vielen Halten darf etwas länger vorfahren, aber niemand wartet gern auf Durchsagen.
            val ms = (1_100 + 260 * rail.keys.size).coerceAtMost(2_800)
            snapshotFlow { shape?.target }.distinctUntilChanged().collectLatest { target ->
                if (target != null) progress.animateTo(target, tween(if (progress.value == 0f) ms else 500, easing = NavMorphEasing))
            }
        }
    }
    val time = rememberMovingTime()

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .onGloballyPositioned { rail.root = it }
                .drawBehind { shape?.let { drawRail(it, progress.value, tint, colors.surface, colors.onSurface, time(), leaving != null, content) } },
        ) {
            Column(Modifier.fillMaxWidth().graphicsLayer { alpha = content }.padding(top = LEAD)) {
                val title = Modifier.padding(start = GUTTER).graphicsLayer { alpha = (counted.value * 3).coerceIn(0f, 1f) }
                Text(
                    stringResource(if (legs.isEmpty() || openEnd) R.string.finale_none_title else R.string.finale_title),
                    style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, modifier = title,
                )
                // Selbst beendet, weil lange nichts passiert ist: dazusagen.
                val why = when (last?.reason) {
                    io.github.axon05.gleisbuch.app.autopilot.FinishReason.NoMovement -> R.string.finale_no_movement
                    io.github.axon05.gleisbuch.app.autopilot.FinishReason.MaxDuration -> R.string.finale_max_duration
                    else -> null
                }
                if (why != null) Text(stringResource(why), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, modifier = title)
                if (legs.isEmpty()) {
                    Row(Modifier.padding(top = 8.dp)) {
                        Box(Modifier.size(GUTTER, 24.dp).onGloballyPositioned { rail.station(0, it) })
                        Text(stringResource(R.string.finale_none_text), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                    }
                } else {
                    if (openEnd) Spacer(Modifier.height(18.dp))
                    else Row(Modifier.fillMaxWidth().padding(start = GUTTER, top = 10.dp, bottom = 22.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        summary.travelTime?.let { d ->
                            val min = (d.inWholeMinutes * counted.value).roundToInt()
                            Number(if (d.inWholeMinutes >= 60) stringResource(R.string.finale_hours, min / 60, min % 60) else stringResource(R.string.finale_minutes, min), stringResource(R.string.finale_time))
                        }
                        summary.km?.let { Number(stringResource(R.string.finale_km, it * counted.value), stringResource(R.string.finale_distance)) }
                        summary.points?.let { Number((it * counted.value).roundToInt().toString(), pluralStringResource(R.plurals.finale_points, (it * counted.value).roundToInt())) }
                    }
                    summary.stops.forEachIndexed { i, stop ->
                        val reveal = Modifier.graphicsLayer {
                            val p = shape?.reached(i, progress.value, soft) ?: 0f
                            alpha = p
                            translationX = (1f - p) * 14.dp.toPx()
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(GUTTER, 28.dp).onGloballyPositioned { rail.station(i, it) })
                            Text(
                                stop.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = reveal.weight(1f),
                            )
                            (stop.arrival ?: stop.departure)?.let {
                                Text(clockOf(it), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant, modifier = reveal.padding(start = 10.dp))
                            }
                        }
                        if (i < summary.stops.lastIndex) Box(reveal.padding(start = GUTTER).height(46.dp), contentAlignment = Alignment.CenterStart) {
                            val leg = stop.next?.let { legs.getOrNull(it) }
                            if (leg == null) Text(stringResource(R.string.finale_walk), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LineBadge(leg.trip.departure.line, "#%06X".format(lineTint(plan, leg.trip.departure.line).toArgb() and 0xFFFFFF), null, leg.trip.departure.product)
                                Text(
                                    stringResource(if (leg.statusId != null) R.string.finale_checked_in else R.string.finale_not_checked_in),
                                    style = MaterialTheme.typography.bodySmall, color = if (leg.statusId != null) colors.primary else colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(FINALE))
                Box(Modifier.fillMaxWidth().onGloballyPositioned { rail.button = rail.top(it) }, contentAlignment = Alignment.Center) {
                    HoldButton(
                        stringResource(R.string.autopilot_new_journey), onStart,
                        Modifier.graphicsLayer {
                            // Der Knopf wächst auf, wenn die Linie bei ihm ankommt.
                            val p = shape?.let { ((progress.value - it.target + soft * 2) / (soft * 2)).coerceIn(0f, 1f) } ?: 0f
                            alpha = p
                            scaleX = 0.88f + 0.12f * p
                            scaleY = scaleX
                        },
                        onLine = true,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Number(value: String, label: String) = Column {
    Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Start)
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
