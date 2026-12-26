package io.github.axon05.gleisbuch.app.ui.user

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.alpha
import io.github.axon05.gleisbuch.app.ui.components.StatusBarScrim
import io.github.axon05.gleisbuch.app.ui.components.pullShift
import androidx.compose.foundation.shape.RoundedCornerShape
import io.github.axon05.gleisbuch.app.ui.components.RailRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.axon05.gleisbuch.app.ui.components.FlapText
import androidx.compose.ui.graphics.drawscope.Stroke
import io.github.axon05.gleisbuch.app.ui.posts.feedColor
import io.github.axon05.gleisbuch.app.ui.posts.FeedLead
import io.github.axon05.gleisbuch.app.ui.components.rememberStagger
import io.github.axon05.gleisbuch.app.ui.autopilot.CornerButton
import io.github.axon05.gleisbuch.app.ui.autopilot.CalmPlan
import io.github.axon05.gleisbuch.app.ui.components.NAV_MORPH
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.background
import androidx.compose.material3.Surface
import androidx.compose.material3.toShape
import androidx.compose.material3.MaterialShapes
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.TAB_FADE_IN
import kotlin.math.roundToLong
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.Crossfade
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.axon05.gleisbuch.app.ui.social.ReportDialog
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import io.github.axon05.gleisbuch.app.ui.posts.FEED_X
import io.github.axon05.gleisbuch.app.ui.posts.AVATAR_Y
import io.github.axon05.gleisbuch.app.ui.components.rememberFilmCamera
import io.github.axon05.gleisbuch.app.ui.components.filmLight
import io.github.axon05.gleisbuch.app.ui.components.LocalFilmCamera
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.ui.components.DashedCard
import io.github.axon05.gleisbuch.app.ui.components.GleisCard
import io.github.axon05.gleisbuch.app.ui.components.SectionTitle
import io.github.axon05.gleisbuch.app.ui.components.Skeleton
import io.github.axon05.gleisbuch.app.ui.components.LocalOverlayHost
import androidx.compose.ui.layout.onPlaced
import io.github.axon05.gleisbuch.app.ui.posts.Avatar
import io.github.axon05.gleisbuch.app.ui.posts.PostListState
import io.github.axon05.gleisbuch.app.ui.posts.postItems
import io.github.axon05.gleisbuch.shared.UserProfile
import io.github.axon05.gleisbuch.shared.UserSummary

/**
 * Profil eines Kontos. [isOwn]: das eigene Profil im Tab, mit Zahnrad zu den Einstellungen statt Zurück-Pfeil.
 */
