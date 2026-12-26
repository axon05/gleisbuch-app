package io.github.axon05.gleisbuch.app.autopilot

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Vordergrund-Dienst für den Autopiloten, Typ "location": Er ortet nur, solange die
 * Fahrt-Benachrichtigung zu sehen ist; Standort im Hintergrund braucht es deshalb nicht.
 *
 * START_STICKY: Wird die App weggewischt oder vom System beendet, startet Android den Dienst neu, und die Fahrt
 * kommt aus dem Fahrtenbuch zurück. Ohne Fahrtenbuch beendet er sich gleich wieder.
 */
@AndroidEntryPoint
class AutopilotService : Service() {
    @Inject lateinit var controller: AutopilotController

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private lateinit var notifier: AutopilotNotifier

    /**
     * Hält den Prozessor bei gesperrtem Handy kurz wach, aber nur rund um Halte: Ausstieg prüfen und Zeiten nachladen
     * dürfen dort nicht einschlafen. Läuft immer von selbst ab, leert also auch nach einem Fehler nicht den Akku.
     */
    private val wake by lazy {
        getSystemService(android.os.PowerManager::class.java)
            .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "gleisbuch:autopilot").apply { setReferenceCounted(false) }
    }
    private var wokenFor: Int? = null

    private fun keepAwake(state: JourneyState) {
        val s = state as? JourneyState.OnTrain ?: return
        val p = s.progress
        val left = p != null && p.next != wokenFor
        if (p != null) wokenFor = p.next
        if (s.exitCheck != null || left || (p != null && p.remainingM <= 400)) wake.acquire(20_000)
    }

    override fun onCreate() {
        super.onCreate()
        notifier = AutopilotNotifier(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val first = JourneyState.Waiting(emptyList(), null)
        ServiceCompat.startForeground(this, AutopilotNotifier.ID, notifier.build(first), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        if (!controller.running) {
            stop()
            return START_NOT_STICKY
        }
        if (job?.isActive != true) launch()
        return START_STICKY
    }

    private fun launch() {
        job = scope.launch {
                val mine = controller.journeyStarted()
                runCatching {
                    controller.run(
                        scope,
                        onState = { state ->
                            keepAwake(state)
                            notifier.show(state, now = controller.now())
                        },
                        // Erinnerung: dieselbe Meldung, diesmal mit Ton. Die vollen Punkte warten nicht ewig.
                        remind = { _ -> controller.state.value?.let { notifier.show(it, alert = true, now = controller.now()) } },
                    )
                }.onFailure {
                    // Nie still: Bricht die Fahrt ab, steht der Grund im Protokoll. Ein stummer Zugausfall reicht schon.
                    Trace.event("journey.crash", "error" to it.toString(),
                        "where" to it.stackTrace.take(8).joinToString(" < ") { f -> "${f.fileName}:${f.lineNumber}" })
                    android.util.Log.e("Autopilot", "journey crashed", it)
                }
                // Kam während des Endes schon die nächste Fahrt (Simulator: stop, gleich darauf start), fährt die jetzt
                // los. Vorher schaltete das Ende der alten den Dienst ab, und die neue stand am Bahnsteig ohne Zug.
                val next = controller.journeyStarted()
                if (next != null && next != mine) {
                    Trace.event("journey.relaunch")
                    launch()
                } else {
                    stop()
                }
            }
    }

    private fun stop() {
        controller.stopped()
        // Die "Fahrt beendet"-Meldung bleibt stehen, nur der Dienst geht.
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        if (wake.isHeld) wake.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

/** Tipps auf die Knöpfe der Fahrt-Benachrichtigung. Nicht exportiert: Nur die eigene Benachrichtigung kann das. */
@AndroidEntryPoint
class AutopilotActionReceiver : BroadcastReceiver() {
    @Inject lateinit var controller: AutopilotController

    override fun onReceive(context: Context, intent: Intent) {
        val now = controller.now()
        val input = when (intent.getStringExtra(AutopilotNotifier.EXTRA_KIND)) {
            AutopilotNotifier.KIND_PICK -> intent.getStringExtra(AutopilotNotifier.EXTRA_ID)?.let { AutopilotInput.PickTrain(now, it) }
            AutopilotNotifier.KIND_OTHER -> AutopilotInput.OtherTrain(now)
            AutopilotNotifier.KIND_EXIT -> AutopilotInput.ConfirmExit(
                now,
                intent.getLongExtra(AutopilotNotifier.EXTRA_STATION, -1).takeIf { it >= 0 },
            )
            AutopilotNotifier.KIND_ABOARD -> AutopilotInput.StillOnBoard(now)
            AutopilotNotifier.KIND_WRONG -> intent.getStringExtra(AutopilotNotifier.EXTRA_ID)?.let { AutopilotInput.WrongTrip(now, it) }
            AutopilotNotifier.KIND_REVIEW -> {
                val id = intent.getStringExtra(AutopilotNotifier.EXTRA_ID)
                val station = intent.getLongExtra(AutopilotNotifier.EXTRA_STATION, -1)
                if (id != null && station >= 0) controller.correctExit(id, station)
                null
            }
            AutopilotNotifier.KIND_FINISH -> AutopilotInput.Finish(now)
            else -> null
        } ?: return
        controller.send(input)
    }
}
