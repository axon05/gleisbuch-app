package io.github.axon05.gleisbuch.app.live

import io.github.axon05.gleisbuch.app.widget.RideWidget
import io.github.axon05.gleisbuch.app.widget.WidgetCenter
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.axon05.gleisbuch.app.autopilot.AutopilotController
import io.github.axon05.gleisbuch.app.data.CheckinListener
import io.github.axon05.gleisbuch.app.data.CheckinRepository
import io.github.axon05.gleisbuch.app.data.DebugLog
import io.github.axon05.gleisbuch.app.data.RideRepository
import io.github.axon05.gleisbuch.app.data.SessionStore
import io.github.axon05.gleisbuch.app.data.SettingsRepository
import io.github.axon05.gleisbuch.app.data.StatusChange
import io.github.axon05.gleisbuch.shared.TrwlStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Die Fahrt, die gerade angezeigt wird. Liegt als Datei auf dem Gerät: Android darf die App jederzeit beenden. */
@Serializable
data class Tracked(val statusId: Long?, val trip: String?, val ride: LiveRide, val refreshed: Instant)

/** Wann die Anzeige das nächste Mal neu gezeichnet wird: wenn die Minutenzahl umspringt oder der nächste Halt erreicht ist. */
fun nextTick(ride: LiveRide, now: Instant): Instant? {
    if (ride.arrived(now)) return null
    // Lange vor der Abfahrt reicht es, eine halbe Stunde vorher aufzuwachen.
    val show = ride.origin.time - LEAD
    if (now < show) return show
    val left = (ride.destination.time - now).inWholeSeconds
    val minute = now + (((left - 1) % 60) + 1).seconds
    val stop = ride.stops.getOrNull(ride.nextIndex(now))?.time ?: minute
    return maxOf(minOf(minute, stop), now + 5.seconds)
}

/**
 * Wann der Wecker für [target] gestellt wird. Android darf ungenaue Wecker um bis zu drei Viertel der Wartezeit
 * verspäten; also früher stellen, sodass der späteste Zeitpunkt genau passt. Klingelt er eher, wird neu gestellt.
 */
fun alarmFor(target: Instant, now: Instant): Instant =
    if (target - now <= 10.seconds) target else now + maxOf((target - now) / 1.75, 6.seconds)

/** So lange vor der Abfahrt erscheint die Anzeige frühestens. */
val LEAD = 30.minutes

/**
 * Zeigt die Fahrt eines Check-ins von Hand als Pille und in der Now Bar. Ohne Dienst im Hintergrund: Ein Wecker, der das
 * Handy nicht aufweckt, zeichnet jede Minute neu, solange der Bildschirm an ist. Schläft das Handy, sieht es niemand.
 * Fährt der Autopilot, schweigt diese Klasse; der hat seine eigene Anzeige, und zwei Pillen für einen Zug sind eine zu viel.
 */
