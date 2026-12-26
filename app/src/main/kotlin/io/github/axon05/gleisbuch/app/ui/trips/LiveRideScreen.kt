package io.github.axon05.gleisbuch.app.ui.trips

import io.github.axon05.gleisbuch.app.ui.components.LocalMyAvatar
import io.github.axon05.gleisbuch.app.ui.components.rememberLocationNotice
import io.github.axon05.gleisbuch.app.ui.components.fadeTop
import android.Manifest
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.ui.unit.sp
import io.github.axon05.gleisbuch.app.ui.autopilot.CornerButton
import io.github.axon05.gleisbuch.app.ui.checkin.FilmHeader
import io.github.axon05.gleisbuch.app.ui.components.legibleLine
import io.github.axon05.gleisbuch.app.ui.ride.RouteStage
import io.github.axon05.gleisbuch.app.ui.ride.StageStop
import io.github.axon05.gleisbuch.app.ui.ride.stageStop
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.live.LiveRide
import io.github.axon05.gleisbuch.app.live.LiveRideState
import io.github.axon05.gleisbuch.app.live.LiveStop
import io.github.axon05.gleisbuch.app.live.liveRide
import io.github.axon05.gleisbuch.app.ui.autopilot.StopChip
import io.github.axon05.gleisbuch.app.ui.checkin.DepartureRow
import io.github.axon05.gleisbuch.app.ui.components.FlapText
import io.github.axon05.gleisbuch.app.ui.components.LINE_GUTTER
import io.github.axon05.gleisbuch.app.ui.components.GleisCard
import io.github.axon05.gleisbuch.app.ui.ride.Panel
import io.github.axon05.gleisbuch.app.ui.components.lineStop
import io.github.axon05.gleisbuch.app.ui.components.railColor
import io.github.axon05.gleisbuch.app.ui.components.rememberStagger
import io.github.axon05.gleisbuch.app.ui.posts.clockOf
import io.github.axon05.gleisbuch.app.ui.posts.parseTime
import io.github.axon05.gleisbuch.app.ui.ride.FactGrid
import io.github.axon05.gleisbuch.app.ui.ride.PersonRow
import io.github.axon05.gleisbuch.app.ui.ride.PunctualityCard
import io.github.axon05.gleisbuch.app.ui.ride.RideDetailState
import io.github.axon05.gleisbuch.app.ui.ride.RideDetailViewModel
import io.github.axon05.gleisbuch.app.ui.ride.TripCard
import io.github.axon05.gleisbuch.app.ui.ride.rideFacts
import io.github.axon05.gleisbuch.app.ui.sightings.rememberSpeed
import io.github.axon05.gleisbuch.app.ui.social.RetryCard
import io.github.axon05.gleisbuch.shared.TrwlDeparture
import io.github.axon05.gleisbuch.shared.UserSummary
import io.github.axon05.gleisbuch.shared.toSummary
import kotlinx.coroutines.delay
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * Die laufende Fahrt in groß: Restzeit, Tempo, nächster Halt, alle Halte, Anschlüsse am Ziel. Mit [statusId] ist es ein
 * Check-in bei Träwelling und wird alle 45 Sekunden aufgefrischt, sonst die simulierte Fahrt.
 */
@Composable
fun LiveRideScreen(
    statusId: Long?,
    preview: Boolean,
    onBack: () -> Unit,
    onAuthor: (UserSummary) -> Unit,
    onEdit: (Long) -> Unit,
    onDetails: (Long) -> Unit,
    onDeparture: (TrwlDeparture) -> Unit,
) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        if (statusId == null) {
            val ride by LiveRideState.simulated.collectAsStateWithLifecycle()
            val current = ride
            if (current == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(R.string.en_route_arrived)) }
            else LivePage(current, null, null, onBack, onAuthor, onEdit, onDetails, onDeparture)
            return@Column
        }
        val viewModel = hiltViewModel<RideDetailViewModel, RideDetailViewModel.Factory>(key = "ride-$statusId") { it.create(statusId) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        val owner = LocalLifecycleOwner.current
        LaunchedEffect(viewModel, owner) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.watch() } }
        LaunchedEffect(state.deleted) { if (state.deleted) onBack() }
        val openEnd by LiveRideState.openEnd.collectAsStateWithLifecycle()
        val ride = remember(state.status, state.stopovers, openEnd) {
            state.status?.liveRide(state.stopovers)?.let { if (statusId == openEnd) it.copy(autopilot = true, openEnd = true) else it }
        }
        if (preview) {
            // Mitten in die Fahrt springen: 40 % der Strecke sind geschafft.
            LaunchedEffect(ride != null) { ride?.let { LiveRideState.shift = it.origin.time + (it.destination.time - it.origin.time) * 0.4 - Clock.System.now() } }
            DisposableEffect(Unit) { onDispose { LiveRideState.shift = Duration.ZERO } }
        }
        when {
            ride != null -> LivePage(ride, state, viewModel, onBack, onAuthor, onEdit, onDetails, onDeparture)
            state.failed -> { Box(Modifier.padding(12.dp)) { CornerButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onClick = onBack) }; RetryCard(viewModel::load) }
            else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        }
    }
}

