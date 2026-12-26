package io.github.axon05.gleisbuch.app.ui.checkin

import io.github.axon05.gleisbuch.app.ui.components.verticalGlow
import io.github.axon05.gleisbuch.app.ui.components.rememberLocationNotice
import io.github.axon05.gleisbuch.app.ui.components.pullShift
import io.github.axon05.gleisbuch.app.ui.components.RailRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import io.github.axon05.gleisbuch.app.ui.components.staggerIn
import io.github.axon05.gleisbuch.app.ui.components.rememberStagger
import kotlinx.coroutines.delay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.itemsIndexed
import android.Manifest
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.axon05.gleisbuch.app.R
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.History
import io.github.axon05.gleisbuch.app.ui.autopilot.StopChip
import io.github.axon05.gleisbuch.app.ui.components.DashedCard
import io.github.axon05.gleisbuch.app.ui.components.GleisTextField
import io.github.axon05.gleisbuch.app.ui.posts.LineBadge
import io.github.axon05.gleisbuch.app.ui.posts.clockOf
import io.github.axon05.gleisbuch.app.ui.posts.parseTime
import io.github.axon05.gleisbuch.app.ui.social.SimpleScaffold
import io.github.axon05.gleisbuch.shared.TrwlDeparture
import io.github.axon05.gleisbuch.shared.TrwlStation
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import io.github.axon05.gleisbuch.app.ui.components.GleisCard
import kotlin.time.Duration.Companion.minutes
import io.github.axon05.gleisbuch.app.ui.autopilot.ChipIcon
import io.github.axon05.gleisbuch.app.ui.autopilot.RailPage
import io.github.axon05.gleisbuch.app.ui.autopilot.planPalette
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.border
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import io.github.axon05.gleisbuch.app.ui.autopilot.beat
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import io.github.axon05.gleisbuch.app.ui.autopilot.halt
import io.github.axon05.gleisbuch.app.ui.autopilot.lineColor
import io.github.axon05.gleisbuch.app.ui.components.filmLight
import io.github.axon05.gleisbuch.app.ui.components.rememberFilmCamera
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.time.toKotlinInstant

