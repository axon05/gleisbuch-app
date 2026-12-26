@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package io.github.axon05.gleisbuch.app

import androidx.compose.ui.graphics.toArgb
import io.github.axon05.gleisbuch.app.data.currentLocation
import io.github.axon05.gleisbuch.app.ui.navigation.AutopilotBadge
import io.github.axon05.gleisbuch.app.live.badge
import io.github.axon05.gleisbuch.app.ui.navigation.DebugLogRoute
import io.github.axon05.gleisbuch.app.ui.components.TAB_FADE_OUT
import io.github.axon05.gleisbuch.app.ui.components.TAB_FADE_IN
import io.github.axon05.gleisbuch.app.ui.components.PAGE_OUT
import io.github.axon05.gleisbuch.app.ui.components.PAGE_IN
import io.github.axon05.gleisbuch.app.live.StageMode
import io.github.axon05.gleisbuch.app.ui.components.LocalSharedTransitionScope
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import dev.chrisbanes.haze.hazeSource
import io.github.axon05.gleisbuch.app.ui.components.LocalOverlayHost
import io.github.axon05.gleisbuch.app.ui.components.OverlayHost
import io.github.axon05.gleisbuch.app.ui.components.OverlayLayer
import io.github.axon05.gleisbuch.app.ui.user.arriveAt
import io.github.axon05.gleisbuch.app.ui.user.hopTo
import io.github.axon05.gleisbuch.app.ui.navigation.BACK_MS
import io.github.axon05.gleisbuch.app.ui.navigation.LiveRideRoute
import io.github.axon05.gleisbuch.app.ui.navigation.rememberBackCardDecorator
import io.github.axon05.gleisbuch.app.ui.trips.LiveRideScreen
import android.graphics.Color
import android.content.Intent
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigationevent.NavigationEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import dagger.hilt.android.AndroidEntryPoint
import io.github.axon05.gleisbuch.app.data.Session
import io.github.axon05.gleisbuch.app.data.RideRepository
import io.github.axon05.gleisbuch.app.ui.navigation.RideRoute
import io.github.axon05.gleisbuch.app.ui.posts.LocalRideActions
import io.github.axon05.gleisbuch.app.ui.posts.RideActions
import io.github.axon05.gleisbuch.app.ui.ride.RideDetailScreen
import io.github.axon05.gleisbuch.app.data.SocialRepository
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import io.github.axon05.gleisbuch.app.data.SessionStore
import io.github.axon05.gleisbuch.app.data.SettingsRepository
import io.github.axon05.gleisbuch.app.ui.components.NavMorphEasing
import io.github.axon05.gleisbuch.app.ui.components.NAV_MORPH
import io.github.axon05.gleisbuch.app.ui.auth.AuthScreen
import io.github.axon05.gleisbuch.app.ui.components.OfflineBanner
import io.github.axon05.gleisbuch.app.ui.navigation.NotificationsRoute
import io.github.axon05.gleisbuch.app.ui.navigation.PeopleSearchRoute
import io.github.axon05.gleisbuch.app.ui.social.NotificationsScreen
import io.github.axon05.gleisbuch.app.ui.social.PeopleSearchScreen
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.axon05.gleisbuch.app.ui.navigation.CheckinRoute
import io.github.axon05.gleisbuch.app.ui.navigation.DeparturesRoute
import io.github.axon05.gleisbuch.app.ui.navigation.TripRoute
import io.github.axon05.gleisbuch.app.ui.checkin.DeparturesScreen
import io.github.axon05.gleisbuch.app.ui.checkin.StationPickerScreen
import io.github.axon05.gleisbuch.app.ui.checkin.TripScreen
import io.github.axon05.gleisbuch.app.ui.navigation.FeedRoute
import io.github.axon05.gleisbuch.app.ui.navigation.NavigationPill
import io.github.axon05.gleisbuch.app.ui.navigation.ProfileRoute
import io.github.axon05.gleisbuch.app.ui.navigation.SettingsPageRoute
import io.github.axon05.gleisbuch.app.ui.navigation.SettingsRoute
import io.github.axon05.gleisbuch.app.ui.navigation.Tab
import io.github.axon05.gleisbuch.app.ui.navigation.TopLevelRoute
import io.github.axon05.gleisbuch.app.ui.navigation.UserRoute
import io.github.axon05.gleisbuch.app.ui.settings.SettingsPageScreen
import io.github.axon05.gleisbuch.app.ui.settings.SettingsScreen
import io.github.axon05.gleisbuch.app.ui.sightings.SightingsScreen
import io.github.axon05.gleisbuch.app.ui.theme.GleisbuchTheme
import io.github.axon05.gleisbuch.app.ui.theme.gleisbuchBackground
import io.github.axon05.gleisbuch.app.ui.theme.paletteFor
import io.github.axon05.gleisbuch.app.ui.user.UserProfileScreen
import io.github.axon05.gleisbuch.shared.UserSummary
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import javax.inject.Inject

