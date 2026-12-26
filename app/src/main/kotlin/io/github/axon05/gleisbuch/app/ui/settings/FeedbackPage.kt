package io.github.axon05.gleisbuch.app.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.BuildConfig
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.ui.autopilot.RailPage
import io.github.axon05.gleisbuch.app.ui.autopilot.StopChip
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import io.github.axon05.gleisbuch.app.ui.openWeb

/** Worum es geht. [label] ist das GitHub-Etikett. */
internal enum class FeedbackKind(val title: Int, val icon: ImageVector, val label: String) {
    IDEA(R.string.feedback_idea, Icons.Filled.Lightbulb, "enhancement"),
    BUG(R.string.feedback_bug, Icons.Filled.BugReport, "bug"),
    QUESTION(R.string.feedback_question, Icons.Filled.QuestionMark, "question"),
    PRAISE(R.string.feedback_praise, Icons.Filled.Favorite, "praise"),
}

/** Betreff und Text einer Rückmeldung. Technische Angaben nur, wenn man sie mitschickt: Version und Gerät, kein Konto. */
internal data class Feedback(val subject: String, val body: String) {
    fun mail(to: String): String = "mailto:$to?subject=${enc(subject)}&body=${enc(body)}"
    fun issue(project: String, label: String): String = "$project/issues/new?title=${enc(subject)}&body=${enc(body)}&labels=${enc(label)}"

    // URLEncoder schreibt Leerzeichen als "+"; in mailto: bliebe das ein Plus.
    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    companion object {
        fun of(kind: String, text: String, details: String?): Feedback {
            val first = text.trim().lineSequence().first().take(60)
            return Feedback("[$kind] $first", text.trim() + if (details != null) "\n\n---\n$details" else "")
        }
    }
}

private fun details() = "Gleisbuch ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\nAndroid ${Build.VERSION.RELEASE}\n${Build.MANUFACTURER} ${Build.MODEL}"

/** Rückmeldung in drei Halten: worum es geht, was los ist, was mitgeht. Verschickt wird mit der eigenen Mail-App oder auf GitHub. */
@Composable
internal fun FeedbackPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val colors = MaterialTheme.colorScheme
    var kind by rememberSaveable { mutableStateOf(FeedbackKind.IDEA) }
    var text by rememberSaveable { mutableStateOf("") }
    var technical by rememberSaveable { mutableStateOf(true) }
    val name = stringResource(kind.title)
    val feedback = { Feedback.of(name, text, if (technical) details() else null) }

    RailPage(
        stops = listOf(0, 1, 2, 3),
        planSize = 130.dp,
        onBack = onBack,
        header = {
            Text(stringResource(R.string.settings_feedback), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.feedback_intro), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        },
    ) {
        Stop(0) {
            Question(R.string.feedback_kind)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FeedbackKind.entries.forEach { k ->
                    StopChip(stringResource(k.title), colors.primary, { haptics.select(); kind = k }, selected = k == kind) {
                        Icon(k.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Stop(1) {
            Question(R.string.feedback_text)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(FEEDBACK_MAX) },
                placeholder = { Text(stringResource(if (kind == FeedbackKind.BUG) R.string.feedback_hint_bug else R.string.feedback_hint)) },
                supportingText = { Text("${text.length} / $FEEDBACK_MAX") },
                minLines = 5,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
        Stop(2) {
            Row(
                Modifier.fillMaxWidth().toggleable(technical, role = Role.Switch) { haptics.select(); technical = it },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Question(R.string.feedback_details, Modifier.weight(1f))
                Switch(technical, onCheckedChange = null)
            }
            Text(details(), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant.copy(alpha = if (technical) 1f else 0.4f), modifier = Modifier.padding(top = 4.dp))
        }
        Stop(3) {
            Question(R.string.feedback_send)
            if (BuildConfig.CONTACT_MAIL.isNotBlank()) {
                Button(
                    onClick = {
                        haptics.confirm()
                        val sent = runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse(feedback().mail(BuildConfig.CONTACT_MAIL)))) }.isSuccess
                        if (!sent) Toast.makeText(context, context.getString(R.string.feedback_no_mail, BuildConfig.CONTACT_MAIL), Toast.LENGTH_LONG).show()
                    },
                    enabled = text.isNotBlank(), shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(56.dp),
                ) { Text(stringResource(R.string.feedback_mail)) }
            }
            OutlinedButton(
                onClick = { haptics.confirm(); context.openWeb(feedback().issue(BuildConfig.PROJECT_URL, kind.label)) },
                enabled = text.isNotBlank(), shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(56.dp),
            ) { Text(stringResource(R.string.feedback_github)) }
            Text(stringResource(R.string.feedback_note), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun Question(text: Int, modifier: Modifier = Modifier) =
    Text(stringResource(text), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = modifier.padding(vertical = 2.dp))

private const val FEEDBACK_MAX = 1500
