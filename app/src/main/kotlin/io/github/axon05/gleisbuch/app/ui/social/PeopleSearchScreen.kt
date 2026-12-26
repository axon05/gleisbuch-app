package io.github.axon05.gleisbuch.app.ui.social

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.ui.autopilot.CornerButton
import io.github.axon05.gleisbuch.app.ui.components.GleisTextField
import io.github.axon05.gleisbuch.app.ui.components.LocalOverlayHost
import io.github.axon05.gleisbuch.app.ui.components.Skeleton
import io.github.axon05.gleisbuch.app.ui.components.railColor
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import io.github.axon05.gleisbuch.app.ui.posts.Avatar
import io.github.axon05.gleisbuch.app.ui.posts.LineBadge
import io.github.axon05.gleisbuch.app.ui.posts.lineLabel
import io.github.axon05.gleisbuch.app.ui.posts.parseTime
import io.github.axon05.gleisbuch.app.ui.relativeToNow
import io.github.axon05.gleisbuch.app.ui.user.arriveAt
import io.github.axon05.gleisbuch.shared.TrwlUser
import io.github.axon05.gleisbuch.shared.UserSummary
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import io.github.axon05.gleisbuch.app.ui.autopilot.StopChip
import io.github.axon05.gleisbuch.app.ui.components.rememberStagger
import io.github.axon05.gleisbuch.app.ui.posts.FEED_X
import io.github.axon05.gleisbuch.app.ui.posts.FeedLead
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Person
import io.github.axon05.gleisbuch.app.ui.autopilot.ChipIcon
import kotlin.time.Clock
import kotlinx.coroutines.delay

/** Platz links für die Linie mit den Gesichtern; Texte, Filter und Feld beginnen dahinter. */
private val GUTTER = 62.dp

/** Ein Abschnitt der Liste. */
private class Part(val key: String, val title: Int, val people: List<Traveller>, val onClear: (() -> Unit)? = null)

/**
 * Reisende finden: eine einzige Liste mit Menschen. Oben, wer gerade fährt, dann deine Leute, dann wen du kennenlernen
 * könntest. Tippen filtert dieselbe Liste an Ort und Stelle. Die Regeln dahinter stehen in People.kt.
 */
