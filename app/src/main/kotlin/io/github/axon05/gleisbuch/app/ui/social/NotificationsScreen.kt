package io.github.axon05.gleisbuch.app.ui.social

import io.github.axon05.gleisbuch.app.ui.components.fadeTop
import kotlin.time.toJavaInstant
import java.time.format.DateTimeFormatter
import java.time.ZoneId
import java.time.LocalDate
import io.github.axon05.gleisbuch.shared.TrwlNotification
import io.github.axon05.gleisbuch.app.ui.components.rememberStagger
import io.github.axon05.gleisbuch.app.ui.components.lineStop
import io.github.axon05.gleisbuch.app.ui.components.LINE_GUTTER
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import io.github.axon05.gleisbuch.app.ui.posts.clockOf
import io.github.axon05.gleisbuch.app.ui.posts.parseTime
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.axon05.gleisbuch.app.ui.autopilot.CornerButton
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.util.lerp
import coil3.compose.AsyncImage
import io.github.axon05.gleisbuch.app.ui.autopilot.Spoken
import io.github.axon05.gleisbuch.app.ui.autopilot.halt
import io.github.axon05.gleisbuch.app.ui.autopilot.inkOn
import io.github.axon05.gleisbuch.app.ui.autopilot.railPalette
import io.github.axon05.gleisbuch.app.ui.components.LocalMyAvatar
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.Stagger
import io.github.axon05.gleisbuch.app.ui.components.railColor
import io.github.axon05.gleisbuch.app.ui.components.softEdges
import io.github.axon05.gleisbuch.app.ui.posts.LineBadge
import kotlin.math.cos
import kotlin.math.sin
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.ui.components.SectionTitle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import io.github.axon05.gleisbuch.app.ui.components.DashedCard
import io.github.axon05.gleisbuch.app.ui.components.Skeleton
import io.github.axon05.gleisbuch.app.ui.posts.Avatar
import io.github.axon05.gleisbuch.app.ui.relativeToNow
import io.github.axon05.gleisbuch.shared.UserSummary

/**
 * Besuch an deiner Linie. Oben kommen alle, die neu sind, auf den Linien des Plans zu deinem Bild. Darunter ist jede Fahrt
 * eine Strecke, und wer sie mochte oder mitfährt, fährt als Gesicht darauf herein. Antippen führt zur Fahrt oder zum Menschen.
 */
