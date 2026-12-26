package io.github.axon05.gleisbuch.app.widget

import androidx.compose.ui.geometry.Offset
import androidx.glance.layout.Box
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.Text
import io.github.axon05.gleisbuch.app.MainActivity
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.live.clock
import io.github.axon05.gleisbuch.app.ui.navigation.AutopilotBadge
import kotlin.math.min
import kotlin.time.Clock
import kotlin.time.Instant

/** Was der Autopilot gerade macht. Starten muss man ihn in der App: Android gibt den Standort nur, wenn sie offen ist. */
class AutopilotWidget : GleisbuchWidget() {
    override fun open(context: Context, view: WidgetView): Intent = openApp(context, MainActivity.ACTION_OPEN_AUTOPILOT)

    override val previewSize = DpSize(151.dp, 151.dp)

    override fun sample(context: Context) = WidgetView(me = SAMPLE_FACE)

    @Composable
    override fun Content(look: Look, view: WidgetView) = with(look) {
        val badge = view.pilot
        val riding = badge as? AutopilotBadge.Riding
        val state = text(
            when (badge) {
                AutopilotBadge.Idle -> R.string.widget_pilot_idle
                AutopilotBadge.Listening -> R.string.widget_pilot_listening
                AutopilotBadge.Asking -> R.string.widget_pilot_asking
                is AutopilotBadge.Riding -> R.string.widget_until_stop
            },
        )
        val spoken = "${riding?.line ?: text(R.string.widget_autopilot)}, $state"
        // Zustand unter dem Namen: immer, wenn etwas läuft; in Ruhe nur bei viel Platz.
        val detail = width >= 150 && (badge != AutopilotBadge.Idle || height >= 176)
        when {
            // Der Plan füllt das ganze Widget, du stehst am Umsteigepunkt. Darunter, was gerade passiert.
            height >= 112 && width >= 100 -> Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                val foot = if (detail) 52f else 36f
                Picture(art.net(badge, width, height, (min(width, height) * 1.05f).coerceAtMost(260f), Offset(0.5f, (height - foot) / height * 0.52f), view.me, 1f - foot / height, below = true), spoken)
                Column(GlanceModifier.fillMaxWidth().padding(bottom = d(12), start = d(8), end = d(8)), horizontalAlignment = Alignment.CenterHorizontally) {
                    Name(riding)
                    if (detail) Text(state, style = style(12.sp, palette.muted), maxLines = 1)
                }
            }
            width >= 150 -> Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                val start = min(height * 1.15f, width * 0.42f)
                Picture(art.net(badge, width, height, height * 1.35f, Offset(start * 0.46f / width, 0.5f), view.me, start / width, below = false), spoken)
                Column(GlanceModifier.fillMaxWidth().padding(start = d(start + 8), end = d(12))) {
                    Name(riding)
                    Text(state, style = style(12.sp, palette.muted), maxLines = 2)
                }
            }
            else -> Picture(art.pilot(badge, (min(width, height) - 14).coerceAtMost(110f)), spoken)
        }
    }

    /** Zeichen und "Autopilot"; unterwegs Schild und Minuten. */
    @Composable
    private fun Look.Name(riding: AutopilotBadge.Riding?) = Row(verticalAlignment = Alignment.CenterVertically) {
        if (riding == null) {
            Icon(art.icon("auto-white", art.auto, Color.White), 18, palette.accent)
            Gap(6)
            Text(text(R.string.widget_autopilot), style = style(14.sp, bold = true), maxLines = 1)
        } else {
            Picture(art.sign(riding.line, null, null, "#%06X".format(riding.color and 0xFFFFFF), 20f), riding.line)
            riding.minutes?.let { Gap(8); Text(text(R.string.widget_pilot_minutes, it), style = style(15.sp, bold = true), maxLines = 1) }
        }
    }
}

/** Kilometer, Stunden und Punkte, dazu die Strecke Köln → Berlin wie im Profil. */
class StatsWidget : GleisbuchWidget() {
    override fun open(context: Context, view: WidgetView): Intent = openApp(context, MainActivity.ACTION_OPEN_PROFILE)

    override val previewSize = DpSize(230.dp, 151.dp)

    override fun sample(context: Context) = WidgetView(numbers = WidgetNumbers(9_315, 142, 318), me = SAMPLE_FACE)

