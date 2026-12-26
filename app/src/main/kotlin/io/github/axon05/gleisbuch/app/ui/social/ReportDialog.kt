package io.github.axon05.gleisbuch.app.ui.social

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.ui.components.GleisTextField
import io.github.axon05.gleisbuch.shared.ReportReason

/** Melden mit Grund und optionaler Notiz. Die Gemeldeten erfahren nicht, wer gemeldet hat. */
@Composable
fun ReportDialog(onDismiss: () -> Unit, onSend: (ReportReason, String?) -> Unit) {
    var reason by remember { mutableStateOf<ReportReason?>(null) }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.report_title)) },
        text = {
            Column {
                Text(stringResource(R.string.report_text), style = MaterialTheme.typography.bodyMedium)
                ReportReason.entries.forEach { r ->
                    Row(
                        Modifier.selectable(selected = reason == r, onClick = { reason = r }).padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = reason == r, onClick = { reason = r })
                        Text(r.label())
                    }
                }
                GleisTextField(note, { note = it.take(500) }, stringResource(R.string.report_note), singleLine = false)
            }
        },
        confirmButton = {
            TextButton(enabled = reason != null, onClick = { reason?.let { onSend(it, note.trim().ifEmpty { null }) } }) {
                Text(stringResource(R.string.report_send))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ReportReason.label(): String = stringResource(
    when (this) {
        ReportReason.SPAM -> R.string.report_spam
        ReportReason.ILLEGAL -> R.string.report_illegal
        ReportReason.INAPPROPRIATE -> R.string.report_inappropriate
        ReportReason.IMPLAUSIBLE -> R.string.report_implausible
        ReportReason.OTHER -> R.string.report_other
    },
)
