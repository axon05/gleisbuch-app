package io.github.axon05.gleisbuch.app.ui.ride

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LoadingIndicator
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.Icons
import io.github.axon05.gleisbuch.app.data.editable
import io.github.axon05.gleisbuch.app.ui.components.rememberStagger
import io.github.axon05.gleisbuch.app.ui.components.railColor
import io.github.axon05.gleisbuch.app.ui.components.LineSection
import io.github.axon05.gleisbuch.app.ui.checkin.VisibilityChoice
import io.github.axon05.gleisbuch.app.ui.checkin.TagSection
import io.github.axon05.gleisbuch.app.ui.checkin.PurposeChoice
import io.github.axon05.gleisbuch.app.ui.checkin.EventSection
import io.github.axon05.gleisbuch.app.data.EditDraft
import io.github.axon05.gleisbuch.app.data.eventChoice
import io.github.axon05.gleisbuch.app.ui.checkin.CHECKIN_BODY_MAX
import io.github.axon05.gleisbuch.app.ui.checkin.boardingIndex
import io.github.axon05.gleisbuch.app.ui.checkin.exits
import io.github.axon05.gleisbuch.app.ui.posts.clockOf
import io.github.axon05.gleisbuch.app.ui.posts.parseTime
import io.github.axon05.gleisbuch.shared.TrwlStatus

/** Eigenen Check-in ändern: Ausstieg, Text, Sichtbarkeit, Anlass, Event. */
@Composable
internal fun RideEditSheet(status: TrwlStatus, state: RideDetailState, onSave: (EditDraft) -> Unit, onDismiss: () -> Unit) {
    // Nur beim Öffnen aus dem Check-in füllen: Kommt währenddessen eine Änderung herein, bleibt das Getippte stehen.
    var draft by remember { mutableStateOf(EditDraft(status.body.orEmpty(), status.visibility, status.business, status.eventChoice(), tags = status.tags.editable())) }
    val ride = status.checkin
    val stops = exits(state.stopovers, boardingIndex(state.stopovers, ride.origin.station.id, ride.origin.departurePlanned))
    var choosing by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.ride_edit_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            if (stops.isNotEmpty()) {
                Text(stringResource(R.string.ride_edit_exit), style = MaterialTheme.typography.labelLarge)
                Box {
                    OutlinedButton(onClick = { choosing = true }, modifier = Modifier.fillMaxWidth()) {
                        Text((draft.destination ?: ride.destination).station.name)
                    }
                    DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                        stops.forEach { stop ->
                            DropdownMenuItem(
                                text = { Text(stop.station.name) },
                                trailingIcon = { parseTime(stop.arrivalPlanned ?: stop.departurePlanned)?.let { Text(clockOf(it)) } },
                                onClick = {
                                    choosing = false
                                    draft = draft.copy(destination = stop.takeIf { it.station.id != ride.destination.station.id })
                                },
                            )
                        }
                    }
                }
                if (draft.destination != null) Text(stringResource(R.string.ride_edit_points), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val line = railColor(ride.lineName, ride.category, ride.operator?.name, ride.routeColor, ride.routeTextColor)
            val stagger = rememberStagger(status.id)
            Column {
                LineSection(stringResource(R.string.checkin_visibility), Icons.Filled.Visibility, line, stagger, 0, first = true) {
                    VisibilityChoice(draft.visibility, line) { draft = draft.copy(visibility = it) }
                }
                LineSection(stringResource(R.string.checkin_purpose), Icons.Filled.Work, line, stagger, 1) {
                    PurposeChoice(draft.business, line) { draft = draft.copy(business = it) }
                }
                EventSection(draft.event, state.events, line, stagger, 2) { draft = draft.copy(event = it) }
                TagSection(draft.tags.orEmpty(), emptyList(), line, stagger, 3) { draft = draft.copy(tags = it) }
                LineSection(stringResource(R.string.checkin_body), Icons.Filled.Edit, line, stagger, 4, last = true) {
                    OutlinedTextField(
                        value = draft.body,
                        onValueChange = { draft = draft.copy(body = it.take(CHECKIN_BODY_MAX)) },
                        supportingText = { Text("${draft.body.length} / $CHECKIN_BODY_MAX") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            state.saveError?.let {
                Text(it.ifBlank { stringResource(R.string.ride_edit_failed) }, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            Button(onClick = { onSave(draft) }, enabled = !state.saving, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(56.dp)) {
                if (state.saving) LoadingIndicator(Modifier.size(24.dp)) else Text(stringResource(R.string.save))
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