@Composable
private fun LivePage(
    ride: LiveRide,
    state: RideDetailState?,
    viewModel: RideDetailViewModel?,
    onBack: () -> Unit,
    onAuthor: (UserSummary) -> Unit,
    onEdit: (Long) -> Unit,
    onDetails: (Long) -> Unit,
    onDeparture: (TrwlDeparture) -> Unit,
) {
    var now by remember { mutableStateOf(LiveRideState.clock(Clock.System.now())) }
    LaunchedEffect(Unit) { while (true) { now = LiveRideState.clock(Clock.System.now()); delay(1_000) } }
    val line = railColor(ride.line, ride.category, ride.operator, ride.color)
    val stagger = rememberStagger()
    val next = ride.nextIndex(now)
    val side = Modifier.padding(horizontal = 16.dp)
    var showPassed by rememberSaveable { mutableStateOf(false) }
    val status = state?.status
    val context = LocalContext.current

    // Die Halte für die Bühne: mit Lage aus dem Fahrtverlauf, bei der simulierten Fahrt ohne.
    val all = state?.stopovers.orEmpty()
    val from = status?.let { t -> all.indexOfFirst { it.station.id == t.checkin.origin.station.id } } ?: -1
    val to = status?.let { t -> all.indexOfLast { it.station.id == t.checkin.destination.station.id } } ?: -1
    val stage = remember(ride.stops, all) {
        ride.stops.mapIndexed { i, s ->
            val place = when { status == null -> null; i == 0 -> status.checkin.origin; i == ride.stops.lastIndex -> status.checkin.destination; else -> all.firstOrNull { it.station.name == s.name } }
            StageStop(s.name, place?.stageStop(false)?.at, s.time, s.delayMinutes, s.platform, s.moved)
        }
    }
    val before = remember(all) { if (from >= 0) all.take(from + 1).mapNotNull { it.stageStop(false).at } else emptyList() }
    val after = remember(all) { if (to >= 0) all.drop(to).mapNotNull { it.stageStop(false).at } else emptyList() }
    val position = if (now < ride.origin.time) 0f else if (ride.arrived(now)) ride.stops.lastIndex.toFloat() else {
        val i = next.coerceIn(1, ride.stops.lastIndex)
        val a = ride.stops[i - 1].time
        val b = ride.stops[i].time
        i - 1 + ((now - a).inWholeMilliseconds.toFloat() / (b - a).inWholeMilliseconds.coerceAtLeast(1)).coerceIn(0f, 1f)
    }
    val listState = rememberLazyListState()
    FilmHeader(ride.line.ifBlank { "?" }, line, if (ride.openEnd) stringResource(R.string.live_towards, ride.destination.name) else ride.destination.name, ride.operator, onBack)
    LazyColumn(Modifier.fillMaxSize().fadeTop(), state = listState, contentPadding = PaddingValues(bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "hero") { Hero(ride, now, line, Modifier.padding(horizontal = 20.dp)) }
        item(key = "stage") { RouteStage(state?.route, stage, before, after, line, position, follow = true, height = 300.dp, face = LocalMyAvatar.current) }
        item(key = "now") {
            Row(side.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SpeedCard(!ride.arrived(now), line, Modifier.weight(1f).fillMaxHeight())
                NextStopCard(ride.stops.getOrNull(next), ride.destination, now, Modifier.weight(1f).fillMaxHeight())
            }
        }
        item(key = "stops") {
            Panel(stringResource(R.string.ride_stops), side) { Column(Modifier.padding(horizontal = 16.dp)) {
                // Gefahrenes eingeklappt, ab zwei Halten; der letzte gefahrene bleibt stehen, von dort kommt der Zug.
                val hidden = if (showPassed) 0 else (next - 1).coerceAtLeast(0).takeIf { it >= 2 } ?: 0
                val faded = line.copy(alpha = 0.35f)
                if (next - 1 >= 2) Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { showPassed = !showPassed }.height(44.dp)
                        .lineStop(stagger, "passed", 0, null, line, big = false).padding(start = LINE_GUTTER),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (showPassed) stringResource(R.string.live_hide_passed) else pluralStringResource(R.plurals.live_passed, next - 1, next - 1),
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                    )
                }
                ride.stops.forEachIndexed { i, stop ->
                    if (i < hidden) return@forEachIndexed
                    val above = when { i == 0 && next - 1 < 2 -> null; i <= next -> line; else -> faded }
                    val below = when { i == ride.stops.lastIndex -> null; i < next -> line; else -> faded }
                    StopLine(stop, passed = i < next, isNext = i == next, Modifier.lineStop(stagger, i, i - hidden + 1, above, below, big = i == 0 || i == next || i == ride.stops.lastIndex, fill = line.takeIf { i == next }))
                }
            } }
        }
        state?.connections?.let { list ->
            item(key = "connections") {
                Panel(stringResource(R.string.live_connections, ride.destination.name), side) { Column(Modifier.padding(horizontal = 12.dp)) {
                    if (list.isEmpty()) Text(stringResource(R.string.live_no_connections), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    list.forEach { d ->
                        DepartureRow(d, status!!.checkin.destination.station.id, now) { onDeparture(d) }
                        parseTime(d.`when` ?: d.plannedWhen)?.let { time ->
                            val left = (time - ride.destination.time).inWholeMinutes.toInt()
                            Text(
                                stringResource(R.string.live_transfer, left), style = MaterialTheme.typography.labelMedium,
                                color = if (left < 4) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 96.dp, bottom = 8.dp),
                            )
                        }
                    }
                } }
            }
        }
        if (status != null) {
            if (state.people.coRiders.isNotEmpty()) item(key = "riders") {
                Panel(stringResource(R.string.ride_co_riders_title), side) {
                    state.people.coRiders.forEach { other ->
                        val user = state.users[other.user.username.lowercase()]
                        PersonRow(
                            other.user.toSummary(), "${other.checkin.origin.station.name} → ${other.checkin.destination.station.name}",
                            user?.takeIf { it.username.lowercase() != state.me?.lowercase() }, onAuthor, { viewModel?.toggleFollow(it) },
                        )
                    }
                }
            }
            val facts = rideFacts(status, state.stopovers)
            item(key = "facts") { FactGrid(facts, side) }
            if (facts.departureDelay != null || facts.arrivalDelay != null) item(key = "punctuality") { PunctualityCard(facts, side) }
            item(key = "trip") { TripCard(status, facts, side) }
        }
        item(key = "actions") {
            val late = ride.destination.delayMinutes
            val message = if (ride.openEnd) stringResource(R.string.live_share_open, ride.line, ride.destination.name) else stringResource(R.string.live_share_text, ride.line, ride.destination.name, clockOf(ride.destination.time)) + if (late > 0) " (+$late min)" else ""
            val title = stringResource(R.string.live_share)
            androidx.compose.foundation.layout.FlowRow(side, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StopChip(title, line, {
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message), title))
                }) { Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp)) }
                if (status != null) {
                    if (state.isOwn) StopChip(stringResource(R.string.ride_edit), line, { onEdit(status.id) }) { Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    StopChip(stringResource(R.string.ride_open), line, { onDetails(status.id) }) { Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(18.dp)) }
                }
            }
        }
    }
}