/** Schritt 1: Bahnhof wählen. */
@Composable
fun StationPickerScreen(
    onBack: () -> Unit,
    onStation: (TrwlStation) -> Unit,
    onDeparture: (TrwlDeparture) -> Unit,
    viewModel: StationPickerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { viewModel.locate() }
    val now = rememberNow()
    var more by rememberSaveable { mutableStateOf(false) }
    val searching = state.query.trim().length >= 2
    val palette = planPalette()
    val first = state.nearby.firstOrNull()
    val others = state.nearby.drop(1).let { if (more) it else it.take(NEARBY_SHORT) }
    // Jeder Abschnitt ist ein Halt. Beim Suchen bleiben nur Suchfeld und Treffer, und der Plan macht der Tastatur Platz.
    val stops = buildList {
        add(STOP_SEARCH)
        if (searching) add(STOP_RESULTS) else {
            add(STOP_HERE)
            if (state.history.isNotEmpty()) add(STOP_RECENT)
            if (others.isNotEmpty()) add(STOP_NEARBY)
        }
    }
    RailPage(
        stops = stops,
        planSize = if (searching) 0.dp else 150.dp,
        dark = true,
        onBack = onBack,
        header = { Text(stringResource(R.string.checkin_where_on), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold) },
    ) {
        Stop(STOP_SEARCH) {
            GleisTextField(
                value = state.query,
                onValueChange = viewModel::onQuery,
                label = stringResource(R.string.checkin_search),
                leading = { Icon(Icons.Filled.Search, contentDescription = null) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (searching) Stop(STOP_RESULTS) {
            when {
                state.failed -> Text(stringResource(R.string.checkin_error_offline), color = MaterialTheme.colorScheme.onSurfaceVariant)
                state.results.isNotEmpty() -> state.results.forEach { StationRow(it) { haptics.select(); onStation(it) } }
                state.searching -> LoadingIndicator(Modifier.size(32.dp))
                else -> Text(stringResource(R.string.checkin_no_station), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Stop(STOP_HERE) {
                val locate = rememberLocationNotice(io.github.axon05.gleisbuch.app.data.LocationPurpose.Nearby) {
                    askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
                if (first == null) LocateCard(state.locating, state.nearbyMissing, Modifier, locate) else NearestBoard(first, state.board, now, { onStation(first.station) }, onDeparture)
            }
            if (state.history.isNotEmpty()) Stop(STOP_RECENT) {
                StopTitle(stringResource(R.string.checkin_recent))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.history.forEach { station ->
                        StopChip(station.name, palette[STOP_RECENT], { haptics.select(); onStation(station) }) { ChipIcon(Icons.Filled.History) }
                    }
                }
            }
            if (others.isNotEmpty()) Stop(STOP_NEARBY) {
                StopTitle(stringResource(R.string.checkin_nearby_more))
                others.forEach { stop -> StationRow(stop.station, distance = stop.meters) { haptics.select(); onStation(stop.station) } }
                if (!more && state.nearby.size > NEARBY_SHORT + 1) {
                    TextButton(onClick = { more = true }) { Text(stringResource(R.string.checkin_nearby_all, state.nearby.size - NEARBY_SHORT - 1)) }
                }
            }
        }
    }
    // Mit Erlaubnis und Ja zu diesem Zweck gleich die Haltestellen ringsum.
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        if (io.github.axon05.gleisbuch.app.data.LocationConsent.has(context, io.github.axon05.gleisbuch.app.data.LocationPurpose.Nearby)) viewModel.locate()
    }
}

// Nummern der Halte; sie bestimmen auch die Linienfarbe.
private const val STOP_SEARCH = 0
private const val STOP_HERE = 1
private const val STOP_RESULTS = 1
private const val STOP_RECENT = 2
private const val STOP_NEARBY = 3

@Composable
private fun StopTitle(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))

/** So viele Halte in der Nähe stehen gleich da, der Rest auf Wunsch. */
private const val NEARBY_SHORT = 4

/** Wie viele Abfahrten die Tafel der nächsten Haltestelle zeigt. */
private const val BOARD_ROWS = 4

/** Die Uhr für "in 4 Min.", alle zehn Sekunden neu. */
@Composable
private fun rememberNow(): kotlin.time.Instant {
    var now by remember { mutableStateOf(kotlin.time.Clock.System.now()) }
    LaunchedEffect(Unit) { while (true) { delay(10_000); now = kotlin.time.Clock.System.now() } }
    return now
}

/** Eine Haltestelle an der Linie: Name, Kürzel, Entfernung. */
@Composable
private fun StationRow(station: TrwlStation, modifier: Modifier = Modifier, distance: Int? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).then(modifier).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(station.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        station.rilIdentifier?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        distance?.let { Text(stringResource(R.string.checkin_meters, it), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** Noch kein Standort: sagt, was er bringt, statt nur einen Knopf hinzustellen. */
@Composable
private fun LocateCard(locating: Boolean, missing: Boolean, modifier: Modifier, onClick: () -> Unit) {
    GleisCard(modifier.fillMaxWidth(), onClick = { if (!locating) onClick() }) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (locating) LoadingIndicator(Modifier.size(28.dp))
            else Icon(Icons.Filled.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            Column {
                Text(stringResource(if (missing) R.string.checkin_nearby_none else R.string.checkin_nearby_find), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.checkin_nearby_why), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Die nächste Haltestelle: Wer schon am Gleis steht, tippt gleich auf seine Fahrt. */
@Composable
private fun NearestBoard(
    stop: NearbyStop,
    board: Loadable<List<TrwlDeparture>>,
    now: kotlin.time.Instant,
    onAll: () -> Unit,
    onDeparture: (TrwlDeparture) -> Unit,
) {
    // Was schon weg ist, hilft hier niemandem mehr. Eine Minute Gnade, falls man gerade einsteigt.
    val next = (board as? Loadable.Ready)?.value.orEmpty()
        .filter { d -> !d.cancelled && (parseTime(d.`when` ?: d.plannedWhen)?.let { it > now - 1.minutes } ?: false) }.take(BOARD_ROWS)
    if (next.isNotEmpty()) return StationFork(stop.station.name, stop.meters, next, now, onDeparture) { AllDepartures(onAll) }
    Text(stop.station.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    Text(stringResource(R.string.checkin_you_are_at) + " · " + stringResource(R.string.checkin_meters, stop.meters), color = MaterialTheme.colorScheme.onSurfaceVariant)
    when (board) {
        Loadable.Loading -> LoadingIndicator(Modifier.padding(vertical = 16.dp))
        is Loadable.Failed -> Text(stringResource(if (board.status == 0) R.string.checkin_error_offline else R.string.checkin_board_failed), Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        is Loadable.Ready -> Text(stringResource(R.string.checkin_no_departures), Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    AllDepartures(onAll)
}

@Composable
private fun AllDepartures(onClick: () -> Unit) =
    TextButton(onClick = onClick, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.checkin_all_departures)) }

@Composable
private fun ErrorText(status: Int, modifier: Modifier = Modifier) {
    val text = when (status) {
        0 -> stringResource(R.string.checkin_error_offline)
        429 -> stringResource(R.string.checkin_error_rate)
        else -> stringResource(R.string.checkin_error_generic, status)
    }
    DashedCard(text, "", modifier.padding(16.dp))
}

private val TRAVEL_TYPE_LABELS = mapOf(
    "express" to R.string.tt_express,
    "regional" to R.string.tt_regional,
    "suburban" to R.string.tt_suburban,
    "subway" to R.string.tt_subway,
    "tram" to R.string.tt_tram,
    "bus" to R.string.tt_bus,
    "ferry" to R.string.tt_ferry,
)

/** Schritt 2: Abfahrtstafel. */
@Composable
fun DeparturesScreen(stationId: Long, stationName: String, onBack: () -> Unit, onDeparture: (TrwlDeparture) -> Unit) {
    val viewModel = hiltViewModel<DeparturesViewModel, DeparturesViewModel.Factory>(key = "dep-$stationId") { it.create(stationId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    var pickTime by remember { mutableStateOf(false) }
    val now = rememberNow()
    // Andere Uhrzeit oder anderer Filter: neue Tafel, die Zeilen laufen neu ein. Wie die Fallblätter früher.
    val stagger = rememberStagger(state.time, state.travelType)
    val list = rememberLazyListState()
    val camera = rememberFilmCamera(list)
    SimpleScaffold(stationName, onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            // Eine Leiste statt drei Knöpfen: links früher, rechts später, in der Mitte die Uhr.
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { viewModel.shift(-15) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.height(48.dp)) { Text(stringResource(R.string.checkin_earlier)) }
                TextButton(onClick = { pickTime = true }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(state.time?.let { clockOf(it) } ?: stringResource(R.string.checkin_now), style = MaterialTheme.typography.titleMedium)
                }
                TextButton(onClick = { viewModel.shift(15) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.height(48.dp)) { Text(stringResource(R.string.checkin_later)) }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(selected = state.travelType == null, onClick = { viewModel.setTravelType(null) }, label = { Text(stringResource(R.string.checkin_all_types)) })
                TRAVEL_TYPES.forEach { type ->
                    FilterChip(
                        selected = state.travelType == type,
                        onClick = { viewModel.setTravelType(if (state.travelType == type) null else type) },
                        label = { Text(stringResource(TRAVEL_TYPE_LABELS.getValue(type))) },
                        leadingIcon = { Icon(transportIcon(type), contentDescription = null, modifier = Modifier.size(18.dp)) },
                    )
                }
            }
            val pull = rememberPullToRefreshState()
            PullToRefreshBox(
                isRefreshing = state.refreshing, onRefresh = viewModel::refresh, state = pull, modifier = Modifier.fillMaxSize(),
                indicator = { RailRefresh(pull, state.refreshing, Modifier.align(Alignment.TopCenter)) },
            ) {
                when (val board = state.board) {
                    Loadable.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { LoadingIndicator(Modifier.padding(32.dp)) }
                    is Loadable.Failed -> LazyColumn(Modifier.fillMaxSize()) { item { ErrorText(board.status) } }
                    is Loadable.Ready -> LazyColumn(Modifier.fillMaxSize().pullShift(pull).filmLight(camera, BOARD_X, 0.dp) { false }, list, contentPadding = PaddingValues(bottom = 32.dp + padding.calculateBottomPadding())) {
                        val departures = board.value.data
                        if (departures.isEmpty()) item { DashedCard(stringResource(R.string.checkin_no_departures), "", Modifier.padding(16.dp)) }
                        itemsIndexed(departures, key = { _, it -> it.tripId + it.plannedWhen + it.station.id }) { i, departure ->
                            val key = departure.tripId + departure.plannedWhen + departure.station.id
                            Column(Modifier.boardTrack(lineColor(departure.line.name), MaterialTheme.colorScheme.primary, first = i == 0, last = i == departures.lastIndex).staggerIn(stagger, key, i)) {
                                DepartureRow(departure, stationId, now) { onDeparture(departure) }
                            }
                        }
                        val removed = board.value.meta?.removedCount ?: 0
                        if (removed > 0) item {
                            Text(
                                stringResource(R.string.checkin_removed, removed),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
    if (pickTime) TimeDialog(onDismiss = { pickTime = false }, onNow = { pickTime = false; viewModel.setTime(null) }) {
        pickTime = false
        viewModel.setTime(it)
    }
}

/** Hier läuft die Bahnhofslinie der Tafel. */
private val BOARD_X = 27.dp

/** Jede Abfahrt zweigt als eigenes Gleis von der Linie des Bahnhofs ab. */
private fun Modifier.boardTrack(color: Color, trunk: Color, first: Boolean, last: Boolean) = drawBehind {
    val x = BOARD_X.toPx()
    val w = 6.dp.toPx()
    val turn = 18.dp.toPx()
    val y = size.height / 2
    // Rund am ersten Halt und am letzten Abzweig, dazwischen läuft die Linie von Zeile zu Zeile durch.
    val from = if (first) y - turn else 0f
    val to = if (last) y - turn else size.height
    verticalGlow(trunk.copy(alpha = 0.16f), x, from, to, w * 3.2f, roundTop = first, roundBottom = last)
    verticalGlow(trunk, x, from, to, w, roundTop = first, roundBottom = last)
    val branch = Path().apply { moveTo(x, y - turn); quadraticTo(x, y, x + turn, y); lineTo(58.dp.toPx(), y) }
    drawPath(branch, color, style = Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    if (first) halt(Offset(x, y - turn), 8.dp.toPx(), Color.Black)
}

/** Eine Zeile der Tafel: ein Gleis in Linienfarbe, rechts, wie lange noch und von welchem Gleis. */
@Composable
internal fun DepartureRow(departure: TrwlDeparture, stationId: Long, now: kotlin.time.Instant, onClick: () -> Unit) {
    val planned = parseTime(departure.plannedWhen)
    val real = parseTime(departure.`when`) ?: planned
    val delay = delayMinutes(departure.plannedWhen, departure.`when`)
    val left = real?.let { (it - now).inWholeSeconds }
    val platform = departure.platform?.ifBlank { null } ?: departure.plannedPlatform?.ifBlank { null }
    val platformChanged = !departure.platform.isNullOrBlank() && !departure.plannedPlatform.isNullOrBlank() && departure.platform != departure.plannedPlatform
    val rail = lineColor(departure.line.name)
    val shape = RoundedCornerShape(18.dp)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        // Abgefahrenes und Ausgefallenes tritt zurück, bleibt aber lesbar.
        Modifier.fillMaxWidth().padding(start = 56.dp, end = 16.dp, top = 5.dp, bottom = 5.dp).alpha(if (departure.cancelled || (left ?: 0) < -60) 0.55f else 1f)
            .clip(shape).background(rail.copy(alpha = 0.12f).compositeOver(MaterialTheme.colorScheme.surface)).border(2.dp, rail, shape)
            .clickable(enabled = !departure.cancelled, onClick = onClick)
            .heightIn(min = 72.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.widthIn(min = 50.dp)) {
            Text(
                planned?.let { clockOf(it) } ?: "–",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textDecoration = if (departure.cancelled) TextDecoration.LineThrough else null,
            )
            if (delay != null && delay != 0 && !departure.cancelled) DelayText(delay)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LineBadge(departure.line.name, departure.line.color, departure.line.textColor, departure.line.product, departure.operator?.name)
                departure.line.journeyNumber?.trimStart('0')?.takeIf { it.isNotBlank() && it !in departure.line.name }?.let {
                    Text(stringResource(R.string.checkin_number, it), style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 1)
                }
            }
            Text(
                departure.direction.orEmpty(),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (departure.cancelled) TextDecoration.LineThrough else null,
            )
            if (departure.station.id != stationId) {
                Text(stringResource(R.string.checkin_other_stop, departure.station.name), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (departure.cancelled) Text(stringResource(R.string.checkin_cancelled), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
            else if (left != null && left in -60..3599) Text(
                if (left < 60) stringResource(R.string.checkin_leaving) else stringResource(R.string.checkin_in_minutes, left / 60),
                style = MaterialTheme.typography.labelLarge,
                color = if (left < 180) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            // Das Gleis als Schild, bei Gleiswechsel in Warnfarbe.
            if (platform != null) Text(
                stringResource(R.string.checkin_platform, platform),
                style = MaterialTheme.typography.labelMedium,
                color = if (platformChanged) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(6.dp))
                    .background(if (platformChanged) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun DelayText(minutes: Int) {
    val late = minutes > 0
    Text(
        (if (late) "+" else "") + minutes,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = if (minutes >= 5) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun TimeDialog(onDismiss: () -> Unit, onNow: () -> Unit, onPick: (kotlin.time.Instant) -> Unit) {
    val now = LocalTime.now()
    val picker = rememberTimePickerState(initialHour = now.hour, initialMinute = now.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.checkin_pick_time)) },
        text = { TimePicker(picker) },
        confirmButton = {
            TextButton(onClick = {
                // Heute zur gewählten Uhrzeit. Liegt sie mehr als 12 Stunden zurück, ist morgen gemeint.
                val zone = ZoneId.systemDefault()
                var at = LocalDate.now().atTime(picker.hour, picker.minute).atZone(zone)
                if (at.toInstant().isBefore(java.time.Instant.now().minusSeconds(12 * 3600))) at = at.plusDays(1)
                onPick(at.toInstant().toKotlinInstant())
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onNow) { Text(stringResource(R.string.checkin_now)) } },
    )
}

/** Schritt 3 bis 5: Fahrt, Ausstieg, Formular, Ergebnis. */
@Composable
fun TripScreen(
    tripId: String,
    lineName: String,
    stationId: Long,
    plannedDeparture: String?,
    exitStationId: Long? = null,
    onBack: () -> Unit,
    onDone: () -> Unit,
    onOpenRide: (Long) -> Unit,
) {
    val viewModel = hiltViewModel<TripViewModel, TripViewModel.Factory>(key = "trip-$tripId-$stationId-$plannedDeparture-$exitStationId") {
        it.create(tripId, lineName, stationId, plannedDeparture, exitStationId)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val trip = (state.trip as? Loadable.Ready)?.value
    // Vorspann beim Öffnen und Zwischenszene beim Einchecken: Beide laufen mindestens einmal durch.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!opened) { beat(RUSH_MS); opened = true } }
    var leaving by remember { mutableStateOf(false) }
    val busy by rememberUpdatedState(state.sending)
    LaunchedEffect(state.sending) { if (state.sending) leaving = true }
    LaunchedEffect(leaving) { if (leaving) { beat(RUSH_MS); snapshotFlow { busy }.first { !it }; leaving = false } }
    val color = lineColor(trip?.lineName ?: lineName)
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            when (val t = state.trip) {
                Loadable.Loading -> Unit
                is Loadable.Failed -> Column(Modifier.statusBarsPadding()) {
                    FilmHeader(lineName, color, "", null, onBack)
                    ErrorText(t.status)
                    OutlinedButton(onClick = viewModel::load, modifier = Modifier.padding(horizontal = 16.dp)) { Text(stringResource(R.string.retry)) }
                }
                is Loadable.Ready -> if (opened) {
                    val from = state.boarding
                    if (from == null || state.exits.isEmpty()) Column(Modifier.statusBarsPadding()) {
                        FilmHeader(lineName, color, t.value.destination?.name?.let { "→ $it" }.orEmpty(), null, onBack)
                        DashedCard(stringResource(R.string.checkin_no_exits), "", Modifier.padding(16.dp))
                    } else RideAlong(t.value.lineName, t.value.destination?.name, from, state.exits, color, zoomed = state.exit != null, onBack = onBack, onPick = viewModel::pickExit)
                }
            }
            AnimatedVisibility(state.trip !is Loadable.Failed && (!opened || trip == null), enter = EnterTransition.None, exit = fadeOut(tween(450))) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) { LineRush(color, lineName, trip?.destination?.name?.let { "→ $it" }) }
            }
        }
    }
    val exit = state.exit
    val boarding = state.boarding
    if (trip != null && boarding != null && exit != null && state.result == null && !state.sending && !leaving) {
        CheckinDetails(
            trip = trip,
            boarding = boarding,
            exit = exit,
            state = state,
            onDraft = viewModel::editDraft,
            onSend = { viewModel.checkin() },
            onBack = { viewModel.pickExit(null) },
        )
    }
    if (!leaving && (state.conflicts.isNotEmpty() || state.error == 409)) {
        AlertDialog(
            onDismissRequest = viewModel::dismissConflict,
            title = { Text(stringResource(R.string.checkin_conflict_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.checkin_conflict_text))
                    state.conflicts.forEach { c ->
                        Text("${c.checkin.lineName}: ${c.checkin.origin.station.name} → ${c.checkin.destination.station.name}", fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.dismissConflict(); viewModel.checkin(force = true) }) { Text(stringResource(R.string.checkin_force)) } },
            dismissButton = { TextButton(onClick = viewModel::dismissConflict) { Text(stringResource(R.string.checkin_cancel)) } },
        )
    }
    AnimatedVisibility(state.sending || leaving, enter = fadeIn(tween(200)), exit = fadeOut(tween(if (state.result != null) 0 else 300))) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
            LineRush(lineColor(lineName), lineName, "${boarding?.station?.name.orEmpty()} → ${exit?.station?.name.orEmpty()}")
        }
    }
    state.result?.takeIf { !leaving }?.let { result ->
        CheckinFinale(
            result = result, color = lineColor(trip?.lineName ?: lineName), from = boarding?.station?.name.orEmpty(), to = exit?.station?.name.orEmpty(),
            eventFailed = state.eventFailed, tagsFailed = state.tagsFailed.isNotEmpty(), onDone = onDone, onOpenRide = { onOpenRide(result.status.id) },
        )
    }
}
