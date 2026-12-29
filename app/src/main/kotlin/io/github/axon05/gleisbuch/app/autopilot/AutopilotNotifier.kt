package io.github.axon05.gleisbuch.app.autopilot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.axon05.gleisbuch.app.MainActivity
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.live.FAVOURITE
import io.github.axon05.gleisbuch.app.live.TrackerIcon
import io.github.axon05.gleisbuch.app.live.arrivalText
import io.github.axon05.gleisbuch.app.live.autopilotText
import io.github.axon05.gleisbuch.app.live.chip
import io.github.axon05.gleisbuch.app.live.chipText
import io.github.axon05.gleisbuch.app.live.liveRide
import io.github.axon05.gleisbuch.app.live.progressStyle
import io.github.axon05.gleisbuch.app.live.race
import io.github.axon05.gleisbuch.app.live.raceStyle
import io.github.axon05.gleisbuch.app.live.raceText
import io.github.axon05.gleisbuch.app.live.smallIcon
import io.github.axon05.gleisbuch.app.live.unitsAt
import io.github.axon05.gleisbuch.app.ui.posts.lineLabel
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.time.Instant
import kotlin.time.toJavaInstant

/**
 * Die Fahrt-Benachrichtigung des Autopiloten. Sie steht die ganze Fahrt über da und stellt
 * die Fragen: welcher Zug, ausgestiegen? Die Knöpfe gehen an [AutopilotActionReceiver].
 */