@Composable
fun NotificationsScreen(
    onBack: () -> Unit,
    onUser: (UserSummary) -> Unit,
    onRide: (Long) -> Unit,
    viewModel: NotificationsViewModel = hiltViewModel(),
) {
    io.github.axon05.gleisbuch.app.ui.theme.QuietBackdrop()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val requests by viewModel.requests.collectAsStateWithLifecycle()
    val links = LocalUriHandler.current
    val stagger = rememberStagger()
    val primary = MaterialTheme.colorScheme.primary
    val list = rememberLazyListState()
    val nearEnd by remember { derivedStateOf { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= list.layoutInfo.totalItemsCount - 4 } }
    LaunchedEffect(nearEnd, state.cursor) { if (nearEnd) viewModel.more() }
    val groups = remember(state.items) { state.items?.let { noteGroups(it, ZoneId.systemDefault()) } }
    fun person(g: Guest) = state.people[g.handle.lowercase()] ?: UserSummary(id = "trwl-${g.handle}", handle = g.handle, displayName = g.name)
    SimpleScaffold(stringResource(R.string.notifications_title), onBack) { padding ->
        LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).fadeTop(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (state.failed) { item { RetryCard(viewModel::load) }; return@LazyColumn }
            val fresh = groups.orEmpty().flatMap { it.guests }.filter { it.fresh }.distinctBy { it.handle.lowercase() }
            item(key = "arrivals") { Arrivals(groups != null, fresh.map(::person)) }
            if (requests.isNotEmpty()) {
                item(key = "requests-title") { DayTitle(stringResource(R.string.follow_requests)) }
                items(requests, key = { "request-${it.id}" }) { user ->
                    // Lange Namen und große Schrift brauchen die ganze Breite: Dann stehen die Knöpfe darunter.
                    val stacked = user.displayName.length > 18 || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f
                    val answers: @Composable () -> Unit = {
                        Button(onClick = { viewModel.answer(user, true) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.request_accept)) }
                        IconButton(onClick = { viewModel.answer(user, false) }) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.request_decline)) }
                    }
                    Column(
                        Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(26.dp)).background(primary.copy(alpha = 0.10f)).border(1.dp, primary.copy(alpha = 0.4f), RoundedCornerShape(26.dp))
                            .clickable(role = Role.Button) { onUser(user) }.padding(14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Avatar(user, size = 48)
                            Column(Modifier.weight(1f)) {
                                Text(user.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("@${user.handle}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (!stacked) answers()
                        }
                        if (stacked) Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { answers() }
                    }
                }
            }
            when {
                groups == null -> items(4, key = { "wait-$it" }) { Skeleton(Modifier.padding(bottom = 14.dp).fillMaxWidth().height(132.dp), shape = RoundedCornerShape(26.dp)) }
                groups.isEmpty() -> item { DashedCard(stringResource(R.string.notifications_empty_title), stringResource(R.string.notifications_empty_text), Modifier.padding(vertical = 16.dp)) }
                else -> {
                    val today = LocalDate.now()
                    groups.groupBy { it.day }.forEach { (day, own) ->
                        item(key = "day-$day") { DayTitle(dayLabel(day, today)) }
                        items(own, key = { it.key }) { g ->
                            Visit(g, stagger, ::person, onUser) {
                                val ride = g.status
                                when {
                                    ride != null -> onRide(ride)
                                    g.guests.isNotEmpty() -> onUser(person(g.guests.first()))
                                    g.note.link?.startsWith("https://") == true -> runCatching { links.openUri(g.note.link!!) }
                                }
                            }
                        }
                    }
                    if (state.loadingMore) item(key = "more") { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator() } }
                }
            }
        }
    }
}

@Composable
private fun DayTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 18.dp, bottom = 10.dp))
}

@Composable
private fun dayLabel(day: LocalDate, today: LocalDate): String = when (day) {
    today -> stringResource(R.string.day_today)
    today.minusDays(1) -> stringResource(R.string.day_yesterday)
    else -> DateTimeFormatter.ofPattern(if (day.year == today.year) "EEEE, d. MMMM" else "d. MMMM yyyy", LocalLocale.current.platformLocale).format(day)
}

/** "Mira", "Mira und Tarek", "Mira, Tarek und 3 weitere". */
@Composable
private fun names(all: List<String>): String = when (all.size) {
    0 -> ""
    1 -> all[0]
    2 -> stringResource(R.string.notes_and, all[0], all[1])
    3 -> stringResource(R.string.notes_and, "${all[0]}, ${all[1]}", all[2])
    else -> stringResource(R.string.notes_more, "${all[0]}, ${all[1]}", all.size - 2)
}

/** Woher die Neuen kommen: Richtung in Grad rund um dein Bild. */
private val FROM = listOf(-150f, -30f, 150f, 30f, 180f, 0f)