private val tabs = listOf(
    Tab(FeedRoute, Icons.Filled.Home, R.string.nav_feed),
    // Das Plus mittendrin: einchecken. Der Autopilot sitzt daneben im runden Knopf.
    Tab(null, Icons.Filled.Add, R.string.nav_checkin),
    Tab(ProfileRoute, Icons.Filled.Person, R.string.nav_profile),
)

/** Die einzige Activity. Alles Weitere sind Compose-Bildschirme. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    companion object {
        /** Vom Widget: Bahnhof wählen und einchecken. */
        const val ACTION_CHECKIN = "app.gleisbuch.CHECKIN"
        const val OPEN_CHECKIN = "checkin"
        /** Öffnet direkt den Autopilot-Tab (Simulator: jeder Lauf beginnt dort von vorn). */
        const val ACTION_OPEN_AUTOPILOT = "app.gleisbuch.OPEN_AUTOPILOT"
        const val OPEN_AUTOPILOT = "autopilot"
        /** Tipp auf die laufende Fahrt in Pille, Now Bar oder Benachrichtigung; der Check-in steht in [EXTRA_STATUS]. */
        const val ACTION_OPEN_PROFILE = "app.gleisbuch.OPEN_PROFILE"
        const val OPEN_PROFILE = "profile"
        const val ACTION_OPEN_RIDE = "app.gleisbuch.OPEN_RIDE"
        const val EXTRA_STATUS = "status"
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        direct.receive(intent.data)
        if (takeLoginPreview(intent)) return
        targetOf(intent)?.let { openedLink.value = it }
    }

    /** Nur Debug: Anmeldeseite zeigen, ohne sich abzumelden. adb shell am start -n …/.app.MainActivity --ez login true */
    private val loginPreview = MutableStateFlow(false)

    private fun takeLoginPreview(intent: Intent?): Boolean {
        if (!BuildConfig.TOOLS || intent?.hasExtra("login") != true) return false
        io.github.axon05.gleisbuch.app.ui.auth.AuthViewModel.preview = intent.getStringExtra("problem")
        loginPreview.value = intent.getBooleanExtra("login", false)
        return true
    }


    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var widgets: io.github.axon05.gleisbuch.app.widget.WidgetCenter
    @Inject lateinit var sessions: SessionStore
    @Inject lateinit var direct: io.github.axon05.gleisbuch.app.data.DirectTraewelling
    @Inject lateinit var social: SocialRepository
    @Inject lateinit var friendFaces: io.github.axon05.gleisbuch.app.data.FriendFaces
    @Inject lateinit var accountSettings: io.github.axon05.gleisbuch.app.data.AccountSettings
    @Inject lateinit var rides: RideRepository
    @Inject lateinit var checkins: io.github.axon05.gleisbuch.app.data.CheckinRepository
    @Inject lateinit var liveRide: io.github.axon05.gleisbuch.app.live.LiveRideTracker
    @Inject lateinit var autopilot: io.github.axon05.gleisbuch.app.autopilot.AutopilotController

    override fun onStart() {
        super.onStart()
        widgets.refresh()
    }

    /** Design und Konto sind gelesen, es gibt etwas zu zeigen. */
    private var ready = false

    @Inject lateinit var greeter: io.github.axon05.gleisbuch.app.ui.start.Greeter
    /** Beim Öffnen begrüßen: nur, wenn man die App selbst öffnet, nicht über Widget, Meldung oder Anmeldung und nicht während der Autopilot fährt. */
    private val greet = MutableStateFlow(false)
    /** Wo Android das Startsymbol gezeigt hat, im Fenster. */
    private var splashIcon: androidx.compose.ui.geometry.Rect? = null

    /** Ziel aus einem Intent, bis die Navigation ihn übernommen hat. */
    private val openedLink = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Unterbrochene Autopilot-Fahrt fortsetzen. Hier, im Vordergrund, darf der Standort-Dienst starten.
        runCatching { autopilot.resumeIfNeeded() }
        if (savedInstanceState == null) direct.receive(intent?.data)
        // Demomodus ohne Umweg über die Einstellungen; die App startet dabei neu. --ez demo true
        if (BuildConfig.TOOLS && intent?.hasExtra("demo") == true) intent.getBooleanExtra("demo", false).let { on -> if (on != io.github.axon05.gleisbuch.app.data.DemoMode.on) io.github.axon05.gleisbuch.app.data.DemoMode.switch(this, on) }
        // Nur Debug: die Einrichtung noch einmal zeigen. adb shell am start -n …/.app.MainActivity --ez welcome true
        if (BuildConfig.TOOLS && intent?.getBooleanExtra("welcome", false) == true) lifecycleScope.launch { settings.startWelcome("preview", again = true) }
        if (BuildConfig.TOOLS) io.github.axon05.gleisbuch.app.data.DemoMode.empty = intent?.getBooleanExtra("empty", false) == true
        // Demomodus unter besonderen Umständen: --es net slow|off, --es notes many|none
        if (BuildConfig.TOOLS) io.github.axon05.gleisbuch.app.data.DemoMode.run { net = intent?.getStringExtra("net"); notes = intent?.getStringExtra("notes") }
        // Nur Debug: gleich in einem bestimmten Design starten. adb shell am start -n …/.app.MainActivity --es theme PRIDE [--ei month 7]
        if (BuildConfig.TOOLS) intent?.getStringExtra("theme")?.let { name ->
            io.github.axon05.gleisbuch.app.ui.theme.previewMonth = intent.getIntExtra("month", 0).takeIf { it in 1..12 }
            io.github.axon05.gleisbuch.app.ui.theme.ThemeChoice.entries.firstOrNull { it.name == name }?.let { lifecycleScope.launch { settings.setTheme(it) } }
        }
        if (savedInstanceState == null && !takeLoginPreview(intent)) openedLink.value = targetOf(intent)
        greet.value = savedInstanceState == null && openedLink.value == null && !loginPreview.value && intent?.data == null && !autopilot.running &&
            !(BuildConfig.TOOLS && intent?.getBooleanExtra("greet", true) == false)
        if (greet.value && android.os.Build.VERSION.SDK_INT >= 31) splashScreen.setOnExitAnimationListener { view ->
            view.iconView?.let { i ->
                val at = IntArray(2).also(i::getLocationInWindow)
                // Sichtbar sind zwei Drittel des Symbols, der Rest ist Rand für die Maske.
                val r = i.width / 3f
                splashIcon = androidx.compose.ui.geometry.Rect(androidx.compose.ui.geometry.Offset(at[0] + i.width / 2f, at[1] + i.height / 2f), r)
            }
            view.remove()
        }
        enableEdgeToEdge()
        // Das Startsymbol bleibt stehen, bis Design und Konto gelesen sind. Sonst blitzt der Fensterhintergrund auf.
        val content = findViewById<android.view.View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (ready) content.viewTreeObserver.removeOnPreDrawListener(this)
                return ready
            }
        })
        setContent {
            // null, bis das gespeicherte Design gelesen ist. So blitzt beim Start kein falsches Theme auf.
            val choice by settings.theme.collectAsStateWithLifecycle(initialValue = null)
            // Erst gelesen, dann entschieden: Unknown, bis DataStore geantwortet hat.
            val sessionState by remember { sessions.session.map { SessionState.Ready(it) } }
                .collectAsStateWithLifecycle(initialValue = SessionState.Unknown)
            val welcome by settings.welcome.collectAsStateWithLifecycle(initialValue = null)
            val greetingOn by settings.greeting.collectAsStateWithLifecycle(initialValue = null)
            val greets = greetingOn ?: return@setContent
            val current = choice ?: return@setContent
            val open = welcome ?: return@setContent
            val session = (sessionState as? SessionState.Ready ?: return@setContent).session
            val palette = paletteFor(current)
            androidx.compose.runtime.SideEffect { ready = true }

            // Symbole der Systemleisten passend zum Design: hell auf dunkel, dunkel auf hell.
            LaunchedEffect(palette.canvas) { window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(palette.canvas.toArgb())) }
            LaunchedEffect(palette.dark) {
                val style = if (palette.dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                // Auch bei drei Tasten kein grauer Balken hinter der Systemleiste.
                window.isNavigationBarContrastEnforced = false
            }

            val farewell = remember { io.github.axon05.gleisbuch.app.ui.auth.Farewell().apply { if (greet.value && greets) { watching = true; cards = 0 } } }
            GleisbuchTheme(palette) {
                CompositionLocalProvider(io.github.axon05.gleisbuch.app.ui.auth.LocalFarewell provides farewell) {
                val lines by androidx.compose.animation.core.animateFloatAsState(if (io.github.axon05.gleisbuch.app.ui.theme.Backdrop.covered > 0) 0f else 1f, androidx.compose.animation.core.tween(420), label = "backdrop")
                Box(Modifier.fillMaxSize().gleisbuchBackground(palette) { lines }) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        // Ohne Konto gibt es nur die Anmeldung. Meldet man sich ab, startet die Navigation neu.
                        val preview by loginPreview.collectAsStateWithLifecycle()
                        // Hat die Anmeldung aus der Vorschau geklappt, gibt es ein neues Token: zurück in die App.
                        LaunchedEffect(Unit) { sessions.session.map { it?.token }.distinctUntilChanged().drop(1).collect { loginPreview.value = false } }
                        AnimatedContent(targetState = session.takeIf { !preview }, contentKey = { it?.user?.id }, label = "auth") { s ->
                            // Einmal nachsehen, ob es ein eigenes Profilbild gibt; Träwelling sagt das nur in den Einstellungen.
                            if (s != null && s.user.ownPicture == null) LaunchedEffect(s.user.id) { accountSettings.refresh() }
                            if (s != null) LaunchedEffect(s.user.id) { friendFaces.load() }
                            val friends = friendFaces.friends.collectAsStateWithLifecycle().value.mapNotNull { it.avatarUrl }
                            if (s == null) AuthScreen(onBack = if (session != null) ({ loginPreview.value = false }) else null)
                            // Einmal nach der Anmeldung: erst einrichten, dann der Feed.
                            else CompositionLocalProvider(io.github.axon05.gleisbuch.app.ui.components.LocalMyAvatar provides s.user.face, io.github.axon05.gleisbuch.app.ui.components.LocalFriendFaces provides friends) { AnimatedContent(targetState = io.github.axon05.gleisbuch.app.data.Welcome.Account in open, label = "welcome") { first ->
                            if (first) io.github.axon05.gleisbuch.app.ui.auth.WelcomeScreen(onAutopilot = { openedLink.value = OPEN_AUTOPILOT }) else GleisbuchNavigation(s, openedLink, rides, checkins, social, autopilot.state, autopilot.simulation, liveRide, autopilot::now)
                            } }
                        }
                    }
                    // Über der Startseite, die dahinter schon lädt. Fällt die Begrüßung einmal aus, kommt sie erst beim nächsten Öffnen.
                    val greeting by greet.collectAsStateWithLifecycle()
                    if (greeting) {
                        if (session == null || !greets || io.github.axon05.gleisbuch.app.data.Welcome.Account in open) LaunchedEffect(Unit) { farewell.watching = false; farewell.cards = Int.MAX_VALUE; greet.value = false }
                        else {
                            val res = androidx.compose.ui.platform.LocalResources.current
                            val told = remember {
                                val tools = intent.takeIf { BuildConfig.TOOLS }
                                greeter.open(session.user, res, tools?.getIntExtra("hour", -1)?.takeIf { it in 0..23 }, tools?.getIntExtra("seed", -1)?.takeIf { it >= 0 }, tools?.getStringExtra("day"))
                            }
                            CompositionLocalProvider(io.github.axon05.gleisbuch.app.ui.components.LocalMyAvatar provides session.user.face) {
                                io.github.axon05.gleisbuch.app.ui.start.GreetingFilm(told, farewell, splashIcon) { greet.value = false }
                            }
                        }
                    }
                    io.github.axon05.gleisbuch.app.ui.auth.FarewellLayer(farewell)
                    // Gleichlauf mit Träwelling (und im Simulator mit dem PC): Streifen hinter der Statusleiste.
                    if (!StageMode.photo.collectAsStateWithLifecycle().value) io.github.axon05.gleisbuch.app.ui.sync.SyncEdge(autopilot)
                }
                }
            }
        }
    }
}

