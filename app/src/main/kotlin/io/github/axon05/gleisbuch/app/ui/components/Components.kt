package io.github.axon05.gleisbuch.app.ui.components

import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R

// Bausteine, die mehrere Bildschirme teilen. Ein Ort für das Aussehen, damit es überall gleich ist.

/** Karte im Gleisbuch-Stil: etwas hellere Fläche, feiner Rand, kein Schatten. Tiefe entsteht durch Kontrast. */
@Composable
fun GleisCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    val color = MaterialTheme.colorScheme.surfaceContainer
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    if (onClick != null) {
        Surface(onClick = onClick, modifier = modifier, shape = shape, color = color, border = border) {
            Column(content = content)
        }
    } else {
        Surface(modifier = modifier, shape = shape, color = color, border = border) { Column(content = content) }
    }
}

/** Kleine runde Marke, z. B. für Zeiten. Hintergrund in der eigenen Farbe, nur schwach deckend. */
@Composable
fun Pill(text: String, color: Color = MaterialTheme.colorScheme.primary, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = color,
        // tnum: Ziffern gleich breit, damit Zeiten nicht zappeln. Im Gegensatz zur Anzeigetafel.
        style = MaterialTheme.typography.labelMedium.merge(TextStyle(fontFeatureSettings = "tnum")),
        modifier = modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** Abschnittsüberschrift über einer Liste: klein und gedämpft, damit die Inhalte führen. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 4.dp),
    )
}

/** Das Gleisbuch-Logo: der Zug auf einer Expressive-Form mit neun Wellen. */
@Composable
fun LogoBadge(size: Dp = 44.dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size)
            .clip(MaterialShapes.Cookie9Sided.toShape())
            .background(MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_logo),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(size * 0.62f),
        )
    }
}

/**
 * Die Fahrzeuge einer Sichtung als Zugverband: Wagen hintereinander, vorne und hinten rund wie ein Zugkopf.
 * Bei Doppeltraktion sieht man zwei Einheiten. Mit [onRemove] lässt sich ein Fahrzeug antippen und abkuppeln.
 */
@Composable
fun TrainFormation(
    names: List<String>,
    modifier: Modifier = Modifier,
    onRemove: ((index: Int) -> Unit)? = null,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        names.forEachIndexed { index, name ->
            val nose = 20.dp
            val coupling = 6.dp
            val shape = RoundedCornerShape(
                topStart = if (index == 0) nose else coupling,
                bottomStart = if (index == 0) nose else coupling,
                topEnd = if (index == names.lastIndex) nose else coupling,
                bottomEnd = if (index == names.lastIndex) nose else coupling,
            )
            val colors = MaterialTheme.colorScheme
            val content: @Composable () -> Unit = {
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = if (onRemove != null) 10.dp else 16.dp)
                        .height(40.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(name, style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer)
                    if (onRemove != null) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = stringResource(R.string.create_remove),
                            tint = colors.onPrimaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            if (onRemove != null) {
                Surface(onClick = { onRemove(index) }, shape = shape, color = colors.primaryContainer, content = content)
            } else {
                Surface(shape = shape, color = colors.primaryContainer, content = content)
            }
        }
    }
}

/** Platzhalter, solange Daten laden: ruhige Fläche, über die ein Lichtschimmer zieht. Ruhiger als ein Spinner. */
@Composable
fun Skeleton(modifier: Modifier = Modifier, shape: Shape = MaterialTheme.shapes.small) {
    Box(
        modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .shimmer(),
    )
}

/** Ein Durchlauf des Schimmers inklusive Pause, bis der nächste kommt. */
const val SHIMMER_MS = 1_800

/**
 * Lichtschimmer für alles, was noch lädt. Alle Platzhalter laufen im Gleichtakt und der Streifen wandert in
 * Bildschirm-Koordinaten: Er zieht wie ein einziges Licht über die ganze Seite, nicht über jede Kachel einzeln.
 * Leicht schräg, damit es nach Licht aussieht und nicht nach Ladebalken. Wie die Sonne durchs Zugfenster.
 */
