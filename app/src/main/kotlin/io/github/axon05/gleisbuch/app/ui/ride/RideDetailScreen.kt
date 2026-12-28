package io.github.axon05.gleisbuch.app.ui.ride

import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.currentCoroutineContext
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.MotionDurationScale
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.core.Animatable
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.legibleLine
import io.github.axon05.gleisbuch.app.ui.components.FaceMarker
import io.github.axon05.gleisbuch.app.ui.components.LocalMyAvatar
import androidx.compose.material.icons.filled.Flag
import io.github.axon05.gleisbuch.app.ui.posts.ReportRideDialog
import io.github.axon05.gleisbuch.app.ui.autopilot.CornerButton
import io.github.axon05.gleisbuch.app.ui.posts.SpeechText
import io.github.axon05.gleisbuch.app.ui.posts.mentioned
import io.github.axon05.gleisbuch.app.ui.posts.shownTags
import io.github.axon05.gleisbuch.app.ui.posts.RideTags
import io.github.axon05.gleisbuch.app.ui.components.FlapText
import io.github.axon05.gleisbuch.app.ui.components.morphBounds
import io.github.axon05.gleisbuch.app.ui.checkin.transportIcon
import android.graphics.Color.parseColor
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.ButtonDefaults
import io.github.axon05.gleisbuch.shared.TrwlUser
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.statusBarsPadding
import kotlinx.coroutines.launch
import io.github.axon05.gleisbuch.app.ui.checkin.FilmHeader
import io.github.axon05.gleisbuch.app.ui.components.fadeTop
import io.github.axon05.gleisbuch.app.ui.posts.lineLabel
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import io.github.axon05.gleisbuch.app.data.eventChoice
import io.github.axon05.gleisbuch.app.ui.posts.DeleteRideDialog
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.axon05.gleisbuch.app.R
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.time.Clock
import kotlin.math.roundToInt
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import io.github.axon05.gleisbuch.app.ui.posts.stopPosition
import io.github.axon05.gleisbuch.app.ui.posts.rememberNow
import io.github.axon05.gleisbuch.app.ui.posts.minutesLeft
import io.github.axon05.gleisbuch.app.ui.posts.gliding
import io.github.axon05.gleisbuch.app.ui.posts.fraction
import io.github.axon05.gleisbuch.app.ui.posts.Vehicle
import io.github.axon05.gleisbuch.app.ui.components.rememberStagger
import io.github.axon05.gleisbuch.app.ui.components.railColor
import io.github.axon05.gleisbuch.app.ui.components.lineStop
import io.github.axon05.gleisbuch.app.ui.components.LINE_GUTTER
import io.github.axon05.gleisbuch.app.ui.components.GleisCard
import io.github.axon05.gleisbuch.app.ui.components.SectionTitle
import io.github.axon05.gleisbuch.app.ui.formatDateTime
import io.github.axon05.gleisbuch.app.ui.posts.Avatar
import io.github.axon05.gleisbuch.app.ui.posts.LineBadge
import io.github.axon05.gleisbuch.app.ui.posts.clockOf
import io.github.axon05.gleisbuch.app.ui.posts.parseTime
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.TrwlStopover
import io.github.axon05.gleisbuch.shared.UserSummary
import io.github.axon05.gleisbuch.shared.toSummary


/**
 * Ein Check-in, ganz in der App: Strecke auf der Karte, alle Halte der Fahrt mit echten Zeiten, Text und Likes.
 * Der eigene Abschnitt ist hervorgehoben, der Rest der Fahrt blass: Man sieht, wo der Zug herkam und wohin er
 * noch wollte.
 */