/** Ob die gespeicherte Sitzung schon gelesen ist. Ready(null) heißt: gelesen, aber abgemeldet. */
private sealed interface SessionState {
    data object Unknown : SessionState
    data class Ready(val session: Session?) : SessionState
}

@Composable
private fun GleisbuchNavigation(
    session: Session,
    openedLink: MutableStateFlow<String?>,
    rides: RideRepository,
    checkins: io.github.axon05.gleisbuch.app.data.CheckinRepository,
    social: SocialRepository,
    autopilotState: kotlinx.coroutines.flow.StateFlow<io.github.axon05.gleisbuch.app.autopilot.JourneyState?>,
    simulationState: kotlinx.coroutines.flow.StateFlow<Boolean>,
    liveRide: io.github.axon05.gleisbuch.app.live.LiveRideTracker,
    autopilotNow: () -> kotlin.time.Instant,
) {
    // Erst fragen, wenn es etwas zu zeigen gibt: nach dem ersten Check-in, nicht beim ersten Start.
    val askNotifications = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { liveRide.permissionAsked() }
    val mayAsk by liveRide.needsPermission.collectAsStateWithLifecycle()
    LaunchedEffect(mayAsk) {
        if (mayAsk && android.os.Build.VERSION.SDK_INT >= 33) askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
    val photo by StageMode.photo.collectAsStateWithLifecycle()
    val simulating = simulationState.collectAsStateWithLifecycle().value && !photo
    val pillContext = androidx.compose.ui.platform.LocalContext.current
    val journey by autopilotState.collectAsStateWithLifecycle()
    val shownBadge by io.github.axon05.gleisbuch.app.live.LiveRideState.simButton.collectAsStateWithLifecycle()
    LaunchedEffect(journey) {
        io.github.axon05.gleisbuch.app.live.LiveRideState.openEnd.value =
            (journey as? io.github.axon05.gleisbuch.app.autopilot.JourneyState.OnTrain)?.leg?.takeIf { it.plannedExit == null }?.statusId
    }
    // Sekündlich genügt: Der Ring wächst weich dazwischen.
    val autopilotBadge by androidx.compose.runtime.produceState<AutopilotBadge>(AutopilotBadge.Idle, journey) {
        do {
            value = journey.badge(autopilotNow())
            kotlinx.coroutines.delay(1_000)
        } while (journey is io.github.axon05.gleisbuch.app.autopilot.JourneyState.OnTrain)
    }
    // Überlebt Drehen und Prozess-Tod. Anders als die Reservierung im umgeleiteten ICE.
    val backStack = rememberNavBackStack(FeedRoute)
    // Jeder Navigationsschritt ins Logbuch: So sieht man, wer einen Bildschirm geschlossen hat.
    LaunchedEffect(backStack) {
        androidx.compose.runtime.snapshotFlow { backStack.toList() }.collect { stack ->
            io.github.axon05.gleisbuch.app.data.DebugLog.d("nav", stack.joinToString(" › ") { it.toString().take(80) })
        }
    }
    val top = backStack.lastOrNull()
    val me = session.user.handle

    val overlay = remember { OverlayHost() }
    val openAuthor: (UserSummary) -> Unit = { author ->
        if (author.handle.equals(me, ignoreCase = true)) backStack.switchTab(ProfileRoute) else backStack.add(UserRoute(author.handle))
    }
    // Von überall sonst fährt die Kamera hin, in der Farbe der Linie, auf der man den Menschen gesehen hat.
    val ownLine = MaterialTheme.colorScheme.primary
    val visit: (UserSummary) -> Unit = { author ->
        val here = backStack.lastOrNull()
        val already = (here as? UserRoute)?.handle.equals(author.handle, ignoreCase = true) || here == ProfileRoute && author.handle.equals(me, ignoreCase = true)
        if (!already) overlay.arriveAt(author, overlay.tints[author.handle.lowercase()] ?: ownLine) { openAuthor(author) }
    }

    // Ein Ziel von außen landet oben auf dem Feed; "Zurück" führt dann in die App statt hinaus.
    val link by openedLink.collectAsStateWithLifecycle()
    LaunchedEffect(link) {
        link?.let {
            when {
                it.startsWith("live:") -> backStack.add(LiveRideRoute(it.removePrefix("live:").toLongOrNull(), preview = true))
                it == MainActivity.OPEN_AUTOPILOT -> backStack.switchTab(io.github.axon05.gleisbuch.app.ui.navigation.AutopilotRoute)
                it == MainActivity.OPEN_CHECKIN -> backStack.add(CheckinRoute)
                it == MainActivity.OPEN_PROFILE -> backStack.switchTab(ProfileRoute)
                it.startsWith("ride:") -> it.removePrefix("ride:").toLong().let { id ->
                    // Liegt die Fahrt schon offen oben, nicht noch einmal darüberlegen.
                    if ((backStack.lastOrNull() as? RideRoute)?.id != id) backStack.add(RideRoute(id))
                }
                it.startsWith("board:") -> it.split(":", limit = 3).let { p -> backStack.add(DeparturesRoute(p[1].toLong(), p[2])) }
            }
            openedLink.value = null
        }
    }

    val rideActions = remember(rides, social, me) {
        RideActions(
            open = { backStack.add(RideRoute(it)) },
            like = { id, liked -> rides.setLike(id, liked) },
            people = { rides.people(it) },
            known = { rides.knownPeople(it) },
            user = { rides.user(it) },
            follow = { name, on -> social.setFollow(name, on) },
            report = { id, reason, note -> social.report(reason, statusId = id, note = note) },
            me = { me },
            join = { status ->
                val ride = status.checkin
                ride.hafasId?.let {
                    backStack.add(TripRoute(it, ride.lineName, ride.origin.station.id, ride.origin.departurePlanned, ride.destination.station.id))
                }
            },
            edit = { backStack.add(RideRoute(it, edit = true)) },
            delete = { checkins.deleteStatus(it) },
        )
    }
    val stage by StageMode.on.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalRideActions provides rideActions, LocalOverlayHost provides overlay) {
    // Was hinter der Pille liegt, für ihr Milchglas.
    val haze = dev.chrisbanes.haze.rememberHazeState()
    var feedTop by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize()) {
        // Um die ganze Navigation: damit Karten in ihre Seite morphen können (siehe morphBounds).
        SharedTransitionLayout(Modifier.fillMaxSize().hazeSource(haze)) {
        CompositionLocalProvider(LocalSharedTransitionScope provides this) {
        val visits = remember { Visits() }
        visits.see(backStack.lastOrNull())
        NavDisplay(
            backStack = backStack,
            onBack = { backStack.removeLastOrNull() },
            entryDecorators = listOf(
                // Speichert den UI-Zustand pro Bildschirm (z. B. Scrollposition).
                rememberSaveableStateHolderNavEntryDecorator(),
                // Gibt jedem Bildschirm eigene ViewModels, die beim Verlassen aufgeräumt werden.
                rememberViewModelStoreNavEntryDecorator(),
                // Tabs liegen nebeneinander: Dort blendet die Geste über, genau wie der Knopf in der Pille.
                rememberBackCardDecorator { backStack.lastOrNull() !is TopLevelRoute },
            ),
            // Unterseiten schieben sich von rechts herein, Tabs blenden über (siehe tabMetadata).
            transitionSpec = { pushTransition() },
            popTransitionSpec = { popTransition() },
            // Zurück-Geste mit Vorschau: Die Seite schrumpft und weicht dem Finger, darunter wartet die vorige.
            predictivePopTransitionSpec = { predictivePopTransition() },
            entryProvider = entryProvider {
                entry<FeedRoute>(metadata = tabMetadata) {
                    SightingsScreen(
                        onCheckin = { backStack.add(CheckinRoute) },
                        onAuthor = visit,
                        onSearch = { backStack.add(PeopleSearchRoute) },
                        onNotifications = { backStack.add(NotificationsRoute) },
                        onRide = { backStack.add(RideRoute(it)) },
                        onLiveRide = { backStack.add(LiveRideRoute(it)) },
                        scrollToTop = feedTop,
                        visit = visits.count,
                    )
                }
                entry<NotificationsRoute> {
                    NotificationsScreen(
                        onBack = { backStack.removeLastOrNull() },
                        onUser = visit,
                        onRide = { backStack.add(RideRoute(it)) },
                    )
                }
                entry<PeopleSearchRoute>(metadata = fromLeftMetadata) {
                    PeopleSearchScreen(
                        onBack = { backStack.removeLastOrNull() },
                        onUser = openAuthor,
                    )
                }
                entry<io.github.axon05.gleisbuch.app.ui.navigation.AutopilotRoute>(metadata = tabMetadata) {
                    val setup: io.github.axon05.gleisbuch.app.ui.settings.SettingsViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()
                    val first by setup.autopilotWelcome.collectAsStateWithLifecycle()
                    val journey by autopilotState.collectAsStateWithLifecycle()
                    // Läuft er schon, etwa vom Widget aus, wäre die Einrichtung nur im Weg.
                    if (first == true && journey == null) io.github.axon05.gleisbuch.app.ui.auth.AutopilotWelcomeScreen(onLater = { backStack.switchTab(FeedRoute) })
                    else if (first != null) io.github.axon05.gleisbuch.app.ui.autopilot.AutopilotScreen()
                }
                entry<ProfileRoute>(metadata = tabMetadata) {
                    UserProfileScreen(
                        handle = me,
                        isOwn = true,
                        onBack = null,
                        onSettings = { backStack.add(SettingsRoute) },
                        onAuthor = visit,
                    )
                }
                entry<UserRoute> { route ->
                    UserProfileScreen(
                        handle = route.handle,
                        isOwn = false,
                        onBack = { backStack.removeLastOrNull() },
                        onSettings = {},
                        onAuthor = visit,
                    )
                }
                entry<LiveRideRoute> { route ->
                    LiveRideScreen(
                        statusId = route.statusId,
                        preview = route.preview,
                        onBack = { backStack.removeLastOrNull() },
                        onAuthor = visit,
                        onEdit = { backStack.add(RideRoute(it, edit = true)) },
                        onDetails = { backStack.add(RideRoute(it)) },
                        onDeparture = { backStack.add(TripRoute(it.tripId, it.line.name, it.station.id, it.plannedWhen)) },
                    )
                }
                entry<RideRoute>(metadata = morphMetadata) { route ->
                    RideDetailScreen(
                        id = route.id,
                        edit = route.edit,
                        onBack = { backStack.removeLastOrNull() },
                        onAuthor = visit,
                    )
                }
                entry<CheckinRoute> {
                    StationPickerScreen(
                        onBack = { backStack.removeLastOrNull() },
                        onStation = { backStack.add(DeparturesRoute(it.id, it.name)) },
                        onDeparture = { backStack.add(TripRoute(it.tripId, it.line.name, it.station.id, it.plannedWhen)) },
                    )
                }
                entry<DeparturesRoute> { route ->
                    DeparturesScreen(
                        stationId = route.stationId,
                        stationName = route.name,
                        onBack = { backStack.removeLastOrNull() },
                        onDeparture = { backStack.add(TripRoute(it.tripId, it.line.name, it.station.id, it.plannedWhen)) },
                    )
                }
                entry<TripRoute> { route ->
                    // Nach dem Check-in alle Einchecken-Schritte vom Stapel, damit "Zurück" nicht wieder an der Tafel landet.
                    val leaveCheckin = {
                        while (backStack.lastOrNull().let { it is TripRoute || it is DeparturesRoute || it is CheckinRoute }) backStack.removeLastOrNull()
                    }
                    TripScreen(
                        tripId = route.tripId,
                        lineName = route.lineName,
                        stationId = route.stationId,
                        plannedDeparture = route.plannedDeparture,
                        exitStationId = route.exitStationId,
                        onBack = { backStack.removeLastOrNull() },
                        onDone = leaveCheckin,
                        onOpenRide = { leaveCheckin(); backStack.add(RideRoute(it)) },
                    )
                }
                entry<SettingsRoute> { SettingsScreen(onBack = { backStack.removeLastOrNull() }, onPage = { backStack.add(SettingsPageRoute(it)) }) }
                entry<SettingsPageRoute> { route -> SettingsPageScreen(route.page, onBack = { backStack.removeLastOrNull() }, onDebugLog = { backStack.add(DebugLogRoute) }, onPage = { backStack.add(SettingsPageRoute(it)) }) }
                entry<DebugLogRoute> { io.github.axon05.gleisbuch.app.ui.settings.DebugLogScreen(onBack = { backStack.removeLastOrNull() }) }
            },
        )
        }
        }

        // Die Pille schwebt nur über den Haupt-Tabs; anderswo fährt sie nach unten weg.
        AnimatedVisibility(
            visible = top is TopLevelRoute && !stage && !overlay.cinema,
            enter = slideInVertically { it * 2 },
            exit = slideOutVertically { it * 2 },
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                .padding(bottom = if (simulating) 16.dp + SimulationBannerHeight else 16.dp),
        ) {
            NavigationPill(
                tabs = tabs,
                current = top as? TopLevelRoute ?: FeedRoute,
                onSelect = {
                    // Schon auf dem Feed und nochmal getippt: nach oben, wie man es von jeder App kennt.
                    if (it == FeedRoute && top == FeedRoute) feedTop++
                    // Schon im eigenen Profil: Der zweite Tipp öffnet die Einstellungen.
                    else if (it == ProfileRoute && top == ProfileRoute) backStack.add(SettingsRoute)
                    else {
                        // Das eigene Bild fliegt aus der Navigation an seinen Platz im Profil.
                        if (it == ProfileRoute) overlay.hopTo(session.user.let { u -> UserSummary(u.id, u.handle, u.displayName, session.user.face) })
                        backStack.switchTab(it)
                    }
                },
                onCreate = { backStack.add(CheckinRoute) },
                onAutopilot = { backStack.switchTab(io.github.axon05.gleisbuch.app.ui.navigation.AutopilotRoute) },
                autopilotSelected = top == io.github.axon05.gleisbuch.app.ui.navigation.AutopilotRoute,
                autopilot = shownBadge ?: autopilotBadge,
                haze = haze,
                nearby = {
                    // Nur wer der Suche in der Nähe zugestimmt hat (gefragt wird hier nie) und nur für diesen einen Satz.
                    val here = if (io.github.axon05.gleisbuch.app.data.LocationConsent.has(pillContext, io.github.axon05.gleisbuch.app.data.LocationPurpose.Nearby)) pillContext.currentLocation() else null
                    if (here == null) emptyList() else checkins.stopsNearMe(here.latitude, here.longitude, 600).mapNotNull { s ->
                        val lat = s.latitude ?: return@mapNotNull null
                        val lon = s.longitude ?: return@mapNotNull null
                        val d = FloatArray(1)
                        android.location.Location.distanceBetween(here.latitude, here.longitude, lat, lon, d)
                        io.github.axon05.gleisbuch.app.ui.navigation.NearStop(s.name, d[0].toInt())
                    }
                },
            )
        }

        // Simulator am Werk: was der Autopilot gerade denkt. Antippen klappt es ein.
        androidx.compose.runtime.SideEffect { overlay.banner = if (simulating) SimulationBannerHeight else 0.dp }
        if (simulating) {
            // Unten über der Pille: Dort ist Platz, und der Netzplan oben bleibt frei.
            io.github.axon05.gleisbuch.app.ui.autopilot.SimDebugOverlay(
                if (overlay.cinema) Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 132.dp)
                else Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp + SimulationBannerHeight + 76.dp),
                // Auf der Bühne nur eine Zeile, Antippen klappt sie auf.
                small = overlay.cinema,
            )
        }
        // Simulator am Werk: unübersehbar rot, damit niemand eine Testfahrt für eine echte hält.
        AnimatedVisibility(
            visible = simulating,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            SimulationBanner()
        }
        OfflineBanner(Modifier.align(Alignment.TopCenter))
        // Über allem: aufgeklappte Widgets, die aus ihrem Platz herausmorphen.
        OverlayLayer(overlay)
    }
    }
}