/** Dein Bild als Umsteigepunkt. Wer neu ist, fährt von außen heran und bleibt daneben stehen. */
@Composable
private fun Arrivals(ready: Boolean, people: List<UserSummary>) {
    val rail = railPalette()
    val ground = MaterialTheme.colorScheme.background
    val shown = people.take(FROM.size)
    val come = remember(shown.size) { Animatable(0f) }
    LaunchedEffect(shown.size) { if (shown.isNotEmpty()) come.animateTo(1f, tween(1_500, delayMillis = 250, easing = LinearEasing)) }
    val me = LocalMyAvatar.current
    val high = if (ready && people.isEmpty()) 130.dp else 210.dp
    Column(Modifier.fillMaxWidth().animateContentSize(tween(420, easing = NavMorphEasing)), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(high), contentAlignment = Alignment.Center) {
            val wide = maxWidth
            fun way(i: Int) = NavMorphEasing.transform(((come.value * (1f + 0.12f * shown.size)) - 0.12f * i).coerceIn(0f, 1f))
            Canvas(Modifier.fillMaxSize()) {
                val hub = center
                softEdges(28.dp.toPx()) {
                    FROM.forEachIndexed { i, angle ->
                        val a = Math.toRadians(angle.toDouble())
                        val end = hub + Offset(cos(a).toFloat(), sin(a).toFloat()) * size.width
                        val on = i < shown.size
                        drawLine(rail[i % rail.size].copy(alpha = if (on) 1f else 0.28f), hub, end, (if (on) 8.dp else 6.dp).toPx(), StrokeCap.Round)
                    }
                }
                drawCircle(ground, 50.dp.toPx(), hub)
            }
            shown.forEachIndexed { i, user ->
                val a = Math.toRadians(FROM[i].toDouble())
                Box(Modifier.graphicsLayer {
                    val far = lerp(wide.toPx() * 0.75f, (if (i < 4) 112.dp else 128.dp).toPx(), way(i))
                    translationX = cos(a).toFloat() * far; translationY = sin(a).toFloat() * far
                }.clip(CircleShape).background(rail[i % rail.size]).padding(3.dp).clip(CircleShape).background(Color.White).padding(2.dp)) { Avatar(user, size = 44) }
            }
            Box(Modifier.clip(CircleShape).background(Color.White).padding(4.dp), contentAlignment = Alignment.Center) {
                if (me != null) AsyncImage(me, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(80.dp).clip(CircleShape)) else Box(Modifier.size(26.dp))
            }
        }
        if (ready) {
            val text = if (people.isEmpty()) stringResource(R.string.notes_none) else stringResource(if (people.size == 1) R.string.notes_new_one else R.string.notes_new_many, names(people.map { it.displayName }))
            Spoken(text, Modifier.fillMaxWidth().padding(horizontal = 12.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        } else Spacer(Modifier.height(28.dp))
    }
}

private fun sentence(type: String, many: Boolean): Int = when (type) {
    "UserJoinedConnection" -> if (many) R.string.notes_joined_many else R.string.notes_joined_one
    "UserMentioned" -> if (many) R.string.notes_mentioned_many else R.string.notes_mentioned_one
    "YouHaveBeenCheckedIn" -> if (many) R.string.notes_checkedin_many else R.string.notes_checkedin_one
    "UserFollowed" -> if (many) R.string.notes_followed_many else R.string.notes_followed_one
    "FollowRequestApproved" -> if (many) R.string.notes_approved_many else R.string.notes_approved_one
    "FollowRequestIssued" -> if (many) R.string.notes_requested_many else R.string.notes_requested_one
    else -> if (many) R.string.notes_liked_many else R.string.notes_liked_one
}

/** Eine Strecke mit ihrem Besuch. Neues liegt auf einer Fläche in Linienfarbe, Gelesenes steht frei. */
@Composable
private fun Visit(g: NoteGroup, stagger: Stagger, person: (Guest) -> UserSummary, onUser: (UserSummary) -> Unit, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val name = g.note.line.takeIf { g.status != null }
    val line = if (name != null) railColor(name, null, null, null) else colors.primary
    val shape = RoundedCornerShape(26.dp)
    Column(
        Modifier.padding(bottom = 14.dp).fillMaxWidth().clip(shape).background(colors.background).then(if (g.fresh) Modifier.background(line.copy(alpha = 0.10f)).border(1.dp, line.copy(alpha = 0.45f), shape) else Modifier.border(1.dp, colors.outlineVariant, shape))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
            // Unbekanntes sagt Träwelling selbst, schon in der Sprache des Kontos.
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val reasons = g.reasons
                if (reasons.isEmpty()) Text(g.note.lead.orEmpty(), style = MaterialTheme.typography.titleMedium, fontWeight = if (g.fresh) FontWeight.Bold else FontWeight.Medium)
                reasons.forEachIndexed { i, (type, who) ->
                    val text = stringResource(sentence(type, who.size > 1), names(who.map { person(it).displayName }))
                    if (i == 0) Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = if (g.fresh) FontWeight.Bold else FontWeight.Medium)
                    else Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
            Text(clockOf(g.latest), Modifier.padding(top = 3.dp), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        }
        if (g.guests.isNotEmpty()) GuestTrack(g, line, stagger, person, onUser)
        val from = g.note.origin
        val to = g.note.destination
        if (g.guests.isNotEmpty() && name != null && g.status != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(from.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            LineBadge(name, null, null)
            Text(to.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End)
        } else if (g.guests.isEmpty()) g.note.notice?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis) }
    }
}