/** Das Wichtigste auf einen Blick: Womit, wohin, wie lange noch. */
@Composable
private fun Hero(ride: LiveRide, now: Instant, line: Color, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val before = now < ride.origin.time
        val target = ride.target(now)
        val minutes = (((if (before) ride.origin.time - now else target.time - now).inWholeSeconds + 59) / 60).coerceAtLeast(0)
        if (ride.arrived(now)) Text(stringResource(R.string.en_route_arrived), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Black)
        else Row(verticalAlignment = Alignment.Bottom) {
            FlapText("$minutes", MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Black, fontSize = 88.sp, lineHeight = 92.sp), color = legibleLine(line))
            Text(
                stringResource(if (before) R.string.live_minutes_departure else if (ride.openEnd) R.string.live_minutes_stop else R.string.live_minutes_left),
                style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 12.dp, bottom = 16.dp).weight(1f),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(if (ride.openEnd) R.string.live_next_at else R.string.live_arrival, if (ride.openEnd) "${target.name}, ${clockOf(target.time)}" else clockOf(target.time)), style = MaterialTheme.typography.titleMedium)
            if (target.delayMinutes > 0) Text(stringResource(R.string.live_late, target.delayMinutes), style = MaterialTheme.typography.titleMedium, color = colors.error)
            Platform(target)
        }
    }
}

