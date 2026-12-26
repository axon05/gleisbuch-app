package io.github.axon05.gleisbuch.app.ui.sightings

import androidx.compose.foundation.layout.navigationBars
import io.github.axon05.gleisbuch.app.ui.components.FaceMarker
import io.github.axon05.gleisbuch.app.ui.components.LocalMyAvatar
import io.github.axon05.gleisbuch.app.ui.components.LocalFilmCamera
import io.github.axon05.gleisbuch.app.ui.components.filmLight
import io.github.axon05.gleisbuch.app.ui.components.rememberFilmCamera
import io.github.axon05.gleisbuch.app.ui.posts.AVATAR_Y
import io.github.axon05.gleisbuch.app.ui.posts.FEED_X
import androidx.compose.foundation.layout.wrapContentHeight
import io.github.axon05.gleisbuch.app.ui.autopilot.CornerButton
import io.github.axon05.gleisbuch.app.ui.components.rememberStagger
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.autopilot.CalmPlan
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.drawscope.scale
import kotlinx.coroutines.joinAll
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.core.animate
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.axon05.gleisbuch.app.data.speedKmh
import io.github.axon05.gleisbuch.app.ui.posts.feedRail
import io.github.axon05.gleisbuch.app.ui.posts.feedColor
import io.github.axon05.gleisbuch.app.ui.posts.FeedRail
import io.github.axon05.gleisbuch.app.ui.posts.FeedLead
import io.github.axon05.gleisbuch.app.ui.posts.FEED_GUTTER
import io.github.axon05.gleisbuch.app.ui.components.railColor
import io.github.axon05.gleisbuch.app.ui.components.Stagger
import io.github.axon05.gleisbuch.app.ui.components.progressSpring
import io.github.axon05.gleisbuch.app.ui.components.pressSpring
import io.github.axon05.gleisbuch.app.ui.components.PRESS_SCALE
import io.github.axon05.gleisbuch.app.ui.components.LetterEasing
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.coroutineScope
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onPlaced
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import io.github.axon05.gleisbuch.app.ui.components.rememberHaptics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Layout
import io.github.axon05.gleisbuch.app.live.StageMode
import io.github.axon05.gleisbuch.app.ui.components.MORPH_CLOSE
import io.github.axon05.gleisbuch.app.ui.components.MORPH_OPEN
import io.github.axon05.gleisbuch.app.ui.components.MorphEasing
import io.github.axon05.gleisbuch.app.ui.components.LocalOverlayHost
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.launch
import io.github.axon05.gleisbuch.app.ui.posts.readableOn
import androidx.compose.ui.util.lerp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Animatable
import io.github.axon05.gleisbuch.app.live.sectionLengths
import io.github.axon05.gleisbuch.app.live.progressUnits
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ripple
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.EnterExitState
import io.github.axon05.gleisbuch.app.live.LiveStop
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.FastOutSlowInEasing
import kotlinx.coroutines.delay
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.AnimatedContent
import io.github.axon05.gleisbuch.app.ui.posts.LineBadge
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import kotlin.time.Instant
import io.github.axon05.gleisbuch.app.live.LiveRideState
import io.github.axon05.gleisbuch.app.live.LiveRide
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.app.ui.posts.parseTime
import io.github.axon05.gleisbuch.app.ui.posts.clockOf
import io.github.axon05.gleisbuch.app.ui.checkin.transportIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.BiasAlignment
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.IconButton
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.axon05.gleisbuch.app.R
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.compositeOver
import io.github.axon05.gleisbuch.app.ui.components.StatusBarScrim
import io.github.axon05.gleisbuch.app.ui.components.GleisCard
import io.github.axon05.gleisbuch.app.ui.components.SectionTitle
import io.github.axon05.gleisbuch.app.ui.posts.PostListState
import io.github.axon05.gleisbuch.app.ui.posts.postItems
import io.github.axon05.gleisbuch.shared.UserSummary

