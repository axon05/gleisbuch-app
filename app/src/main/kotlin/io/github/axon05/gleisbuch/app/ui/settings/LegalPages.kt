package io.github.axon05.gleisbuch.app.ui.settings

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.BuildConfig
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.ui.SitePage
import io.github.axon05.gleisbuch.app.ui.components.rememberStagger
import io.github.axon05.gleisbuch.app.ui.openSite
import io.github.axon05.gleisbuch.app.ui.openWeb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Einstellungen → Rechtliches: Texte auf der Website, Datenquellen mit ihren Pflichtangaben, Lizenzen. */
@Composable
internal fun LegalPage(onBack: () -> Unit, onLicenses: () -> Unit) {
    val context = LocalContext.current
    val line = MaterialTheme.colorScheme.primary
    val texts = rememberStagger("texts")
    val sources = rememberStagger("sources")
    var font by remember { mutableStateOf(false) }
    if (font) TextDialog(stringResource(R.string.legal_font), "licenses/OFL-SpaceGrotesk.txt") { font = false }
    SettingsPageFrame(stringResource(R.string.settings_legal), onBack) {
        SettingsStop(stringResource(R.string.legal_privacy), Icons.Filled.Lock, line, texts, 0, 5, stringResource(R.string.legal_privacy_text), onClick = { context.openSite(SitePage.PRIVACY) })
        SettingsStop(stringResource(R.string.legal_terms), Icons.Filled.Gavel, line, texts, 1, 5, stringResource(R.string.legal_terms_text), onClick = { context.openSite(SitePage.TERMS) })
        SettingsStop(stringResource(R.string.legal_imprint), Icons.Filled.Info, line, texts, 2, 5, stringResource(R.string.legal_imprint_text), onClick = { context.openSite(SitePage.IMPRINT) })
        SettingsStop(stringResource(R.string.legal_libraries), Icons.Filled.Inventory2, line, texts, 3, 5, stringResource(R.string.legal_libraries_text), onClick = onLicenses)
        SettingsStop(stringResource(R.string.legal_code), Icons.Filled.Code, line, texts, 4, 5, stringResource(R.string.legal_code_text), onClick = { context.openWeb("https://github.com/axon05/gleisbuch-app") })

        Text(stringResource(R.string.legal_sources), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 28.dp, bottom = 6.dp))
        SettingsStop("Träwelling", Icons.Filled.Train, line, sources, 0, 4, stringResource(R.string.legal_traewelling), onClick = { context.openWeb("https://traewelling.de") })
        SettingsStop("Transitous", Icons.Filled.Schedule, line, sources, 1, 4, stringResource(R.string.legal_transitous), onClick = { context.openWeb("https://transitous.org/sources/") })
        SettingsStop(stringResource(R.string.legal_iceportal_title), Icons.Filled.Wifi, line, sources, 2, 4, stringResource(R.string.legal_iceportal))
        SettingsStop(stringResource(R.string.legal_font), Icons.Filled.FontDownload, line, sources, 3, 4, stringResource(R.string.legal_font_text), onClick = { font = true })
        Text(stringResource(R.string.legal_independent), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 20.dp))
    }
}

/** Eine Bibliothek aus assets/licenses/libraries.json, erzeugt mit tools/licenses.py. */
@Serializable
internal data class Library(val name: String, val version: String, val license: String, val text: String)

internal fun readLibraries(json: String): List<Library> = Json.decodeFromString(json)

/** Alle Bibliotheken in der App; ein Tipp zeigt den Lizenztext, der mit in der App steckt und kein Netz braucht. */
@Composable
internal fun LicensesPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val libraries by produceState(emptyList<Library>()) { value = withContext(Dispatchers.IO) { readLibraries(context.asset("licenses/libraries.json")) } }
    var open by remember { mutableStateOf<Library?>(null) }
    open?.let { l -> TextDialog(l.name, "licenses/${l.text}") { open = null } }
    val line = MaterialTheme.colorScheme.primary
    val stagger = rememberStagger()
    io.github.axon05.gleisbuch.app.ui.social.SimpleScaffold(stringResource(R.string.legal_libraries), onBack) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
        ) {
            items(libraries, key = { it.name }) { l ->
                val i = libraries.indexOf(l)
                SettingsStop(l.name, Icons.Filled.Description, line, stagger, i, libraries.size, "${l.version} · ${l.license}", onClick = { open = l })
            }
        }
    }
}

private fun Context.asset(path: String): String = assets.open(path).bufferedReader().use { it.readText() }

@Composable
private fun TextDialog(title: String, path: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val text by produceState("", path) { value = withContext(Dispatchers.IO) { runCatching { context.asset(path) }.getOrDefault("") } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(text, style = MaterialTheme.typography.bodySmall) } },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}