@Composable
fun RideDetailScreen(
    id: Long,
    edit: Boolean = false,
    onBack: () -> Unit,
    onAuthor: (UserSummary) -> Unit,
) {
    // Die Seite bringt ihr eigenes Netz mit.
    io.github.axon05.gleisbuch.app.ui.theme.QuietBackdrop()
    val viewModel = hiltViewModel<RideDetailViewModel, RideDetailViewModel.Factory>(key = "ride-$id") { it.create(id) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(edit) }
    var deleting by remember { mutableStateOf(false) }
    LaunchedEffect(state.deleted) { if (state.deleted) onBack() }
    var reporting by remember { mutableStateOf(false) }
    if (reporting) ReportRideDialog(id) { reporting = false }
    if (deleting) DeleteRideDialog(delete = viewModel::delete, onDismiss = { deleting = false })
    val own = state.status?.takeIf { state.isOwn }
    if (editing && own != null) {
        LaunchedEffect(Unit) { viewModel.prepareEdit() }
        RideEditSheet(own, state, onSave = { draft -> viewModel.save(draft) { editing = false } }, onDismiss = { editing = false })
    }
    val status = state.status
    val ride = status?.checkin
    val color = ride?.let { railColor(it.lineName, it.category, it.operator?.name, it.routeColor, it.routeTextColor) } ?: MaterialTheme.colorScheme.primary
    // Die Seite ist die aufgewachsene Karte aus dem Feed.
    Column(Modifier.morphBounds("ride-$id").fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        FilmHeader(
            line = ride?.let { lineLabel(it.lineName).ifBlank { "?" } } ?: "…", color = color,
            title = ride?.let { it.operator?.name ?: it.destination.station.name }.orEmpty(),
            detail = status?.let { listOfNotNull(it.checkin.journeyNumber?.let { n -> "Nr. $n" }, parseTime(it.checkin.origin.departurePlanned ?: it.createdAt)?.formatDateTime()).joinToString(" · ") }, onBack = onBack,
        ) {
            if (own == null && status != null && state.me != null) CornerButton(Icons.Filled.Flag, stringResource(R.string.ride_report)) { reporting = true }
            if (own != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CornerButton(Icons.Filled.Edit, stringResource(R.string.ride_edit)) { editing = true }
                CornerButton(Icons.Filled.Delete, stringResource(R.string.ride_delete)) { deleting = true }
            }
        }
        when {
            state.failed -> Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.sightings_error), style = MaterialTheme.typography.titleLarge)
                OutlinedButton(onClick = viewModel::load, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.retry)) }
            }
            status == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            else -> RideContent(status, state, color, onAuthor, viewModel::toggleLike, viewModel::toggleFollow)
        }
    }
}

