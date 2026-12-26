package io.github.axon05.gleisbuch.app.ui.autopilot

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.autopilot.AutopilotHistory
import io.github.axon05.gleisbuch.app.ui.components.FlapText
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.Stagger
import io.github.axon05.gleisbuch.app.ui.components.railColor
import io.github.axon05.gleisbuch.app.ui.components.rememberStagger
import io.github.axon05.gleisbuch.app.ui.posts.LineBadge
import io.github.axon05.gleisbuch.app.ui.posts.lineLabel
import io.github.axon05.gleisbuch.app.ui.theme.pilotInk
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.time.Instant

private fun day(ms: Long): LocalDate = java.time.Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

/**
 * Das Logbuch: jede Fahrt des Autopiloten als eigene Strecke. Der Ring am Einstieg zeigt, wie sicher er war. Lag er erst
 * falsch, zweigt dort ein totes Gleis ab; hat er gezweifelt, ist die Linie ein Stück gestrichelt.
 */
@Composable
internal fun LogbookPage(entries: List<AutopilotHistory.Entry>) {
    val rides = remember(entries) { logbook(entries) }
    // Fahrten aus der Simulation zählen nur, solange es keine echten gibt.
    val counted = rides.filter { !it.simulated }.ifEmpty { rides }
    val stagger = rememberStagger()
    val colors = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 48.dp)) {
        item(key = "head") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.log_title), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.log_text), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                if (counted.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    Figure("${counted.size}", stringResource(R.string.log_rides), 0)
                    Figure("${counted.count { it.right } * 100 / counted.size} %", stringResource(R.string.log_right), 150)
                }
            }
        }
        rides.withIndex().groupBy { day(it.value.start) }.forEach { (date, own) ->
            item(key = "day-$date") {
                val today = LocalDate.now()
                val label = when (date) {
                    today -> stringResource(R.string.day_today)
                    today.minusDays(1) -> stringResource(R.string.day_yesterday)
                    else -> DateTimeFormatter.ofPattern(if (date.year == today.year) "EEEE, d. MMMM" else "d. MMMM yyyy", LocalLocale.current.platformLocale).format(date)
                }
                Text(label, Modifier.padding(top = 22.dp, bottom = 6.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            itemsIndexed(own, key = { _, it -> "ride-${it.value.start}-${it.index}" }) { i, ride -> LogRow(ride.value, i, stagger) }
        }
    }
}

@Composable
private fun Figure(value: String, label: String, delayMs: Int) = Column {
    FlapText(value, MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black), color = pilotInk(), delayMs = delayMs)
    Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun LogRow(ride: LogRide, index: Int, stagger: Stagger) {
    val colors = MaterialTheme.colorScheme
    val line = ride.line?.let { railColor(it, null, null, null) } ?: colors.primary
    val key = "log-${ride.start}"
    val play = remember(key) { stagger.seen.add(key) }
    val grow = remember(key) { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(key) { if (grow.value < 1f) grow.animateTo(1f, tween(1_000, delayMillis = index.coerceAtMost(6) * 110, easing = LinearEasing)) }
    val dead = colors.onSurfaceVariant.copy(alpha = 0.55f)
    val wrong = ride.wrong.isNotEmpty() || ride.removed
    val gone = ride.removed && ride.end == null
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).drawBehind {
            val p = NavMorphEasing.transform(grow.value)
            val x = 22.dp.toPx()
            val top = 22.dp.toPx()
            val low = size.height - 24.dp.toPx()
            val at = top + (low - top) * p
            val w = 7.dp.toPx()
            if (wrong && p > 0.25f) {
                // Das tote Gleis: Hier wollte er erst entlang.
                val q = ((p - 0.25f) / 0.4f).coerceAtMost(1f)
                val y = top + 26.dp.toPx()
                val end = Offset(x + 20.dp.toPx() * q, y + 20.dp.toPx() * q)
                drawPath(roundedLine(listOf(Offset(x, top), Offset(x, y), end), 8.dp.toPx()), dead, style = Stroke(w * 0.75f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                if (q >= 1f) for (s in listOf(-1f, 1f)) drawLine(dead, end + Offset(-5.dp.toPx(), -5.dp.toPx() * s), end + Offset(5.dp.toPx(), 5.dp.toPx() * s), 2.5.dp.toPx(), StrokeCap.Round)
            }
            // Noch unterwegs: Die Linie läuft blass aus, statt an einem Halt zu enden.
            val open = ride.end == null
            // Entfernt und nichts Neues gefunden: Dann ist auch die ganze Strecke ein totes Gleis.
            drawLine(if (gone) dead.copy(alpha = 0.3f) else if (open) line.copy(alpha = 0.45f) else line, Offset(x, top), Offset(x, at), w, StrokeCap.Round, if (ride.doubt) PathEffect.dashPathEffect(floatArrayOf(w * 1.6f, w * 1.8f)) else null)
            halt(Offset(x, top), 8.dp.toPx(), colors.background)
            // So sicher war er sich.
            val r = 16.dp.toPx()
            val box = Offset(x - r, top - r)
            drawArc(line.copy(alpha = 0.22f), 0f, 360f, false, box, Size(2 * r, 2 * r), style = Stroke(3.dp.toPx()))
            ride.percent?.let { drawArc(line, -90f, 3.6f * it * p, false, box, Size(2 * r, 2 * r), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round)) }
            if (!open && p >= 0.98f) halt(Offset(x, low), 8.dp.toPx(), colors.background)
        }.padding(start = 56.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LineBadge(ride.line ?: stringResource(R.string.log_unknown), null, null)
            Text(ride.percent?.let { stringResource(R.string.log_sure, it) } ?: stringResource(R.string.log_in), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(clock(Instant.fromEpochMilliseconds(ride.start)), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
        }
        val note = Modifier.padding(start = 6.dp)
        if (ride.wrong.isNotEmpty()) Text(stringResource(R.string.log_wrong, ride.wrong.joinToString { lineLabel(it) }), note, style = MaterialTheme.typography.bodyMedium, color = colors.tertiary)
        else if (ride.removed) Text(stringResource(R.string.log_removed), note, style = MaterialTheme.typography.bodyMedium, color = colors.tertiary)
        if (ride.doubt) Text(stringResource(R.string.log_doubt), note, style = MaterialTheme.typography.bodyMedium, color = colors.tertiary)
        if (ride.simulated) Text(stringResource(R.string.log_sim), Modifier.border(1.dp, colors.outlineVariant, CircleShape).padding(horizontal = 10.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(ride.exit ?: ride.target?.takeIf { !gone }?.let { stringResource(R.string.log_target, it) }.orEmpty(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = if (ride.end == null) colors.onSurfaceVariant else colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                // Woran er den Ausstieg gemerkt hat, in Worten statt in Messwerten.
                val why = ride.reason?.let { r -> when { "VehicleLeft" in r -> R.string.log_left; "Walking" in r -> R.string.log_walked; r.startsWith("model") -> R.string.log_moves; else -> R.string.log_out } }
                if (ride.end != null) Text(stringResource(why ?: R.string.log_out), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                ride.end?.let { Text(clock(Instant.fromEpochMilliseconds(it)), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant) }
                ride.points?.takeIf { ride.end != null }?.let { Text("+$it", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = pilotInk()) }
            }
        }
    }
}