class AutopilotNotifier(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    fun build(state: JourneyState, alert: Boolean = false, now: Instant = kotlin.time.Clock.System.now()): Notification {
        ensureChannels()
        val b = NotificationCompat.Builder(context, if (alert) CHANNEL_ALERT else CHANNEL)
            // Pille in der Statusleiste und Now Bar: das Zeichen des Autopiloten und höchstens sieben Buchstaben.
            .setSmallIcon(smallIcon(null, autopilot = true))
            .setShortCriticalText(chipText(context, state.chip(now)))
            .setRequestPromotedOngoing(state !is JourneyState.Finished)
            .setShowWhen(false)
            // Bis eine Linie feststeht, das große Zeichen des Autopiloten; danach das Linienschild (siehe sign).
            .setLargeIcon(TrackerIcon.autopilot(context))
            .setSubText(autopilotText(context, null))
            .setColor(ContextCompat.getColor(context, R.color.live_accent))
            .setOngoing(true)
            .setOnlyAlertOnce(!alert)
            .setSilent(!alert)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setContentIntent(openApp())
        // Leise Frage nach einer Fahrt, die vorbei ist: Linien als Knöpfe, ohne Ton. Mehr Auswahl gibt es in der App.
        state.missed?.let { m ->
            b.setContentTitle(context.getString(R.string.missed_title))
            b.setContentText(m.options.joinToString(" · ") { "${lineLabel(it.trip.departure.line)} → ${it.exit.name}" })
            m.options.take(2).forEachIndexed { i, o -> b.addAction(0, lineLabel(o.trip.departure.line), action(KIND_PICK, id = o.trip.departure.id, code = 40 + i)) }
            b.addAction(0, context.getString(R.string.missed_none), action(KIND_OTHER))
            return b.build()
        }
        when (state) {
            is JourneyState.Waiting -> {
                b.setContentTitle(context.getString(R.string.autopilot_waiting))
                if (state.prospects.isNotEmpty()) b.setContentTitle(context.getString(R.string.autopilot_checking))
                val race = state.prospects.race()
                if (race.isNotEmpty()) {
                    b.setContentText(raceText(race)).setStyle(raceStyle(race))
                    state.station?.let { b.setSubText(autopilotText(context, it.name)) }
                    if (race[0].percent >= FAVOURITE * 100) sign(b, state.prospects.first { lineLabel(it.trip.departure.line) == race[0].line }.trip)
                } else state.station?.let { b.setSubText(autopilotText(context, it.name)) }
                b.addAction(0, context.getString(R.string.autopilot_finish), action(KIND_FINISH))
            }
            is JourneyState.WhichTrain -> {
                val alive = state.options.filter { it.ruledOut == null }
                val likely = state.likely
                b.setContentTitle(
                    if (state.quiet) context.getString(R.string.autopilot_detecting)
                    else likely?.let { context.getString(R.string.autopilot_likely, lineLabel(it.trip.departure.line)) }
                        ?: context.getString(R.string.note_which),
                )
                // Im ruhigen Zustand das Rennen als Balken. Knöpfe erst, wenn wirklich gefragt wird.
                val race = alive.race()
                val departed = context.getString(R.string.autopilot_departed, state.station.name, clock(state.departedAt))
                if (race.isNotEmpty()) {
                    b.setStyle(raceStyle(race)).setContentText(raceText(race)).setSubText(autopilotText(context, departed))
                    if (race[0].percent >= FAVOURITE * 100) sign(b, alive.first { lineLabel(it.trip.departure.line) == race[0].line }.trip)
                } else b.setContentText(departed)
                // Zwei Abfahrten als Knöpfe, der wahrscheinlichste zuerst; mehr passt nicht hinein.
                // Rennen: nichts zu tippen. Knöpfe nur, wenn der Autopilot wirklich fragt.
                if (!state.quiet) alive.take(2).forEachIndexed { i, f ->
                    b.addAction(0, "${lineLabel(f.trip.departure.line)} → ${f.trip.last.name}", action(KIND_PICK, id = f.trip.departure.id, code = i))
                }
                if (!state.quiet) b.addAction(0, context.getString(R.string.autopilot_other_train), action(KIND_OTHER))
                // Beenden geht immer, auch solange er nur zuschaut.
                else b.addAction(0, context.getString(R.string.autopilot_finish), action(KIND_FINISH))
            }
            is JourneyState.OnTrain -> {
                val trip = state.leg.trip
                b.setContentTitle("${lineLabel(trip.departure.line)} → ${trip.last.name}")
                val view = trip.progressAt(state.progress, now)
                b.setContentText(
                    if (state.inTunnel) context.getString(R.string.autopilot_tunnel)
                    else view.arrival?.let { context.getString(R.string.autopilot_next, trip.stops[view.next].name, clock(it)) } ?: trip.last.name,
                )
                // Derselbe Balken wie beim Check-in von Hand, nur dass hier der Standort sagt, wo der Zug ist.
                val ride = state.leg.liveRide()
                if (ride.stops.size > 1) {
                    b.setStyle(progressStyle(context, ride, ride.unitsAt(view, trip.boardIndex)))
                    sign(b, trip)
                    // Ziel bekannt: dann stehen Ziel und Ankunft da, sonst die Endstation ohne Zeit, die niemandem nützt.
                    state.leg.plannedExit?.let { exit ->
                        b.setContentTitle("${lineLabel(trip.departure.line)} → ${exit.name}")
                        val moved = state.progress?.delay ?: kotlin.time.Duration.ZERO
                        exit.arrival?.let { at ->
                            val late = exit.arrivalPlanned?.let { (at + moved - it).inWholeMinutes } ?: 0
                            b.setSubText(autopilotText(context, arrivalText(context, at + moved, late)))
                        }
                    }
                }
                // Prüfung läuft: dieselbe Frage wie in der App, auf 10 % gerundet, damit die Leiste nicht zappelt.
                state.exitCheck?.takeIf { it.visible }?.let { check ->
                    b.setContentTitle(context.getString(R.string.note_got_off))
                    b.setContentText("${context.getString(R.string.autopilot_got_off_at, check.stop.name)} · ${Math.round(check.probability * 10) * 10} %")
                    b.addAction(0, context.getString(R.string.autopilot_exit_yes), action(KIND_EXIT, station = check.stop.stationId, code = 12))
                    b.addAction(0, context.getString(Vehicle.of(trip.departure.product).stillAboard), action(KIND_ABOARD))
                    return b.build()
                }
                // Der eine Eingriff nach der Entscheidung: "das ist absolut falsch".
                b.addAction(0, context.getString(R.string.autopilot_wrong_trip), action(KIND_WRONG, id = trip.departure.id, code = 20))
                b.addAction(0, context.getString(R.string.autopilot_finish), action(KIND_FINISH))
            }
            is JourneyState.WhichExit -> {
                sign(b, state.leg.trip)
                val stop = state.likely
                b.setContentTitle(context.getString(if (stop != null) R.string.note_got_off else R.string.autopilot_which_exit))
                stop?.let { b.setSubText(autopilotText(context, it.name)) }
                b.setContentText(stop?.arrival?.let { context.getString(R.string.autopilot_arrived_at, clock(it)) })
                if (stop != null) b.addAction(0, context.getString(R.string.autopilot_exit_yes), action(KIND_EXIT, station = stop.stationId, code = 10))
                state.options.getOrNull(1)?.let { b.addAction(0, it.name, action(KIND_EXIT, station = it.stationId, code = 11)) }
                b.addAction(0, context.getString(state.vehicle.stillAboard), action(KIND_ABOARD))
            }
            is JourneyState.Changing -> {
                b.setContentTitle(context.getString(R.string.autopilot_changing, state.station.name))
                b.setContentText(context.getString(R.string.autopilot_waiting_next))
                // Schon beim Umsteigen zeigen, welche Anschlüsse im Rennen sind.
                state.prospects.race().takeIf { it.isNotEmpty() }?.let { b.setContentText(raceText(it)).setStyle(raceStyle(it)) }
                // Knapper Ausstieg: der andere Halt als Knopf. Mehr Auswahl gibt es in der App.
                state.legs.lastOrNull()?.takeIf { it.review.isNotEmpty() && it.exit != null }?.let { leg ->
                    b.setContentText(context.getString(R.string.review_note, leg.exit!!.name))
                    leg.review.filter { it.stationId != leg.exit.stationId }.take(2).forEachIndexed { i, stop ->
                        b.addAction(0, context.getString(R.string.review_was, stop.name), action(KIND_REVIEW, id = leg.trip.departure.id, station = stop.stationId, code = 30 + i))
                    }
                }
                b.addAction(0, context.getString(R.string.autopilot_finish), action(KIND_FINISH))
            }
            is JourneyState.Finished -> {
                b.setOngoing(false).setAutoCancel(true)
                b.setContentTitle(context.getString(R.string.autopilot_finished))
                b.setContentText(context.resources.getQuantityString(R.plurals.autopilot_legs, state.legs.size, state.legs.size))
                b.setContentIntent(openApp(MainActivityTarget.FINISHED))
            }
        }
        return b.build()
    }

    /** Das Linienschild mit dem Zeichen des Autopiloten. */
    private fun sign(b: NotificationCompat.Builder, trip: CandidateTrip) {
        b.setLargeIcon(TrackerIcon.sign(context, lineLabel(trip.departure.line), trip.departure.product, null, null, autopilot = true))
    }

    private var shown: String? = null

    /** Nur neu senden, wenn sich etwas Sichtbares ändert; Erinnerungen immer. Sonst blinkt die Leiste wie ein Stellwerk. */
    fun show(state: JourneyState, alert: Boolean = false, now: Instant = kotlin.time.Clock.System.now()) {
        val n = build(state, alert, now)
        val key = listOf(
            n.extras.getCharSequence(Notification.EXTRA_TITLE), n.extras.getCharSequence(Notification.EXTRA_TEXT),
            n.extras.getCharSequence(Notification.EXTRA_SUB_TEXT), n.actions?.joinToString { it.title }, n.channelId,
            // Pille und Balken ändern sich höchstens jede Minute, der Rest seltener.
            NotificationCompat.getShortCriticalText(n), n.extras.getInt(Notification.EXTRA_PROGRESS),
        ).joinToString("|")
        if (!alert && key == shown) return
        shown = key
        manager.notify(ID, n)
        android.util.Log.i("Autopilot", "notification: $key")
    }

    private enum class MainActivityTarget { APP, FINISHED }

    private fun openApp(target: MainActivityTarget = MainActivityTarget.APP): PendingIntent = PendingIntent.getActivity(
        context, target.ordinal,
        Intent(context, MainActivity::class.java)
            .setAction(if (target == MainActivityTarget.FINISHED) AutopilotController.ACTION_FINISHED else AutopilotController.ACTION_OPEN)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun action(kind: String, id: String? = null, station: Long? = null, code: Int = 0): PendingIntent = PendingIntent.getBroadcast(
        context, kind.hashCode() * 31 + code,
        Intent(context, AutopilotActionReceiver::class.java).setAction(ACTION).putExtra(EXTRA_KIND, kind)
            .putExtra(EXTRA_ID, id).apply { if (station != null) putExtra(EXTRA_STATION, station) },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun ensureChannels() {
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.autopilot_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = context.getString(R.string.autopilot_channel_text)
                    setSound(null, null)
                },
            )
        }
        if (manager.getNotificationChannel(CHANNEL_ALERT) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ALERT, context.getString(R.string.autopilot_channel_alert), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = context.getString(R.string.autopilot_channel_alert_text)
                },
            )
        }
    }

    private fun clock(t: Instant): String = TIME.format(t.toJavaInstant().atZone(ZoneId.systemDefault()))

    companion object {
        const val ID = 4712
        const val CHANNEL = "autopilot"
        /** Nur für Erinnerungen: klingelt, damit die vollen Punkte nicht verfallen. */
        const val CHANNEL_ALERT = "autopilot_alert"
        const val ACTION = "app.gleisbuch.AUTOPILOT_ACTION"
        const val EXTRA_KIND = "kind"
        const val EXTRA_ID = "id"
        const val EXTRA_STATION = "station"
        const val KIND_PICK = "pick"
        const val KIND_OTHER = "other"
        const val KIND_EXIT = "exit"
        const val KIND_ABOARD = "aboard"
        const val KIND_FINISH = "finish"
        const val KIND_REVIEW = "review"
        const val KIND_WRONG = "wrong"
        private val TIME = DateTimeFormatter.ofPattern("HH:mm")
    }
}