@Composable
fun UserProfileScreen(
    handle: String,
    isOwn: Boolean,
    onBack: (() -> Unit)?,
    onSettings: () -> Unit,
    onAuthor: (UserSummary) -> Unit,
) {
    val viewModel = hiltViewModel<UserProfileViewModel, UserProfileViewModel.Factory>(
        key = handle.lowercase(),
        creationCallback = { it.create(handle) },
    )
    val header by viewModel.header.collectAsStateWithLifecycle()
    io.github.axon05.gleisbuch.app.ui.theme.QuietBackdrop()
    // Kommt man mit dem Film aus der Suche, landen Bild und Name erst; bis dahin hält die Seite sie zurück.
    val overlay = LocalOverlayHost.current
    val arrival = overlay.arrival?.takeIf { it.isFor(handle) }
    val seed = remember { arrival?.user }
    val followCounts by viewModel.followCounts.collectAsStateWithLifecycle()
    val counting by viewModel.counting.collectAsStateWithLifecycle()
    // Follower-Zahlen gibt Träwelling nur fürs eigene Konto heraus.
    LaunchedEffect(isOwn) { if (isOwn) viewModel.loadFollowCounts() }
    val state by viewModel.posts.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val rail = rememberStagger(handle)
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var menu by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        viewModel.notice.collect { Toast.makeText(context, context.getString(it), Toast.LENGTH_SHORT).show() }
    }
    if (reporting) {
        ReportDialog(onDismiss = { reporting = false }) { reason, note ->
            reporting = false
            viewModel.report(reason, note)
        }
    }

    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearEnd, state) { if (nearEnd && state is PostListState.Content) viewModel.posts.loadMore() }

    val pull = rememberPullToRefreshState()
    val refreshing = (state as? PostListState.Content)?.refreshing == true
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = viewModel::refresh,
        state = pull,
        modifier = Modifier.fillMaxSize(),
        indicator = { RailRefresh(pull, refreshing, Modifier.align(Alignment.TopCenter).padding(top = top)) },
    ) {
        val camera = rememberFilmCamera(listState)
        CompositionLocalProvider(LocalFilmCamera provides camera) { LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().pullShift(pull).filmLight(camera, FEED_X, AVATAR_Y, from = "lead") { it is String && it.startsWith("ride-") },
            contentPadding = PaddingValues(top = top + 8.dp, bottom = 140.dp),
        ) {
            item(key = "bar") {
                Row(Modifier.padding(horizontal = 12.dp).padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onBack != null) {
                        CornerButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onClick = onBack)
                        Spacer(Modifier.width(12.dp))
                    }
                    Text(
                        "@$handle",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f).padding(start = if (onBack == null) 4.dp else 0.dp),
                    )
                    if (isOwn) {
                        CornerButton(Icons.Filled.Settings, stringResource(R.string.settings_title), onClick = onSettings)
                    } else {
                        Box {
                            CornerButton(Icons.Filled.MoreVert, stringResource(R.string.more_options)) { menu = true }
                            DropdownMenu(
                                expanded = menu, onDismissRequest = { menu = false }, shape = RoundedCornerShape(24.dp),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                val muted = header?.getOrNull()?.mutedByMe == true
                                DropdownMenuItem(
                                    text = { Text(stringResource(if (muted) R.string.unmute else R.string.mute)) },
                                    onClick = {
                                        menu = false
                                        viewModel.toggleMute()
                                    },
                                )
                                val blocked = header?.getOrNull()?.blockedByMe == true
                                DropdownMenuItem(
                                    text = { Text(stringResource(if (blocked) R.string.unblock else R.string.block)) },
                                    onClick = {
                                        menu = false
                                        viewModel.toggleBlock()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.report_user)) },
                                    onClick = {
                                        menu = false
                                        reporting = true
                                    },
                                )
                            }
                        }
                    }
                }
            }
            item(key = "header") {
                Box(Modifier.padding(horizontal = 16.dp).padding(bottom = 18.dp)) {
                    Header(header, seed, arrival, showFollow = !isOwn, followCounts = if (isOwn) Loadable(followCounts) else null, counting = counting, onFollow = viewModel::toggleFollow)
                }
            }
            val posts = (state as? PostListState.Content)?.posts.orEmpty()
            item(key = "posts-title") {
                Text(
                    stringResource(if (isOwn) R.string.profile_own_posts else R.string.profile_posts),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp),
                )
            }
            // Dieselbe Linie wie auf Home: Sie beginnt unter der Überschrift und führt durch alle Fahrten.
            if (posts.isNotEmpty()) item(key = "lead") { FeedLead(feedColor(posts.first()), rail) }
            postItems(
                state = state,
                list = viewModel.posts,
                onAuthor = onAuthor,
                empty = {
                    val profile = header?.getOrNull()
                    if (!isOwn && profile?.privateProfile == true && !profile.followedByMe) return@postItems
                    DashedCard(
                        stringResource(R.string.profile_empty_title),
                        stringResource(
                            if (isOwn) R.string.profile_empty_own_rides else R.string.profile_empty_other,
                        ),
                        Modifier.padding(horizontal = 16.dp),
                    )
                },
                stagger = rail,
                lead = { posts.firstOrNull()?.let { feedColor(it) } ?: MaterialTheme.colorScheme.primary },
            )
        } }
        StatusBarScrim()
    }
}

/** Ein Wert, der vielleicht noch lädt: [value] null = lädt. */
private class Loadable<T>(val value: T?)

/**
 * Kopf des Profils als ein einziges Layout: Jedes Element trägt bis zu seinem Inhalt einen schimmernden Platzhalter
 * in genau seiner Größe. Kommt der Inhalt, blendet nur dieses Element über; nichts verschiebt sich, nichts liegt
 * doppelt übereinander. [followCounts] null: fremdes Profil, dort gibt Träwelling keine Zahlen heraus.
 */
