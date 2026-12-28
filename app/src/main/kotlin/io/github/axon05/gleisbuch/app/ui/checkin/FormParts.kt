package io.github.axon05.gleisbuch.app.ui.checkin

import io.github.axon05.gleisbuch.app.ui.posts.tagText
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.data.GleisbuchTags
import io.github.axon05.gleisbuch.app.data.TagKeys
import io.github.axon05.gleisbuch.app.ui.autopilot.ChipIcon
import io.github.axon05.gleisbuch.app.ui.autopilot.StopChip
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import io.github.axon05.gleisbuch.app.ui.posts.tagLabel
import io.github.axon05.gleisbuch.app.ui.posts.tagValue
import io.github.axon05.gleisbuch.shared.TrwlTag
import io.github.axon05.gleisbuch.shared.TrwlTagSuggestion

/*
 * Antworten als Haltestellen-Chips, wie im Gespräch des Autopiloten. Für Einchecken, Bearbeiten und Einstellungen.
 */

/** Eine Sichtbarkeit mit Symbol, Namen und einem Satz, was sie heißt. */
internal data class VisibilityLook(val value: Int, val icon: ImageVector, val label: Int, val text: Int)

internal val VISIBILITY_LOOKS = listOf(
    VisibilityLook(0, Icons.Filled.Public, R.string.ride_vis_public, R.string.vis_public_text),
    VisibilityLook(1, Icons.Filled.Link, R.string.ride_vis_unlisted, R.string.vis_unlisted_text),
    VisibilityLook(4, Icons.Filled.Person, R.string.ride_vis_signed_in, R.string.vis_signed_in_text),
    VisibilityLook(2, Icons.Filled.Group, R.string.ride_vis_followers, R.string.vis_followers_text),
    VisibilityLook(5, Icons.Filled.VerifiedUser, R.string.ride_vis_trusted, R.string.vis_trusted_text),
    VisibilityLook(3, Icons.Filled.Lock, R.string.ride_vis_private, R.string.vis_private_text),
)

internal fun visibilityLook(value: Int?): VisibilityLook? = VISIBILITY_LOOKS.firstOrNull { it.value == value }

/** Chip-Symbol, das auch auf dunklen Linienfarben (S-Bahn-Rot, U-Bahn-Blau) zu erkennen ist. */
@Composable
internal fun LineIcon(icon: ImageVector) {
    val tint = LocalContentColor.current
    val dim = MaterialTheme.colorScheme.background.luminance() < 0.5f && tint.luminance() in 0.01f..0.3f
    CompositionLocalProvider(LocalContentColor provides if (dim) lerp(tint, Color.White, 0.55f) else tint) { ChipIcon(icon) }
}

