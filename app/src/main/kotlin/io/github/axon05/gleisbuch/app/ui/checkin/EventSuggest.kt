package io.github.axon05.gleisbuch.app.ui.checkin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Button
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.data.CheckinRepository
import io.github.axon05.gleisbuch.app.data.GleisbuchTags
import io.github.axon05.gleisbuch.app.data.SimulationBlockedException
import io.github.axon05.gleisbuch.app.data.TraewellingException
import io.github.axon05.gleisbuch.shared.TrwlEventSuggestion
import io.github.axon05.gleisbuch.shared.TrwlStation
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** So lang darf ein Link bei Träwelling sein. */
private const val URL_MAX = 255

/** Leer ist erlaubt (null), "gpn.example" wird zu "https://gpn.example"; was kein Link ist, gibt [Result.failure]. */
internal fun eventLink(typed: String): Result<String?> = runCatching {
    val text = typed.trim().ifEmpty { return@runCatching null }
    val full = if ("://" in text) text else "https://$text"
    val uri = URI(full)
    require(uri.scheme.lowercase() in setOf("http", "https") && uri.host?.contains('.') == true && full.length <= URL_MAX)
    full
}

/** Der ganze erste bis ganze letzte Tag in der Zeitzone des Handys, so wie Träwelling es haben will. */
internal fun eventSuggestion(name: String, first: LocalDate, last: LocalDate, link: String?, station: Long?, zone: ZoneId = ZoneId.systemDefault()) =
    TrwlEventSuggestion(
        name = name.trim(),
        begin = first.atStartOfDay(zone).toOffsetDateTime().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
        end = last.atTime(LocalTime.of(23, 59)).atZone(zone).toOffsetDateTime().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
        url = link,
        nearestStationId = station,
    )

enum class SuggestError(val text: Int) {
    Offline(R.string.event_suggest_offline),
    SignInAgain(R.string.account_sign_in_again),
    Simulation(R.string.event_suggest_simulation),
    Rejected(R.string.event_suggest_rejected),
}

data class SuggestState(
    val stations: List<TrwlStation> = emptyList(),
    val sending: Boolean = false,
    val sent: Boolean = false,
    val error: SuggestError? = null,
)

@HiltViewModel
class EventSuggestViewModel @Inject constructor(private val repository: CheckinRepository) : ViewModel() {
    private val _state = MutableStateFlow(SuggestState())
    val state = _state.asStateFlow()
    private var searching: Job? = null

    fun reset() {
        _state.value = SuggestState()
    }

    /** Erst wenn kurz niemand tippt, wird gesucht: Jeder Buchstabe wäre sonst eine Anfrage an Träwelling. */
    fun search(text: String) {
        searching?.cancel()
        if (text.trim().length < 2) return _state.update { it.copy(stations = emptyList()) }
        searching = viewModelScope.launch {
            delay(350)
            val found = runCatching { repository.search(text.trim()) }.getOrDefault(emptyList())
            _state.update { it.copy(stations = found.take(4)) }
        }
    }

    fun stopSearch() {
        searching?.cancel()
        _state.update { it.copy(stations = emptyList()) }
    }

    fun send(suggestion: TrwlEventSuggestion) {
        if (_state.value.sending || _state.value.sent) return
        _state.update { it.copy(sending = true, error = null) }
        viewModelScope.launch {
            runCatching { repository.suggestEvent(suggestion) }
                .onSuccess { _state.update { it.copy(sending = false, sent = true) } }
                .onFailure { e -> _state.update { it.copy(sending = false, error = errorOf(e)) } }
        }
    }

    private fun errorOf(e: Throwable) = when {
        e is SimulationBlockedException -> SuggestError.Simulation
        e is TraewellingException && (e.status == 401 || e.status == 403) -> SuggestError.SignInAgain
        e is TraewellingException && e.status != 0 -> SuggestError.Rejected
        else -> SuggestError.Offline
    }
}

private val DAY = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

private fun Long.day(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

/**
 * Ein fehlendes Event bei Träwelling vorschlagen. Steht in der Eventauswahl, denn dort fällt auf, dass es fehlt.
 * [onUse] nimmt den Namen gleich als eigenes Event: Bis jemand den Vorschlag geprüft hat, ist der Zug längst weg.
 */
@Composable
internal fun EventSuggestForm(start: String, onUse: (String) -> Unit, onBack: () -> Unit, viewModel: EventSuggestViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.reset() }
    var name by rememberSaveable { mutableStateOf(start) }
    var first by rememberSaveable { mutableStateOf<Long?>(null) }
    var last by rememberSaveable { mutableStateOf<Long?>(null) }
    var station by rememberSaveable { mutableStateOf("") }
    var stationId by rememberSaveable { mutableStateOf<Long?>(null) }
    var link by rememberSaveable { mutableStateOf("") }
    var picking by rememberSaveable { mutableStateOf(false) }
    val url = eventLink(link)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.sent) {
            Text(stringResource(R.string.event_suggest_thanks), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.event_suggest_thanks_text), color = muted)
            Button(onClick = { onUse(name.trim().take(GleisbuchTags.VALUE_MAX)) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.event_suggest_use)) }
            TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.event_suggest_back)) }
            return@Column
        }
        Text(stringResource(R.string.event_suggest), style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(name, { name = it.take(255) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.event_suggest_name)) }, singleLine = true)
        OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.DateRange, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
            val from = first?.day()
            val to = (last ?: first)?.day()
            Text(if (from == null || to == null) stringResource(R.string.event_suggest_days) else listOf(from, to).distinct().joinToString(" – ") { it.format(DAY) })
        }
        OutlinedTextField(
            station, { station = it; stationId = null; viewModel.search(it) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.event_suggest_station)) }, singleLine = true,
            supportingText = if (station.isNotBlank() && stationId == null) ({ Text(stringResource(R.string.event_suggest_station_pick)) }) else null,
        )
        state.stations.forEach { s ->
            ListItem(
                headlineContent = { Text(s.name) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { station = s.name; stationId = s.id; viewModel.stopSearch() },
            )
        }
        OutlinedTextField(
            link, { link = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.event_suggest_link)) }, singleLine = true,
            isError = url.isFailure, supportingText = if (url.isFailure) ({ Text(stringResource(R.string.event_suggest_link_wrong)) }) else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        Text(stringResource(R.string.event_suggest_notice), style = MaterialTheme.typography.bodySmall, color = muted)
        state.error?.let { Text(stringResource(it.text), color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = {
                val from = first?.day() ?: return@Button
                viewModel.send(eventSuggestion(name, from, last?.day() ?: from, url.getOrNull(), stationId))
            },
            // Ein getippter, aber nicht ausgewählter Bahnhof ginge sonst still verloren.
            enabled = !state.sending && name.isNotBlank() && first != null && url.isSuccess && (station.isBlank() || stationId != null),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.event_suggest_send)) }
        TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.event_suggest_back)) }
    }

    if (picking) {
        val days = rememberDateRangePickerState(initialSelectedStartDateMillis = first, initialSelectedEndDateMillis = last)
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(
                    onClick = { first = days.selectedStartDateMillis; last = days.selectedEndDateMillis; picking = false },
                    enabled = days.selectedStartDateMillis != null,
                ) { Text(stringResource(R.string.event_suggest_days_ok)) }
            },
        ) {
            DateRangePicker(days, Modifier.weight(1f), title = { Text(stringResource(R.string.event_suggest_days), Modifier.padding(start = 24.dp, top = 16.dp)) }, showModeToggle = false)
        }
    }
}