/** Startbildschirm: Kopfzeile mit Suche und Glocke, darunter die Fahrten. */
// Die Liste läuft absichtlich bis unter die Leisten, die Abstände setzt sie selbst.
@android.annotation.SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
fun SightingsScreen(
    onCheckin: () -> Unit,
    onAuthor: (UserSummary) -> Unit,
    onSearch: () -> Unit,
    onNotifications: () -> Unit,
    onRide: (Long) -> Unit = {},
    onLiveRide: (Long?) -> Unit = {},
    /** Zählt hoch bei jedem erneuten Tipp auf "Feed" in der Pille: dann ganz nach oben. */
    scrollToTop: Int = 0,
    /** Zählt hoch, sooft man Home für einen anderen Tab verlässt: Beim Wiederkommen fährt die Linie neu vor. */
    visit: Int = 0,
    viewModel: SightingsViewModel = hiltViewModel(),
) {
    val unread by viewModel.unread.collectAsStateWithLifecycle()
    val trwlRide by viewModel.current.collectAsStateWithLifecycle()
    val simulated by LiveRideState.simulated.collectAsStateWithLifecycle()
    val openEnd by LiveRideState.openEnd.collectAsStateWithLifecycle()
    val current = remember(trwlRide, simulated, openEnd) {
        trwlRide?.headerRide()?.let { if (it.statusId == openEnd) it.copy(ride = it.ride.copy(autopilot = true, openEnd = true)) else it } ?: simulated?.headerRide()
    }
    val list = viewModel.feed
    val state by list.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val haptics = rememberHaptics()
    LaunchedEffect(scrollToTop) {
        if (scrollToTop == 0) return@LaunchedEffect
        if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) {
            haptics.arrive()
            return@LaunchedEffect
        }
        haptics.swoosh()
        // Von weit unten erst springen, dann das letzte Stück gleiten: sonst scrollt es gefühlt bis Hamburg.
        if (listState.firstVisibleItemIndex > 10) listState.scrollToItem(5)
        listState.animateScrollToItem(0)
        haptics.arrive()
    }
    LifecycleResumeEffect(Unit) {
        viewModel.refreshUnread()
        onPauseOrDispose {}
    }

    // Kurz vor dem Ende schon die nächste Seite holen, damit das Scrollen nicht stockt. Stockt eh genug im Netz.
    val nearEnd by remember(listState) {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearEnd, state) { if (nearEnd && state is PostListState.Content) list.loadMore() }

    val refreshing = (state as? PostListState.Content)?.refreshing == true
    val pullState = rememberPullToRefreshState()
    // Schwelle beim Ziehen spürbar machen, einmal pro Zug.
    val overThreshold by remember { derivedStateOf { pullState.distanceFraction >= 1f } }
    LaunchedEffect(overThreshold) { if (overThreshold && !refreshing) haptics.threshold() }
    val refreshingNow by rememberUpdatedState(refreshing)
    // Laden als Fallblattanzeige, wie früher über dem Bahnsteig: Alle Stellen blättern zugleich los; ist fertig
    // geladen, bleiben sie von links nach rechts auf ihrem Buchstaben stehen.
    val pull = remember { PullMotion() }
    LaunchedEffect(Unit) {
        while (true) {
            // Nur wer selbst runtergezogen hat, bekommt das Blättern; Nachladen im Hintergrund rührt nichts an.
            snapshotFlow { pull.requested }.first { it }
            pull.requested = false
            pull.released = true
            val n = pull.slotCount.coerceIn(0, FLAPS)
            for (i in 0 until FLAPS) {
                pull.landing[i].intValue = 0
                pull.free[i] = i < n
            }
            coroutineScope {
                // Erst wird die Tafel sichtbar, dann kommt sie in Fahrt.
                for (i in 0 until n) launch { delay(i * 25L); pull.boxes[i].animateTo(1f, tween(FLAP_FADE_IN_MS, easing = FastOutSlowInEasing)) }
                // Ein Takt für alle Stellen: in 350 ms auf voller Geschwindigkeit, bildgenau.
                val ticker = launch {
                    var last = withFrameNanos { it }
                    val begin = last
                    while (true) {
                        withFrameNanos { now ->
                            val dt = (now - last) / 1e9f
                            last = now
                            val speed = FLAP_SPEED * ((now - begin) / 3.5e8f).coerceAtMost(1f)
                            for (i in 0 until FLAPS) if (pull.free[i]) pull.offsets[i].floatValue += dt * speed * flapPace(i)
                        }
                    }
                }
                // Mindestens eine gute Sekunde Geratter, und erst wenn fertig geladen ist.
                delay(FLAP_MIN_MS)
                snapshotFlow { refreshingNow }.first { !it }
                // Anhalten von links nach rechts: Jede Stelle blättert noch drei Blätter bis zu ihrem Zeichen,
                // das letzte fällt mit einem Tick.
                (0 until n).map { i ->
                    launch {
                        delay(i * FLAP_STOP_STAGGER_MS)
                        pull.free[i] = false
                        val from = pull.offsets[i].floatValue
                        val target = kotlin.math.floor(from) + 3f
                        pull.landing[i].intValue = target.toInt()
                        var ticked = false
                        // Gleichmäßig weiterblättern und stehen bleiben: Ein Blatt fällt, es federt nicht zurück.
                        animate(from, target, animationSpec = tween(((target - from) / FLAP_SPEED * 1_000).toInt().coerceAtLeast(60), easing = LinearEasing)) { v, _ ->
                            pull.offsets[i].floatValue = v
                            if (!ticked && v >= target - 0.05f) {
                                ticked = true
                                haptics.select()
                            }
                        }
                        // Der Buchstabe steht schon, das Kästchen um ihn verblasst.
                        pull.boxes[i].animateTo(0f, tween(FLAP_FADE_OUT_MS, delayMillis = 120, easing = FastOutSlowInEasing))
                    }
                }.joinAll()
                ticker.cancel()
                // Alles steht: zurück auf Blatt 0, sieht gleich aus (dort liegt ebenfalls der echte Buchstabe).
                for (i in 0 until FLAPS) {
                    pull.offsets[i].floatValue = 0f
                    pull.landing[i].intValue = 0
                }
            }
        }
    }
    // Gedehnt wird nur, solange der Finger zieht. Nach dem Loslassen federt die Pull-Anzeige unsichtbar zurück;
    // das soll das Widget nicht noch einmal aufgehen lassen. Erst wenn sie ganz oben ist, darf wieder gezogen werden.
    LaunchedEffect(Unit) {
        snapshotFlow { pullState.distanceFraction <= 0f && !refreshingNow }.collect { if (it) pull.released = false }
    }
    pull.fraction = { if (pull.released) 0f else pullState.distanceFraction }

    Scaffold(
        containerColor = Color.Transparent,
        // Bei durchsichtigem Hintergrund kann Compose die Textfarbe nicht ableiten, also sagen wir sie an.
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) { _ ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            state = pullState,
            // Kein Kreisel: Der Titel selbst ist die Ladeanzeige (siehe PullMotion).
            indicator = {},
            onRefresh = {
                pull.requested = true
                haptics.spin()
                list.refresh()
                viewModel.refreshUnread()
                viewModel.refreshCurrent(force = true)
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val stage by StageMode.on.collectAsStateWithLifecycle()
            if (stage) {
                // Bühnenmodus: nur das Widget, auf Magenta zum Freistellen.
                Box(Modifier.fillMaxSize().background(Color(0xFFFF00FF)).padding(top = top + 8.dp)) {
                    Header(unread, current, onSearch, onNotifications, onOpenFull = {})
                }
                return@PullToRefreshBox
            }
            val posts = (state as? PostListState.Content)?.posts.orEmpty()
            // Beim Start und beim Wechsel auf Home fährt die Linie vor; beim Scrollen und aus einer Fahrt zurück steht sie schon.
            val now = remember { visit }
            val rail = key(now) { rememberStagger() }
            LaunchedEffect(rail) {
                snapshotFlow { listState.isScrollInProgress }.first { it }
                rail.scrolled = true
            }
            // Beim Öffnen steht unter dem Titel erst der Netzplan. Aus ihm wächst die Linie, an der gleich die Fahrten hängen;
            // sind sie da, faltet er sich weg. Er wartet nur kurz und hält keine geladene Fahrt zurück.
            // Hinter dem Begrüßungsfilm sieht niemand diesen Auftritt: Dann steht die Seite gleich fertig da.
            val farewell = io.github.axon05.gleisbuch.app.ui.auth.LocalFarewell.current
            var planOn by rememberSaveable { mutableStateOf(!farewell.watching) }
            remember { if (planOn) rail.lag = START_LINE_MS; true }
            val loading = state is PostListState.Loading
            LaunchedEffect(loading) { if (!loading) { delay(START_PLAN_MS); planOn = false } }
            // Alle zwei Bilder eine Karte, bis der Bildschirm voll ist.
            var built by rememberSaveable { mutableStateOf(0) }
            // Erst der Netzplan, dann die Linie, dann die Karten mit ihren Bildern: nichts davon stört das andere.
            var planAlone by rememberSaveable { mutableStateOf(!farewell.watching) }
            LaunchedEffect(Unit) { if (planAlone) { delay(START_LINE_MS); planAlone = false } }
            LaunchedEffect(posts.isNotEmpty(), planAlone) {
                while (!planAlone && posts.isNotEmpty() && built < FIRST_CARDS) { snapshotFlow { farewell.cards }.first { it > built }; repeat(2) { androidx.compose.runtime.withFrameNanos {} }; built++ }
            }
            var settled by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(planOn) { if (!planOn) { delay(700); settled = true } }
            val leadColor: @Composable () -> Color = {
                current?.ride?.let { railColor(it.line, it.category, it.operator, current.color) } ?: posts.firstOrNull()?.let { feedColor(it) } ?: MaterialTheme.colorScheme.primary
            }
            // Scrollen ist eine Kamerafahrt an der Linie entlang (siehe FilmCamera).
            val camera = rememberFilmCamera(listState)
            CompositionLocalProvider(LocalFilmCamera provides camera) { LazyColumn(
                state = listState,
                // Randlos: Fotos gehen von Kante zu Kante, nur Kopfzeile und Hinweise haben Rand.
                contentPadding = PaddingValues(top = top + 4.dp, bottom = 120.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
                modifier = Modifier.fillMaxSize().filmLight(camera, FEED_X, AVATAR_Y, from = "lead") { it is String && it.startsWith("ride-") },
            ) {
                item(key = "header") {
                    // Über der Linie: Beim Ziehen wächst das Widget nach unten, und die Linie bleibt dahinter.
                    Box(Modifier.zIndex(1f)) {
                        CompositionLocalProvider(LocalPull provides pull) {
                            Header(unread, current, onSearch, onNotifications, onOpenFull = { onLiveRide(current?.statusId) })
                        }
                    }
                }
                // Aus dem Titel-Widget wächst die Linie des Feeds, während einer Fahrt in deren Farbe.
                item(key = "start") {
                    // Von Hand statt AnimatedVisibility: Im geteilten Layout (Lookahead) rechnen die Karten sonst schon mit der
                    // Endhöhe und springen vor, während der Plan noch steht.
                    val fold by animateFloatAsState(if (planOn) 1f else 0f, tween(620, easing = NavMorphEasing), label = "plan")
                    if (planOn || fold > 0f) Box(
                        Modifier.fillMaxWidth().height(START_PLAN * fold).clipToBounds().graphicsLayer { alpha = ((fold - 0.35f) / 0.65f).coerceIn(0f, 1f) },
                        contentAlignment = Alignment.BottomCenter,
                    ) { StartPlan(leadColor()) }
                }
                if (posts.isNotEmpty() || loading) item(key = "lead") { FeedLead(animateColorAsState(leadColor(), tween(500), label = "lead").value, rail) }
                postItems(
                    state = state,
                    list = list,
                    onAuthor = onAuthor,
                    empty = { CreateCard(onCheckin, onSearch) },
                    stagger = rail,
                    lead = leadColor,
                    glide = settled,
                    limit = if (built < FIRST_CARDS) built else Int.MAX_VALUE,
                )
            } }
            StatusBarScrim()
        }
    }
}

