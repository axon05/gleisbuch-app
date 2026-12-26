package io.github.axon05.gleisbuch.app.widget

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import coil3.request.allowHardware
import coil3.toBitmap
import dagger.Lazy
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.axon05.gleisbuch.app.autopilot.AutopilotController
import io.github.axon05.gleisbuch.app.autopilot.JourneyState
import io.github.axon05.gleisbuch.app.data.CheckinRepository
import io.github.axon05.gleisbuch.app.data.DebugLog
import io.github.axon05.gleisbuch.app.data.SessionStore
import io.github.axon05.gleisbuch.app.data.SettingsRepository
import io.github.axon05.gleisbuch.app.data.TraewellingApi
import io.github.axon05.gleisbuch.app.data.pointsOff
import io.github.axon05.gleisbuch.app.live.LiveRide
import io.github.axon05.gleisbuch.app.live.LiveRideState
import io.github.axon05.gleisbuch.app.live.badge
import io.github.axon05.gleisbuch.app.ui.posts.lineLabel
import io.github.axon05.gleisbuch.app.live.liveRide
import io.github.axon05.gleisbuch.app.live.minutesUntil
import io.github.axon05.gleisbuch.app.live.progressUnits
import io.github.axon05.gleisbuch.app.live.sectionLengths
import io.github.axon05.gleisbuch.app.live.unitsAt
import io.github.axon05.gleisbuch.app.autopilot.progressAt
import io.github.axon05.gleisbuch.app.ui.navigation.AutopilotBadge
import io.github.axon05.gleisbuch.app.ui.posts.parseTime
import io.github.axon05.gleisbuch.app.ui.theme.Nachtgleis
import io.github.axon05.gleisbuch.app.ui.theme.Palette
import io.github.axon05.gleisbuch.app.ui.theme.ThemeChoice
import io.github.axon05.gleisbuch.app.ui.theme.paletteOf
import io.github.axon05.gleisbuch.shared.TrwlData
import io.github.axon05.gleisbuch.shared.TrwlPage
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.TrwlUser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Die laufende Fahrt, fertig gerechnet: Das Widget zeichnet nur noch. */
data class WidgetRide(
    val ride: LiveRide,
    val statusId: Long?,
    /** Zurückgelegt, in den Einheiten von [sectionLengths]. */
    val units: Int,
    val next: Int,
    /** Bis zum Ausstieg oder, wenn den keiner kennt, bis zum nächsten Halt. */
    val minutes: Int,
    val arrived: Boolean,
    /** Steht noch am Einstieg. */
    val before: Boolean,
)

@Serializable
data class WidgetNumbers(val km: Long, val hours: Long, val points: Long, val pointsOff: Boolean = false)

@Serializable
data class WidgetCheckin(
    val id: Long, val name: String, val line: String, val category: String?, val operator: String?, val color: String?,
    val from: String, val to: String, val departure: Instant, val arrival: Instant,
    /** Profilbild als Datei auf dem Gerät: Ein Widget kann nichts nachladen. */
    val picture: String? = null,
)

/** Zuletzt geladen. Liegt als Datei auf dem Gerät, damit ein Widget nach dem Neustart sofort etwas zeigt. */
@Serializable
data class WidgetCache(val user: String, val numbers: WidgetNumbers? = null, val checkins: List<WidgetCheckin>? = null, val at: Instant)

data class WidgetView(
    val palette: Palette = Nachtgleis,
    val signedIn: Boolean = true,
    val ride: WidgetRide? = null,
    val pilot: AutopilotBadge = AutopilotBadge.Idle,
    val numbers: WidgetNumbers? = null,
    val checkins: List<WidgetCheckin>? = null,
    /** Das eigene Profilbild als Datei; null ohne eigenes Bild. */
    val me: String? = null,
    /** Ein Laden ist fehlgeschlagen und es gibt nichts Altes zu zeigen. */
    val failed: Boolean = false,
)

fun LiveRide.widget(statusId: Long?, now: Instant, units: Int = progressUnits(now)): WidgetRide = WidgetRide(
    ride = this, statusId = statusId, units = units, next = nextIndex(now), minutes = minutesUntil(if (now < origin.time) origin.time else target(now).time, now).toInt(),
    arrived = arrived(now), before = now < origin.time,
)

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetCenterEntry {
    fun widgetCenter(): WidgetCenter
}

fun widgetCenter(context: Context): WidgetCenter =
    EntryPointAccessors.fromApplication(context.applicationContext, WidgetCenterEntry::class.java).widgetCenter()

