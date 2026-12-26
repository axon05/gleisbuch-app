package io.github.axon05.gleisbuch.app.widget

import androidx.glance.layout.height
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.Text
import io.github.axon05.gleisbuch.app.MainActivity
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.live.LiveRide
import io.github.axon05.gleisbuch.app.live.LiveStop
import io.github.axon05.gleisbuch.app.live.clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** "Unterwegs": die laufende Fahrt mit Linie, Halten und Minuten. Ohne Fahrt zwei Knöpfe, um eine zu beginnen. */
class RideWidget : GleisbuchWidget() {

    override fun open(context: Context, view: WidgetView): Intent = when {
        view.ride?.ride?.autopilot == true -> openApp(context, MainActivity.ACTION_OPEN_AUTOPILOT)
        view.ride?.statusId != null -> openApp(context, MainActivity.ACTION_OPEN_RIDE, view.ride.statusId)
        view.ride != null -> openApp(context, null)
        else -> openApp(context, MainActivity.ACTION_CHECKIN)
    }

    override val previewSize = DpSize(300.dp, 151.dp)

    override fun sample(context: Context) = WidgetView(ride = sampleRide(), me = SAMPLE_FACE)

    @Composable
    override fun Content(look: Look, view: WidgetView) {
        val ride = view.ride
        if (ride == null) look.Idle() else look.Riding(ride, view.me)
    }

    @Composable
    private fun Look.Idle() {
        val checkin = actionStartActivity(openApp(context, MainActivity.ACTION_CHECKIN))
        val pilot = actionStartActivity(openApp(context, MainActivity.ACTION_OPEN_AUTOPILOT))
        val wide = width >= 200
        val tall = height >= 104
        val plus = art.icon("add", art.add, Color.White)
        val auto = art.icon("auto-white", art.auto, Color.White)
        when {
            tall -> Column(GlanceModifier.fillMaxSize().padding(d(16)), verticalAlignment = Alignment.CenterVertically) {
                Text(text(R.string.widget_idle_title), style = style(if (wide) 20.sp else 16.sp, bold = true), maxLines = 2)
                if (wide && height >= 125) Text(text(R.string.widget_idle_text), style = style(13.sp, palette.muted), maxLines = 1)
                Gap(12)
                Row {
                    val label = width >= 270
                    WidgetButton(plus, text(R.string.widget_checkin), checkin, strong = true, label = label)
                    Gap(10)
                    WidgetButton(auto, text(R.string.widget_autopilot), pilot, strong = false, label = label)
                }
            }
            wide -> Row(GlanceModifier.fillMaxSize().padding(horizontal = d(16)), verticalAlignment = Alignment.CenterVertically) {
                Text(text(R.string.widget_idle_title), style = style(16.sp, bold = true), maxLines = 2, modifier = GlanceModifier.defaultWeight())
                WidgetButton(plus, text(R.string.widget_checkin), checkin, strong = true, label = false)
                Gap(8)
                WidgetButton(auto, text(R.string.widget_autopilot), pilot, strong = false, label = false)
            }
            width >= 120 -> Row {
                WidgetButton(plus, text(R.string.widget_checkin), checkin, strong = true, label = false)
                Gap(10)
                WidgetButton(auto, text(R.string.widget_autopilot), pilot, strong = false, label = false)
            }
            else -> WidgetButton(plus, text(R.string.widget_checkin), checkin, strong = true, label = false)
        }
    }