@Singleton
class LiveRideTracker @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val checkins: CheckinRepository,
    private val rides: RideRepository,
    private val settings: SettingsRepository,
    private val sessions: SessionStore,
    private val autopilot: Lazy<AutopilotController>,
    private val widgets: WidgetCenter,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private val notifier = LiveRideNotifier(context)
    private val file = File(context.filesDir, io.github.axon05.gleisbuch.app.data.DemoMode.file("live_ride.json"))
    private val dismissedFile = File(context.filesDir, io.github.axon05.gleisbuch.app.data.DemoMode.file("live_ride_dismissed"))
    private val json = Json { ignoreUnknownKeys = true }

    /** Es gäbe etwas anzuzeigen, aber Android hat noch nie gefragt, ob die App das darf. */
    private val _needsPermission = MutableStateFlow(false)
    val needsPermission: StateFlow<Boolean> = _needsPermission.asStateFlow()

    /** Einmal beim Start der App: Check-ins mithören und eine noch laufende Fahrt wieder aufnehmen. */
    fun start() {
        checkins.addListener(CheckinListener { status -> follow(status, fresh = true) })
        scope.launch {
            checkins.changes.collect { change ->
                val current = lock.withLock { load() }
                if (current?.statusId == null || current.statusId != change.id) return@collect
                when (change) {
                    is StatusChange.Updated -> follow(change.status)
                    is StatusChange.Deleted -> stop()
                }
            }
        }
        scope.launch { sessions.session.map { it != null }.distinctUntilChanged().collect { signedIn -> if (!signedIn) stop() } }
        scope.launch { settings.liveRide.distinctUntilChanged().drop(1).collect { on ->
            if (!on) notifier.cancel()
            if (on || wanted()) runCatching { rides.active() }.getOrNull()?.let { follow(it, fresh = true) } else stop()
        } }
        scope.launch { autopilot.get().state.map { it != null }.distinctUntilChanged().collect { if (it) stop() } }
        tick()
    }

    /** Diese Fahrt anzeigen. [fresh]: gerade erst eingecheckt, dann zählt ein früheres Wegwischen nicht. */
    fun follow(status: TrwlStatus, fresh: Boolean = false) {
        scope.launch {
            if (!wanted() || autopilot.get().running) return@launch
            if (fresh) dismissedFile.delete() else if (dismissed() == status.id) return@launch
            val short = status.liveRide() ?: return@launch
            if (short.arrived(Clock.System.now())) return@launch
            // Sofort mit Ein- und Ausstieg zeigen, die Halte dazwischen kommen nach.
            val known = lock.withLock { load() }?.takeIf { it.statusId == status.id }
            if (known == null) follow(Tracked(status.id, status.checkin.tripUuid, short, Clock.System.now()))
            val full = status.liveRide(stopovers(status.checkin.tripUuid))
            if (full != null && full.stops.size > 2 || known != null) follow(Tracked(status.id, status.checkin.tripUuid, full ?: short, Clock.System.now()))
        }
    }

    suspend fun follow(tracked: Tracked) {
        notifier.forget()
        lock.withLock { file.writeText(json.encodeToString(tracked)) }
        DebugLog.i("live", "showing ${tracked.ride.line}, ${tracked.ride.stops.size} stops")
        if (!notifier.allowed && settings.liveRide.first()) _needsPermission.value = true
        draw()
    }

    fun permissionAsked() {
        _needsPermission.value = false
        tick()
    }

    fun stop() {
        scope.launch {
            val had = lock.withLock { file.delete() }
            if (had) notifier.cancel()
            widgets.manualRide(null, null, Clock.System.now())
            alarms.cancel(LiveRideReceiver.intent(context, LiveRideReceiver.TICK))
        }
    }

    /** Vom Nutzer weggewischt. */
    fun dismiss() {
        scope.launch {
            lock.withLock { load() }?.statusId?.let { dismissedFile.writeText(it.toString()) }
            stop()
        }
    }

    /** Neu zeichnen; [done] läuft danach auf jeden Fall. */
    fun tick(done: () -> Unit = {}) {
        scope.launch {
            try {
                // Ein Empfänger hat etwa zehn Sekunden, dann räumt Android ihn weg.
                withTimeoutOrNull(8.seconds) { draw(); refresh() }
            } catch (e: Exception) {
                DebugLog.w("live", "update failed: ${e.message}")
            } finally {
                done()
            }
        }
    }

    /** Jemand will die Fahrt sehen: die Benachrichtigung oder das Widget auf dem Startbildschirm. */
    private suspend fun wanted(): Boolean = settings.liveRide.first() || widgets.placed(RideWidget::class.java)

    private suspend fun draw() = lock.withLock {
        val tracked = load() ?: return@withLock
        if (autopilot.get().running) return@withLock
        val now = Clock.System.now()
        if (now >= tracked.ride.origin.time - LEAD) widgets.manualRide(tracked.ride, tracked.statusId, now)
        if (now >= tracked.ride.origin.time - LEAD && settings.liveRide.first()) notifier.show(tracked.ride, now, tracked.statusId, onlyChanges = true)
        val next = nextTick(tracked.ride, now)
        // Angekommen: "Da" bleibt kurz stehen, die Datei ist weg, und mit ihr der Wecker.
        if (next == null) file.delete()
        // RTC ohne WAKEUP: Der Wecker klingelt erst, wenn das Handy sowieso wach ist.
        else alarms.set(AlarmManager.RTC, alarmFor(next, now).toEpochMilliseconds(), LiveRideReceiver.intent(context, LiveRideReceiver.TICK))
    }

    /** Alle fünf Minuten neue Zeiten holen: Verspätungen halten sich nicht an den Fahrplan. */
    private suspend fun refresh() {
        val old = lock.withLock { load() } ?: return
        val id = old.statusId ?: return
        if (Clock.System.now() - old.refreshed < REFRESH) return
        val status = runCatching { rides.status(id) }.getOrNull() ?: return
        val ride = status.liveRide(stopovers(status.checkin.tripUuid)) ?: return
        val same = lock.withLock {
            // In der Zwischenzeit beendet oder gewechselt? Dann gehören diese Zeiten niemandem mehr.
            (load()?.statusId == id).also { if (it) file.writeText(json.encodeToString(old.copy(ride = ride, refreshed = Clock.System.now()))) }
        }
        if (same) draw()
    }

    private suspend fun stopovers(trip: String?) = trip?.let { runCatching { rides.stopovers(it) }.getOrNull() }.orEmpty()

    private fun load(): Tracked? = runCatching { json.decodeFromString<Tracked>(file.readText()) }.getOrNull()
    private fun dismissed(): Long? = runCatching { dismissedFile.readText().toLong() }.getOrNull()

    private val alarms get() = context.getSystemService(AlarmManager::class.java)

    private companion object {
        val REFRESH = 5.minutes
    }
}

/** Wecker und Wegwischen der Live-Anzeige. Nicht exportiert: Das geht nur die App selbst etwas an. */
@AndroidEntryPoint
class LiveRideReceiver : BroadcastReceiver() {
    @Inject lateinit var tracker: LiveRideTracker

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            TICK -> goAsync().let { pending -> tracker.tick { pending.finish() } }
            DISMISSED -> tracker.dismiss()
        }
    }

    companion object {
        const val TICK = "app.gleisbuch.LIVE_TICK"
        const val DISMISSED = "app.gleisbuch.LIVE_DISMISSED"

        fun intent(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
            context, 0, Intent(context, LiveRideReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