/** Zählt, wie oft man Home für einen anderen Tab verlassen hat. Schon beim Verlassen, damit es beim Zurückkommen feststeht. */
private class Visits {
    var count = 0
        private set
    private var last: NavKey? = null

    fun see(top: NavKey?) {
        if (last == FeedRoute && top is TopLevelRoute && top != FeedRoute) count++
        last = top
    }
}

/** So lange geht zuerst die alte Seite, dann kommt die neue: Zwei lesbare Seiten übereinander sind Buchstabensuppe. */
private const val PAGE_GAP = 60

/** Tiefer hinein: Die alte Seite tritt zurück, die neue fährt von rechts ein und bremst weich ab, wie am Bahnsteig. [side] -1: von links. */
private fun AnimatedContentTransitionScope<*>.pushTransition(side: Int = 1): ContentTransform =
    (slideInHorizontally(tween(NAV_MORPH, easing = NavMorphEasing)) { side * it / 3 } + fadeIn(tween(180, delayMillis = PAGE_GAP))) togetherWith
        (scaleOut(tween(PAGE_IN, easing = NavMorphEasing), targetScale = 0.93f) + fadeOut(tween(PAGE_GAP + 60)))

/** Zurück ist dieselbe Fahrt rückwärts: Die Seite fährt rechts hinaus, die vorige kommt wieder nach vorn. */
private fun AnimatedContentTransitionScope<*>.popTransition(side: Int = 1): ContentTransform =
    (scaleIn(tween(NAV_MORPH, easing = NavMorphEasing), initialScale = 0.93f) + fadeIn(tween(180, delayMillis = PAGE_GAP))) togetherWith
        (slideOutHorizontally(tween(PAGE_IN, easing = NavMorphEasing)) { side * it / 3 } + fadeOut(tween(PAGE_GAP + 60)))