/** "Gl. 7", bei einem Wechsel das alte durchgestrichen daneben. */
@Composable
private fun Platform(stop: LiveStop) {
    val platform = stop.platform?.ifBlank { null } ?: return
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        if (stop.moved) Text(stop.plannedPlatform.orEmpty(), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textDecoration = TextDecoration.LineThrough)
        Text(stringResource(R.string.live_platform, platform), style = MaterialTheme.typography.titleSmall, color = if (stop.moved) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Tempo aus dem GPS, solange die Seite offen ist, mit dem höchsten Wert seit dem Öffnen. */
@Composable
private fun SpeedCard(riding: Boolean, line: Color, modifier: Modifier) {
    val context = LocalContext.current
    // Neu gefragt, sobald die Erlaubnis da ist.
    var again by remember { mutableIntStateOf(0) }
    val allowed = remember(again) { io.github.axon05.gleisbuch.app.data.LocationConsent.has(context, io.github.axon05.gleisbuch.app.data.LocationPurpose.Speed) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { again++ }
    val explainThenAsk = rememberLocationNotice(io.github.axon05.gleisbuch.app.data.LocationPurpose.Speed) {
        ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    val speed = rememberSpeed(riding, again)
    var max by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(speed) { if (speed != null && speed > max) max = speed }
    GleisCard(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.live_speed), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!allowed) {
                Text(stringResource(R.string.live_speed_ask), style = MaterialTheme.typography.bodyMedium)
                StopChip(stringResource(R.string.live_speed_allow), MaterialTheme.colorScheme.primary, explainThenAsk) { Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp)) }
            } else {
                Row(verticalAlignment = Alignment.Bottom) {
                    if (speed == null) Text("–", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                    else FlapText("$speed", MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black), turnMs = 320, color = legibleLine(line))
                    Text("km/h", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
                }
                Text(
                    if (speed == null && max == 0) stringResource(R.string.live_speed_wait) else stringResource(R.string.live_speed_max, max),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun NextStopCard(stop: LiveStop?, destination: LiveStop, now: Instant, modifier: Modifier) {
    val shown = stop ?: destination
    GleisCard(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(if (shown === destination) R.string.live_exit_here else R.string.live_next), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(shown.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val left = ((shown.time - now).inWholeSeconds + 59) / 60
            Text(
                if (left > 0) stringResource(R.string.live_in_minutes, left.toInt(), clockOf(shown.time)) else clockOf(shown.time),
                style = MaterialTheme.typography.bodyMedium, color = if (shown.delayMinutes > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            Platform(shown)
        }
    }
}

@Composable
private fun StopLine(stop: LiveStop, passed: Boolean, isNext: Boolean, line: Modifier) {
    val colors = MaterialTheme.colorScheme
    val fade = if (passed) 0.55f else 1f
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).then(line).padding(start = LINE_GUTTER, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                stop.name, style = if (isNext) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                fontWeight = if (isNext) FontWeight.Bold else FontWeight.Medium, color = colors.onSurface.copy(alpha = fade), maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Platform(stop)
        }
        Column(Modifier.padding(start = 10.dp), horizontalAlignment = Alignment.End) {
            Text(clockOf(stop.time), style = MaterialTheme.typography.titleSmall, color = (if (stop.delayMinutes > 0) colors.error else colors.onSurface).copy(alpha = fade))
            if (stop.delayMinutes > 0) Text(clockOf(stop.planned), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant.copy(alpha = fade), textDecoration = TextDecoration.LineThrough)
        }
    }
}