/** Was der Kopf über die laufende Fahrt weiß: die Fahrt selbst plus Linienfarbe, Punkte, Strecke. */
private data class HeaderRide(
    val ride: LiveRide,
    val statusId: Long?,
    val color: String? = null,
    val textColor: String? = null,
    val points: Int? = null,
    val distanceKm: Double? = null,
)

/** Von Träwelling kennen wir nur Ein- und Ausstieg; für Restzeit und Verspätung reicht das. */
private fun TrwlStatus.headerRide(): HeaderRide {
    val c = checkin
    fun stop(s: io.github.axon05.gleisbuch.shared.TrwlStopover, arrival: Boolean): LiveStop? {
        val planned = parseTime(if (arrival) s.arrivalPlanned ?: s.departurePlanned else s.departurePlanned ?: s.arrivalPlanned) ?: return null
        val real = parseTime(if (arrival) s.arrivalReal else s.departureReal)
        return LiveStop(s.station.name, planned, real, s.platform)
    }
    val stops = listOfNotNull(stop(c.origin, false), stop(c.destination, true))
    val ride = LiveRide(c.lineName, c.category, null, stops.ifEmpty { listOf(LiveStop(c.destination.station.name, kotlin.time.Clock.System.now())) }, c.operator?.name)
    return HeaderRide(ride, id, c.routeColor, c.routeTextColor, c.points, c.distance / 1000.0)
}

private fun LiveRide.headerRide() = HeaderRide(this, null, lineColor?.let { "%06X".format(it and 0xFFFFFF) }, points = points, distanceKm = distanceKm)

/** So lange bleibt der Netzplan nach dem Laden noch stehen, und so lange wartet die Linie auf ihn. */
private val START_PLAN = 250.dp

/** Mehr Karten passen auf keinen Bildschirm. */
private const val FIRST_CARDS = 6

private const val START_PLAN_MS = 700L
private const val START_LINE_MS = 450L

/** Der Start: Der Netzplan zeichnet sich unter dem Titel, unten führt die Linie in den Feed. */
@Composable
private fun StartPlan(line: Color) {
    Box(Modifier.fillMaxWidth().wrapContentHeight(Alignment.Bottom, unbounded = true).height(START_PLAN), contentAlignment = Alignment.BottomCenter) { CalmPlan(line, Modifier.size(236.dp)) }
}

@Composable
private fun Header(unread: Int, current: HeaderRide?, onSearch: () -> Unit, onNotifications: () -> Unit, onOpenFull: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(56.dp)) {
        // In jeder Ecke ein runder Knopf, genau dort, wo auf den anderen Seiten Zurück und Einstellungen sitzen.
        val side = 68.dp
        TitleWidget(
            ride = current,
            maxWidth = (maxWidth - side * 2).coerceAtLeast(140.dp),
            expandedWidth = maxWidth - 24.dp,
            onOpenFull = onOpenFull,
            modifier = Modifier.align(Alignment.Center),
        )
        // Im Bühnenmodus nur das Widget, ohne Knöpfe.
        if (!StageMode.on.collectAsStateWithLifecycle().value) {
            Box(Modifier.align(Alignment.CenterStart).padding(start = 12.dp)) { CornerButton(Icons.Filled.Search, stringResource(R.string.search_people), onClick = onSearch) }
            Box(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)) { CornerButton(Icons.Filled.Notifications, stringResource(R.string.notifications_title), badge = unread, onClick = onNotifications) }
        }
    }
}

/** Was der Titel gerade zeigt. Ohne Fahrt immer [BRAND]. */
private sealed interface TitlePage {
    data object Brand : TitlePage
    data object Autopilot : TitlePage
    data object Line : TitlePage
    data class NextStop(val name: String, val time: String, val platform: String?) : TitlePage
    data class Remaining(val minutes: Long) : TitlePage
    data class Delay(val minutes: Int) : TitlePage
    data class Speed(val kmh: Int) : TitlePage
    data class Points(val points: Int, val km: Double) : TitlePage
}

/** Eigenes Tempo, nur während einer Fahrt und nur, solange Home zu sehen ist: Sonst liefe das GPS für niemanden. */
@Composable
internal fun rememberSpeed(riding: Boolean, again: Int = 0): Int? {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val simulated by LiveRideState.simKmh.collectAsStateWithLifecycle()
    val measured by produceState<Int?>(null, riding, owner, again) {
        value = null
        if (riding) owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // Kommt zehn Sekunden nichts Neues, ist die letzte Zahl keine Auskunft mehr.
            context.speedKmh().collectLatest { value = it; delay(10_000); value = null }
        }
    }
    return if (riding) simulated ?: measured else null
}

/** Die Seite derselben Art wie [page]; gibt es sie nicht mehr, die erste. */
private fun List<TitlePage>.sameAs(page: TitlePage?): TitlePage = firstOrNull { it::class == page?.let { p -> p::class } } ?: first()

/** Die Seiten für den Augenblick [now]. Was es nicht gibt (keine Verspätung, kein Autopilot), fällt raus. */
private fun pagesFor(ride: HeaderRide, now: Instant, kmh: Int?): List<TitlePage> = buildList {
    val r = ride.ride
    if (r.autopilot) add(TitlePage.Autopilot)
    add(TitlePage.Line)
    // Tempo aus dem GPS, solange es eins gibt; im Tunnel fällt die Seite weg.
    if (kmh != null && !r.arrived(now)) add(TitlePage.Speed(kmh))
    val next = r.nextIndex(now)
    // Der nächste Halt nur, wenn es einer vor dem Ziel ist; das Ziel steht schon auf der Linien-Seite.
    if (next in 1 until r.stops.lastIndex) {
        val stop = r.stops[next]
        add(TitlePage.NextStop(stop.name, clockOf(stop.time), stop.platform))
    }
    if (!r.arrived(now) && !r.openEnd) add(TitlePage.Remaining((r.remaining(now).inWholeSeconds + 59) / 60))
    val delay = r.destination.delayMinutes
    if (delay > 0) add(TitlePage.Delay(delay))
    if (ride.points != null && ride.distanceKm != null && ride.points > 0) add(TitlePage.Points(ride.points, ride.distanceKm))
    add(TitlePage.Brand)
}

/**
 * Der Titel ist das Widget. Ohne Fahrt steht dort "Gleisbuch", exakt wie immer. Fährt man, zieht sich
 * eine Linie einmal um den Titel, die Box füllt sich, und der Inhalt blendet reihum über: Autopilot,
 * Linie, nächster Halt, Restzeit, Verspätung, Punkte, Gleisbuch. Wie eine Zugzielanzeige, nur pünktlich.
 */