    @Composable
    override fun Content(look: Look, view: WidgetView) = with(look) {
        val n = view.numbers
        val km = n?.let { "%,d".format(it.km) } ?: "–"
        val tiles = listOf(
            (n?.let { "%,d".format(it.hours) } ?: "–") to text(R.string.widget_hours),
            (n?.let { if (it.pointsOff) "–" else "%,d".format(it.points) } ?: "–") to text(R.string.widget_points),
        )
        // Die Zahl wird kleiner, bevor sie aus dem Widget läuft.
        fun hero(most: Float, room: Float) = min(most, room / (km.length * 0.62f + 0.9f))
        val side = width >= 290
        when {
            height >= 78 && width >= 100 -> Column(GlanceModifier.fillMaxSize().padding(horizontal = d(16)), verticalAlignment = Alignment.CenterVertically) {
                Text(text(R.string.widget_ridden), style = style(13.sp, palette.muted), maxLines = 1)
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    Kilometers(km, hero(if (height >= 150) 42f else 34f, if (side) width - 190 else width - 32))
                    if (side) tiles.forEach { (value, label) -> Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.End) { Tile(value, label) } }
                }
                if (n != null && n.km >= KOELN_BERLIN && width >= 170 && height >= 150) Text(text(R.string.profile_distance_compare, "%.1f".format(n.km / KOELN_BERLIN.toFloat())), style = style(13.sp, palette.muted), maxLines = 1)
                if (height >= 124) {
                    Gap(4)
                    Picture(art.bar(if (n == null) 0f else (n.km % KOELN_BERLIN).toFloat() / KOELN_BERLIN, width - 32, view.me))
                    Row(GlanceModifier.fillMaxWidth()) {
                        Text("Köln", style = style(12.sp, palette.muted), modifier = GlanceModifier.defaultWeight())
                        Text("Berlin", style = style(12.sp, palette.muted))
                    }
                }
                if (!side && height >= 210 && width >= 170) {
                    Gap(8)
                    Row(GlanceModifier.fillMaxWidth()) { tiles.forEach { (value, label) -> Column(GlanceModifier.defaultWeight()) { Tile(value, label) } } }
                }
            }
            width >= 230 -> Row(GlanceModifier.fillMaxSize().padding(horizontal = d(16)), verticalAlignment = Alignment.CenterVertically) {
                Kilometers(km, hero(28f, width - 180))
                tiles.forEach { (value, label) -> Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.End) { Tile(value, label) } }
            }
            else -> Kilometers(km, hero(28f, width - 20))
        }
    }

    @Composable
    private fun Look.Kilometers(km: String, size: Float) = Row(verticalAlignment = Alignment.Bottom) {
        Picture(art.number(km, size), "$km km")
        Gap(4)
        Text("km", style = style((size * 0.42f).coerceAtLeast(10f).sp, palette.accent, bold = true), maxLines = 1)
    }

    @Composable
    private fun Look.Tile(value: String, label: String) {
        Picture(art.number(value, 20f, palette.ink), "$value $label")
        Text(label, style = style(11.sp, palette.muted), maxLines = 1)
    }

    private companion object {
        /** Wie im Profil. */
        const val KOELN_BERLIN = 575
    }
}

/** Die neuesten Fahrten der Leute, denen man folgt. Ein Tipp auf eine Zeile öffnet die Fahrt. */
class FeedWidget : GleisbuchWidget() {
    override fun open(context: Context, view: WidgetView): Intent = openApp(context, null)

    override val previewSize = DpSize(300.dp, 151.dp)

    override fun sample(context: Context): WidgetView {
        fun ride(id: Long, name: String, line: String, category: String, color: String, to: String, start: Instant, end: Instant) =
            WidgetCheckin(id, name, line, category, null, color, "", to, start, end, picture = "asset:demo/$id.webp")
        return WidgetView(checkins = listOf(
            ride(3, "Mira", "ICE 523", "nationalExpress", "#FFFFFF", "Frankfurt (Main) Hbf", sampleTime(14, 28), sampleTime(15, 44)),
            ride(2, "Jonte", "62", "ferry", "#009DD1", "Finkenwerder", sampleTime(14, 14), sampleTime(14, 42)),
            ride(4, "Tarek", "S7", "suburban", "#816DA6", "Potsdam Hbf", sampleTime(14, 0), sampleTime(14, 38)),
        ))
    }

    @Composable
    override fun Content(look: Look, view: WidgetView) = with(look) {
        val list = view.checkins
        if (list.isNullOrEmpty()) {
            Text(text(if (list == null && !view.failed) R.string.widget_loading else if (list == null) R.string.widget_offline else R.string.widget_feed_empty), style = style(13.sp, palette.muted), modifier = GlanceModifier.padding(d(12)))
            return@with
        }
        // Hoch genug: zwei Zeilen je Mensch, wer und wohin. Sonst eine.
        val tall = height >= 120
        val most = if (tall) 58f else 40f
        val rows = (height / (if (tall) 46f else 36f)).toInt().coerceIn(1, 8)
        val shown = list.take(rows)
        val row = min(height / shown.size, most)
        val face = if (tall) 36f else 28f
        Row(GlanceModifier.fillMaxSize().padding(start = d(if (width < 100) (width - face - 6) / 2 else 12f), end = d(if (width < 100) 0 else 14)), verticalAlignment = Alignment.CenterVertically) {
            Picture(art.people(shown, row, face), shown.joinToString { it.name })
            Gap(10)
            Column(GlanceModifier.defaultWeight()) { shown.forEach { CheckinLine(it, row, tall) } }
        }
    }

    /** Neben dem Gesicht: Name, Linie, Ziel und Ankunft. Wer gerade noch fährt, hat die Zeit in der Akzentfarbe. */
    @Composable
    private fun Look.CheckinLine(c: WidgetCheckin, height: Float, tall: Boolean) {
        val riding = Clock.System.now() in c.departure..c.arrival
        Column(
            GlanceModifier.fillMaxWidth().height(d(height)).clickable(actionStartActivity(openApp(context, MainActivity.ACTION_OPEN_RIDE, c.id))),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (tall) Text(c.name, style = style(12.sp, palette.muted), maxLines = 1)
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Picture(art.sign(c.line, c.category, c.operator, c.color, 20f), c.line)
                if (width >= 150) {
                    Gap(8)
                    Text(c.to, style = style(14.sp, bold = tall), maxLines = 1, modifier = GlanceModifier.defaultWeight())
                }
                if (width >= 210) {
                    Gap(8)
                    Text(clock(c.arrival), style = style(13.sp, if (riding) palette.accent else palette.muted, bold = riding), maxLines = 1)
                }
            }
        }
    }
}

class AutopilotWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AutopilotWidget()
}

class StatsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StatsWidget()
}

class FeedWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FeedWidget()
}
