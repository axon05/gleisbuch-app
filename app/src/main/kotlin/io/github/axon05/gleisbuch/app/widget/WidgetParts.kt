package io.github.axon05.gleisbuch.app.widget

import androidx.glance.appwidget.LocalAppWidgetOptions
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.PreviewSizeMode
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import io.github.axon05.gleisbuch.app.MainActivity
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.ui.theme.Palette

/** Was jedes Widget zum Malen braucht. */
/** [width] und [height]: was man auf dem Bildschirm sieht. [zoom] gleicht aus, dass Samsung das fertige Widget verkleinert. */
class Look(val context: Context, val palette: Palette, val art: WidgetArt, val width: Float, val height: Float, val zoom: Float = 1f) {
    fun d(size: Number) = (size.toFloat() * zoom).dp

    fun text(id: Int, vararg args: Any): String = context.getString(id, *args)
}

/**
 * Grundlage aller Gleisbuch-Widgets: exakt die Größe, die der Startbildschirm gibt, mit dem Hintergrund des Designs.
 * Nach dem Ziehen am Rand kommt das Widget neu und ordnet sich um, statt nur gestreckt zu werden.
 */
abstract class GleisbuchWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    /** Größe in der Widget-Liste des Systems. */
    abstract val previewSize: DpSize
    override val previewSizeMode: PreviewSizeMode get() = SizeMode.Responsive(setOf(previewSize))

    /** Nur für Vorschau und Prüfbild: zeigt genau das statt der echten Lage. */
    var fixed: WidgetView? = null

    /** Beispiel für das Auswahlmenü, ohne echte Namen. */
    abstract fun sample(context: Context): WidgetView

    abstract fun open(context: Context, view: WidgetView): Intent

    @Composable
    abstract fun Content(look: Look, view: WidgetView)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        fixed?.let { view -> provideContent { Frame(view) } }
        val center = widgetCenter(context)
        center.refresh()
        provideContent {
            val view by center.view.collectAsState()
            Frame(view)
        }
    }

    /**
     * Glance kopiert das Widget manchmal genau dann, wenn es neu gezeichnet wird, und bricht ab. Statt "Widget kann nicht
     * geladen werden" bleibt das letzte Bild stehen, und gleich darauf wird neu gezeichnet.
     */
    override fun onCompositionError(context: Context, glanceId: GlanceId, appWidgetId: Int, throwable: Throwable) {
        if (throwable is ConcurrentModificationException) widgetCenter(context).again(this, glanceId)
        else super.onCompositionError(context, glanceId, appWidgetId, throwable)
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val view = sample(context).copy(palette = widgetCenter(context).view.value.palette)
        provideContent { Frame(view) }
    }

    @Composable
    private fun Frame(view: WidgetView) {
        val context = LocalContext.current
        val size = LocalSize.current
        // Samsungs Startbildschirm baut das Widget im vollen Feld und verkleinert dann das ganze Bild um diesen Faktor.
        // Gerechnet wird darum in sichtbaren dp, und jedes Maß wird beim Ausgeben wieder größer ([Look.d]).
        @Suppress("DEPRECATION")
        val share = (LocalAppWidgetOptions.current.get("hsResizeRatio") as? Number)?.toFloat()?.takeIf { it in 0.5f..1f } ?: 1f
        val look = remember(view.palette, size, share) {
            Look(context, view.palette, WidgetArt(context, view.palette), (size.width.value * share).coerceAtLeast(40f), (size.height.value * share).coerceAtLeast(40f), zoom = 1f / share)
        }
        val back = remember(look) { look.art.background(look.width, look.height).bitmap }
        Box(
            GlanceModifier.fillMaxSize().appWidgetBackground().background(ImageProvider(back), ContentScale.FillBounds)
                .cornerRadius(look.d(look.art.radius())).clickable(actionStartActivity(open(context, view))),
            contentAlignment = Alignment.Center,
        ) {
            if (view.signedIn) Content(look, view) else Text(context.getString(R.string.widget_sign_in), style = look.style(13.sp, look.palette.muted), modifier = GlanceModifier.padding(look.d(12)))
        }
    }
}

/** Öffnet die App an der passenden Stelle. Die Adresse macht jedes Ziel einmalig, sonst verwechselt Android sie. */
fun openApp(context: Context, action: String?, status: Long? = null): Intent =
    Intent(context, MainActivity::class.java).setAction(action ?: Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).apply {
        data = Uri.parse("gleisbuch-widget:${action.orEmpty()}/${status ?: ""}")
        status?.let { putExtra(MainActivity.EXTRA_STATUS, it) }
    }

fun Look.style(size: TextUnit, color: Color = palette.ink, bold: Boolean = false) =
    TextStyle(color = ColorProvider(color), fontSize = size * zoom, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)

@Composable
fun Look.Picture(art: Art, description: String? = null, modifier: GlanceModifier = GlanceModifier) {
    Image(ImageProvider(art.bitmap), description, modifier.width(d(art.width)).height(d(art.height)), contentScale = ContentScale.FillBounds)
}

@Composable
fun Look.Gap(size: Int) = Spacer(GlanceModifier.size(d(size)))

/** Runder Knopf mit Symbol; mit [label] eine Pille. [strong]: in der Akzentfarbe. */
@Composable
fun Look.WidgetButton(icon: android.graphics.Bitmap, description: String, onClick: Action, strong: Boolean, label: Boolean, modifier: GlanceModifier = GlanceModifier) {
    val ink = if (strong) palette.onAccent else palette.onAccentSoft
    Row(
        modifier.height(d(44)).then(if (label) GlanceModifier else GlanceModifier.width(d(44))).background(if (strong) palette.accent else palette.accentSoft)
            .cornerRadius(d(22)).clickable(onClick).semantics { contentDescription = description }.padding(horizontal = if (label) d(12) else d(0)),
        horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(ImageProvider(icon), null, GlanceModifier.size(d(20)), colorFilter = ColorFilter.tint(ColorProvider(ink)))
        if (label) { Gap(7); Text(description, style = style(13.sp, ink, bold = true), maxLines = 1) }
    }
}

/** Symbol in einer Farbe. */
@Composable
fun Look.Icon(icon: android.graphics.Bitmap, size: Int, color: Color, description: String? = null) =
    Image(ImageProvider(icon), description, GlanceModifier.size(d(size)), colorFilter = ColorFilter.tint(ColorProvider(color)))
