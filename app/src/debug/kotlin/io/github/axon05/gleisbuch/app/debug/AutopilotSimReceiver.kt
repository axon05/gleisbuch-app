package io.github.axon05.gleisbuch.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import io.github.axon05.gleisbuch.app.autopilot.CheckInProblem
import io.github.axon05.gleisbuch.app.autopilot.AutopilotController
import io.github.axon05.gleisbuch.app.autopilot.BoardDeparture
import io.github.axon05.gleisbuch.app.autopilot.CandidateTrip
import io.github.axon05.gleisbuch.app.autopilot.Geo
import io.github.axon05.gleisbuch.app.autopilot.LatLon
import io.github.axon05.gleisbuch.app.autopilot.SimulatedLocationSource
import io.github.axon05.gleisbuch.app.autopilot.StationArea
import io.github.axon05.gleisbuch.app.autopilot.Timetable
import io.github.axon05.gleisbuch.app.autopilot.TrackSynth
import io.github.axon05.gleisbuch.app.autopilot.TripStop
import javax.inject.Inject
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Nur im Debug-Build: eine ganze Autopilot-Fahrt ohne aus dem Haus zu gehen. Künstliche Spur, eigener Fahrplan,
 * Zeitraffer; im Trockenlauf, also nie ein echter Check-in bei Träwelling.
 *
 *   adb shell am broadcast -a app.gleisbuch.debug.AUTOPILOT_SIM -p app.gleisbuch --ei speed 4
 *   adb shell am broadcast -a app.gleisbuch.debug.AUTOPILOT_SIM -p app.gleisbuch --ez stop true
 *   adb shell am broadcast -a app.gleisbuch.debug.AUTOPILOT_SIM -p app.gleisbuch --ez arm true
 *
 *   … --ei fail 1       der erste Check-in schlägt fehl
 *   … --ez tunnel true  zwischen Deutz und Mülheim kein GPS
 *
 * Mit arm wird die Fahrt nur bereitgelegt: Sie beginnt, wenn man in der App den Autopilot-Knopf hält (für Aufnahmen).
 * Auch dann bleibt es ein Trockenlauf, bis SIM --es cmd stop kommt.
 *
 * Die Fahrt: zu Fuß zum Kölner Hbf, RE 1 bis Köln-Mülheim, raus. Zur gleichen Minute fahren eine S 12 nach Westen
 * und eine RB 25 über Deutz; die Erkennung muss sie auseinanderhalten. Wie im echten Leben, nur pünktlicher.
 */
@AndroidEntryPoint
class AutopilotSimReceiver : BroadcastReceiver() {
    @Inject lateinit var controller: AutopilotController

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getBooleanExtra("stop", false)) {
            controller.finish()
            return
        }
        if (controller.running) return
        val speed = intent.getIntExtra("speed", 4).coerceIn(1, 60)
        val start = Clock.System.now()
        val world = DemoWorld(start)
        controller.dryRun = true
        controller.simulatedTimetable = world.timetable
        controller.clock = { start + (Clock.System.now() - start) * speed }
        controller.simulated = SimulatedLocationSource(world.track(intent.getBooleanExtra("tunnel", false)), speed.toDouble())
        controller.simulatedFailures = intent.getIntExtra("fail", 0)
        controller.simulatedProblem = when (intent.getStringExtra("why")) {
            "overlap" -> CheckInProblem.Overlap(listOf("RE 5"))
            "offline" -> CheckInProblem.Offline
            "pause" -> CheckInProblem.Pause
            "signedout" -> CheckInProblem.SignedOut
            "refused" -> CheckInProblem.Refused(422)
            "unknown" -> CheckInProblem.Unknown
            else -> CheckInProblem.Down(503)
        }
        if (intent.getBooleanExtra("arm", false)) {
            controller.simulationPinned = true
            return
        }
        // Wie im echten Leben: Wo man aussteigt, weiß der Autopilot nicht.
        controller.start(emptySet(), null, null)
    }
}

private class DemoWorld(private val s: Instant) {
    fun at(min: Int, sec: Int = 0) = s + min.minutes + sec.seconds

    val hbf = StationArea(8000207, "Köln Hbf", LatLon(50.9430, 6.9586))
    val deutz = StationArea(8003368, "Köln Messe/Deutz", LatLon(50.9406, 6.9746))
    val muelheim = StationArea(8000208, "Köln-Mülheim", LatLon(50.9585, 7.0060))
    val leverkusen = StationArea(8006713, "Leverkusen Mitte", LatLon(51.0335, 6.9880))
    val ehrenfeld = StationArea(8000143, "Köln-Ehrenfeld", LatLon(50.9515, 6.9175))
    val trimborn = StationArea(8003399, "Köln Trimbornstraße", LatLon(50.9370, 7.0000))
    private val stations = listOf(hbf, deutz, muelheim, leverkusen, ehrenfeld, trimborn)

