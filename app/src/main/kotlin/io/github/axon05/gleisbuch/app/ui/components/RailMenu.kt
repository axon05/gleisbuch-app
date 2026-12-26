package io.github.axon05.gleisbuch.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

class RailMenuItem(val label: Int, val icon: ImageVector, val danger: Boolean = false, val onClick: () -> Unit)

/** Aufklappmenü als kurze Strecke: Jeder Eintrag ist ein Halt an einer Linie in [color]. Endgültiges steht rot am Ende. */
@Composable
fun RailMenu(open: Boolean, onDismiss: () -> Unit, color: Color, items: List<RailMenuItem>) {
    val colors = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    DropdownMenu(
        expanded = open,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 14.dp,
    ) {
        val stagger = remember { Stagger() }
        items.forEachIndexed { i, item ->
            val ink = if (item.danger) colors.error else colors.onSurface
            fun piece(at: Int) = if (items[at].danger) colors.error else color
            Row(
                Modifier.width(232.dp).height(54.dp).clickable(role = Role.Button) { haptics.select(); onDismiss(); item.onClick() }
                    .padding(start = 16.dp, end = 18.dp)
                    .lineStop(stagger, i, i, above = if (i == 0) null else piece(i), below = if (i == items.lastIndex) null else piece(i + 1))
                    .padding(start = LINE_GUTTER),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(item.label), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = ink, modifier = Modifier.weight(1f))
                Icon(item.icon, contentDescription = null, tint = if (item.danger) ink else colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
    }
}
