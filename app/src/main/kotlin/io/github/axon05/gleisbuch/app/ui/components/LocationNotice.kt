package io.github.axon05.gleisbuch.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.data.LocationConsent
import io.github.axon05.gleisbuch.app.data.LocationPurpose

/**
 * Sagt vor der Abfrage von Android, wofür der Standort gebraucht wird und wohin er geht. [ask] stellt danach die
 * eigentliche Abfrage. Hat man genau diesem [purpose] schon zugestimmt, geht es ohne Hinweis weiter.
 */
@Composable
fun rememberLocationNotice(purpose: LocationPurpose, ask: () -> Unit): () -> Unit {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        icon = { Icon(Icons.Filled.LocationOn, contentDescription = null) },
        title = { Text(stringResource(R.string.location_notice_title)) },
        text = { Text(stringResource(purpose.text)) },
        confirmButton = {
            TextButton(onClick = { open = false; LocationConsent.agree(context, purpose); ask() }) { Text(stringResource(R.string.location_notice_ok)) }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.location_notice_no)) } },
    )
    return { if (LocationConsent.has(context, purpose)) ask() else open = true }
}
