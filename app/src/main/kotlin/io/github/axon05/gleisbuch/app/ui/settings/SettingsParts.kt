package io.github.axon05.gleisbuch.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.ui.components.LINE_GUTTER
import io.github.axon05.gleisbuch.app.ui.components.Stagger
import io.github.axon05.gleisbuch.app.ui.components.lineStop
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import io.github.axon05.gleisbuch.app.ui.components.staggerIn
import io.github.axon05.gleisbuch.app.ui.social.SimpleScaffold

/** Eine Einstellungsseite: Titel, darunter alles an einer Linie. */
@Composable
internal fun SettingsPageFrame(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    SimpleScaffold(title, onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.navigationBars).padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
            content = content,
        )
    }
}

/** Eine Zeile an der Linie. Mit [checked] ein Schalter, mit [onClick] ein Weg zur nächsten Seite. */
@Composable
internal fun SettingsStop(
    title: String,
    icon: ImageVector,
    line: Color,
    stagger: Stagger,
    index: Int,
    count: Int,
    text: String? = null,
    checked: Boolean? = null,
    enabled: Boolean = true,
    danger: Boolean = false,
    onChecked: (Boolean) -> Unit = {},
    onClick: (() -> Unit)? = null,
) {
    val haptics = rememberHaptics()
    val touch = when {
        checked != null -> Modifier.toggleable(checked, enabled, Role.Switch) { haptics.select(); onChecked(it) }
        onClick != null -> Modifier.clickable(enabled, role = Role.Button) { haptics.select(); onClick() }
        else -> Modifier
    }
    val ink = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().then(touch)
            .lineStop(stagger, title, index, above = line.takeIf { index > 0 }, below = line.takeIf { index < count - 1 }, fill = line.takeIf { checked == true })
            .heightIn(min = 68.dp)
            .padding(start = LINE_GUTTER, top = 10.dp, bottom = 10.dp)
            .staggerIn(stagger, title, index),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = if (danger) ink else MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = ink)
            if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 6, overflow = TextOverflow.Ellipsis)
        }
        when {
            checked != null -> Switch(checked, onCheckedChange = null, enabled = enabled)
            onClick != null && !danger -> Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