/** So viele Gesichter passen auf eine Strecke; der Rest steht als Zahl daneben. */
private const val SEATS = 5

/** Die Strecke: Erst wächst die Linie, dann fahren die Gesichter der Reihe nach an ihren Platz. */
@Composable
private fun GuestTrack(g: NoteGroup, line: Color, stagger: Stagger, person: (Guest) -> UserSummary, onUser: (UserSummary) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val play = remember(g.key) { stagger.seen.add("track-${g.key}") }
    val drive = remember(g.key) { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(g.key) { if (drive.value < 1f) drive.animateTo(1f, tween(1_300, delayMillis = 200, easing = LinearEasing)) }
    val seats = g.guests.take(SEATS)
    BoxWithConstraints(Modifier.fillMaxWidth().height(58.dp), contentAlignment = Alignment.CenterStart) {
        val w = maxWidth
        val ground = if (g.fresh) line.copy(alpha = 0.10f).compositeOver(colors.background) else colors.background
        Canvas(Modifier.fillMaxSize()) {
            val y = size.height / 2
            val a = Offset(9.dp.toPx(), y)
            val b = Offset(size.width - 9.dp.toPx(), y)
            val p = NavMorphEasing.transform((drive.value * 2.2f).coerceAtMost(1f))
            drawLine(line, a, Offset(lerp(a.x, b.x, p), y), 7.dp.toPx(), StrokeCap.Round)
            halt(a, 7.dp.toPx(), ground)
            if (p >= 1f) halt(b, 7.dp.toPx(), ground)
        }
        seats.forEachIndexed { i, guest ->
            // Wer zuerst kommt, fährt am weitesten durch.
            val seat = if (seats.size == 1) 0.5f else lerp(0.2f, 0.8f, 1f - i / (seats.size - 1f))
            Box(Modifier.graphicsLayer {
                val p = ((drive.value - 0.2f - 0.09f * i) / 0.44f).coerceIn(0f, 1f)
                translationX = lerp(0f, w.toPx() * seat, NavMorphEasing.transform(p)) - size.width / 2
                alpha = (p * 4f).coerceAtMost(1f)
            }) {
                Box(Modifier.clip(CircleShape).clickable(role = Role.Button) { onUser(person(guest)) }.background(if (guest.fresh) line else colors.surfaceContainerHighest).padding(3.dp).clip(CircleShape).background(Color.White).padding(2.dp)) { Avatar(person(guest), size = 42) }
                val icon = when (guest.type) {
                    "StatusLiked" -> Icons.Filled.Favorite
                    "UserJoinedConnection", "YouHaveBeenCheckedIn" -> Icons.Filled.Train
                    "UserMentioned" -> Icons.Filled.AlternateEmail
                    else -> Icons.Filled.Person
                }
                Icon(icon, contentDescription = null, tint = inkOn(line), modifier = Modifier.align(Alignment.BottomEnd).size(20.dp).clip(CircleShape).background(line).border(1.5.dp, ground, CircleShape).padding(4.dp))
            }
        }
        if (g.guests.size > SEATS) Text("+${g.guests.size - SEATS}", Modifier.align(Alignment.BottomEnd), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = colors.onSurfaceVariant)
    }
}

/** Kopfzeile mit Zurück-Pfeil und Titel, durchsichtig über dem Hintergrund. */
@Composable
fun SimpleScaffold(title: String, onBack: () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    // Derselbe runde Knopf wie im Autopiloten, auf jeder Unterseite.
                    Box(Modifier.padding(start = 8.dp, end = 8.dp)) {
                        CornerButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onClick = onBack)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
        content = content,
    )
}

@Composable
fun RetryCard(onRetry: () -> Unit) {
    DashedCard(stringResource(R.string.sightings_error), "", Modifier.padding(16.dp))
    OutlinedButton(onClick = onRetry, modifier = Modifier.padding(horizontal = 16.dp)) { Text(stringResource(R.string.retry)) }
}
