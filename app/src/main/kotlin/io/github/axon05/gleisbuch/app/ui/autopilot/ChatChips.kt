package io.github.axon05.gleisbuch.app.ui.autopilot

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R

/** Lesbare Schrift auf einer Linienfarbe: dunkel auf Hellem, weiß auf Dunklem. */
internal fun inkOn(line: Color): Color = if (line.luminance() > 0.35f) Color(0xFF07110C) else Color.White

/**
 * Eine Antwort als Haltestelle: Pille in der Farbe der Linie, links ihr Symbol oder das Bild des Freundes. Gewählt füllt sie sich ganz mit der Linienfarbe; unter dem Finger gibt sie leicht nach.
 */
@Composable
internal fun StopChip(
    label: String,
    line: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    /** Mit × am Ende, das die Antwort wieder wegnimmt. */
    onRemove: (() -> Unit)? = null,
    leading: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, spring(dampingRatio = 0.5f, stiffness = 500f), label = "press")
    val fill by animateColorAsState(if (selected) line else line.copy(alpha = if (pressed) 0.26f else 0.13f).compositeOver(colors.surface), label = "fill")
    val ink by animateColorAsState(if (selected) inkOn(line) else colors.onSurface, label = "ink")
    Row(
        modifier
            .padding(vertical = 5.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(fill)
            .border(LINE_BORDER, line, CircleShape)
            .selectable(selected, touch, ripple(color = line), enabled, Role.Button, onClick)
            .heightIn(min = 44.dp)
            .padding(start = 8.dp, end = if (onRemove == null) 18.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (selected) ink else line) {
            leading()
        }
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        onRemove?.let {
            Box(Modifier.size(48.dp, 44.dp).clip(CircleShape).clickable(enabled, role = Role.Button, onClick = it), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.tags_remove_named, label), modifier = Modifier.size(18.dp), tint = ink)
            }
        }
    }
}

/** Das Symbol einer Antwort in einer Scheibe ihrer Linienfarbe, so groß wie die Bilder der Freunde. */
@Composable
internal fun ChipIcon(icon: ImageVector, size: androidx.compose.ui.unit.Dp = 30.dp) {
    val tint = LocalContentColor.current
    Box(Modifier.size(size).clip(CircleShape).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(size * 0.6f), tint = tint)
    }
}

/**
 * Der runde Knopf in den oberen Ecken, auf jeder Seite gleich groß und an derselben Stelle: 12 dp vom Rand, 8 dp unter
 * der Statusleiste. [badge] zählt Ungelesenes.
 */
@Composable
internal fun CornerButton(icon: ImageVector, description: String, badge: Int = 0, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, spring(dampingRatio = 0.5f, stiffness = 500f), label = "press")
    Box {
        Box(
            Modifier
                .size(48.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(CircleShape)
                .background(colors.surfaceContainerHigh.copy(alpha = 0.9f))
                .border(1.dp, colors.outlineVariant, CircleShape)
                .clickable(touch, ripple(), role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = description, tint = colors.onSurface, modifier = Modifier.size(22.dp)) }
        if (badge > 0) androidx.compose.material3.Badge(Modifier.align(Alignment.TopEnd)) { androidx.compose.material3.Text(if (badge > 99) "99+" else "$badge") }
    }
}