/**
 * Während der Geste spult Compose diesen Übergang mit dem Finger vor und zurück. Die Bewegung selbst macht BackCard;
 * hier wird nur dafür gesorgt, dass beide Seiten so lange da sind.
 */
private fun predictivePopTransition(): ContentTransform =
    fadeIn(tween(BACK_MS, easing = LinearEasing), initialAlpha = 0.99f) togetherWith fadeOut(tween(BACK_MS, easing = LinearEasing), targetAlpha = 0.99f)

/** Tabs liegen nebeneinander, nicht übereinander: Wechsel und Zurück blenden nur über. Ruckelfrei wie ein ICE auf der Schnellfahrstrecke. */
/**
 * Seiten, die aus einer Karte morphen: Kein Schieben, die Seite wächst aus der Karte (morphBounds),
 * der Feed bleibt darunter stehen, bis der Morph fertig ist. Zurück genauso, nur rückwärts.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
private val morphMetadata = NavDisplay.transitionSpec { fadeIn(tween(220, delayMillis = 100)) togetherWith (fadeOut(tween(130)) + ExitTransition.KeepUntilTransitionsFinished) } +
    NavDisplay.popTransitionSpec { fadeIn(tween(220, delayMillis = 100)) togetherWith (fadeOut(tween(130)) + ExitTransition.KeepUntilTransitionsFinished) }

/** Die Suche: Ihr Knopf sitzt links oben, also kommt sie von links und geht dorthin zurück. */
private val fromLeftMetadata = NavDisplay.transitionSpec { pushTransition(side = -1) } + NavDisplay.popTransitionSpec { popTransition(side = -1) }