@Composable
fun Modifier.shimmer(): Modifier {
    val transition = rememberInfiniteTransition(label = "shimmer")
    // Nur der Takt fürs Neuzeichnen; die Lage kommt aus der Uhr, damit alle Platzhalter synchron sind.
    val tick by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(SHIMMER_MS, easing = LinearEasing)), label = "tick")
    var origin by remember { mutableStateOf(Offset.Zero) }
    val screen = LocalWindowInfo.current.containerSize.width.toFloat()
    val light = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)
    return this
        .onGloballyPositioned { origin = it.positionInWindow() }
        .drawWithContent {
            drawContent()
            @Suppress("UNUSED_VARIABLE") val invalidate = tick
            val phase = ((System.nanoTime() / 1_000_000L) % SHIMMER_MS).toFloat() / SHIMMER_MS
            // 75 % der Zeit wandert der Streifen, dann kurz Ruhe.
            val travel = (phase / 0.75f).coerceAtMost(1f)
            if (travel >= 1f) return@drawWithContent
            val band = screen * 0.5f
            val x = -band + (screen + 2 * band) * FastOutSlowInEasing.transform(travel) - origin.x - origin.y * 0.2f
            drawRect(
                Brush.linearGradient(
                    listOf(Color.Transparent, light, Color.Transparent),
                    start = Offset(x, 0f),
                    end = Offset(x + band, band * 0.2f),
                ),
            )
        }
}

/** Platzhalter in Form einer Sichtungskarte. */
@Composable
fun SkeletonSightingCard(modifier: Modifier = Modifier) {
    GleisCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Skeleton(Modifier.height(26.dp).fillMaxWidth(0.45f))
                Box(Modifier.weight(1f))
                Skeleton(Modifier.height(22.dp).fillMaxWidth(0.25f))
            }
            Skeleton(Modifier.height(40.dp).fillMaxWidth(0.7f))
        }
    }
}

/** Hinweis-Karte mit gestricheltem Rand, z. B. für leere Listen: hier fehlt noch etwas. */
@Composable
fun DashedCard(title: String, text: String, modifier: Modifier = Modifier) {
    val line = MaterialTheme.colorScheme.outline
    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                drawRoundRect(
                    color = line,
                    cornerRadius = CornerRadius(24.dp.toPx()),
                    style = Stroke(
                        width = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 8.dp.toPx())),
                    ),
                )
            }
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Eingabefeld im Gleisbuch-Stil: Kartenfläche, feiner Rand, Akzentfarbe beim Fokus. */
@Composable
fun GleisTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val colors = MaterialTheme.colorScheme
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        leadingIcon = leading,
        trailingIcon = trailing,
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
        shape = MaterialTheme.shapes.medium,
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = colors.surfaceContainer,
            focusedContainerColor = colors.surfaceContainer,
            unfocusedBorderColor = colors.outlineVariant,
            focusedBorderColor = colors.primary,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * Dunkler Verlauf hinter der Statusleiste. Ohne ihn laufen Fotos beim Scrollen unter Uhrzeit und Akku durch,
 * und die Symbole sind auf hellem Himmel nicht mehr zu lesen.
 */
@Composable
fun StatusBarScrim(modifier: Modifier = Modifier) {
    val height = androidx.compose.foundation.layout.WindowInsets.statusBars
        .asPaddingValues().calculateTopPadding()
    androidx.compose.foundation.layout.Box(
        modifier.fillMaxWidth().height(height + 12.dp).background(
            androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(MaterialTheme.colorScheme.background.copy(alpha = 0.85f), androidx.compose.ui.graphics.Color.Transparent),
            ),
        ),
    )
}

/** Der obere Rand läuft weich aus: Was unter den Titel scrollt, verschwindet, statt hart abgeschnitten zu werden. */
fun Modifier.fadeTop(height: androidx.compose.ui.unit.Dp = 20.dp): Modifier = this
    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val h = height.toPx()
        drawRect(
            androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color.Transparent, androidx.compose.ui.graphics.Color.Black), 0f, h),
            size = androidx.compose.ui.geometry.Size(size.width, h), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
        )
    }
