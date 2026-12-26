package io.github.axon05.gleisbuch.app.debug

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.compose
import io.github.axon05.gleisbuch.app.data.DebugLog
import io.github.axon05.gleisbuch.app.ui.navigation.AutopilotBadge
import io.github.axon05.gleisbuch.app.ui.theme.ThemeChoice
import io.github.axon05.gleisbuch.app.widget.AutopilotWidget
import io.github.axon05.gleisbuch.app.widget.FeedWidget
import io.github.axon05.gleisbuch.app.widget.GleisbuchWidget
import io.github.axon05.gleisbuch.app.widget.RideWidget
import io.github.axon05.gleisbuch.app.widget.remote
import io.github.axon05.gleisbuch.app.widget.StatsWidget
import io.github.axon05.gleisbuch.app.widget.WidgetView
import io.github.axon05.gleisbuch.app.widget.widgetCenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Prüfbild: jedes Widget in vielen Größen nebeneinander, mit Beispieldaten (LIVE_SIM --es widgets ride).
 * So sieht man in einem Blick, ob etwas abgeschnitten ist, ohne jedes Widget am Rand zu ziehen.
 */
object WidgetSheet {
    private val widths = listOf(62, 134, 206, 286, 366)
    private val heights = listOf(62, 88, 134, 188, 270)

    /** Glance verträgt hier nicht zwei Bögen zugleich: Es fehlten dann einzelne Felder. */
    private val one = kotlinx.coroutines.sync.Mutex()

    suspend fun draw(context: Context, which: String, theme: ThemeChoice?) = one.withLock { sheet(context, which, theme) }

    private suspend fun sheet(context: Context, which: String, theme: ThemeChoice?) {
        if (which == "preview") return previews(context)
        val palette = theme?.let { widgetCenter(context).palette(it) } ?: widgetCenter(context).view.value.palette
        val views: List<Pair<() -> GleisbuchWidget, (GleisbuchWidget) -> WidgetView>> = when (which) {
            "idle" -> listOf({ RideWidget() } to { _ -> WidgetView() })
            "autopilot" -> listOf({ AutopilotWidget() } to { w -> w.sample(context) })
            "riding" -> listOf({ AutopilotWidget() } to { _ -> WidgetView(pilot = AutopilotBadge.Riding("S11", 0xFF408335.toInt(), 0.5f, 6)) })
            "asking" -> listOf({ AutopilotWidget() } to { _ -> WidgetView(pilot = AutopilotBadge.Asking) })
            "stats" -> listOf({ StatsWidget() } to { w -> w.sample(context) })
            "feed" -> listOf({ FeedWidget() } to { w -> w.sample(context).let { it.copy(checkins = List(3) { _ -> it.checkins!! }.flatten()) } })
            else -> listOf({ RideWidget() } to { w -> w.sample(context) })
        }
        val (make, view) = views.first()
        val d = context.resources.displayMetrics.density
        val gap = 10
        val scale = 0.5f
        val sheet = Bitmap.createBitmap(((widths.sum() + gap * (widths.size + 1)) * d * scale).toInt(), ((heights.sum() + gap * (heights.size + 1)) * d * scale).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet).apply { drawColor(Color.rgb(88, 96, 110)); scale(scale, scale) }
        var y = gap * d
        for (h in heights) {
            var x = gap * d
            for (w in widths) {
                val widget = make()
                widget.fixed = view(widget).copy(palette = palette)
                val remote = widget.remote(context, DpSize(w.dp, h.dp))
                canvas.drawBitmap(picture(context, remote, (w * d).toInt(), (h * d).toInt()), x, y, Paint(Paint.FILTER_BITMAP_FLAG))
                x += (w + gap) * d
            }
            y += (h + gap) * d
        }
        File(context.getExternalFilesDir(null), "widgets-$which.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        DebugLog.i("widget", "sheet $which done")
    }

    /** Zeichnet ein fertiges Widget wie der Startbildschirm. */
    private suspend fun picture(context: Context, remote: android.widget.RemoteViews, width: Int, height: Int): Bitmap = withContext(Dispatchers.Main) {
        val host = FrameLayout(context)
        host.addView(remote.apply(context, host))
        host.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        host.layout(0, 0, width, height)
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { host.draw(Canvas(it)) }
    }

    /** Bilder für die Widget-Liste älterer Systeme (res/drawable-nodpi/widget_preview_*), deutsch und englisch. */
    private suspend fun previews(app: Context) {
        for (lang in listOf("en", "de")) {
            val config = android.content.res.Configuration(app.resources.configuration).apply { setLocale(java.util.Locale.forLanguageTag(lang)) }
            val context = app.createConfigurationContext(config)
            for ((name, widget) in listOf("ride" to RideWidget(), "autopilot" to AutopilotWidget(), "stats" to StatsWidget(), "feed" to FeedWidget())) {
                widget.fixed = widget.sample(context).copy(palette = io.github.axon05.gleisbuch.app.ui.theme.Nachtgleis)
                val remote = widget.remote(context, widget.previewSize)
                val d = context.resources.displayMetrics.density
                val bitmap = picture(context, remote, (widget.previewSize.width.value * d).toInt(), (widget.previewSize.height.value * d).toInt())
                File(app.getExternalFilesDir(null), "preview-$name-$lang.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        DebugLog.i("widget", "previews done")
    }
}