@Composable
private fun TitleWidget(
    ride: HeaderRide?,
    maxWidth: androidx.compose.ui.unit.Dp,
    expandedWidth: androidx.compose.ui.unit.Dp,
    onOpenFull: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Erster Tipp klappt auf, daneben tippen klappt zu, zweiter Tipp öffnet die große Ansicht.
    var expanded by remember { mutableStateOf(false) }
    var collapsedSize by remember { mutableStateOf(IntSize.Zero) }
    var collapsedY by remember { mutableFloatStateOf(0f) }
    // Liegt das Popup schon sichtbar darüber? Erst dann wird die kleine Box unsichtbar.
    var covered by remember { mutableStateOf(false) }
    if (ride == null) expanded = false
    // Die letzte Fahrt merken: Endet sie, löst sich ihre Seite noch Zeichen für Zeichen auf. Ohne die Daten
    // stünde die Box sofort leer da. Ein Zug verschwindet auch nicht vom Gleis, er fährt aus.
    var lastRide by remember { mutableStateOf(ride) }
    if (ride != null) lastRide = ride
    val onClick = { expanded = true }
    val riding = ride != null
    // Uhr für Restzeit und nächsten Halt.
    var now by remember { mutableStateOf(kotlin.time.Clock.System.now()) }
    LaunchedEffect(riding) {
        while (riding) {
            now = kotlin.time.Clock.System.now()
            delay(1_000)
        }
    }
    val kmh = rememberSpeed(riding)
    // Simulation läuft im Zeitraffer: dann gilt deren Uhr, sonst die echte.
    val pages = if (ride == null) listOf(TitlePage.Brand) else pagesFor(ride, LiveRideState.clock(now), kmh)
    // Gemerkt wird die Art der Seite, nicht ihre Nummer: Fällt unterwegs eine weg, springt der Titel nicht.
    var current by remember { mutableStateOf<TitlePage?>(null) }
    val latest by rememberUpdatedState(pages)
    // Intro beim Start einer Fahrt: Box zeichnet sich um "Gleisbuch", der Schriftzug bleibt kurz stehen,
    // dann blendet er zur ersten Seite (Autopilot) hoch. Erst danach wechseln die Seiten.
    var intro by remember { mutableStateOf(false) }
    LaunchedEffect(riding) {
        current = null
        if (!riding) {
            intro = false
            return@LaunchedEffect
        }
        intro = true
        // Umriss 700 ms, Füllung bis 900 ms, dann 900 ms stehen lassen.
        delay(1_800)
        intro = false
        while (true) {
            // Blende dauert gut 3 Sekunden, danach bleibt die Seite stehen: Linie länger, der Rest kürzer.
            delay(when (latest.sameAs(current)) { TitlePage.Line -> 7_500; is TitlePage.Speed -> 10_000; else -> 6_000 })
            current = latest[(latest.indexOf(latest.sameAs(current)) + 1) % latest.size]
        }
    }
    val page = if (intro) TitlePage.Brand else pages.sameAs(current)
    if (expanded && ride != null && collapsedSize != IntSize.Zero) {
        ExpandedRide(
            ride, page, kmh,
            collapsed = { collapsedSize },
            anchorY = { collapsedY },
            width = expandedWidth,
            onShown = { covered = true },
            onOpenFull = { expanded = false; covered = false; onOpenFull() },
            onClosed = { expanded = false; covered = false },
        )
    }

    // Box: Umriss läuft einmal herum (0 → 1), danach blendet die Fläche ein.
    // Am Ende der Fahrt erst die Schrift auflösen lassen (900 ms), dann die Box: erst Fläche, dann Umriss rückwärts.
    val trace by animateFloatAsState(if (riding) 1f else 0f, tween(if (riding) 700 else 400, delayMillis = if (riding) 0 else 950, easing = FastOutSlowInEasing), label = "trace")
    val fill by animateFloatAsState(if (riding) 1f else 0f, tween(if (riding) 350 else 250, delayMillis = if (riding) 550 else 750), label = "fill")
    // Beschnitten und gepolstert bleibt, solange die Box noch zu sehen ist.
    val boxed = riding || trace > 0f
    val outline = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainer
    val radius = 14.dp
    val shape = RoundedCornerShape(radius)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) PRESS_SCALE else 1f, pressSpring(), label = "press")
    // Während es offen ist, liegt das Aufgeklappte genau darüber; das kleine bleibt als Platzhalter stehen.
    // Sofort weg, wenn das Popup darüber liegt, und erst nach dem Zuklappen zurück: Es gibt immer nur eine Box.
    val hidden = if (covered) 0f else 1f
    val pullMotion = LocalPull.current
    val farewell = io.github.axon05.gleisbuch.app.ui.auth.LocalFarewell.current
    Box(
        modifier
            .graphicsLayer {
                // Mit Fahrt zieht das Widget mit: etwas höher, kaum breiter. Ohne Fahrt macht das der Schriftzug.
                val p = if (riding) pullMotion.fraction().coerceIn(0f, 1.4f) else 0f
                scaleX = press * (1f + 0.03f * p)
                scaleY = press * (1f + 0.12f * p)
                translationY = 6.dp.toPx() * p
                alpha = hidden
            }
            .onSizeChanged { collapsedSize = it }
            .onGloballyPositioned { collapsedY = it.positionInRoot().y; farewell.title = it.boundsInRoot(); farewell.titled = !riding }
            .widthIn(max = maxWidth)
            .height(44.dp)
            // Nur mit Fahrt beschneiden: Ohne Box darf sich der Schriftzug beim Ziehen über den Rand biegen.
            .then(if (boxed) Modifier.clip(shape) else Modifier)
            .drawBehind {
                val r = radius.toPx()
                if (fill > 0f) drawRoundRect(surface.copy(alpha = surface.alpha * fill), cornerRadius = CornerRadius(r))
                if (trace > 0f) {
                    val stroke = 1.dp.toPx()
                    val path = androidx.compose.ui.graphics.Path().apply {
                        addRoundRect(RoundRect(stroke / 2, stroke / 2, size.width - stroke / 2, size.height - stroke / 2, CornerRadius(r)))
                    }
                    // Den Umriss nur bis [trace] zeichnen: Er läuft von oben Mitte einmal herum.
                    val measure = androidx.compose.ui.graphics.PathMeasure().apply { setPath(path, false) }
                    val part = androidx.compose.ui.graphics.Path()
                    measure.getSegment(0f, measure.length * trace, part, true)
                    drawPath(part, outline, style = Stroke(stroke))
                }
            }
            .clickable(enabled = riding, interactionSource = interaction, indication = ripple(), onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = page,
            // Neue Minute, nächster Halt: dieselbe Seite. Dann klappen nur die Stellen, die sich ändern (siehe PullTitle).
            contentKey = { it::class },
            transitionSpec = {
                // Die Seiten selbst blenden nichts: Das machen die Zeichen einzeln (siehe RevealText).
                // Hier ändert sich nur die Breite der Box: Größer wird sie gleich, kleiner erst, wenn die letzten Zeichen
                // der alten Seite weg sind, sonst schnitte sie die ab.
                EnterTransition.None togetherWith ExitTransition.None using
                    SizeTransform(clip = false) { old, new -> tween(750, delayMillis = if (new.width > old.width) 120 else 560, easing = MorphEasing) }
            },
            contentAlignment = Alignment.Center,
            label = "title",
        ) { shown ->
            // Fortschritt dieser Seite: 0 unsichtbar, 1 ganz da. Erst lösen sich die alten Zeichen nacheinander
            // auf, dann bauen sich die neuen nacheinander auf. Langsam, wie ein Fallblattanzeiger mit Geduld.
            val reveal by transition.animateFloat(
                transitionSpec = {
                    // Beide laufen von links nach rechts: Die alte Seite räumt ihre Stellen, die neue rückt dicht dahinter
                    // nach. So ist der Titel nie leer, und trotzdem liegt nie Altes auf Neuem.
                    if (targetState == EnterExitState.Visible) tween(1_300, delayMillis = 330, easing = LinearEasing) else tween(800, easing = LinearEasing)
                },
                label = "reveal",
            ) { if (it == EnterExitState.Visible) 1f else 0f }
            CompositionLocalProvider(LocalReveal provides reveal, LocalLeaving provides (transition.targetState == EnterExitState.PostExit)) {
            Row(
                Modifier.height(44.dp).padding(horizontal = if (shown == TitlePage.Brand && !riding) 0.dp else 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TitlePageContent(shown, ride ?: lastRide)
            }
            }
        }
    }
}

/** Zeiten des Morphs in ms (Form: MORPH_OPEN/MORPH_CLOSE aus Morph.kt). Kleiner Inhalt löst sich in den ersten 450 auf, großer baut sich danach auf. */
private const val SMALL_OUT = 450
private const val BIG_IN = 1_500