private val tabMetadata = NavDisplay.transitionSpec { fadeIn(tween(TAB_FADE_IN)) togetherWith fadeOut(tween(TAB_FADE_OUT)) } +
    NavDisplay.popTransitionSpec { fadeIn(tween(TAB_FADE_IN)) togetherWith fadeOut(tween(TAB_FADE_OUT)) } +
    // Mit dem Finger dasselbe, nur nacheinander: Angehalten lägen sonst beide Seiten lesbar übereinander.
    NavDisplay.predictivePopTransitionSpec { fadeIn(tween(TAB_FADE_IN, delayMillis = TAB_FADE_OUT)) togetherWith fadeOut(tween(TAB_FADE_OUT)) }

/**
 * Tab-Wechsel: Der Feed liegt immer unten, damit "Zurück" aus jedem Tab erst zum Feed führt.
 * In einem einzigen Snapshot, damit niemand den kurz leeren Stapel sieht. Sonst springt die Pille.
 */
private fun NavBackStack<NavKey>.switchTab(tab: TopLevelRoute) {
    if (lastOrNull() == tab) return
    Snapshot.withMutableSnapshot {
        clear()
        add(FeedRoute)
        if (tab != FeedRoute) add(tab)
    }
}

/** Wohin ein Intent führt: von einem Widget, einer Benachrichtigung oder vom Simulator. */
private fun targetOf(intent: Intent?): String? {
    // Nur Debug: Live-Seite mit einer alten Fahrt ansehen. adb shell am start -n …/.app.MainActivity --el live <Check-in>
    if (BuildConfig.TOOLS && intent?.hasExtra("live") == true) return "live:${intent.getLongExtra("live", -1)}"
    if (intent?.action == MainActivity.ACTION_OPEN_AUTOPILOT) return MainActivity.OPEN_AUTOPILOT
    if (intent?.action == MainActivity.ACTION_CHECKIN) return MainActivity.OPEN_CHECKIN
    if (intent?.action == MainActivity.ACTION_OPEN_PROFILE) return MainActivity.OPEN_PROFILE
    if (intent?.action == MainActivity.ACTION_OPEN_RIDE) return intent.getLongExtra(MainActivity.EXTRA_STATUS, -1).takeIf { it >= 0 }?.let { "ride:$it" }
    // "Anderer…" in der Autopilot-Meldung: Abfahrtstafel des Bahnhofs, an dem man gerade losgefahren ist.
    if (intent?.action == io.github.axon05.gleisbuch.app.autopilot.AutopilotController.ACTION_BOARD) {
        val id = intent.getLongExtra(io.github.axon05.gleisbuch.app.autopilot.AutopilotController.EXTRA_STATION, -1)
        val name = intent.getStringExtra(io.github.axon05.gleisbuch.app.autopilot.AutopilotController.EXTRA_NAME).orEmpty()
        return if (id >= 0) "board:$id:$name" else null
    }
    return null
}


private val SimulationBannerHeight = 24.dp

/** Rotes Band ganz unten, solange der Autopilot vom Simulator gesteuert wird (Trockenlauf, kein echter Check-in). */
@Composable
private fun SimulationBanner() {
    androidx.compose.foundation.layout.Column(
        Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Color(0xFFC62828)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        androidx.compose.material3.Text(
            androidx.compose.ui.res.stringResource(R.string.simulation_mode),
            color = androidx.compose.ui.graphics.Color.White,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            letterSpacing = androidx.compose.ui.unit.TextUnit(2f, androidx.compose.ui.unit.TextUnitType.Sp),
            modifier = Modifier.height(SimulationBannerHeight).wrapContentHeight(),
        )
        androidx.compose.foundation.layout.Spacer(
            Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars),
        )
    }
}
