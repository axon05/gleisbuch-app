package io.github.axon05.gleisbuch.app.live

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.axon05.gleisbuch.app.MainActivity
import io.github.axon05.gleisbuch.app.R
import kotlin.time.Instant

/**
 * Die Live-Benachrichtigung der laufenden Fahrt: Android-Fortschrittsstil, damit sie als Live-Update
 * in Statusleiste und Now Bar erscheint, aber in den Farben der App. Abschnitte in Linienfarbe, das
 * Verkehrsmittel fährt mit. Text der Pille und Balken kommen aus LiveCard.kt, wie beim Autopiloten.
 */
class LiveRideNotifier(private val context: Context) {

    val allowed: Boolean
        get() = android.os.Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** [statusId]: der Check-in, den ein Tipp öffnet. */
    @android.annotation.SuppressLint("MissingPermission") // Geprüft in [allowed].
    fun show(ride: LiveRide, now: Instant, statusId: Long? = null, onlyChanges: Boolean = false) {
        if (!allowed) return
        // Der Wecker klingelt öfter, als sich etwas ändert. Gleiches nicht noch einmal schicken.
        val key = listOf(ride, statusId, ride.chip(now), ride.nextIndex(now), ride.progressUnits(now))
        if (onlyChanges && key == shown) return
        shown = key
        ensureChannel()
        NotificationManagerCompat.from(context).notify(ID, build(ride, now, statusId))
    }

    private var shown: Any? = null

    /** Beim nächsten Mal auf jeden Fall wieder zeigen, z. B. bei einer neuen Fahrt. */
    fun forget() { shown = null }

    fun cancel() = NotificationManagerCompat.from(context).cancel(ID)

    private fun build(ride: LiveRide, now: Instant, statusId: Long?): android.app.Notification {
        val accent = ContextCompat.getColor(context, R.color.live_accent)
        val next = ride.nextIndex(now)
        val arrived = ride.arrived(now)
        val waiting = next == 0
        val text = when {
            arrived -> context.getString(R.string.live_arrived, ride.destination.name)
            else -> {
                val stop = ride.stops[next]
                listOfNotNull(
                    context.getString(
                        when {
                            waiting -> R.string.live_departure
                            next == ride.stops.lastIndex -> R.string.live_destination
                            else -> R.string.live_next_stop
                        },
                        stop.name,
                    ),
                    stop.platform?.let { context.getString(R.string.live_platform, it) },
                    clock(stop.time) + if (stop.delayMinutes > 0) " (+${stop.delayMinutes})" else "",
                ).joinToString(" · ")
            }
        }
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_RIDE)
                .putExtra(MainActivity.EXTRA_STATUS, statusId ?: -1L).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, CHANNEL)
            // Der Autopilot zeigt überall sein eigenes Zeichen, ein Check-in von Hand das Verkehrsmittel.
            .setSmallIcon(smallIcon(ride.category, ride.autopilot))
            .setColor(accent)
            .setContentTitle("${ride.line} → ${ride.destination.name}")
            .setContentText(text)
            .setSubText(arrivalText(context, ride.destination.time, ride.destination.delayMinutes.toLong()).let { if (ride.autopilot) autopilotText(context, it) else it })
            .setLargeIcon(TrackerIcon.sign(context, ride.line, ride.category, ride.operator, ride.color, ride.autopilot))
            .setShowWhen(false)
            // Die Pille in der Statusleiste: Minuten bis zur Ankunft, vorher die Abfahrtszeit.
            .setShortCriticalText(chipText(context, ride.chip(now)))
            .setStyle(progressStyle(context, ride, ride.progressUnits(now)))
            .setOngoing(!arrived)
            .setAutoCancel(arrived)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setRequestPromotedOngoing(!arrived)
            .setContentIntent(open)
            // Weggewischt heißt: für diese Fahrt nicht mehr.
            .setDeleteIntent(LiveRideReceiver.intent(context, LiveRideReceiver.DISMISSED))
            .apply { if (arrived) setTimeoutAfter(ARRIVED_MS) }
            .build()
    }

    private fun ensureChannel() {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) != null) return
        // Leise Kanal-Wichtigkeit reicht: Eine laufende Fahrt soll man sehen, nicht hören.
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.live_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.live_channel_text)
                setSound(null, null)
                enableVibration(false)
            },
        )
    }

    companion object {
        const val CHANNEL = "ride_live"
        private const val ID = 4711
        /** So lange bleibt "Angekommen" stehen. */
        private const val ARRIVED_MS = 5 * 60_000L
    }
}