/**
 * Das aufgeklappte Widget: liegt als Popup genau über dem Titel und morpht aus der kleinen Box in die
 * große. Breite, Höhe und Ecken laufen auf einer Kurve, der kleine Inhalt löst sich Zeichen für Zeichen
 * auf, der große baut sich Zeichen für Zeichen auf. Daneben tippen läuft alles rückwärts.
 */
@Composable
private fun ExpandedRide(
    ride: HeaderRide,
    page: TitlePage,
    kmh: Int?,
    collapsed: () -> IntSize,
    /** Oberkante der kleinen Box im Wurzel-Layout. */
    anchorY: () -> Float,
    width: androidx.compose.ui.unit.Dp,
    onShown: () -> Unit,
    onOpenFull: () -> Unit,
    onClosed: () -> Unit,
) {
    var now by remember { mutableStateOf(LiveRideState.clock(kotlin.time.Clock.System.now())) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LiveRideState.clock(kotlin.time.Clock.System.now())
            delay(1_000)
        }
    }
    // Drei Zeitachsen: Form (mit Kurve), kleiner Inhalt raus, großer Inhalt rein (beide gleichmäßig,
    // damit die Zeichen in festem Takt kommen und gehen).
    val morph = remember { Animatable(0f) }
    val small = remember { Animatable(1f) }
    val big = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        // Erst wenn das Popup ein Bild gezeichnet hat, darf die kleine Box darunter verschwinden. Sonst blitzt ein leeres Bild.
        // Ein Bild warten, bis die Ebene gezeichnet ist; erst dann verschwindet die kleine Box darunter.
        withFrameNanos { }
        withFrameNanos { }
        onShown()
        launch { morph.animateTo(1f, tween(MORPH_OPEN, easing = MorphEasing)) }
        launch { small.animateTo(0f, tween(SMALL_OUT, easing = LinearEasing)) }
        launch { big.animateTo(1f, tween(BIG_IN, delayMillis = SMALL_OUT, easing = LinearEasing)) }
    }
    val close: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                // Rückwärts: großer Inhalt geht, Form schrumpft, kleiner Inhalt kommt zum Schluss zurück.
                big.stop()
                launch { big.animateTo(0f, tween(600, easing = LinearEasing)) }
                launch { small.animateTo(1f, tween(SMALL_OUT, delayMillis = MORPH_CLOSE - SMALL_OUT, easing = LinearEasing)) }
                morph.animateTo(0f, tween(MORPH_CLOSE, delayMillis = 250, easing = MorphEasing))
                onClosed()
            }
        }
    }
    val r = ride.ride
    // Linie, Fahrzeug und nächster Halt in der Farbe des Linienschilds.
    val line = railColor(r.line, r.category, r.operator, ride.color, ride.textColor)
    val surface = MaterialTheme.colorScheme.surfaceContainer
    val outline = MaterialTheme.colorScheme.outlineVariant
    // Kein Popup-Fenster: Das hätte eigene Koordinaten (unter der Statusleiste), und die Box rutschte.
    // Stattdessen die Ebene über der App im selben Fenster, Nullpunkt oben links wie die kleine Box.
    BackHandler(onBack = close)
    val host = LocalOverlayHost.current
    val body: @Composable () -> Unit = {
        val m = morph.value
        val stage by StageMode.on.collectAsStateWithLifecycle()
        val shape = RoundedCornerShape(lerp(14.dp, 26.dp, m))
        // Schleier über dem Feed: Er dunkelt mit dem Morph ab, und ein Tipp darauf schließt.
        Box(
            Modifier.fillMaxSize()
                .background(Color.Black.copy(alpha = if (stage) 0f else 0.45f * m))
                .clickable(interactionSource = null, indication = null, onClick = close),
        ) {
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(0, anchorY().toInt()) }
                // Gleiche Fläche und gleicher Rand wie die kleine Box: Es ist dieselbe, nur größer.
                .clip(shape)
                .background(surface)
                .border(1.dp, outline, shape)
                // Erst wenn es ganz offen ist, öffnet ein Tipp die große Ansicht. Vorher war es nur der Tipp zum Aufklappen.
                .clickable(interactionSource = null, indication = null) { if (morph.value > 0.97f && !closing) onOpenFull() }
                .layout { measurable, _ ->
                    val full = width.roundToPx()
                    val placeable = measurable.measure(Constraints.fixedWidth(full))
                    // Immer zur aktuellen Größe der kleinen Box zurück, auch wenn die inzwischen eine andere Seite zeigt.
                    val from = collapsed()
                    val w = lerp(from.width.toFloat(), full.toFloat(), m).toInt()
                    val h = lerp(from.height.toFloat(), placeable.height.toFloat(), m).toInt()
                    layout(w, h) { placeable.place((w - full) / 2, 0) }
                },
        ) {
            // Groß: baut sich auf, sobald genug Platz da ist.
            CompositionLocalProvider(LocalReveal provides big.value) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(transportIcon(r.category), contentDescription = null, modifier = Modifier.size(18.dp).reveal(0f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Box(Modifier.reveal(0.03f)) { LineBadge(r.line.ifBlank { "?" }, ride.color, ride.textColor, r.category, r.operator) }
                        RevealText("→ ${r.destination.name}", MaterialTheme.typography.titleMedium, from = 0.08f, modifier = Modifier.weight(1f))
                        if (r.autopilot) Icon(Icons.Filled.AutoMode, contentDescription = stringResource(R.string.header_autopilot), tint = AutopilotGreen, modifier = Modifier.size(20.dp).reveal(0.2f))
                    }
                    Row(verticalAlignment = Alignment.Bottom) {
                        val goal = r.target(now)
                        val minutes = ((goal.time - now).inWholeSeconds + 59) / 60
                        RevealText(
                            if (r.arrived(now)) stringResource(R.string.en_route_arrived) else stringResource(R.string.header_minutes, minutes),
                            MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black),
                            from = 0.1f, color = io.github.axon05.gleisbuch.app.ui.components.legibleLine(line),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.padding(bottom = 4.dp)) {
                            RevealText(if (r.openEnd) stringResource(R.string.live_to_stop, goal.name) else stringResource(R.string.live_arrival, clockOf(goal.time)), MaterialTheme.typography.labelLarge, from = 0.18f)
                            val late = goal.delayMinutes
                            if (late > 0) RevealText("+$late ${stringResource(R.string.header_delay)}", MaterialTheme.typography.labelMedium, from = 0.22f, color = MaterialTheme.colorScheme.error)
                        }
                        if (kmh != null) {
                            Spacer(Modifier.weight(1f))
                            Column(Modifier.padding(bottom = 4.dp), horizontalAlignment = Alignment.End) {
                                RevealText(stringResource(R.string.header_kmh, kmh), MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"), from = 0.2f)
                                RevealText(stringResource(R.string.header_speed), MaterialTheme.typography.labelMedium, from = 0.24f, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    StopProgress(r, now, line, Modifier.fillMaxWidth().reveal(0.15f))
                    // Die nächsten drei Halte; der erste hervorgehoben.
                    val next = r.nextIndex(now)
                    r.stops.drop(next).take(3).forEachIndexed { k, stop ->
                        val from = 0.2f + k * 0.06f
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(if (k == 0) 10.dp else 8.dp).reveal(from).clip(CircleShape)
                                    .background(if (k == 0) line else MaterialTheme.colorScheme.outline),
                            )
                            Spacer(Modifier.width(10.dp))
                            RevealText(
                                stop.name,
                                if (k == 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                                from = from,
                                modifier = Modifier.weight(1f),
                            )
                            stop.platform?.let {
                                RevealText(stringResource(R.string.live_platform, it), MaterialTheme.typography.labelMedium, from = from + 0.05f, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(10.dp))
                            }
                            RevealText(
                                clockOf(stop.time),
                                MaterialTheme.typography.labelLarge,
                                from = from + 0.08f,
                                color = if (stop.delayMinutes > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    RevealText(
                        stringResource(R.string.header_tap_again),
                        MaterialTheme.typography.labelSmall,
                        from = 0.3f,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
            }
            // Klein: der Inhalt, der eben noch im Titel stand, löst sich am Anfang des Morphs auf.
            CompositionLocalProvider(LocalReveal provides small.value) {
                Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    TitlePageContent(page, ride)
                }
            }
        }
        }
    }
    DisposableEffect(host) {
        host.content = body
        onDispose { if (host.content === body) host.content = null }
    }
}

/**
 * Fortschritt wie in der Live-Benachrichtigung: Abschnitte so lang wie ihre Fahrzeit, Halte als Punkte
 * (verspätete gelb), das Verkehrsmittel fährt als runde Marke mit.
 */
@Composable
internal fun StopProgress(ride: LiveRide, now: Instant, line: Color, modifier: Modifier = Modifier, /** Stand nach Standort statt nach der Uhr. */ units: Int? = null) {
    val lengths = ride.sectionLengths()
    val total = lengths.sum().coerceAtLeast(1)
    val target = (units ?: ride.progressUnits(now)).toFloat() / total
    val fraction by animateFloatAsState(target, progressSpring(), label = "progress")
    // Beim Aufklappen wächst die Linie von links, die Halte ploppen auf, wenn sie dort ist.
    val grown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(350); grown.animateTo(1f, tween(900, easing = MorphEasing)) }
    val canvas = MaterialTheme.colorScheme.surfaceContainer
    val muted = MaterialTheme.colorScheme.outlineVariant
    val late = Color(0xFFFFC94D)
    val next = ride.nextIndex(now)
    BoxWithConstraints(modifier.height(26.dp)) {
        val widthPx = constraints.maxWidth.toFloat()
        Canvas(Modifier.fillMaxSize()) {
            val y = size.height / 2
            val stroke = 4.dp.toPx()
            val gap = 5.dp.toPx()
            val dot = 7.dp.toPx()
            var x = 0f
            val tip = size.width * grown.value
            lengths.forEachIndexed { i, len ->
                val w = size.width * len / total
                val start = x + if (i == 0) 0f else gap
                val end = x + w - if (i == lengths.lastIndex) 0f else gap
                // Gefahrener Teil in Linienfarbe, der Rest gedämpft.
                val split = (size.width * fraction).coerceIn(start, end)
                if (minOf(split, tip) > start) drawLine(line, Offset(start, y), Offset(minOf(split, tip), y), stroke, StrokeCap.Round)
                if (minOf(end, tip) > split) drawLine(line.copy(alpha = 0.3f), Offset(split, y), Offset(minOf(end, tip), y), stroke, StrokeCap.Round)
                x += w
                if (i < lengths.lastIndex) {
                    val stop = ride.stops[i + 1]
                    val c = when {
                        stop.delayMinutes >= 3 -> late
                        i + 1 < next -> line
                        else -> line.copy(alpha = 0.6f).compositeOver(muted)
                    }
                    val pop = ((tip - x) / (dot * 4)).coerceIn(0f, 1f)
                    val radius = dot * 0.62f * (pop + 0.3f * kotlin.math.sin(pop * Math.PI.toFloat()))
                    if (pop > 0f) {
                        drawCircle(canvas, radius + 1.5.dp.toPx() * pop, Offset(x, y))
                        drawCircle(if (i + 1 < next) Color.White else canvas, radius, Offset(x, y))
                        drawCircle(c, radius, Offset(x, y), style = Stroke(1.8.dp.toPx()))
                    }
                }
            }
        }
        // Deine eigene Fahrt: Auf der Linie sitzt dein Profilbild, ohne Bild das Fahrzeug.
        val face = LocalMyAvatar.current
        val marker = if (face != null) 26.dp else 24.dp
        val place = Modifier
            .offset { IntOffset((widthPx * minOf(fraction, grown.value) - marker.toPx() / 2).toInt().coerceIn(0, (widthPx - marker.toPx()).toInt()), 0) }
            .align(Alignment.CenterStart)
        if (face != null) FaceMarker(face, line, marker, place)
        else Box(place.size(marker).clip(CircleShape).background(line), contentAlignment = Alignment.Center) {
            Icon(transportIcon(ride.category), contentDescription = null, modifier = Modifier.size(15.dp), tint = readableColor(line))
        }
    }
}

private fun readableColor(background: Color): Color =
    Color(readableOn(0xFF000000 or ((background.value shr 32).toLong() and 0xFFFFFF)))

/** Wie weit die aktuelle Seite des Titels eingeblendet ist, 0 bis 1. */
internal val LocalReveal = compositionLocalOf { 1f }

/** Die Seite geht gerade: Dann verschwindet zuerst, was links steht. */
private val LocalLeaving = compositionLocalOf { false }

/** Höchstens so viele Stellen (Buchstaben im Titel). */
private const val FLAPS = 16
/** Blätter pro Sekunde und Stelle. */
private const val FLAP_SPEED = 13f
private const val FLAP_MIN_MS = 1_000L
private const val FLAP_STOP_STAGGER_MS = 110L
private const val FLAP_FADE_IN_MS = 380
private const val FLAP_FADE_OUT_MS = 520
/** So viele Blätter fallen, wenn der Titel die Seite wechselt. */
private const val FLAPS_PER_PAGE = 4
/** Ändert sich nur ein Zeichen: so viele Blätter fallen in dieser Zeit (ms). */
private const val TURN_FLAPS = 3
private const val TURN_MS = 620

/** Jede Stelle blättert etwas anders schnell (80 bis 120 %), sonst klappte die ganze Tafel im Gleichschritt. */
private fun flapPace(slot: Int): Float = 0.8f + 0.4f * ((slot * 37 + 11) % 9) / 8f

/**
 * Zustand der Ladeanzeige. Die Werte ändern sich jedes Bild, gelesen werden sie nur im Zeichnen:
 * So setzt sich nichts neu zusammen, es wird nur neu gemalt.
 */
internal class PullMotion {
    /** Ziehweg (fürs Widget mit Fahrt: Es dehnt sich mit). */
    var fraction: () -> Float = { 0f }
    /** Blatt jeder Stelle; 0 = steht auf dem echten Buchstaben. */
    val offsets = List(FLAPS) { mutableFloatStateOf(0f) }
    /** Auf welchem Blatt der echte Buchstabe steht; auf allen anderen stehen fremde. */
    val landing = List(FLAPS) { mutableIntStateOf(0) }
    /** Deckkraft des Kästchens jeder Stelle: blendet vor dem Blättern ein und erst danach wieder aus. */
    val boxes = List(FLAPS) { Animatable(0f) }
    /** Stelle blättert frei (noch nicht angehalten). */
    val free = BooleanArray(FLAPS)
    /** Der Nutzer hat runtergezogen und losgelassen: Blättern an. */
    var requested by mutableStateOf(false)
    /** Seit dem Loslassen, bis die Pull-Anzeige wieder ganz oben ist: kein Dehnen mehr. */
    var released by mutableStateOf(false)
    /** Wie viele Buchstaben der Titel hat; setzt der Titel selbst. */
    var slotCount = 0
}

internal val LocalPull = compositionLocalOf { PullMotion() }

/** Was auf den Blättern steht. Groß für den großen Anfangsbuchstaben, sonst klein. */
private const val FLAP_UPPER = "ABDEFGHKLMNPRSTUWZ"
private const val FLAP_LOWER = "abcdefghiklmnoprstuz"
private const val FLAP_DIGITS = "0123456789"
/** Schmale Stellen (das "l" und "i" in Gleisbuch) blättern nur durch schmale Buchstaben, breite passten nicht darauf. */
private const val FLAP_NARROW = "iljtfr"

/** Die Blätter der Stelle für [c]: Ziffern blättern durch Ziffern (Uhrzeit, Minuten, Punkte), Buchstaben durch Buchstaben. */
private fun flapPool(c: Char): String? = when {
    c.isDigit() -> FLAP_DIGITS
    c.isUpperCase() -> FLAP_UPPER
    c in FLAP_NARROW -> FLAP_NARROW
    c.isLetter() -> FLAP_LOWER
    else -> null // Doppelpunkt, Plus, Leerzeichen: fest aufgemalt, wie auf der echten Tafel.
}

/** Fremdes Zeichen auf Blatt [cell] der Stelle [slot]: fest pro Blatt, damit nichts flackert. */
private fun flapGlyph(slot: Int, cell: Int, pool: String): Char {
    val h = (cell * 7919 + slot * 104_729) xor (cell * cell * 31)
    return pool[Math.floorMod(h, pool.length)]
}

/**
 * Titeltext als Fallblattanzeige: Jedes Zeichen ist eine Stelle mit waagrecht geteilten Blättern. Steht sie, sieht man
 * nur das Zeichen; blättert sie, erscheint ihr Kästchen, die obere Hälfte klappt nach vorn herunter und gibt das
 * nächste Zeichen frei. So wird geladen, und so wechselt der Titel von Seite zu Seite. [from]: Beginn wie bei RevealText.
 */
@Composable
internal fun PullTitle(text: String, plain: TextStyle, from: Float = 0f, color: Color = Color.Unspecified, turnMs: Int = TURN_MS, /** Tafel erst ganz einblenden, dann klappen, dann ausblenden. */ board: Boolean = false) {
    // Alle Ziffern gleich breit: Klappt eine um, wandern die übrigen nicht.
    val style = remember(plain) { plain.copy(fontFeatureSettings = "tnum") }
    val pull = LocalPull.current
    val progress = LocalReveal.current
    val leaving = LocalLeaving.current
    val base = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    val leaf = MaterialTheme.colorScheme.surfaceContainerHighest
    val axis = MaterialTheme.colorScheme.background
    val n = text.length
    SideEffect { pull.slotCount = n }
    // Alle Zeichen einmal vermessen, nicht in jedem Bild.
    val measurer = rememberTextMeasurer()
    val glyphs = remember(style, text) {
        // Reine Zahlen brauchen nur Ziffern auf den Blättern, das spart das Vermessen der Buchstaben.
        ((if (text.any { it.isLetter() }) FLAP_UPPER + FLAP_LOWER + FLAP_NARROW else "") + FLAP_DIGITS + text).toSet().associateWith { measurer.measure(it.toString(), style.copy(color = Color.Unspecified)) }
    }
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { opened = true }
    Row(verticalAlignment = Alignment.CenterVertically) {
        // Gezählt wird von rechts: Aus "10 Min." wird "9 Min.", und nur die Zahl klappt, nicht das ganze Wort.
        text.forEachIndexed { i, c -> key(n - i) {
            // [stands] ist das Zeichen, das gerade steht. Weicht c davon ab, klappt diese eine Stelle dorthin.
            // Kommt eine Stelle dazu (aus 99 wird 100), klappt sie aus dem leeren Blatt.
            var stands by remember { mutableStateOf(if (board && progress >= 1f && opened) ' ' else c) }
            val turn = remember { Animatable(1f) }
            LaunchedEffect(c) {
                if (c == stands) return@LaunchedEffect
                turn.snapTo(0f)
                turn.animateTo(1f, tween(turnMs, easing = LinearEasing))
                stands = c
                turn.snapTo(1f)
            }
            Text(
                c.toString(),
                style = style,
                maxLines = 1,
                color = base,
                modifier = Modifier.drawWithContent {
                    val shown = charAlpha(progress, from, i, n, leaving)
                    val pool = flapPool(c)
                    val pulled = if (i < FLAPS) pull.offsets[i].floatValue else 0f
                    when {
                        pool == null -> if (shown > 0f) drawText(glyphs.getValue(c), color = base.copy(alpha = base.alpha * shown))
                        // Seitenwechsel: von leer über drei fremde Blätter zum Zeichen, beim Gehen rückwärts.
                        shown < 1f -> {
                            // Erstes Viertel einblenden, letztes ausblenden; geblättert wird, bis das Zeichen steht.
                            val o = (if (board) fallen(shown) else (shown / 0.75f).coerceAtMost(1f)) * FLAPS_PER_PAGE
                            flap(o, minOf(1f, shown * 4f, (1f - shown) * 4f), leaf, axis, base) { k ->
                                if (k <= 0) null else glyphs[if (k >= FLAPS_PER_PAGE) c else flapGlyph(i, k, pool)]
                            }
                        }
                        c != stands -> {
                            val t = if (turn.value >= 1f) 0f else turn.value
                            flap((if (board) fallen(t) else t) * TURN_FLAPS, if (board) minOf(1f, t * 4f, (1f - t) * 4f) else minOf(1f, t * 5f, (1f - t) * 5f), leaf, axis, base) { k ->
                                glyphs[if (k <= 0) stands else if (k >= TURN_FLAPS) c else flapGlyph(i, k, pool)]
                            }
                        }
                        pulled != 0f -> {
                            val landing = pull.landing[i].intValue
                            flap(pulled, pull.boxes[i].value, leaf, axis, base) { k -> glyphs[if (k == landing) c else flapGlyph(i, k, pool)] }
                        }
                        else -> drawContent()
                    }
                },
            )
        } }
    }
}

/** Wie weit die Blätter gefallen sind: nichts, solange das Kästchen ein- oder ausblendet. */
private fun fallen(t: Float): Float = ((t - 0.25f) / 0.5f).coerceIn(0f, 1f)

/**
 * Eine Stelle der Tafel bei Blatt [o]: 2.3 heißt, Blatt 2 klappt gerade zu 30 % auf Blatt 3 um. Oben liegt schon das
 * neue Zeichen, unten noch das alte; davor fällt das Blatt, erst mit der alten oberen Hälfte, dann mit der neuen unteren.
 * [box] ist die Deckkraft des Kästchens: Es verschwindet, wenn die Anzeige steht.
 */
private fun DrawScope.flap(o: Float, box: Float, leaf: Color, axis: Color, ink: Color, glyph: (Int) -> TextLayoutResult?) {
    val cell = kotlin.math.floor(o).toInt()
    // Das Blatt löst sich zögernd und fällt dann: Schwerkraft statt Motor.
    val fall = (o - cell).let { it * it }
    val old = glyph(cell)
    val new = glyph(cell + 1)
    val w = size.width
    val h = size.height
    val mid = h / 2f
    val alpha = box.coerceIn(0f, 1f)
    /** Eine Hälfte, gestaucht um [turn] (1 liegt flach an, 0 steht nach vorn). [from] bis [to]: der sichtbare Streifen. */
    fun half(layout: TextLayoutResult?, turn: Float, from: Float, to: Float) {
        if (to - from < 0.5f) return
        clipRect(-w * 0.15f, from, w * 1.15f, to) {
            scale(1f, turn, Offset(w / 2f, mid)) {
                drawRoundRect(leaf.copy(alpha = leaf.alpha * alpha), Offset(0.5.dp.toPx(), 2.dp.toPx()), Size(w - 1.dp.toPx(), h - 4.dp.toPx()), CornerRadius(3.dp.toPx()))
                if (layout != null) {
                    val squeeze = (w * 1.05f / layout.size.width).coerceAtMost(1f)
                    scale(squeeze, 1f, Offset(w / 2f, mid)) {
                        // Schräg stehende Blätter bekommen weniger Licht.
                        drawText(layout, color = ink.copy(alpha = ink.alpha * (0.45f + 0.55f * turn)), topLeft = Offset((w - layout.size.width) / 2f, (h - layout.size.height) / 2f))
                    }
                }
            }
        }
    }
    // Jede Hälfte nur dort, wo das fallende Blatt sie nicht verdeckt: Das Kästchen darf durchscheinen, ohne dass
    // ein zweiter Buchstabe durchscheint.
    val up = (1f - fall * 2f).coerceIn(0f, 1f)
    val down = (fall * 2f - 1f).coerceIn(0f, 1f)
    half(new, 1f, 0f, mid - mid * up)
    if (up > 0f) half(old, up, mid - mid * up, mid)
    if (down > 0f) half(new, down, mid, mid + mid * down)
    half(old, 1f, mid + mid * down, h)
    drawLine(axis.copy(alpha = alpha * 0.9f), Offset(0f, mid), Offset(w, mid), 1.dp.toPx())
}

/**
 * Sichtbarkeit eines Zeichens: Jedes Teil beginnt bei [from], die Zeichen darin folgen nacheinander.
 * So läuft das Einblenden von links nach rechts über die Seite. Beim Zuklappen läuft es rückwärts, beim Seitenwechsel
 * ([leaving]) ebenfalls von links nach rechts.
 */
private fun charAlpha(progress: Float, from: Float, index: Int, count: Int, leaving: Boolean = false): Float {
    val at = from + 0.35f * index / count.coerceAtLeast(1)
    return if (leaving) 1f - ((1f - progress - at) / 0.3f).coerceIn(0f, 1f) else ((progress - at) / 0.3f).coerceIn(0f, 1f)
}

/** Text, der Zeichen für Zeichen erscheint. Ein einziges Text-Element, damit die Laufweite stimmt. */
@Composable
private fun RevealText(
    text: String,
    style: TextStyle,
    from: Float,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
    /** Passt der Text nicht, läuft er einmal durch, nachdem er sich aufgebaut hat (z. B. "Nächster Halt · Gl. 2"). */
    scrollOnce: Boolean = false,
) {
    val progress = LocalReveal.current
    val leaving = LocalLeaving.current
    val base = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    val shown = buildAnnotatedString {
        text.forEachIndexed { i, c ->
            withStyle(SpanStyle(color = base.copy(alpha = base.alpha * charAlpha(progress, from, i, text.length, leaving)))) { append(c) }
        }
    }
    if (scrollOnce) {
        // Erst wenn der Text ganz da ist: einmal zum Ende und zurück zum Anfang, dann Ruhe.
        PingPongScroll(enabled = progress >= 1f, modifier = modifier) {
            Text(shown, style = style, maxLines = 1, softWrap = false)
        }
    } else {
        Text(shown, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
    }
}

/**
 * Zu breiter Inhalt fährt einmal vom Anfang zum Ende, hält kurz, und fährt zurück. Wie ein Zugzielanzeiger,
 * der den langen Bahnhofsnamen zeigt und dann wieder den Anfang. Passt der Inhalt, passiert nichts.
 */
@Composable
private fun PingPongScroll(enabled: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val offset = remember { Animatable(0f) }
    var overflow by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    LaunchedEffect(enabled, overflow) {
        // Nur scrollen, wenn wirklich etwas abgeschnitten ist (ein paar Pixel Rundung zählen nicht).
        if (!enabled || overflow <= with(density) { 4.dp.toPx() }) {
            offset.snapTo(0f)
            return@LaunchedEffect
        }
        // 40 dp pro Sekunde, mindestens 600 ms: lesbar, nicht hektisch.
        val ms = (overflow / with(density) { 40.dp.toPx() } * 1000).toInt().coerceAtLeast(600)
        delay(900)
        offset.animateTo(-overflow.toFloat(), tween(ms, easing = FastOutSlowInEasing))
        delay(800)
        offset.animateTo(0f, tween(ms, easing = FastOutSlowInEasing))
    }
    Layout(content, modifier.clipToBounds()) { measurables, constraints ->
        val placeable = measurables.first().measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
        val width = placeable.width.coerceAtMost(constraints.maxWidth)
        overflow = placeable.width - width
        layout(width, placeable.height) { placeable.placeRelative(offset.value.toInt(), 0) }
    }
}

/** Autopilot ist immer Signalgrün, egal welches Design: Freie Fahrt, ausnahmsweise garantiert. */
private val AutopilotGreen = Color(0xFF4BE38F)

/** Für alles, was kein Text ist (Symbol, Linienlabel): blendet als ein Zeichen. */
@Composable
private fun Modifier.reveal(from: Float): Modifier {
    val progress = LocalReveal.current
    val leaving = LocalLeaving.current
    return graphicsLayer { alpha = charAlpha(progress, from, 0, 1, leaving) }
}

@Composable
private fun TitlePageContent(page: TitlePage, ride: HeaderRide?) {
    // Alles in Titelgröße, damit nichts springt, wenn "Gleisbuch" wiederkommt.
    val big = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
    val small = MaterialTheme.typography.labelMedium
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    when (page) {
        // Die großen Werte sind Fallblätter: Beim Neuladen blättern sie mit, auch wenn eine Fahrt läuft.
        TitlePage.Brand -> PullTitle(stringResource(R.string.app_name), big)
        TitlePage.Autopilot -> {
            Icon(Icons.Filled.AutoMode, contentDescription = null, modifier = Modifier.size(22.dp).reveal(0f), tint = AutopilotGreen)
            Spacer(Modifier.width(8.dp))
            PullTitle(stringResource(R.string.header_autopilot), big, from = 0.1f)
        }
        TitlePage.Line -> {
            val r = ride?.ride ?: return
            Box(Modifier.reveal(0f)) { LineBadge(r.line.ifBlank { "?" }, ride.color, ride.textColor, r.category, r.operator) }
            Spacer(Modifier.width(10.dp))
            // Ohne bekannten Ausstieg nur die Richtung, keine Ankunft an der Endstation.
            if (!r.openEnd) {
                PullTitle(clockOf(r.destination.time), big, from = 0.12f)
                Spacer(Modifier.width(8.dp))
            }
            RevealText(r.destination.name, small, from = 0.28f, color = muted, scrollOnce = true)
        }
        is TitlePage.NextStop -> {
            PullTitle(page.time, big)
            Spacer(Modifier.width(8.dp))
            Column {
                RevealText(page.name, MaterialTheme.typography.labelLarge, from = 0.15f, scrollOnce = true)
                RevealText(
                    listOfNotNull(stringResource(R.string.header_next_stop), page.platform?.let { stringResource(R.string.live_platform, it) }).joinToString(" · "),
                    small,
                    from = 0.25f,
                    color = muted,
                    scrollOnce = true,
                )
            }
        }
        is TitlePage.Remaining -> {
            PullTitle(stringResource(R.string.header_minutes, page.minutes), big)
            Spacer(Modifier.width(8.dp))
            RevealText(stringResource(R.string.header_until_arrival), small, from = 0.2f, color = muted, scrollOnce = true)
        }
        is TitlePage.Speed -> {
            // Alle halbe Sekunde eine neue Zahl: Das Blatt muss fallen, bevor die nächste kommt.
            PullTitle("${page.kmh}", big, turnMs = 340)
            Spacer(Modifier.width(6.dp))
            RevealText("km/h", small, from = 0.15f, color = muted)
        }
        is TitlePage.Delay -> {
            PullTitle("+${page.minutes}", big, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.width(8.dp))
            RevealText(stringResource(R.string.header_delay), small, from = 0.15f, color = muted, scrollOnce = true)
        }
        is TitlePage.Points -> {
            PullTitle("${page.points}", big, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(6.dp))
            RevealText(stringResource(R.string.header_points_km, page.km), small, from = 0.15f, color = muted, scrollOnce = true)
        }
    }
}

/** Leerer Feed: Einladung zum ersten Eintrag statt einer leeren Seite. */
@Composable
private fun CreateCard(onCheckin: () -> Unit, onSearch: () -> Unit) {
    GleisCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.home_cta_title), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.home_cta_text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            // shapes(): Expressive-Button, der beim Drücken seine Form ändert.
            Button(
                onClick = onCheckin,
                shapes = ButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 24.dp),
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.home_cta_button), style = MaterialTheme.typography.titleMedium)
            }
            // Der zweite Weg zu einem vollen Feed.
            androidx.compose.material3.FilledTonalButton(onClick = onSearch, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.search_people), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