/**
 * Speist alle Widgets auf dem Startbildschirm aus einer Quelle: Design, laufende Fahrt, Autopilot, Zahlen, Feed.
 * Liest nur mit, der Autopilot merkt davon nichts. Ohne Widget auf dem Startbildschirm lädt hier auch nichts.
 */
@Singleton
class WidgetCenter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val sessions: SessionStore,
    private val traewelling: TraewellingApi,
    private val checkins: CheckinRepository,
    private val autopilot: Lazy<AutopilotController>,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val file = File(context.filesDir, "widgets.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val loading = Mutex()
    private var cache: WidgetCache? = runCatching { json.decodeFromString<WidgetCache>(file.readText()) }.getOrNull()
    private val manual = MutableStateFlow<WidgetRide?>(null)

    private val _view = MutableStateFlow(WidgetView(numbers = cache?.numbers, checkins = cache?.checkins))
    val view: StateFlow<WidgetView> = _view.asStateFlow()

    /** Einmal beim Start der App. */
    fun start() {
        scope.launch { settings.theme.distinctUntilChanged().collect { publish { v -> v.copy(palette = palette(it)) }; previews(it) } }
        scope.launch {
            sessions.session.map { it?.user?.handle }.distinctUntilChanged().collect { user ->
                // Anderes Konto: Die alten Zahlen gehören jemand anderem.
                if (user != cache?.user) { cache = null; file.delete(); publish { it.copy(numbers = null, checkins = null) } }
                publish { it.copy(signedIn = user != null) }
                if (user != null) refresh()
            }
        }
        scope.launch { sessions.session.map { it?.user?.face }.distinctUntilChanged().collectLatest { url -> val file = url?.let { picture(it) }; publish { it.copy(me = file) } } }
        scope.launch { checkins.changes.collect { refresh(Duration.ZERO) } }
        scope.launch {
            combine(autopilot.get().state, manual, LiveRideState.simulated) { journey, ride, simulated -> Triple(journey, ride, simulated) }.collectLatest { (journey, ride, simulated) ->
                while (true) {
                    val now = autopilot.get().now()
                    val riding = (journey as? JourneyState.OnTrain)?.let { on ->
                        val live = on.leg.liveRide()
                        val at = on.leg.trip.progressAt(on.progress, now)
                        live.widget(on.leg.statusId, now, live.unitsAt(at, on.leg.trip.boardIndex))
                    }
                    val shown = riding ?: simulated?.let { it.widget(null, LiveRideState.clock(Clock.System.now())) } ?: ride
                    publish { it.copy(ride = shown, pilot = journey.badge(now)) }
                    // Zwischen zwei Meldungen läuft nur die Uhr weiter; Check-ins von Hand weckt der LiveRideTracker.
                    if (riding == null && simulated == null) break
                    delay(if (simulated != null) 2.seconds else 20.seconds)
                }
            }
        }
    }

    /** Vom LiveRideTracker: die von Hand eingecheckte Fahrt, null ist vorbei. */
    fun manualRide(ride: LiveRide?, statusId: Long?, now: Instant) {
        manual.value = ride?.widget(statusId, now)
    }

    /** Ist so ein Widget auf dem Startbildschirm? */
    suspend fun placed(widget: Class<out GlanceAppWidget>): Boolean =
        runCatching { GlanceAppWidgetManager(context).getGlanceIds(widget).isNotEmpty() }.getOrDefault(false)

    /** Zahlen und Feed neu holen, wenn sie älter als [age] sind und ein Widget sie braucht. */
    fun refresh(age: Duration = FRESH) {
        scope.launch {
            loading.withLock {
                val user = sessions.session.first()?.user?.handle ?: return@withLock
                val numbers = placed(StatsWidget::class.java)
                val feed = placed(FeedWidget::class.java)
                val old = cache?.takeIf { it.user == user }
                val complete = (!numbers || old?.numbers != null) && (!feed || old?.checkins != null)
                if (!numbers && !feed || complete && old != null && Clock.System.now() - old.at < age) return@withLock
                val fresh = runCatching {
                    WidgetCache(
                        user = user,
                        numbers = if (numbers) loadNumbers(user) else old?.numbers,
                        checkins = if (feed) loadFeed(user) else old?.checkins,
                        at = Clock.System.now(),
                    )
                }.onFailure { DebugLog.w("widget", "refresh failed: ${it.message}") }.getOrNull()
                if (fresh != null) { cache = fresh; file.writeText(json.encodeToString(fresh)) }
                val now = fresh ?: old
                publish { it.copy(numbers = now?.numbers, checkins = now?.checkins, failed = fresh == null) }
            }
        }
    }

    private suspend fun loadNumbers(user: String): WidgetNumbers {
        val u = traewelling.getInBackground<TrwlData<TrwlUser>>("/v1/user/$user").data
        return WidgetNumbers(u.totalDistance / 1000, u.totalDuration / 60, u.points, pointsOff(u.pointsEnabled, u.points, u.totalDistance))
    }

    private suspend fun loadFeed(user: String): List<WidgetCheckin> =
        traewelling.getInBackground<TrwlPage<TrwlStatus>>("/v1/dashboard").data.filter { !it.user.username.equals(user, ignoreCase = true) }.take(FEED_MAX).mapNotNull { s ->
            val c = s.checkin
            WidgetCheckin(
                s.id, s.user.displayName, lineLabel(c.lineName), c.category, c.operator?.name, c.routeColor, c.origin.station.name, c.destination.station.name,
                departure = parseTime(c.origin.departureReal ?: c.origin.departurePlanned) ?: return@mapNotNull null,
                arrival = parseTime(c.destination.arrivalReal ?: c.destination.arrivalPlanned) ?: return@mapNotNull null,
                picture = s.user.profilePicture?.let { picture(it) },
            )
        }.also { list -> pictures.listFiles()?.filter { f -> list.none { it.picture == f.path } && f.path != _view.value.me }?.forEach { it.delete() } }

    private val pictures = File(context.filesDir, "widget_pictures")

    /** Kleines Profilbild auf dem Gerät ablegen. Klappt es nicht, zeigt das Widget den Anfangsbuchstaben. */
    private suspend fun picture(url: String): String? = runCatching {
        val file = File(pictures, "%08x.png".format(url.hashCode()))
        if (!file.exists()) {
            val request = coil3.request.ImageRequest.Builder(context).data(url).size(120).allowHardware(false).build()
            val image = (coil3.SingletonImageLoader.get(context).execute(request) as coil3.request.SuccessResult).image
            pictures.mkdirs()
            file.outputStream().use { image.toBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        file.path
    }.getOrNull()

    private suspend fun publish(change: (WidgetView) -> WidgetView) {
        val before = _view.value
        _view.update(change)
        val after = _view.value
        if (before == after) return
        // Nur die Widgets wecken, für die sich etwas geändert hat.
        val look = before.palette != after.palette || before.signedIn != after.signedIn || before.me != after.me
        if (look || before.ride != after.ride) RideWidget().wake()
        if (look || before.pilot != after.pilot) AutopilotWidget().wake()
        if (look || before.numbers != after.numbers || before.failed != after.failed) StatsWidget().wake()
        if (look || before.checkins != after.checkins || before.failed != after.failed) FeedWidget().wake()
    }

    /** Nach einem Abbruch in Glance: kurz warten, dann noch einmal zeichnen. */
    fun again(widget: GlanceAppWidget, id: androidx.glance.GlanceId) {
        DebugLog.w("widget", "composition interrupted, drawing again")
        scope.launch {
            kotlinx.coroutines.delay(500)
            runCatching { widget.update(context, id) }.onFailure { DebugLog.w("widget", "redraw failed: ${it.message}") }
        }
    }

    private suspend fun GlanceAppWidget.wake() {
        runCatching { updateAll(context) }.onFailure { DebugLog.w("widget", "update failed: ${it.message}") }
    }

    fun palette(choice: ThemeChoice): Palette =
        paletteOf(context, choice, context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)

    /** Android 15 zeigt im Auswahlmenü echte Vorschauen. Einmal je App-Version und Design, öfter erlaubt Android es kaum. */
    private suspend fun previews(choice: ThemeChoice) {
        if (Build.VERSION.SDK_INT < 35) return
        val seen = File(context.filesDir, "widget_previews")
        val version = "${io.github.axon05.gleisbuch.app.BuildConfig.VERSION_CODE}-$PREVIEWS-$choice"
        if (runCatching { seen.readText() }.getOrNull() == version) return
        val manager = GlanceAppWidgetManager(context)
        val done = listOf(RideWidgetReceiver::class, AutopilotWidgetReceiver::class, StatsWidgetReceiver::class, FeedWidgetReceiver::class).map { receiver ->
            runCatching { manager.setWidgetPreviews(receiver) == GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS }
                .onFailure { DebugLog.w("widget", "preview failed: ${it.message}") }.getOrDefault(false)
        }
        if (done.all { it }) seen.writeText(version)
    }

    private companion object {
        val FRESH = 20.minutes
        const val FEED_MAX = 8
        /** Hochzählen, wenn die Vorschauen anders aussehen sollen. */
        const val PREVIEWS = 3
    }
}
