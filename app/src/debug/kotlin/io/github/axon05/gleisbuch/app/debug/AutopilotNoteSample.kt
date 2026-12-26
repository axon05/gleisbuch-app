package io.github.axon05.gleisbuch.app.debug

import android.app.NotificationManager
import android.content.Context
import io.github.axon05.gleisbuch.app.autopilot.AutopilotNotifier
import io.github.axon05.gleisbuch.app.autopilot.BoardDeparture
import io.github.axon05.gleisbuch.app.autopilot.CandidateTrip
import io.github.axon05.gleisbuch.app.autopilot.ExitCheck
import io.github.axon05.gleisbuch.app.autopilot.FinishReason
import io.github.axon05.gleisbuch.app.autopilot.Followed
import io.github.axon05.gleisbuch.app.autopilot.JourneyState
import io.github.axon05.gleisbuch.app.autopilot.LatLon
import io.github.axon05.gleisbuch.app.autopilot.Leg
import io.github.axon05.gleisbuch.app.autopilot.StationArea
import io.github.axon05.gleisbuch.app.autopilot.TripStop
import java.util.Locale
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Jeder Zustand der Autopilot-Benachrichtigung auf Knopfdruck, ohne eine halbe Stunde S-Bahn zu fahren. */
object AutopilotNoteSample {
    fun show(app: Context, note: String, lang: String?) {
        if (note == "off") {
            app.getSystemService(NotificationManager::class.java).cancel(AutopilotNotifier.ID)
            return
        }
        val context = lang?.let { l ->
            app.createConfigurationContext(android.content.res.Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(l)) })
        } ?: app
        val now = Clock.System.now()
        val station = StationArea(1, "Köln Hbf", LatLon(50.943, 6.9586))
        fun trip(id: String, line: String, product: String, last: String, late: Int = 0): CandidateTrip {
            fun stop(n: Long, name: String, minute: Int) = TripStop(
                n, name, null, arrivalPlanned = now + minute.minutes, arrivalReal = now + (minute + late).minutes,
                departurePlanned = now + minute.minutes, departureReal = now + (minute + late).minutes,
            )
            return CandidateTrip(
                BoardDeparture(id, line, now - 6.minutes, product = product),
                listOf(stop(1, "Köln Hbf", -6 - late), stop(2, "Köln Messe/Deutz", -3 - late), stop(3, "Köln Buchforst", 2), stop(4, "Köln-Mülheim", 6), stop(5, last, 14)),
                boardIndex = 0,
            )
        }
        val s11 = trip("a", "S11", "suburban", "Bergisch Gladbach (S)")
        val rb = trip("b", "RB25 (10519)", "regional", "Overath")
        val bus = trip("c", "133", "bus", "Zollstock Südfriedhof")
        fun options(a: Double, b: Double, c: Double) = listOf(Followed(s11, a, confidence = a), Followed(rb, b, confidence = b), Followed(bus, c, confidence = c))
        val leg = Leg(s11, plannedExit = s11.stops[3])
        val legs = listOf(leg)
        val state = when (note) {
            "ready" -> JourneyState.Waiting(emptyList(), null)
            "station" -> JourneyState.Waiting(emptyList(), station)
            "race" -> JourneyState.Waiting(emptyList(), station, options(0.41, 0.33, 0.18))
            "clear" -> JourneyState.WhichTrain(emptyList(), station, now - 1.minutes, options(0.78, 0.17, 0.05), now, quiet = true)
            "ask" -> JourneyState.WhichTrain(emptyList(), station, now - 3.minutes, options(0.46, 0.44, 0.0), now)
            "late" -> trip("a", "S11", "suburban", "Bergisch Gladbach (S)", late = 4).let { t -> Leg(t, plannedExit = t.stops[3]) }.let { JourneyState.OnTrain(listOf(it), it) }
            "tunnel" -> JourneyState.OnTrain(legs, leg, inTunnel = true)
            "check" -> JourneyState.OnTrain(legs, leg, exitCheck = ExitCheck(s11.stops[3], 0.62, now - 20.seconds, now, emptySet()))
            "exit" -> JourneyState.WhichExit(legs, leg, listOf(s11.stops[3], s11.stops[2]), now)
            "change" -> JourneyState.Changing(legs, StationArea(4, "Köln-Mülheim", LatLon(50.958, 7.013)), options(0.0, 0.52, 0.31))
            "done" -> JourneyState.Finished(legs, FinishReason.Rider)
            else -> JourneyState.OnTrain(legs, leg)
        }
        AutopilotNotifier(context).show(state, now = now)
    }
}