@Composable
fun PeopleSearchScreen(onBack: () -> Unit, onUser: (UserSummary) -> Unit, viewModel: PeopleSearchViewModel = hiltViewModel()) {
    // Die Seite bringt ihr eigenes Netz mit.
    io.github.axon05.gleisbuch.app.ui.theme.QuietBackdrop()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val found by viewModel.found.collectAsStateWithLifecycle()
    val known by viewModel.known.collectAsStateWithLifecycle()
    val me by viewModel.me.collectAsStateWithLifecycle()
    val justFollowed by viewModel.justFollowed.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    val focus = LocalFocusManager.current
    val overlay = LocalOverlayHost.current
    val context = LocalContext.current
    var filter by rememberSaveable { mutableStateOf(PeopleFilter.All) }
    var typing by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(Clock.System.now()) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); now = Clock.System.now() } }
    val all = remember(known, me, now) { travellers(known, me, now) }
    val asked = query.trim()
    val list = rememberLazyListState()
    LaunchedEffect(asked, filter) { list.scrollToItem(0) }
    BackHandler(enabled = query.isNotEmpty()) { viewModel.onQueryChange("") }

    fun open(user: UserSummary, line: Color) {
        focus.clearFocus()
        haptics.press()
        if (asked.isNotEmpty()) viewModel.remember(user)
        overlay.arriveAt(user, line) { onUser(user) }
    }

    val parts = if (asked.isEmpty()) {
        val some = all.only(filter)
        if (filter != PeopleFilter.All) listOf(Part("only", filter.label, some))
        else {
            fun Traveller.isNew() = fresh || name in justFollowed && ride == null
            listOf(
                Part("searched", R.string.people_searched, if (typing) all.filter { it.searched } else emptyList(), viewModel::forgetSearched),
                Part("now", R.string.people_now, some.filter { it.ride != null }),
                Part("yours", R.string.people_yours, some.filter { it.ride == null && !it.isNew() }),
                Part("new", R.string.people_new, some.filter { it.ride == null && it.isNew() }),
            )
        }
    } else hits(query, all.only(filter), if (filter == PeopleFilter.All) found.people else emptyList()).let { (near, others) ->
        listOf(Part("near", R.string.people_yours, near), Part("others", R.string.people_elsewhere, others))
    }
    val empty = parts.all { it.people.isEmpty() }

    val stagger = rememberStagger()
    val lead = colors.primary
    val end = parts.lastOrNull { it.people.isNotEmpty() }?.people?.last()?.color() ?: lead
    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 16.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CornerButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onClick = onBack)
            Text(stringResource(R.string.search_people), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        FeedLead(lead, stagger, Modifier.padding(top = 6.dp))
        // Die Liste steht unten auf und wächst nach oben: Wenige Menschen sind so gleich in Daumennähe.
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().topFade { list.canScrollBackward }.drawBehind {
                val shown = list.layoutInfo.visibleItemsInfo.firstOrNull()
                val top = if (shown == null) size.height else if (shown.index == 0) shown.offset.toFloat() else 0f
                if (top > 0f) rail(lead, 0f, top)
            },
            state = list, verticalArrangement = Arrangement.Bottom,
        ) {
            parts.forEachIndexed { i, part ->
                people(part, parts.take(i).lastOrNull { it.people.isNotEmpty() }?.people?.last(), asked, filter, viewModel::toggleFollow, now, ::open)
            }
            if (asked.isEmpty() && known.loading && empty) items(5) { Ghost() }
            if (asked.isEmpty() && !known.loading && empty && !known.offline) item(key = "none") { Note(stringResource(filter.none)) }
            if (asked.isEmpty() && known.offline) item(key = "offline") { Box(Modifier.alongLine().padding(start = GUTTER - 16.dp)) { RetryCard(viewModel::load) } }
            if (asked.isNotEmpty()) {
                val name = asked.removePrefix("@")
                when {
                    found.failed -> item(key = "failed") { Box(Modifier.alongLine().padding(start = GUTTER - 16.dp)) { RetryCard(viewModel::retry) } }
                    filter != PeopleFilter.All -> if (empty) item(key = "none") { Note(stringResource(R.string.search_none, name)) }
                    found.waiting -> item(key = "asking") { Note(stringResource(R.string.search_asking)) }
                    name.length < 2 -> if (empty) item(key = "more") { Note(stringResource(R.string.search_more)) }
                    empty -> item(key = "none") {
                        Column(Modifier.fillMaxWidth().alongLine()) {
                            Note(stringResource(R.string.search_none, name))
                            val text = stringResource(R.string.search_invite_text)
                            val title = stringResource(R.string.search_invite)
                            OutlinedButton(onClick = { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), title)) }, modifier = Modifier.padding(start = GUTTER, bottom = 10.dp)) { Text(title) }
                        }
                    }
                }
            }
        }
        // Filter und Feld: Hier endet die Linie, am Suchfeld als letztem Halt.
        Column(Modifier.fillMaxWidth().drawBehind {
            val y = size.height - 42.dp.toPx()
            rail(end, 0f, y)
            val at = Offset(FEED_X.toPx(), y)
            drawCircle(colors.background, 11.dp.toPx(), at)
            drawCircle(Color.White, 9.dp.toPx(), at)
        }.padding(bottom = 10.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = GUTTER).horizontalScroll(rememberScrollState()).padding(end = 16.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PeopleFilter.entries.forEach { f ->
                    val view = remember { BringIntoViewRequester() }
                    LaunchedEffect(filter) { if (f == filter) view.bringIntoView() }
                    StopChip(stringResource(f.label), lead, { haptics.tab(); filter = f }, Modifier.bringIntoViewRequester(view), selected = f == filter) { ChipIcon(f.icon) }
                }
            }
            GleisTextField(
                value = query, onValueChange = viewModel::onQueryChange, label = stringResource(R.string.search_people_hint),
                modifier = Modifier.padding(start = GUTTER, end = 16.dp).onFocusChanged { typing = it.isFocused },
                leading = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailing = if (query.isEmpty()) null else ({ IconButton(onClick = { viewModel.onQueryChange("") }) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.search_clear)) } }),
            )
        }
    }
}

