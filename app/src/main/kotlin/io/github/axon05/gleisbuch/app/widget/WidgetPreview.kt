package io.github.axon05.gleisbuch.app.widget

import android.content.Context
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.glance.appwidget.compose
import io.github.axon05.gleisbuch.app.ui.theme.LocalPalette
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Glance verträgt keine zwei Zeichnungen zugleich, dann fehlen einzelne Felder. */
private val one = Mutex()

/** Zeichnet das Widget wie für den Startbildschirm. Bricht Glance mitten im Kopieren ab, noch einmal. */
suspend fun GleisbuchWidget.remote(context: Context, size: DpSize): RemoteViews = one.withLock {
    repeat(3) { runCatching { return@withLock compose(context, size = size) }.onFailure { if (it !is ConcurrentModificationException) throw it } }
    compose(context, size = size)
}

/** Das echte Widget mit Beispieldaten, im gewählten Design. Nur zum Ansehen: Tipps nimmt die Zeile darum an. */
@Composable
fun WidgetPreview(make: () -> GleisbuchWidget, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val size = make().previewSize
    val views by produceState<RemoteViews?>(null, palette) {
        value = runCatching { make().apply { fixed = sample(context).copy(palette = palette) }.remote(context, size) }.getOrNull()
    }
    // Der Platz steht von Anfang an fest, damit beim Laden nichts springt.
    Box(modifier.size(size)) {
        views?.let { v ->
            AndroidView(
                factory = { object : FrameLayout(it) { override fun onInterceptTouchEvent(e: android.view.MotionEvent) = true } },
                modifier = Modifier.matchParentSize(),
                update = { host -> if (host.tag !== v) { host.tag = v; host.removeAllViews(); host.addView(v.apply(context, host)) } },
            )
        }
    }
}