    // Nur Kulisse: Halte weiterer Linien, damit der Netzplan aussieht wie in Köln. Hier wird nie ein- oder ausgestiegen.
    private var next = 9_000_000L
    private fun far(name: String, lat: Double, lon: Double) = StationArea(next++, name, LatLon(lat, lon))
    private val sued = far("Köln Süd", 50.9270, 6.9360)
    private val bruehl = far("Brühl", 50.8290, 6.9040)
    private val buchforst = far("Köln-Buchforst", 50.9520, 6.9930)
    private val holweide = far("Köln-Holweide", 50.9680, 7.0480)
    private val gladbach = far("Bergisch Gladbach", 50.9910, 7.1230)
    private val hansaring = far("Köln Hansaring", 50.9493, 6.9510)
    private val nippes = far("Köln-Nippes", 50.9650, 6.9530)
    private val longerich = far("Köln-Longerich", 50.9800, 6.9130)
    private val frankfurter = far("Köln Frankfurter Straße", 50.9170, 7.0480)
    private val airport = far("Köln/Bonn Flughafen", 50.8790, 7.1200)
    private val loevenich = far("Köln-Lövenich", 50.9450, 6.8230)
    private val roesrath = far("Rösrath", 50.8960, 7.1810)
    private val benrath = far("Düsseldorf-Benrath", 51.1610, 6.8790)

    private data class Call(val st: StationArea, val arr: Int?, val dep: Int?, val platform: String)
    private data class Run(val id: String, val line: String, val calls: List<Call>)

    private val runs = listOf(
        Run("sim-re1", "RE 1", listOf(Call(hbf, null, 7, "5"), Call(deutz, 9, 10, "11"), Call(muelheim, 14, 15, "2"), Call(leverkusen, 22, 23, "3"), Call(benrath, 34, null, "2"))),
        Run("sim-s12", "S 12", listOf(Call(hbf, null, 7, "10"), Call(ehrenfeld, 12, 13, "3"), Call(loevenich, 20, null, "1"))),
        Run("sim-rb25", "RB 25", listOf(Call(hbf, null, 8, "4"), Call(deutz, 10, 11, "12"), Call(trimborn, 14, 15, "1"), Call(roesrath, 30, null, "1"))),
        Run("sim-s11", "S 11", listOf(Call(hbf, null, 26, "11"), Call(deutz, 28, 29, "9"), Call(buchforst, 32, 32, "1"), Call(muelheim, 34, 35, "1"), Call(holweide, 39, 39, "1"), Call(gladbach, 47, null, "1"))),
        Run("sim-s6", "S 6", listOf(Call(hbf, null, 27, "10"), Call(hansaring, 29, 29, "1"), Call(nippes, 32, 32, "1"), Call(longerich, 37, null, "1"))),
        Run("sim-s19", "S 19", listOf(Call(hbf, null, 28, "11"), Call(deutz, 30, 31, "9"), Call(trimborn, 34, 34, "1"), Call(frankfurter, 38, 38, "1"), Call(airport, 45, null, "2"))),
        Run("sim-re5", "RE 5", listOf(Call(hbf, null, 29, "9"), Call(sued, 34, 35, "1"), Call(bruehl, 43, null, "2"))),
    )

    private fun Call.stop() = TripStop(st.id, st.name, st.center, arr?.let(::at), null, dep?.let(::at), null, platform)

    val timetable = object : Timetable {
        override suspend fun stationsNear(p: LatLon, radiusM: Double) =
            stations.filter { Geo.distanceM(it.center, p) <= radiusM }.sortedBy { Geo.distanceM(it.center, p) }

        override suspend fun departures(station: StationArea, around: Instant) = runs.mapNotNull { r ->
            val i = r.calls.indexOfFirst { it.st.id == station.id }
            val c = r.calls.getOrNull(i)?.takeIf { it.dep != null } ?: return@mapNotNull null
            BoardDeparture(r.id, r.line, at(c.dep!!), null, c.platform, false, r.calls[i + 1].st.center, if (r.line.startsWith("S")) "suburban" else "regional")
        }

        override suspend fun trip(station: StationArea, departure: BoardDeparture): CandidateTrip? {
            val r = runs.firstOrNull { it.id == departure.id } ?: return null
            return CandidateTrip(departure, r.calls.map { it.stop() }, r.calls.indexOfFirst { it.st.id == station.id })
        }

        override suspend fun platforms(station: StationArea) = emptyMap<String, LatLon>()
    }

    /** [tunnel]: ab Minute 12:20 keine Ortung, bis man in Mülheim zu Fuß wieder auftaucht. */
    fun track(tunnel: Boolean = false) = whole().filter { !tunnel || it.time < at(12, 20) || it.time > at(16, 30) }

    private fun whole() = TrackSynth(LatLon(50.9445, 6.9530), s)
        .moveTo(LatLon(50.9432, 6.9590), 4.minutes)
        .stay(3.minutes)
        .moveTo(deutz.center, 2.minutes)
        .stay(1.minutes)
        .moveTo(muelheim.center, 4.minutes)
        .stay(30.seconds)
        .moveTo(LatLon(50.9605, 7.0115), 4.minutes)
        .stay(15.minutes)
        .build()
}