/** Ein Stück Linie mit Schein, genau wie im Feed. */
private fun DrawScope.rail(color: Color, top: Float, bottom: Float) {
    val x = FEED_X.toPx()
    drawLine(color.copy(alpha = 0.16f), Offset(x, top), Offset(x, bottom), 19.dp.toPx())
    drawLine(color, Offset(x, top), Offset(x, bottom), 6.dp.toPx())
}

/** Oben läuft die Liste weich aus, sobald darüber noch jemand steht. */
private fun Modifier.topFade(on: () -> Boolean): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val h = 28.dp.toPx()
    if (on()) drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, h), size = Size(size.width, h), blendMode = BlendMode.DstIn)
}

private val PeopleFilter.label get() = when (this) {
    PeopleFilter.All -> R.string.people_all
    PeopleFilter.Riding -> R.string.people_riding
    PeopleFilter.Rode -> R.string.people_rode
    PeopleFilter.Following -> R.string.people_following
    PeopleFilter.Likes -> R.string.people_likes
}

private val PeopleFilter.icon get() = when (this) {
    PeopleFilter.All -> Icons.Filled.Group
    PeopleFilter.Riding -> Icons.Filled.Train
    PeopleFilter.Likes -> Icons.Filled.Favorite
    PeopleFilter.Rode -> Icons.Filled.Handshake
    PeopleFilter.Following -> Icons.Filled.Person
}

private val PeopleFilter.none get() = when (this) {
    PeopleFilter.All -> R.string.search_people_help
    PeopleFilter.Riding -> R.string.people_riding_none
    PeopleFilter.Rode -> R.string.people_companions_none
    PeopleFilter.Following -> R.string.people_followings_none
    PeopleFilter.Likes -> R.string.people_likes_none
}

