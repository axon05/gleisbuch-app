package io.github.axon05.gleisbuch.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.axon05.gleisbuch.app.live.LiveRide
import io.github.axon05.gleisbuch.app.live.LiveRideNotifier
import io.github.axon05.gleisbuch.app.live.LiveRideState
import io.github.axon05.gleisbuch.app.live.StageMode
import io.github.axon05.gleisbuch.app.live.LiveStop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Der echte Weg für Check-ins von Hand, erreichbar aus dem Empfänger. */
@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
interface LiveSimEntryPoint {
    fun tracker(): io.github.axon05.gleisbuch.app.live.LiveRideTracker
}

/**
 * Nur im Debug-Build: spielt eine Fahrt im Zeitraffer als Live-Benachrichtigung ab.
 *
 *   adb shell am broadcast -a app.gleisbuch.debug.LIVE_SIM -p app.gleisbuch --ei speed 40
 *   adb shell am broadcast -a app.gleisbuch.debug.LIVE_SIM -p app.gleisbuch --es category tram
 *   adb shell am broadcast -a app.gleisbuch.debug.LIVE_SIM -p app.gleisbuch --ez stop true
 *   adb shell am broadcast -a app.gleisbuch.debug.LIVE_SIM -p app.gleisbuch --ez stage true   (Bühnenmodus)
 *   adb shell am broadcast -a app.gleisbuch.debug.LIVE_SIM -p app.gleisbuch --ez manual true  (wie ein Check-in
 *       von Hand: echte Uhr, eigener Wecker, Fahrt dauert gut 6 Minuten)
 *   adb shell am broadcast -a app.gleisbuch.debug.LIVE_SIM -p app.gleisbuch --es note riding [--es lang en]
 *       (ein Zustand der Autopilot-Benachrichtigung sofort: ready, station, race, clear, ask, riding, late, tunnel, check, exit, change,
 *       done; off räumt auf. Nur Anzeige, die Knöpfe bewirken nichts, solange kein Autopilot läuft.)
 *
 * Mit --es button listening|asking|riding|off zeigt der Autopilot-Knopf diesen Zustand.
 * Mit --ei kmh 87 zeigt das Titel-Widget dieses Tempo statt des GPS.
 *
 * Ab Bonn Hbf kommt der Zug 3 Minuten später, damit man auch die Verspätung sieht. Realistisch wären mehr.
 */
class LiveSimReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        job?.cancel()
        if (intent.hasExtra("stage")) {
            StageMode.on.value = intent.getBooleanExtra("stage", false)
            return
        }
        if (intent.hasExtra("photo")) {
            StageMode.photo.value = intent.getBooleanExtra("photo", false)
            return
        }
        if (intent.getBooleanExtra("manual", false)) {
            val tracker = dagger.hilt.android.EntryPointAccessors.fromApplication(app, LiveSimEntryPoint::class.java).tracker()
            scope.launch {
                // Zehnmal so schnell wie im Fahrplan, aber mit der echten Uhr: So prüft man den echten Weg samt Wecker.
                val now = Clock.System.now()
                val ride = sampleRide(now).let { r ->
                    r.copy(
                        category = intent.getStringExtra("category") ?: "regional",
                        lineColor = io.github.axon05.gleisbuch.app.live.railArgb(r.line, intent.getStringExtra("category") ?: "regional", null, intent.getStringExtra("color")),
                        stops = r.stops.map { s -> s.copy(planned = now + 30.seconds + (s.planned - now) / 10, real = s.real?.let { t -> now + 90.seconds + (t - now) / 10 }) },
                    )
                }
                tracker.follow(io.github.axon05.gleisbuch.app.live.Tracked(null, null, ride, now))
            }
            return
        }
        LiveRideState.simKmh.value = intent.getIntExtra("kmh", -1).takeIf { it >= 0 }
        intent.getStringExtra("button")?.let { b ->
            LiveRideState.simButton.value = when (b) {
                "listening" -> io.github.axon05.gleisbuch.app.ui.navigation.AutopilotBadge.Listening
                "asking" -> io.github.axon05.gleisbuch.app.ui.navigation.AutopilotBadge.Asking
                "riding" -> io.github.axon05.gleisbuch.app.ui.navigation.AutopilotBadge.Riding("S 11", 0xFFCC2229.toInt(), 0.4f, 12)
                else -> null
            }
            return
        }
        // Prüfbild eines Widgets in 25 Größen: --es widgets ride|idle|autopilot|asking|stats|feed|all [--es theme TRANS]
        intent.getStringExtra("widgets")?.let { which ->
            val theme = intent.getStringExtra("theme")?.let { io.github.axon05.gleisbuch.app.ui.theme.ThemeChoice.valueOf(it) }
            scope.launch {
                for (one in if (which == "all") listOf("ride", "idle", "autopilot", "asking", "stats", "feed") else listOf(which)) {
                    runCatching { WidgetSheet.draw(app, one, theme) }.onFailure { io.github.axon05.gleisbuch.app.data.DebugLog.e("widget", "sheet $one failed at ${it.stackTrace.take(9).joinToString(" < ") { f -> f.className.substringAfterLast('.') + ":" + f.lineNumber }}", it) }
                }
            }
            return
        }
        intent.getStringExtra("note")?.let { note ->
            AutopilotNoteSample.show(app, note, intent.getStringExtra("lang"))
            return
        }
        val notifier = LiveRideNotifier(app)
        if (intent.getBooleanExtra("stop", false)) {
            notifier.cancel()
            LiveRideState.simulated.value = null
            return
        }
        val speed = intent.getIntExtra("speed", 40).coerceIn(1, 600)
        val category = intent.getStringExtra("category") ?: "regional"
        job = scope.launch {
            val start = Clock.System.now()
            val ride = sampleRide(start).copy(category = category, autopilot = true, points = 23, distanceKm = 92.4)
            LiveRideState.simStart = start
            LiveRideState.simSpeed = speed
            LiveRideState.simulated.value = ride
            while (isActive) {
                // Simulierte Zeit: echte Sekunden mal Zeitraffer.
                val now = start + (Clock.System.now() - start) * speed
                notifier.show(ride, now)
                if (ride.arrived(now)) {
                    // Kurz "angekommen" zeigen, dann rückt der Titel wieder in die Mitte.
                    delay(5.seconds)
                    LiveRideState.simulated.value = null
                    break
                }
                delay(1.seconds)
            }
        }
    }

    private fun sampleRide(start: kotlin.time.Instant): LiveRide {
        val late = 3.minutes
        fun stop(name: String, minute: Int, platform: String?, delayed: Boolean = false) =
            LiveStop(name, start + minute.minutes, if (delayed) start + minute.minutes + late else null, platform)
        return LiveRide(
            line = "RE 5",
            category = "regional",
            lineColor = null,
            stops = listOf(
                stop("Köln Hbf", 0, "6"),
                stop("Köln Süd", 4, "2"),
                stop("Brühl", 11, "1"),
                stop("Bonn Hbf", 21, "2", delayed = true),
                stop("Bonn-Bad Godesberg", 26, "1", delayed = true),
                stop("Remagen", 36, "1", delayed = true),
                stop("Andernach", 49, "2", delayed = true),
                stop("Koblenz Hbf", 62, "4", delayed = true),
            ),
        )
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var job: Job? = null
    }
}