@Composable
private fun Header(header: Result<UserProfile>?, seed: UserSummary?, arrival: ProfileArrival?, showFollow: Boolean, followCounts: Loadable<Pair<Int, Int>>?, counting: UserProfileViewModel.Counting, onFollow: () -> Unit) {
    val profile = header?.getOrNull()
    val who = profile?.user ?: seed
    // Die Werte laden, während der Film läuft. Erst nach der Landung klappen sie an ihren Anzeigen auf.
    val landed = arrival == null
    // Alles unter dem Namen steigt nach, während Bild und Name landen.
    fun Modifier.follow(i: Int) = graphicsLayer { val p = arrival?.landing?.value ?: 1f; val q = ((p - 0.25f - 0.1f * i) / 0.5f).coerceIn(0f, 1f); alpha = q; translationY = (1f - q) * 40.dp.toPx() }
    Column(
        Modifier.fillMaxWidth().animateContentSize(tween(NAV_MORPH, easing = NavMorphEasing)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Der Mensch als Umsteigepunkt: Alle Linien des Plans laufen beim Profilbild zusammen.
        Box(Modifier.size(PLAN), contentAlignment = Alignment.Center) {
            CalmPlan(MaterialTheme.colorScheme.primary, Modifier.fillMaxSize().graphicsLayer { val p = arrival?.landing?.value ?: 1f; val z = 0.35f + 0.65f * p; scaleX = z; scaleY = z; alpha = p })
            Box(Modifier.size(AVATAR + 14.dp).graphicsLayer { alpha = (((arrival?.landing?.value ?: 1f) - 0.75f) * 4f).coerceIn(0f, 1f) }.clip(CircleShape).background(MaterialTheme.colorScheme.background))
            Box(Modifier.size(AVATAR + 8.dp).graphicsLayer { alpha = if (arrival == null) 1f else 0f }.clip(CircleShape).background(Color.White))
            Fade(who, Modifier.size(AVATAR).onPlaced { arrival?.face = it }.graphicsLayer { alpha = if (arrival == null) 1f else 0f }) { user ->
                if (user == null) Skeleton(Modifier.fillMaxSize(), shape = CircleShape) else Avatar(user, size = AVATAR.value.toInt())
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val name = MaterialTheme.typography.headlineLarge
            Box(Modifier.onPlaced { arrival?.name = it }.then(if (arrival?.hop == true) Modifier.follow(0) else Modifier.graphicsLayer { alpha = if (arrival == null) 1f else 0f })) { PlaceholderText(who?.displayName, name.copy(fontWeight = FontWeight.Black), skeletonWidth = 150.dp) }
            Box(Modifier.follow(0)) { PlaceholderText(who?.handle?.let { "@$it" }, MaterialTheme.typography.bodyMedium, skeletonWidth = 90.dp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        profile?.traewelling?.bio?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.follow(0).padding(horizontal = 8.dp))
        }
        if (followCounts != null) {
            // Follower als zwei Pillen: Zahl fett, Rest leise. Bis Träwelling durchgezählt hat, schimmert die Zahl.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CountPill(followCounts.value?.first?.takeIf { landed }, R.string.profile_followers)
                CountPill(followCounts.value?.second?.takeIf { landed }, R.string.profile_following)
            }
        }
        if (header?.isFailure == true) {
            Text(stringResource(R.string.sightings_error), color = MaterialTheme.colorScheme.error)
        }
        if (profile != null && showFollow && !profile.blockedByMe) {
            // Gefüllt zum Folgen, zurückhaltend wenn man schon folgt: Die Hauptaktion soll auffallen.
            if (profile.followedByMe || profile.followRequested) {
                FilledTonalButton(onClick = onFollow, shapes = ButtonDefaults.shapes(), modifier = Modifier.follow(0).fillMaxWidth(0.6f)) {
                    Text(stringResource(if (profile.followRequested) R.string.requested_button else R.string.following_button))
                }
            } else {
                Button(onClick = onFollow, shapes = ButtonDefaults.shapes(), modifier = Modifier.follow(0).fillMaxWidth(0.6f)) {
                    Text(stringResource(R.string.follow_button))
                }
            }
        }
        if (profile?.blockedByMe == true) {
            Text(stringResource(R.string.profile_blocked), color = MaterialTheme.colorScheme.error)
        }
        if (profile != null && showFollow && profile.privateProfile && !profile.followedByMe) {
            Text(
                stringResource(R.string.profile_private_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        val trwl = profile?.traewelling
        // Solange der Kopf lädt, rechnen wir mit Träwelling-Zahlen: Das ist der Normalfall, also kein Springen.
        val withTrwl = profile == null || trwl != null
        if (withTrwl) Box(Modifier.follow(1)) { DistanceHero(trwl?.distanceMeters?.div(1000)?.takeIf { landed }) }
        // Bento: zwei mal zwei Kacheln. Fahrten und Likes schimmern, bis sie aus den Check-ins gezählt sind.
        val counted = profile != null && (trwl == null || trwl.rides != null)
        val likes = trwl?.rideLikes ?: 0
        val tiles = buildList<Pair<Long?, Int>> {
            if (withTrwl) {
                add(trwl?.durationMinutes?.div(60) to R.string.stat_hours)
                add(trwl?.points to R.string.stat_points)
                add(trwl?.rides?.toLong() to R.string.stat_rides)
            }
            add((if (counted) likes.toLong() else null) to R.string.stat_likes)
        }
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().follow(2)) {
                row.forEach { (value, label) ->
                    val counts = label == R.string.stat_rides || label == R.string.stat_likes
                    val word = when {
                        !landed -> null
                        label == R.string.stat_points && trwl?.pointsOff == true -> stringResource(R.string.stat_points_off)
                        // Nicht zu zählen (kein Netz, kein Zugriff): ein Strich statt eines ewigen Platzhalters.
                        counts && value == null && counting.failed -> "–"
                        else -> null
                    }
                    Stat(value?.takeIf { landed }, label, Modifier.weight(1f), word = word, more = counts && counting.more)
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Profilbild groß, im weißen Ring eines Umsteigepunkts; darum der Netzplan. */
private val AVATAR = 116.dp
private val PLAN = 300.dp

/** Blendet zwischen Platzhalter und Inhalt über, an Ort und Stelle (die Größe bestimmt der Aufrufer). */
@Composable
private fun <T> Fade(value: T?, modifier: Modifier = Modifier, content: @Composable (T?) -> Unit) {
    // Beide Seiten der Überblendung sind verschieden breit: Jede steht für sich in der Mitte, sonst klebt der Name erst links.
    Crossfade(targetState = value, animationSpec = tween(320), modifier = modifier, label = "fade") {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content(it) }
    }
}

/**
 * Text, der bis zu seinem Inhalt als schimmernder Balken dasteht, genau so hoch wie die Textzeile.
 */
@Composable
private fun PlaceholderText(text: String?, style: TextStyle, skeletonWidth: androidx.compose.ui.unit.Dp, color: Color = Color.Unspecified) {
    val height = with(LocalDensity.current) { style.lineHeight.toDp() }
    Fade(text, Modifier.fillMaxWidth().height(height)) { t ->
        if (t == null) {
            Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.Center) {
                Skeleton(Modifier.width(skeletonWidth).height(height * 0.7f))
            }
        } else {
            Text(t, style = style, color = color, textAlign = TextAlign.Center, maxLines = 1)
        }
    }
}

@Composable
private fun CountPill(count: Int?, label: Int) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            val style = MaterialTheme.typography.labelLarge
            if (count == null) {
                Skeleton(Modifier.width(18.dp).height(with(LocalDensity.current) { style.lineHeight.toDp() } * 0.7f))
            } else {
                FlapText("%,d".format(count), style.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.width(4.dp))
            Text(stringResource(label), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Bahnkilometer Köln Hbf bis Berlin Hbf, ungefähr. Die Strecke als Maßeinheit, die jeder kennt. */
private const val KOELN_BERLIN_KM = 575

/**
 * Die gefahrenen Kilometer groß, mit einem Vergleich und einem Gleis darunter: Der Punkt zeigt, wie weit
 * es bis zur nächsten vollen Köln-Berlin-Strecke ist. Beim ersten Erscheinen zählt die Zahl hoch und der
 * Zug fährt bis zu seiner Stelle.
 */
@Composable
private fun DistanceHero(km: Long?) {
    // Das Gleis fährt einmal vor; kommt man zurück, steht der Zug schon.
    var arrived by rememberSaveable { mutableStateOf(false) }
    val shown = remember { Animatable(if (arrived) km?.toFloat() ?: 0f else 0f) }
    LaunchedEffect(km) { if (km != null) { shown.animateTo(km.toFloat(), tween(COUNT_UP_MS * 2, easing = NavMorphEasing)); arrived = true } }
    val primary = MaterialTheme.colorScheme.primary
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = Color.Transparent,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier
                .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f), MaterialTheme.colorScheme.surfaceContainer)))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(stringResource(R.string.profile_distance), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom) {
                val display = MaterialTheme.typography.displayMedium
                if (km == null) {
                    // Platzhalter so hoch wie die große Zahl: Beim Überblenden bleibt alles, wo es ist.
                    Box(Modifier.height(with(LocalDensity.current) { display.lineHeight.toDp() }), contentAlignment = Alignment.CenterStart) {
                        Skeleton(Modifier.width(150.dp).height(40.dp))
                    }
                } else FlapText("%,d".format(km), display.copy(fontWeight = FontWeight.Black), color = primary)
                Spacer(Modifier.width(6.dp))
                Text("km", style = MaterialTheme.typography.titleLarge, color = primary, modifier = Modifier.padding(bottom = 8.dp))
            }
            val trips = shown.value / KOELN_BERLIN_KM
            // Unter einer Köln-Berlin-Strecke gibt es keinen Vergleich; die Zeile bleibt trotzdem stehen (leer),
            // damit die Kachel beim Laden nicht schrumpft.
            Text(
                if (km != null && km >= KOELN_BERLIN_KM) stringResource(R.string.profile_distance_compare, "%.1f".format(trips)) else "",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Das Gleis: Schienen, Schwellen, ein Punkt als Zug. Er steht dort, wo die nächste Köln-Berlin-Fahrt gerade ist.
            // Der Zug fährt einmal ruhig bis zu seiner Stelle, im Takt mit der hochzählenden Zahl. Rechnete man den
            // Rest der laufenden Zahl, spränge er bei jeder vollen Köln-Berlin-Strecke zurück an den Anfang.
            val target = if (km == null || km == 0L) 0f else (km % KOELN_BERLIN_KM).toFloat() / KOELN_BERLIN_KM
            val frac = if (km == null || km == 0L) 0f else target * (shown.value / km).coerceIn(0f, 1f)
            val ink = MaterialTheme.colorScheme.onSurface
            val ground = MaterialTheme.colorScheme.surfaceContainer
            Box(
                Modifier.fillMaxWidth().height(26.dp).drawBehind {
                    // Eine Linie wie überall in der App: gefahren voll, der Rest blass, an den Enden ein Halt.
                    val y = size.height / 2f
                    val from = 8.dp.toPx()
                    val to = size.width - from
                    val at = from + (to - from) * frac
                    val w = 6.dp.toPx()
                    drawLine(primary.copy(alpha = 0.28f), Offset(from, y), Offset(to, y), w, StrokeCap.Round)
                    drawLine(primary, Offset(from, y), Offset(at, y), w, StrokeCap.Round)
                    listOf(from, to).forEach { x ->
                        drawCircle(ground, 9.dp.toPx(), Offset(x, y))
                        drawCircle(Color.White, 6.5.dp.toPx(), Offset(x, y))
                        drawCircle(ink.copy(alpha = 0.85f), 6.5.dp.toPx(), Offset(x, y), style = Stroke(1.8.dp.toPx()))
                    }
                    drawCircle(Color.White.copy(alpha = 0.3f), w * 1.7f, Offset(at, y))
                    drawCircle(Color.White, w * 0.7f, Offset(at, y))
                },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Köln", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Berlin", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                if (km == null) "" else stringResource(R.string.profile_distance_next, (KOELN_BERLIN_KM - km % KOELN_BERLIN_KM).toInt(), (km / KOELN_BERLIN_KM + 1).toInt()),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Bento-Kachel: Beschriftung oben, Zahl groß darunter. [value] null: lädt noch, dann schimmert ein Platzhalter.
 * Kommt die Zahl, blättert sie wie auf der Abfahrtstafel auf ihren Wert.
 */
@Composable
private fun Stat(value: Long?, label: Int, modifier: Modifier = Modifier, /** Steht statt der Zahl. */ word: String? = null, /** Mindestens so viele: "450+". */ more: Boolean = false) {
    GleisCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                stringResource(label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            val big = MaterialTheme.typography.headlineMedium
            if (word != null) {
                Box(contentAlignment = Alignment.CenterStart) {
                    // Unsichtbare Ziffer: So ist die Kachel genau so hoch wie mit Zahl.
                    Text("0", style = big.copy(fontWeight = FontWeight.Bold), modifier = Modifier.alpha(0f).clearAndSetSemantics {})
                    Text(word, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            } else if (value == null) {
                // Gleiche Höhe wie die Zahl, damit nichts springt, wenn sie kommt.
                Box(contentAlignment = Alignment.CenterStart) {
                    // Unsichtbare Ziffer: So ist die Kachel genau so hoch wie mit Zahl.
                    Text("0", style = big.copy(fontWeight = FontWeight.Bold), modifier = Modifier.alpha(0f).clearAndSetSemantics {})
                    Skeleton(Modifier.height(24.dp).fillMaxWidth(0.5f))
                }
            } else {
                FlapText("%,d".format(value) + if (more) "+" else "", big.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** Hochzählen der Profilzahlen beim ersten Erscheinen. */
private const val COUNT_UP_MS = 700