private val PURPOSE_ICONS = listOf(Icons.Filled.Person, Icons.Filled.Work, Icons.Filled.Home)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VisibilityChoice(selected: Int?, line: Color, onSelect: (Int) -> Unit) {
    val haptics = rememberHaptics()
    Column {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VISIBILITY_LOOKS.forEach { v ->
                StopChip(stringResource(v.label), line, { haptics.select(); onSelect(v.value) }, selected = v.value == selected) { LineIcon(v.icon) }
            }
        }
        Text(
            stringResource(visibilityLook(selected)?.text ?: R.string.vis_loading),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PurposeChoice(selected: Int, line: Color, onSelect: (Int) -> Unit) {
    val haptics = rememberHaptics()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PURPOSES.forEachIndexed { i, (value, label) ->
            StopChip(stringResource(label), line, { haptics.select(); onSelect(value) }, selected = value == selected) { LineIcon(PURPOSE_ICONS[i]) }
        }
    }
}

private const val TAGS_OPEN = 3

/** Die gesetzten Angaben als Chips, jede mit einem × zum Entfernen; "Angabe" zeigt, was es noch gibt. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagChoice(tags: Map<String, String>, suggestions: List<TrwlTagSuggestion>, line: Color, onChange: (Map<String, String>) -> Unit) {
    val haptics = rememberHaptics()
    var editing by remember { mutableStateOf<String?>(null) }
    var more by remember { mutableStateOf(false) }
    Column {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tags.forEach { (key, value) ->
                val icon = tagLabel(key).first
                StopChip(tagText(TrwlTag(key, value)), line, { editing = key }, selected = true, onRemove = { haptics.select(); onChange(tags - key) }) { LineIcon(icon) }
            }
            // Die drei häufigsten, die noch fehlen, gleich dazu.
            TagKeys.ALL.filter { it !in tags }.take(TAGS_OPEN).forEach { key ->
                val (icon, label) = tagLabel(key)
                StopChip(label ?: key, line, { haptics.select(); editing = key }) { LineIcon(icon) }
            }
            if (!more) StopChip(stringResource(R.string.tags_add), line, { haptics.select(); more = true }) { LineIcon(Icons.Filled.Add) }
        }
        AnimatedVisibility(more) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TagKeys.ALL.filter { it !in tags }.drop(TAGS_OPEN).forEach { key ->
                    val (icon, label) = tagLabel(key)
                    StopChip(label ?: key, line, { haptics.select(); editing = key }) { LineIcon(icon) }
                }
                StopChip(stringResource(R.string.tags_own), line, { editing = "" }) { LineIcon(Icons.Filled.Edit) }
            }
        }
    }
    editing?.let { key ->
        TagSheet(
            key, tags[key].orEmpty(), suggestions, line,
            onSave = { k, v -> editing = null; more = false; onChange(if (v.isBlank()) tags - k else tags + (k to v)) },
            onRemove = if (key in tags) ({ editing = null; onChange(tags - key) }) else null,
            onDismiss = { editing = null },
        )
    }
}

/** Übliche Werte zu einem Schlüssel, die man nicht tippen sollen müsste. */
@Composable
internal fun tagPresets(key: String): List<String> = when (key) {
    TagKeys.TICKET -> listOf("Deutschlandticket", "BahnCard 25", "BahnCard 50", "BahnCard 100", "Semesterticket", "Jobticket", "Einzelticket")
    TagKeys.TRAVEL_CLASS -> listOf("1", "2")
    TagKeys.SOCIAL_STATUS -> listOf("open", "open_find_me", "open_lets_hang", "do_not_disturb")
    else -> emptyList()
}

/** Einen Wert eingeben oder antippen. Leerer [key]: eine eigene Angabe, auch der Name ist frei. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagSheet(
    key: String,
    value: String,
    suggestions: List<TrwlTagSuggestion>,
    line: Color,
    onSave: (String, String) -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val own = key.isEmpty()
    var name by remember(key) { mutableStateOf(key) }
    var text by remember(key) { mutableStateOf(value) }
    // Nicht frei tippen: feste Auswahl, oder von Gleisbuch gesetzt (dann nur entfernen).
    val fixed = key == TagKeys.SOCIAL_STATUS || key in TagKeys.OWN
    val label = if (own) stringResource(R.string.tags_own) else tagLabel(key).second?.ifEmpty { value } ?: key
    val options = (suggestions.filter { it.key == key }.map { it.value } + tagPresets(key)).distinct().take(12)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(label, style = MaterialTheme.typography.headlineSmall)
            if (own) OutlinedTextField(
                name, { name = it.take(50) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.tags_name)) },
                isError = name.isNotBlank() && !TagKeys.valid(name.trim()),
            )
            if (!fixed) OutlinedTextField(
                text, { text = it.take(GleisbuchTags.VALUE_MAX) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.tags_value)) },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { o ->
                    StopChip(tagValue(TrwlTag(key, o)), line, { onSave(key, o) }, selected = o == text) { LineIcon(tagLabel(key).first) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onRemove != null) OutlinedButton(onRemove, modifier = Modifier.weight(1f).height(52.dp), shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.tags_remove)) }
                if (!fixed) Button(
                    { onSave(name.trim(), text.trim()) }, modifier = Modifier.weight(1f).height(52.dp),
                    enabled = text.isNotBlank() && (!own || TagKeys.valid(name.trim())),
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.save)) }
            }
        }
    }
}
