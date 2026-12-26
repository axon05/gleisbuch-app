package io.github.axon05.gleisbuch.app.ui.checkin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R
import androidx.compose.material.icons.filled.Sell
import androidx.compose.animation.AnimatedVisibility
import io.github.axon05.gleisbuch.shared.TrwlTagSuggestion
import io.github.axon05.gleisbuch.shared.TrwlTag
import io.github.axon05.gleisbuch.app.ui.posts.tagValue
import io.github.axon05.gleisbuch.app.ui.components.Stagger
import io.github.axon05.gleisbuch.app.ui.components.LineSection
import io.github.axon05.gleisbuch.app.data.EventChoice
import io.github.axon05.gleisbuch.app.data.GleisbuchTags
import io.github.axon05.gleisbuch.app.ui.posts.Avatar
import io.github.axon05.gleisbuch.shared.TrwlEvent
import io.github.axon05.gleisbuch.shared.TrwlLightUser
import io.github.axon05.gleisbuch.shared.toSummary
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/*
 * Bausteine, die Check-in, Bearbeiten und Autopilot-Start gemeinsam haben: Sichtbarkeit, Anlass, Freunde, Event.
 */

internal val PURPOSES = listOf(0 to R.string.ride_private, 1 to R.string.ride_business, 2 to R.string.ride_commute)

/** An- oder abwählen, nie mehr als Träwelling erlaubt. */
internal fun Set<Long>.toggleFriend(id: Long): Set<Long> = if (id in this) this - id else if (size < FRIENDS_MAX) this + id else this

/** Das gewählte Event als Halt; ein Tipp öffnet die Auswahl. */
@Composable
internal fun EventSection(choice: EventChoice?, events: Loadable<List<TrwlEvent>>, line: Color, stagger: Stagger, index: Int, onPick: (EventChoice?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    LineSection(
        stringResource(R.string.event_title), Icons.Filled.Event, line, stagger, index,
        value = choice?.name ?: stringResource(R.string.event_choose),
        onClick = { open = true },
    )
    if (open) EventPickerSheet(events, choice, onPick = { open = false; onPick(it) }, onDismiss = { open = false })
}

/** Ticket, Klasse, Platz: Gesetztes ist gefüllt, die häufigsten Angaben stehen offen daneben, einen Tipp entfernt. */
@Composable
internal fun TagSection(tags: Map<String, String>, suggestions: List<TrwlTagSuggestion>, line: Color, stagger: Stagger, index: Int, onChange: (Map<String, String>) -> Unit) {
    LineSection(stringResource(R.string.tags_title), Icons.Filled.Sell, line, stagger, index) { TagChoice(tags, suggestions, line, onChange) }
}

/** Alle Träwelling-Events des Tages mit Suche. Fehlt eins, wird das Getippte selbst zum Event. */
@Composable
internal fun EventPickerSheet(events: Loadable<List<TrwlEvent>>, current: EventChoice?, onPick: (EventChoice?) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf((current as? EventChoice.Open)?.name.orEmpty()) }
    var suggesting by rememberSaveable { mutableStateOf(false) }
    val typed = query.trim()
    val all = (events as? Loadable.Ready)?.value.orEmpty()
    val shown = if (typed.isEmpty()) all else all.filter { it.name.contains(typed, ignoreCase = true) || it.hashtag?.contains(typed, ignoreCase = true) == true }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).navigationBarsPadding().imePadding()) {
            if (suggesting) {
                EventSuggestForm(typed, onUse = { onPick(EventChoice.Open(it)) }, onBack = { suggesting = false })
                return@Column
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(GleisbuchTags.VALUE_MAX) },
                label = { Text(stringResource(R.string.event_search)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                if (typed.isEmpty()) item(key = "none") { EventLine(Icons.Filled.EventBusy, stringResource(R.string.event_none), null, current == null) { onPick(null) } }
                if (typed.isNotEmpty() && all.none { it.name.equals(typed, ignoreCase = true) }) item(key = "own") {
                    EventLine(Icons.Filled.Edit, stringResource(R.string.event_use_own, typed), stringResource(R.string.event_use_own_text), current == EventChoice.Open(typed)) { onPick(EventChoice.Open(typed)) }
                }
                items(shown, key = { it.id }) { e ->
                    EventLine(Icons.Filled.Event, e.name, eventDetail(e), (current as? EventChoice.Traewelling)?.event?.id == e.id) { onPick(EventChoice.Traewelling(e)) }
                }
                item(key = "suggest") {
                    EventLine(Icons.Filled.Campaign, stringResource(R.string.event_suggest), stringResource(R.string.event_suggest_text), false) { suggesting = true }
                }
                when {
                    events is Loadable.Loading -> item(key = "loading") { LoadingIndicator(Modifier.padding(16.dp)) }
                    events is Loadable.Failed -> item(key = "failed") { Hint(stringResource(R.string.event_failed)) }
                    all.isEmpty() -> item(key = "empty") { Hint(stringResource(R.string.event_empty)) }
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) = Text(text, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun EventLine(icon: ImageVector, title: String, detail: String?, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = detail?.takeIf { it.isNotBlank() }?.let { { Text(it) } },
        leadingContent = { Icon(icon, contentDescription = null) },
        trailingContent = if (selected) ({ Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }) else null,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

private val DAY = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)

/** "22.09.26 – 25.09.26 · Berlin Messe", soweit bekannt. */
internal fun eventDetail(e: TrwlEvent): String {
    fun day(text: String?) = text?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }?.format(DAY)
    return listOfNotNull(listOfNotNull(day(e.begin), day(e.end)).distinct().joinToString(" – ").ifBlank { null }, e.station?.name).joinToString(" · ")
}