    @Composable
    private fun Look.Riding(w: WidgetRide, me: String?) {
        val ride = w.ride
        val to = if (ride.openEnd) text(R.string.live_towards, ride.destination.name) else ride.destination.name
        val unit = when {
            w.arrived -> text(R.string.widget_arrived)
            w.before -> "min " + text(R.string.widget_until_departure)
            ride.openEnd -> "min " + text(R.string.widget_until_stop)
            else -> text(R.string.live_minutes_left)
        }
        val figure = if (w.arrived) "" else w.minutes.toString()
        val next = ride.stops.drop(w.next)
        when {
            // Die große Karte: Schild, Ziel und Minuten, darunter fährst du an der Linie auf deine Halte zu.
            width >= 200 && height >= 130 -> Column(GlanceModifier.fillMaxSize().padding(horizontal = d(16)), verticalAlignment = Alignment.CenterVertically) {
                Head(ride, to) { if (!w.arrived) Minutes(figure, "$figure $unit", if (width >= 240) 30f else 22f) }
                if (w.arrived) { Gap(6); Text(unit, style = style(20.sp, palette.accent, bold = true), maxLines = 1); Gap(4); Picture(art.rail(ride, w.units, w.next, width - 32, me = me)) }
                else {
                    val lead = 26f
                    val row = 22f
                    val rows = ((height - 36 - lead - 14) / row).toInt().coerceIn(1, 8)
                    val skipped = next.size > rows && rows > 1
                    val shown = if (skipped) next.take(rows - 1) + next.last() else next.take(rows)
                    Gap(4)
                    Row(GlanceModifier.fillMaxWidth()) {
                        Picture(art.track(ride, shown.map { it.delayMinutes }, lead, row, skipped, me))
                        Gap(8)
                        Column(GlanceModifier.defaultWeight()) {
                            Row(GlanceModifier.fillMaxWidth().height(d(lead)), verticalAlignment = Alignment.CenterVertically) { Text(if (w.before) unit else text(R.string.live_next), style = style(12.sp, palette.muted), maxLines = 1) }
                            shown.forEachIndexed { i, stop -> StopLine(stop, first = i == 0, strong = i == shown.lastIndex, row) }
                        }
                    }
                }
            }
            width >= 200 && height >= 58 -> Column(GlanceModifier.fillMaxSize().padding(horizontal = d(16)), verticalAlignment = Alignment.CenterVertically) {
                Head(ride, to) { if (!w.arrived) Minutes(figure, "$figure $unit", 24f) }
                Picture(art.rail(ride, w.units, w.next, width - 32, if (height >= 84) 26f else 20f, me))
                if (height >= 84) next.firstOrNull()?.let { StopLine(it, first = true, strong = false, 20f, label = width >= 240) }
            }
            // Quadrat: Schild, große Zahl, Linie.
            height >= 104 && width >= 104 -> Column(GlanceModifier.fillMaxSize().padding(d(14))) {
                Picture(art.sign(ride.line, ride.category, ride.operator, ride.color, 22f), ride.line)
                Column(GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    if (w.arrived) Text(unit, style = style(13.sp, palette.accent, bold = true), maxLines = 1) else Minutes(figure, "$figure $unit", 34f)
                    if (height >= 145) Text(to, style = style(13.sp, bold = true), maxLines = 1)
                }
                Picture(art.rail(ride, w.units, w.next, width - 28, 24f, me))
            }
            // Schmal und hoch: Schild und Zahl übereinander.
            height >= 80 && width < 104 -> Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                Picture(art.sign(ride.line, ride.category, ride.operator, ride.color, 20f), ride.line)
                if (!w.arrived) { Gap(4); Picture(art.number(figure, if (figure.length > 2) 18f else 24f), "$figure $unit") }
            }
            else -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                Picture(art.sign(ride.line, ride.category, ride.operator, ride.color, if (width < 80) 20f else 22f), "${ride.line}, $figure $unit")
                if (width >= 118 && !w.arrived) { Gap(8); Minutes(figure, "$figure $unit", 24f) }
            }
        }
    }

    /** Schild, Ziel und rechts das Zeichen des Autopiloten, wenn er die Fahrt verfolgt. */
    @Composable
    private fun Look.Head(ride: LiveRide, to: String, end: @Composable () -> Unit = {}) = Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Picture(art.sign(ride.line, ride.category, ride.operator, ride.color, 20f), ride.line)
        Gap(8)
        Text(to, style = style(14.sp, bold = true), maxLines = 1, modifier = GlanceModifier.defaultWeight())
        Gap(6)
        end()
        if (ride.autopilot && width >= 240) { Gap(8); Icon(art.icon("auto-white", art.auto, Color.White), 18, palette.accent, text(R.string.widget_autopilot)) }
    }

    @Composable
    private fun Look.Minutes(figure: String, spoken: String, size: Float) = Row(verticalAlignment = Alignment.Bottom) {
        Picture(art.number(figure, size), spoken)
        Gap(3)
        Text("min", style = style((size * 0.42f).coerceAtLeast(12f).sp, palette.accent, bold = true))
    }

    /** Ein Halt neben der Linie, genau eine Zeile hoch. Nächster Halt und Ausstieg stehen kräftig da. */
    @Composable
    private fun Look.StopLine(stop: LiveStop, first: Boolean, strong: Boolean, row: Float, label: Boolean = false) = Row(GlanceModifier.fillMaxWidth().height(d(row)), verticalAlignment = Alignment.CenterVertically) {
        val bold = first || strong
        if (label) { Text(text(R.string.live_next), style = style(13.sp, palette.muted), maxLines = 1); Gap(6) }
        Text(stop.name, style = style(14.sp, if (bold) palette.ink else palette.muted, bold = bold), maxLines = 1, modifier = GlanceModifier.defaultWeight())
        if (stop.delayMinutes > 0) { Gap(6); Text("+${stop.delayMinutes}", style = style(12.sp, palette.highlight, bold = true)) }
        Gap(8)
        Text(clock(stop.time), style = style(13.sp, if (bold) palette.ink else palette.muted, bold = bold), maxLines = 1)
    }
}

/** Das Gesicht in den Vorschauen: ein freies Bild aus dem Demo-Modus. */
internal const val SAMPLE_FACE = "asset:demo/1.webp"

/** Uhrzeit an einem Beispieltag, in der Zeitzone des Handys. */
internal fun sampleTime(hour: Int, minute: Int): Instant =
    Instant.fromEpochSeconds(java.time.LocalDateTime.of(2026, 6, 1, hour, minute).atZone(java.time.ZoneId.systemDefault()).toEpochSecond())

/** Eine erfundene Fahrt fürs Auswahlmenü, dieselbe wie auf der Website. */
internal fun sampleRide(): WidgetRide {
    val start = sampleTime(14, 42)
    val stops = listOf("Köln Hbf" to 0, "Köln Süd" to 5, "Brühl" to 12, "Bonn Hbf" to 25, "Bonn-Bad Godesberg" to 30, "Remagen" to 40, "Andernach" to 53, "Koblenz Hbf" to 66)
        .map { (name, at) -> LiveStop(name, start + at.minutes, real = start + (at + if (at >= 25) 3 else 0).minutes) }
    return LiveRide("RE 5", "regionalExp", 0xFF646973.toInt(), stops, color = "#646973", autopilot = true).widget(null, start + 6.minutes)
}

class RideWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RideWidget()
}