private fun LazyListScope.people(part: Part, above: Traveller?, query: String, filter: PeopleFilter, onFollow: (TrwlUser) -> Unit, now: kotlin.time.Instant, onOpen: (UserSummary, Color) -> Unit) {
    if (part.people.isEmpty()) return
    item(key = "title-${part.key}") {
        val line = above?.color() ?: MaterialTheme.colorScheme.primary
        Row(Modifier.fillMaxWidth().animateItem().drawBehind { rail(line, 0f, size.height) }.heightIn(min = 48.dp).padding(start = GUTTER, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(part.title), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (part.onClear != null) TextButton(onClick = part.onClear) { Text(stringResource(R.string.search_clear)) }
        }
    }
    itemsIndexed(part.people, key = { _, it -> "${part.key}-${it.name}" }) { i, t ->
        // Die Linie wechselt zwischen zwei Gesichtern die Farbe, wie im Feed.
        val own = t.color()
        Person(t, query, filter, own, (part.people.getOrNull(i - 1) ?: above)?.color() ?: MaterialTheme.colorScheme.primary, now, Modifier.animateItem(), onFollow) { onOpen(t.user, own) }
    }
}

/** Wer fährt, trägt die Farbe seiner Linie; alle anderen die des Designs. */
@Composable
private fun Traveller.color(): Color = ride?.checkin?.let { railColor(it.lineName, it.category, it.operator?.name, it.routeColor, it.routeTextColor) } ?: MaterialTheme.colorScheme.primary

@Composable
private fun Person(
    t: Traveller, query: String, filter: PeopleFilter, line: Color, above: Color, now: kotlin.time.Instant, modifier: Modifier,
    onFollow: (TrwlUser) -> Unit, onProfile: () -> Unit,
) {
    Row(
        modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onProfile).drawBehind {
            rail(above, 0f, size.height / 2)
            rail(line, size.height / 2, size.height)
        }.heightIn(min = 72.dp).padding(start = 3.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Das Gesicht als Halt, mit weißem Ring wie im Feed.
        Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.background, CircleShape).padding(2.dp).background(Color.White, CircleShape).padding(2.dp)) { Avatar(t.user, size = 40) }
        Column(Modifier.weight(1f).padding(start = 11.dp, end = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(marked(t.user.displayName, query.takeUnless { it.startsWith("@") }.orEmpty()), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Why(t, query, filter, now)
        }
        val account = t.account
        if (account != null && (!account.following || t.fresh)) FollowButton(account) { onFollow(account) }
    }
}

/** Ein Satz, warum jemand hier steht: der stärkste Grund, nie mehr als einer. Beim Suchen nach Fremden der Benutzername. */
@Composable
private fun Why(t: Traveller, query: String, filter: PeopleFilter, now: kotlin.time.Instant) {
    val style = MaterialTheme.typography.bodyMedium
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    // Wer nach Likes oder Mitfahrten filtert, will genau die sehen, auch wenn jemand gerade fährt.
    val ride = t.ride.takeUnless { filter == PeopleFilter.Likes && t.like != null || filter == PeopleFilter.Rode && t.met != null }
    if (ride != null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            LineBadge(lineLabel(ride.checkin.lineName), ride.checkin.routeColor, ride.checkin.routeTextColor, ride.checkin.category, ride.checkin.operator?.name)
            val left = ride.arrival()?.let { ((it - now).inWholeSeconds + 59) / 60 }?.toInt() ?: 0
            Text(
                if (t.withYou) stringResource(R.string.why_with_you) else stringResource(R.string.why_riding, ride.checkin.destination.station.name, left),
                style = style, color = if (t.withYou) MaterialTheme.colorScheme.primary else muted, fontWeight = if (t.withYou) FontWeight.Bold else null, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        return
    }
    val met = t.met.takeUnless { filter == PeopleFilter.Likes }
    val like = t.like
    val text = when {
        query.isNotEmpty() && (query.startsWith("@") || met == null && like == null) -> null
        met != null && met.rides > 1 -> stringResource(R.string.why_rode, met.rides)
        met != null -> stringResource(R.string.why_rode_once, parseTime(met.last.createdAt)?.relativeToNow().orEmpty())
        like != null -> {
            val at = parseTime(like.at)?.relativeToNow()
            if (like.line.isNullOrBlank() || at == null) stringResource(R.string.why_liked_ride) else stringResource(R.string.why_liked, lineLabel(like.line), at)
        }
        t.account?.followedBy == true -> stringResource(R.string.why_follows)
        else -> null
    }
    Text(if (text != null) buildAnnotatedString { append(text) } else marked("@${t.user.handle}", query.removePrefix("@")), style = style, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Der getroffene Teil in der Farbe des Designs. */
@Composable
private fun marked(text: String, query: String) = buildAnnotatedString {
    val at = if (query.isBlank()) -1 else text.indexOf(query.trim(), ignoreCase = true)
    if (at < 0) { append(text); return@buildAnnotatedString }
    val end = (at + query.trim().length).coerceAtMost(text.length)
    append(text.substring(0, at))
    withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append(text.substring(at, end)) }
    append(text.substring(end))
}

@Composable
private fun FollowButton(user: TrwlUser, onClick: () -> Unit) {
    val label = stringResource(if (user.following) R.string.following_button else if (user.followPending) R.string.requested_button else R.string.follow_button)
    val room = PaddingValues(horizontal = 16.dp)
    if (user.following || user.followPending) OutlinedButton(onClick, Modifier.height(40.dp), contentPadding = room) { Text(label, maxLines = 1) }
    else Button(onClick, Modifier.height(40.dp), contentPadding = room) { Text(label, maxLines = 1) }
}

/** Auch neben Hinweisen läuft die Linie weiter bis zum Suchfeld. */
@Composable
private fun Modifier.alongLine(): Modifier {
    val color = MaterialTheme.colorScheme.primary
    return drawBehind { rail(color, 0f, size.height) }
}

@Composable
private fun Note(text: String) {
    Text(text, Modifier.fillMaxWidth().alongLine().padding(start = GUTTER, end = 20.dp, top = 14.dp, bottom = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Ghost() {
    Row(Modifier.fillMaxWidth().height(72.dp).alongLine().padding(start = 3.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Skeleton(Modifier.size(48.dp), shape = CircleShape)
        Column(Modifier.padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Skeleton(Modifier.size(width = 140.dp, height = 15.dp))
            Skeleton(Modifier.size(width = 200.dp, height = 12.dp))
        }
    }
}
