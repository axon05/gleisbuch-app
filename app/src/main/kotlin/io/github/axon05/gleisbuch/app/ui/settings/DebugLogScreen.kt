package io.github.axon05.gleisbuch.app.ui.settings

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.data.DebugLog
import kotlinx.coroutines.launch

/**
 * Das Logbuch der App zum Lesen, Filtern und Teilen. Neueste Zeile unten, wie in Logcat.
 * Teilen schickt die Datei (überlebt Neustarts), nicht nur das, was gerade im Speicher ist.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebugLogScreen(onBack: () -> Unit) {
    val version by DebugLog.version.collectAsStateWithLifecycle()
    var level by remember { mutableStateOf(DebugLog.Level.D) }
    var area by remember { mutableStateOf<String?>(null) }
    val all = remember(version) { DebugLog.entries() }
    val areas = remember(all) { all.map { it.area }.distinct().sorted() }
    val shown = remember(all, level, area) { all.filter { it.level >= level && (area == null || it.area == area) } }
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    // Neue Zeilen: mitlaufen, solange man unten ist. Wer hochgescrollt hat, liest gerade und wird in Ruhe gelassen.
    LaunchedEffect(shown.size) {
        val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (shown.isNotEmpty() && last >= shown.size - 3) listState.scrollToItem(shown.size - 1)
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.debug_log_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
                actions = {
                    TextButton(onClick = {
                        scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Gleisbuch log", DebugLog.export()))) }
                    }) { Text(stringResource(R.string.debug_log_copy)) }
                    IconButton(onClick = {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Gleisbuch debug log")
                            // Als Datei und damit ganz: Als Text schneiden Messenger und Notiz-Apps mitten in der Zeile ab.
                            val file = java.io.File(context.cacheDir, "logs/gleisbuch-log.txt").apply { parentFile?.mkdirs(); writeText(DebugLog.export()) }
                            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.logs", file)
                            putExtra(Intent.EXTRA_STREAM, uri)
                            clipData = ClipData.newRawUri("Gleisbuch log", uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(send, null))
                    }) { Icon(Icons.Filled.Share, stringResource(R.string.debug_log_share)) }
                    IconButton(onClick = DebugLog::clear) { Icon(Icons.Filled.Delete, stringResource(R.string.debug_log_clear)) }
                },
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DebugLog.Level.entries.forEach { l ->
                    FilterChip(selected = level == l, onClick = { level = l }, label = { Text(l.name + "+") })
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = area == null, onClick = { area = null }, label = { Text(stringResource(R.string.debug_log_all)) })
                areas.forEach { a -> FilterChip(selected = area == a, onClick = { area = if (area == a) null else a }, label = { Text(a) }) }
            }
            SelectionContainer {
                LazyColumn(state = listState, contentPadding = PaddingValues(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 12.dp + padding.calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(shown) { e ->
                        Text(
                            e.toString(),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            color = when (e.level) {
                                DebugLog.Level.E -> MaterialTheme.colorScheme.error
                                DebugLog.Level.W -> Color(0xFFFFC857)
                                DebugLog.Level.I -> MaterialTheme.colorScheme.onSurface
                                DebugLog.Level.D -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }
    }
}