@Composable
private fun RideContent(
    status: TrwlStatus,
    state: RideDetailState,
    color: Color,
    onAuthor: (UserSummary) -> Unit,
    onLike: () -> Unit,
    onFollow: (TrwlUser) -> Unit,
) {
    val ride = status.checkin
    val author = status.user.toSummary()
    // Welche Halte gehören zum eigenen Abschnitt? Per Halt-id, sonst per Bahnhof.
    val stops = state.stopovers
    val from = stops.indexOfFirst { it.id != null && it.id == ride.origin.id }
        .takeIf { it >= 0 } ?: stops.indexOfFirst { it.station.id == ride.origin.station.id }
    val to = stops.indexOfLast { it.id != null && it.id == ride.destination.id }
        .takeIf { it >= 0 } ?: stops.indexOfLast { it.station.id == ride.destination.station.id }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // Beim ersten Öffnen füllt die Strecke das Bild, die Kamera fliegt sie ab, dann rücken die Blöcke nach. Ein Tipp überspringt.
    val full = remember { Animatable(if (status.id in FILMED) 0f else 1f) }
    var skip by remember { mutableStateOf(false) }
    var landed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (full.value == 0f) return@LaunchedEffect
        FILMED += status.id
        if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) { full.snapTo(0f); return@LaunchedEffect }
        // Kommt die Strecke nicht, wartet niemand auf sie.
        withTimeoutOrNull(5_000) { snapshotFlow { landed || skip }.first { it } }
        full.animateTo(0f, tween(if (skip) 520 else 950, easing = NavMorphEasing))
    }
    val filming by remember { derivedStateOf { full.value > 0f } }
    val mine = LocalMyAvatar.current.takeIf { state.isOwn }
    var focus by remember { mutableStateOf<Int?>(null) }
    val inside = from >= 0 && to > from
    val stage = remember(status.checkin, stops) {
        if (inside) stops.subList(from, to + 1).mapIndexed { i, s -> s.stageStop(departure = i == 0) } else listOf(ride.origin.stageStop(true), ride.destination.stageStop(false))
    }
    fun places(list: List<TrwlStopover>) = list.mapNotNull { s -> s.stageStop(false).at }
    val before = remember(stops) { if (inside) places(stops.subList(0, from + 1)) else emptyList() }
    val after = remember(stops) { if (inside) places(stops.subList(to, stops.size)) else emptyList() }

    BoxWithConstraints(
        Modifier.fillMaxSize().pointerInput(filming) {
            if (filming) awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); skip = true; e.changes.forEach { it.consume() } } }
        },
    ) {
    val tall = (maxHeight - 150.dp).coerceAtLeast(340.dp)
    LazyColumn(
        modifier = Modifier.fillMaxSize().fadeTop(),
        state = listState,
        contentPadding = PaddingValues(top = 4.dp, bottom = 60.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "stage") {
            val now = rememberNow(running = status.minutesLeft(Clock.System.now()) > 0)
            // Ohne Fahrtverlauf zählt die Zeit zwischen Ein- und Ausstieg.
            val position = status.fraction(now)?.let { f -> if (inside) stopPosition(stops, now)?.let { (it - from).coerceIn(0f, (to - from).toFloat()) } else f }
            RouteStage(state.route, stage, before, after, color, position, height = lerp(340.dp, tall, full.value), focus = focus, onFocused = { focus = null }, face = mine, skip = skip, onLanded = { landed = true }) {
                // Der Titel der Szene, solange die Strecke das Bild füllt.
                if (filming) Column(Modifier.padding(start = 20.dp, top = 10.dp).graphicsLayer { alpha = full.value }) {
                    Text(lineLabel(ride.lineName).ifBlank { "?" }, style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Black, color = legibleLine(color), maxLines = 1)
                    Text(
                        "%.0f km · ".format(ride.distance / 1000.0) + stringResource(R.string.ride_minutes_short, ride.duration.toLong()),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        // Wer, was dazu gesagt wurde, und das Herz: ein Block.
        item(key = "author") {
            GleisCard(SIDE.fillMaxWidth()) {
                Column(Modifier.padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { onAuthor(author) }.padding(start = 16.dp, end = 8.dp, top = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(author, size = 44)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(author.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "@${author.handle}", style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        LikeRow(status, onLike)
                    }
                    status.body?.takeIf { it.isNotBlank() }?.let { body ->
                        SpeechText(body, color, Modifier.padding(horizontal = 16.dp), full = true, onMention = { onAuthor(mentioned(it)) })
                    }
                    val tags = remember(status) { status.shownTags() }
                    if (tags.isNotEmpty()) RideTags(tags, color, Modifier.padding(horizontal = 16.dp))
                }
            }
        }
        // Alle Halte ohne Abstand, sonst hätte die Linie Lücken. Wie eine Strecke mit Langsamfahrstellen.
        item(key = "stops") {
            Panel(stringResource(R.string.ride_stops)) {
            val now = rememberNow(running = status.minutesLeft(Clock.System.now()) > 0)
            val next = if (status.fraction(now) == null) null else stopPosition(stops, now)?.let { stops.getOrNull(it.toInt() + 1) }
            if (next != null) {
                val time = parseTime(next.arrivalReal ?: next.arrivalPlanned)
                Text(
                    stringResource(R.string.ride_next_stop, next.station.name, time?.let(::clockOf).orEmpty(), status.minutesLeft(now)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
                )
            }
                    // Der eigene Abschnitt in der Farbe der Linie, der Rest der Fahrt blass.
            val rail = railColor(ride.lineName, ride.category, ride.operator?.name, ride.routeColor, ride.routeTextColor)
            val faded = MaterialTheme.colorScheme.outlineVariant
            val drawn = rememberStagger(status.id, stops.isEmpty())
            // Unterwegs: Das Fahrzeug steht oder fährt zwischen den Halten, was noch kommt, ist blasser.
            val position = if (from >= 0 && to >= 0 && status.fraction(now) != null) stopPosition(stops, now) else null
            Box {
            Column {
                if (stops.isEmpty()) {
                    // Ohne Fahrtverlauf wenigstens Start und Ziel.
                    StopRow(ride.origin, departure = true, inRide = true, line = Modifier.lineStop(drawn, 0, 0, null, rail))
                    StopRow(ride.destination, departure = false, inRide = true, line = Modifier.lineStop(drawn, 1, 3, rail, null))
                } else {
                    stops.forEachIndexed { i, stop ->
                        val inRide = from >= 0 && to >= 0 && i in from..to
                        fun piece(gap: Int) = if (position != null && gap >= position) rail.copy(alpha = 0.35f) else rail
                        val line = Modifier.lineStop(
                            drawn, i, i,
                            above = if (i == 0) null else if (inRide && i > from) piece(i - 1) else faded,
                            below = if (i == stops.lastIndex) null else if (inRide && i < to) piece(i) else faded,
                            big = i == from || i == to,
                        )
                        StopRow(stop, departure = i != to, inRide = inRide, line = line, onClick = if (!inRide) null else ({
                            focus = i - from
                            scope.launch { listState.animateScrollToItem(0) }
                        }))
                    }
                }
            }
            if (position != null) {
                val at = gliding(position)
                // Kurz vor oder in einem Halt rückt der Zug nach links, sonst verdeckt er ihn.
                val beside = (1f - kotlin.math.abs(at - at.roundToInt()) / 0.3f).coerceIn(0f, 1f)
                if (mine != null) FaceMarker(mine, rail, (30 - 6 * beside).dp, Modifier.offset { IntOffset((12.dp - 12.dp * beside).roundToPx(), ((at + 0.5f) * 56.dp.toPx() - 15.dp.toPx()).roundToInt()) })
                else Vehicle(ride.category, rail, Modifier.offset { IntOffset((14.dp - 13.dp * beside).roundToPx(), ((at + 0.5f) * 56.dp.toPx() - 13.dp.toPx()).roundToInt()) }, size = (26 - 6 * beside).dp)
            }
            }
            }
        }
        val facts = rideFacts(status, stops)
        item(key = "facts") { FactGrid(facts, SIDE) }
        if (facts.departureDelay != null || facts.arrivalDelay != null) {
            item(key = "punctuality") { PunctualityCard(facts, SIDE) }
        }
        item(key = "trip") { TripCard(status, facts, SIDE) }
        if (state.people.likers.isNotEmpty()) {
            item(key = "likers") {
                Panel(pluralStringResource(R.plurals.ride_liked_by, state.people.likers.size, state.people.likers.size)) {
                    state.people.likers.forEach { liker ->
                        val user = state.users[liker.username.lowercase()] ?: liker
                        PersonRow(user.toSummary(), null, user.takeIf { it.username.lowercase() != state.me?.lowercase() }, onAuthor, onFollow)
                    }
                }
            }
        }
        if (state.people.coRiders.isNotEmpty()) {
            item(key = "co") {
                Panel(stringResource(R.string.ride_co_riders_title)) {
                    state.people.coRiders.forEach { other ->
                        val user = state.users[other.user.username.lowercase()]
                        PersonRow(
                            other.user.toSummary(),
                            "${other.checkin.origin.station.name} → ${other.checkin.destination.station.name}",
                            user?.takeIf { it.username.lowercase() != state.me?.lowercase() },
                            onAuthor,
                            onFollow,
                        )
                    }
                }
            }
        }
    }
    }
}

/** Abstand jedes Abschnitts zum Rand: überall derselbe. */
/** Fahrten, deren Film schon lief: Beim zweiten Öffnen steht die Seite sofort. */
private val FILMED = HashSet<Long>()

internal val SIDE = Modifier.padding(horizontal = 16.dp)

/** Ein Abschnitt der Seite: Überschrift und Inhalt auf einer Fläche. So sieht man, was zusammengehört. */
@Composable
internal fun Panel(title: String, modifier: Modifier = SIDE, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    GleisCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(top = 14.dp, bottom = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp))
            content()
        }
    }
}

/** Ein Mensch mit Bild, Name, optional Zusatzzeile und Folgen-Knopf (ohne [user] kein Knopf). */
@Composable
internal fun PersonRow(summary: UserSummary, detail: String?, user: TrwlUser?, onAuthor: (UserSummary) -> Unit, onFollow: (TrwlUser) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { onAuthor(summary) }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(summary, size = 40)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(summary.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                detail ?: "@${summary.handle}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (user != null) {
            val active = user.following || user.followPending
            val label = stringResource(
                when {
                    user.following -> R.string.following_button
                    user.followPending -> R.string.requested_button
                    else -> R.string.follow_button
                },
            )
            if (active) {
                OutlinedButton(onClick = { onFollow(user) }, shapes = ButtonDefaults.shapes()) { Text(label) }
            } else {
                Button(onClick = { onFollow(user) }, shapes = ButtonDefaults.shapes()) { Text(label) }
            }
        }
    }
}

/** Ein Herz zum Antippen, daneben die Zahl. Liken geht nur, wo Träwelling es erlaubt. */
@Composable
internal fun LikeRow(status: TrwlStatus, onLike: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onLike, enabled = status.isLikable) {
            Icon(
                if (status.liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = stringResource(if (status.liked) R.string.unlike else R.string.like),
                tint = if (status.liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            if (status.likes > 0) status.likes.toString() else "",
            style = MaterialTheme.typography.titleSmall,
        )
    }
}

/** Zwei Spalten Kacheln mit allem, was sich ausrechnen lässt. Fehlende Werte fallen weg, statt "0" zu zeigen. */
@Composable
internal fun FactGrid(facts: RideFacts, modifier: Modifier = Modifier) {
    val tiles = buildList {
        add(Tile("%.1f".format(facts.distanceKm), stringResource(R.string.ride_km), null))
        (facts.realMinutes ?: facts.plannedMinutes)?.let { m ->
            val note = if (facts.realMinutes != null && facts.plannedMinutes != null && facts.realMinutes != facts.plannedMinutes) {
                stringResource(R.string.ride_planned_minutes, facts.plannedMinutes)
            } else null
            add(Tile(durationText(m), stringResource(R.string.ride_travel_time), note))
        }
        facts.averageKmh?.let { add(Tile(it.toString(), stringResource(R.string.ride_kmh), stringResource(R.string.ride_average))) }
        add(Tile(facts.points.toString(), pluralStringResource(R.plurals.finale_points, facts.points), facts.pointsPerKm?.let { stringResource(R.string.ride_points_per_km, it) }))
        facts.stopsBetween?.let { n ->
            add(Tile(n.toString(), stringResource(R.string.ride_stops_between),
                if (facts.cancelledStops > 0) stringResource(R.string.ride_cancelled_count, facts.cancelledStops) else null))
        }
        facts.dwellMinutes?.takeIf { it > 0 }?.let { add(Tile(durationText(it), stringResource(R.string.ride_dwell), null)) }
    }
    Panel(stringResource(R.string.ride_numbers), modifier) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            tiles.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    row.forEach { FactTile(it, Modifier.weight(1f)) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

private data class Tile(val value: String, val label: String, val note: String?)

@Composable
private fun FactTile(tile: Tile, modifier: Modifier = Modifier) {
    Column(modifier) {
        FlapText(tile.value, MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
        Text(tile.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        tile.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** "1 h 12 min" oder "45 min". */
@Composable
private fun durationText(minutes: Long): String =
    if (minutes >= 60) stringResource(R.string.ride_hours_minutes, minutes / 60, minutes % 60) else stringResource(R.string.ride_minutes_short, minutes)

/** Verspätung bei Ab- und Ankunft, dazwischen ein Pfeil, darunter das Fazit: aufgeholt, verloren oder gehalten. */
@Composable
internal fun PunctualityCard(facts: RideFacts, modifier: Modifier = Modifier) {
    Panel(stringResource(R.string.ride_punctuality), modifier) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DelayFigure(facts.departureDelay, stringResource(R.string.ride_departure), Modifier.weight(1f))
                Text("→", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                DelayFigure(facts.arrivalDelay, stringResource(R.string.ride_arrival), Modifier.weight(1f))
            }
            val dep = facts.departureDelay
            val arr = facts.arrivalDelay
            val r = facts.recoveredMinutes
            val lines = listOfNotNull(
                when {
                    r == null -> null
                    (dep ?: 0) <= 0 && (arr ?: 0) <= 0 -> stringResource(R.string.ride_on_time_arrival)
                    r > 0 -> stringResource(R.string.ride_recovered, r)
                    r < 0 -> stringResource(R.string.ride_lost, -r)
                    else -> stringResource(R.string.ride_kept)
                },
                facts.maxDelay?.takeIf { it > maxOf(dep ?: 0, arr ?: 0) }?.let { stringResource(R.string.ride_max_delay, it) },
            )
            if (lines.isNotEmpty()) {
                Text(
                    lines.joinToString("\n"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DelayFigure(delay: Long?, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        val color = when {
            delay == null -> MaterialTheme.colorScheme.onSurfaceVariant
            delay >= 6 -> MaterialTheme.colorScheme.error
            delay >= 1 -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.primary
        }
        Text(
            when {
                delay == null -> "–"
                delay <= 0 -> stringResource(R.string.ride_on_time)
                else -> "+$delay"
            },
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = color,
        )
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Die Fahrt als Ganzes: Zuggattung, Anlass, Sichtbarkeit und wie viel vom Zuglauf man selbst mitgefahren ist. */
@Composable
internal fun TripCard(status: TrwlStatus, facts: RideFacts, modifier: Modifier = Modifier) {
    val ride = status.checkin
    Panel(stringResource(R.string.ride_about), modifier) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ride.category?.let { InfoLine(stringResource(R.string.ride_category), categoryLabel(it)) }
            ride.operator?.name?.let { InfoLine(stringResource(R.string.ride_operator), it) }
            ride.journeyNumber?.let { InfoLine(stringResource(R.string.ride_number), it.toString()) }
            InfoLine(stringResource(R.string.ride_reason), stringResource(
                when (status.business) { 1 -> R.string.ride_business; 2 -> R.string.ride_commute; else -> R.string.ride_private },
            ))
            status.eventChoice()?.let { InfoLine(stringResource(R.string.event_title), it.name) }
            InfoLine(stringResource(R.string.ride_visibility), stringResource(
                when (status.visibility) {
                    1 -> R.string.ride_vis_unlisted; 2 -> R.string.ride_vis_followers; 3 -> R.string.ride_vis_private
                    4 -> R.string.ride_vis_signed_in; 5 -> R.string.ride_vis_trusted; else -> R.string.ride_vis_public
                },
            ))
            val ridden = facts.stopsRidden
            val total = facts.stopsTotal
            if (ridden != null && total != null && total > 1) {
                Text(
                    stringResource(R.string.ride_share, ridden, total) +
                        (facts.tripMinutes?.let { " · " + stringResource(R.string.ride_trip_total, durationText(it)) } ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 4.dp),
                )
                LinearWavyProgressIndicator(
                    progress = { ridden.toFloat() / total },
                    color = status.checkin.let { railColor(it.lineName, it.category, it.operator?.name, it.routeColor, it.routeTextColor) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun categoryLabel(category: String): String = stringResource(
    when (category) {
        "nationalExpress" -> R.string.ride_cat_national_express
        "national" -> R.string.ride_cat_national
        "regionalExp" -> R.string.ride_cat_regional_express
        "regional" -> R.string.ride_cat_regional
        "suburban" -> R.string.ride_cat_suburban
        "subway" -> R.string.ride_cat_subway
        "tram" -> R.string.ride_cat_tram
        "bus" -> R.string.ride_cat_bus
        "ferry" -> R.string.ride_cat_ferry
        "plane" -> R.string.ride_cat_plane
        "taxi" -> R.string.ride_cat_taxi
        else -> R.string.ride_cat_other
    },
)

/**
 * Ein Halt im Fahrtverlauf, wie auf der Anzeigetafel: links die Linie mit Punkt, dann Name und Gleis, rechts die
 * Zeit. Verspätet: echte Zeit rot, geplante klein darunter.
 */
@Composable
private fun StopRow(stop: TrwlStopover, departure: Boolean, inRide: Boolean, line: Modifier, onClick: (() -> Unit)? = null) {
    val planned = parseTime(if (departure) stop.departurePlanned ?: stop.arrivalPlanned else stop.arrivalPlanned ?: stop.departurePlanned)
    val real = parseTime(if (departure) stop.departureReal ?: stop.arrivalReal else stop.arrivalReal ?: stop.departureReal)
    val late = planned != null && real != null && (real - planned).inWholeMinutes >= 1
    val platform = (if (departure) stop.departurePlatformReal ?: stop.departurePlatformPlanned else stop.arrivalPlatformReal ?: stop.arrivalPlatformPlanned)
        ?: stop.platform
    val alpha = if (inRide) 1f else 0.6f
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).height(56.dp).padding(horizontal = 16.dp).then(line), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(start = LINE_GUTTER)) {
            Text(
                stop.station.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (inRide) FontWeight.SemiBold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (stop.cancelled) TextDecoration.LineThrough else null,
            )
            platform?.let {
                Text(
                    stringResource(R.string.ride_platform, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                (real ?: planned)?.let(::clockOf).orEmpty(),
                style = MaterialTheme.typography.titleSmall,
                color = (if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface).copy(alpha = alpha),
            )
            if (late) {
                Text(clockOf(planned), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
            }
        }
    }
}
