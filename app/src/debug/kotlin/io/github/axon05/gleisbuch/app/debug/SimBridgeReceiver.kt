package io.github.axon05.gleisbuch.app.debug

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.SystemClock
import dagger.hilt.android.AndroidEntryPoint
import io.github.axon05.gleisbuch.app.autopilot.AutopilotController
import io.github.axon05.gleisbuch.app.autopilot.AutopilotInput
import io.github.axon05.gleisbuch.app.autopilot.Trace
import io.github.axon05.gleisbuch.app.data.CheckinRepository
import io.github.axon05.gleisbuch.shared.TrwlDeparture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File
import javax.inject.Inject
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Nur im Debug-Build: die Brücke zum Autopilot-Simulator am PC (tools/autopilot-sim). Alles über adb, nur die Shell
 * darf senden. Der Autopilot läuft dabei echt: echter Fahrplan von Träwelling, echte Standortverarbeitung; nur die
 * Ortungen kommen vom PC (als Test-Standortquelle, für die App nicht von echtem GPS zu unterscheiden) und eingecheckt
 * wird im Trockenlauf, also nie auf dem echten Konto.
 *
 *   am broadcast -a app.gleisbuch.debug.SIM -p app.gleisbuch --es cmd start
 *   am broadcast … --es cmd gps --es lat 50.9430 --es lon 6.9589 --es acc 8 --es speed 12.5 --es bearing 80 \
 *                  [--es t 2026-12-23T05:31:00Z --es rate 50]   (Simulationszeit der Ortung, Tempo: PC gibt den Takt)
 *   am broadcast … --es cmd note --es text '…'                     (Notiz vom PC ins Protokoll)
 *   am broadcast … --es cmd tick --es t 2026-12-23T05:31:10Z     (nur Zeittakt, z. B. im Tunnel)
 *   am broadcast … --es cmd clock --es t 2026-12-23T05:24:00Z --es speed 10   (Simulationszeit und Zeitraffer)
 *   am broadcast … --es cmd sense --es v S@2026-12-23T05:31:10Z,T@…   (Rüttelfenster und Schritte aus einem Protokoll)
 *   am broadcast … --es cmd pick --es id <tripId>       (Antwort "welcher Zug")
 *   am broadcast … --es cmd whereto --es station <id>   (Antwort "bis wohin")
 *   am broadcast … --es cmd exit --es station <id>      (Antwort "ausgestiegen")
 *   am broadcast … --es cmd aboard | other | finish | stop
 *   am broadcast … --es cmd dump --es lat … --es lon …  (Netz rundherum nach files/sim/net.json)
 *   am broadcast … --es cmd dump --es station <id>      (Netz an einem Halt, für Umstiege)
 *   am broadcast … --es cmd dump --es station <id> --es time 2026-12-23T05:40:00Z   (Abfahrten ab dann)
 *
 * Voraussetzung, einmal: adb shell appops set app.gleisbuch.debug android:mock_location allow
 */
@AndroidEntryPoint
class SimBridgeReceiver : BroadcastReceiver() {
    @Inject lateinit var controller: AutopilotController
    @Inject lateinit var checkin: CheckinRepository

    override fun onReceive(context: Context, intent: Intent) {
        val cmd = intent.getStringExtra("cmd") ?: return
        fun str(k: String) = intent.getStringExtra(k)
        fun num(k: String) = str(k)?.toDoubleOrNull()
        val now = controller.now()
        if (cmd != "gps" && cmd != "tick" && cmd != "note" && cmd != "motion" && cmd != "sense") Trace.event("sim.cmd", "cmd" to cmd, "extras" to intent.extras?.keySet()?.associateWith { str(it) })
        when (cmd) {
            "start" -> {
                shown = kotlin.time.Instant.DISTANT_PAST // Neuer Lauf: Uhr frei, die erste Ortung setzt sie.
                // Standard ist der echte Weg über Androids Ortungsdienst (gefälschtes GPS). "direct" nur für Logik-Tests
                // jenseits dessen, was Android schafft.
                controller.simDirect = str("direct") == "1"
                // Probelauf: beim Check-in trotzdem bei Träwelling nachsehen (nur lesen), ob Fahrt und Halte gefunden werden.
                controller.verifyTrwl = str("trwl") != "0"
                if (controller.running) {
                    Trace.event("sim.error", "message" to "autopilot already running; send stop first")
                    return
                }
                mock(context, enable = true)
                controller.simulationPinned = true
                controller.dryRun = true
                // Fahrplan vom PC (Transitous) statt Träwelling, wenn der Simulator einen anbietet.
                controller.simulatedTimetable = str("timetable")?.let { SimHttpTimetable(it) { controller.clock() } }
                // Nachgebautes Bordportal des PCs: antwortet nur, solange die Simulation in einem ICE oder IC sitzt.
                str("timetable")?.let { controller.portal.base = "$it/portal" }
                controller.start(emptySet(), str("destination")?.toLongOrNull(), str("destinationName"))
            }
            // Nur in den Simulationsmodus, ohne Fahrt: Danach startet jede Fahrt aus der App als Testfahrt.
            "sim" -> {
                shown = kotlin.time.Instant.DISTANT_PAST
                mock(context, enable = true)
                controller.simulationPinned = true
                controller.dryRun = true
                str("timetable")?.let { controller.simulatedTimetable = SimHttpTimetable(it) { controller.clock() }; controller.portal.base = "$it/portal" }
            }
            "gps" -> {
                val lat = num("lat") ?: return
                val lon = num("lon") ?: return
                // Der PC gibt den Takt: Jede Ortung bringt ihre Simulationszeit mit, die Uhr der App folgt.
                str("t")?.let { setClock(kotlin.time.Instant.parse(it), num("rate")?.coerceIn(0.05, 1000.0) ?: controller.timeScale) }
                // Zeitstempel der Ortung = Zeit vom PC, nicht die gedeckelte App-Uhr: Stand die kurz, bekamen drei
                // Ortungen dieselbe Sekunde, und der Filter warf zwei davon als Doppelte weg.
                val now = str("t")?.let { kotlin.time.Instant.parse(it) } ?: controller.now()
                controller.sync.value = controller.sync.value.copy(simSent = now)
                push(context, lat, lon, num("acc")?.toFloat() ?: 8f, num("speed")?.toFloat(), num("bearing")?.toFloat(), now)
                // Direkt in den Autopiloten, mit der Zeit vom PC: Androids Ortungsdienst kommt im Zeitraffer nicht mit.
                if (controller.simDirect) {
                    val at = str("t")?.let { kotlin.time.Instant.parse(it) } ?: now
                    controller.simFixes.tryEmit(
                        io.github.axon05.gleisbuch.app.autopilot.Fix(
                            io.github.axon05.gleisbuch.app.autopilot.LatLon(lat, lon), at, num("acc")?.toFloat() ?: 8f, num("speed")?.toFloat(),
                        ),
                    )
                }
            }
            "clock" -> {
                // Simulationszeit: ab jetzt gilt t (ISO) und läuft mit speed weiter. Nochmal senden = neu ansetzen.
                val t = str("t")?.let { kotlin.time.Instant.parse(it) } ?: now
                setClock(t, num("speed")?.coerceIn(0.05, 1000.0) ?: controller.timeScale)
                Trace.event("sim.clock", "t" to t.toString(), "speed" to controller.timeScale)
            }
            // Zeittakt vom PC (z. B. im Tunnel, wenn keine Ortung kommt): Uhr auf t, Tempo bleibt.
            "tick" -> str("t")?.let { setClock(kotlin.time.Instant.parse(it), num("speed")?.coerceIn(0.05, 1000.0) ?: controller.timeScale) }
            // Bewegung vom PC: t = erste Sekunde (ISO), v = Rüttel-Werte pro Sekunde, mit Komma getrennt.
            "motion" -> {
                val t0 = str("t")?.let { kotlin.time.Instant.parse(it) } ?: return
                val values = str("v")?.split(",")?.mapNotNull { it.toDoubleOrNull() }.orEmpty()
                val sent = values.withIndex().count { (i, v) ->
                    controller.simulatedMotion.tryEmit(io.github.axon05.gleisbuch.app.autopilot.MotionSample(t0 + i.seconds, v))
                }
                Trace.event("sim.motion", "t" to t0.toString(), "n" to values.size, "sent" to sent,
                    "still" to values.count { it < 0.12 }, "subscribers" to controller.simulatedMotion.subscriptionCount.value)
            }
            // Aus einem Protokoll: fertige Rüttelfenster und Schritte mit ihren Zeiten, z. B. "S@…Z,R@…Z,W@…Z,T@…Z" (T = Schritte).
            "sense" -> str("v")?.split(",")?.forEach { one ->
                // Mitfahrer: "P@Zeit|Fahrt|Sicherheit", als hätte ein Handy nebenan das gefunkt.
                val parts = one.substringAfter('@').split('|')
                val t = runCatching { kotlin.time.Instant.parse(parts[0]) }.getOrNull() ?: return@forEach
                when (one.first()) {
                    'S' -> controller.send(AutopilotInput.Shaking(t, io.github.axon05.gleisbuch.app.autopilot.Shake.Still))
                    'R' -> controller.send(AutopilotInput.Shaking(t, io.github.axon05.gleisbuch.app.autopilot.Shake.Rolling))
                    'W' -> controller.send(AutopilotInput.Shaking(t, io.github.axon05.gleisbuch.app.autopilot.Shake.Walking))
                    'T' -> controller.send(AutopilotInput.Steps(t))
                    'P' -> {
                        val tag = io.github.axon05.gleisbuch.app.autopilot.RideModel.run { tripTag(parts[1], bucket(t)) }
                        controller.send(AutopilotInput.PeerSays(t, tag, parts[2].toDouble()))
                    }
                }
            }
            // Notiz vom PC ins Protokoll, z. B. "Bielefeld Hbf: 34 stops to go to Berlin Hbf".
            "note" -> Trace.event("sim.note", "text" to str("text"))
            "pick" -> str("id")?.let { controller.send(AutopilotInput.PickTrain(now, it)) }
            "whereto" -> str("station")?.toLongOrNull()?.let { controller.send(AutopilotInput.PickExit(now, it)) }
            "exit" -> controller.send(AutopilotInput.ConfirmExit(now, str("station")?.toLongOrNull()))
            "aboard" -> controller.send(AutopilotInput.StillOnBoard(now))
            "other" -> controller.send(AutopilotInput.OtherTrain(now))
            "finish" -> controller.finish()
            "stop" -> {
                shown = kotlin.time.Instant.DISTANT_PAST // Nächster Lauf beginnt mit freier Uhr.
                if (controller.running) controller.finish()
                mock(context, enable = false)
                controller.simulationPinned = false
                controller.portal.base = io.github.axon05.gleisbuch.app.autopilot.BoardPortal.DEFAULT_BASE
                // Simulationsmodus aus: Banner weg, Träwelling-Sperre auf.
                controller.dryRun = false
                controller.clock = { Clock.System.now() }
                controller.timeScale = 1.0
            }
            "dump" -> {
                val pending = goAsync()
                scope.launch {
                    runCatching { dump(context, num("lat"), num("lon"), str("station")?.toLongOrNull(), str("time")?.let { kotlin.time.Instant.parse(it) }) }
                        .onFailure { Trace.event("sim.error", "message" to "dump failed: ${it.javaClass.simpleName} ${it.message}") }
                    pending.finish()
                }
            }
            else -> Trace.event("sim.error", "message" to "unknown cmd $cmd")
        }
    }

    /** Uhr der App auf Simulationszeit [t], läuft mit [speed] weiter bis zum nächsten Takt vom PC. */
    private fun setClock(t: kotlin.time.Instant, speed: Double) {
        val anchor = SystemClock.elapsedRealtime()
        controller.timeScale = speed
        // Neuer Lauf oder bewusst zurückgespult (mehr als eine Minute zurück): Uhr frei. Kleine Verdreher dagegen
        // gleicht die Uhr aus, sie läuft dann nicht rückwärts. Vorher galt eine Stunde, und ein neuer Lauf, der
        // 55 min früher begann, fand eine Uhr vor, die stur auf dem alten Lauf stand und jede Ortung verwarf.
        if (t < shown - 1.minutes) shown = kotlin.time.Instant.DISTANT_PAST
        // Der PC gibt den Takt: höchstens 10 s Simulation über seine letzte Zeit hinaus. Bei 1000x lief die App sonst
        // zehn Minuten voraus, wenn die nächste Ortung auf sich warten ließ, und danach kamen Ortungen aus der
        // Vergangenheit. Zeitreisen gibt es nicht einmal im Fahrplan.
        io.github.axon05.gleisbuch.app.autopilot.Trace.event("sim.clockset", "t" to t.toString(), "speed" to speed, "shown" to shown.toString())
        controller.clock = {
            val ahead = minOf(((SystemClock.elapsedRealtime() - anchor) * speed).toLong(), 10_000L)
            maxOf(t + ahead.milliseconds, shown).also { shown = it }
        }
    }

    // ------------------------------------------------------------------ Test-Standortquelle

    @SuppressLint("MissingPermission")
    private fun mock(context: Context, enable: Boolean) {
        val manager = context.getSystemService(LocationManager::class.java) ?: return
        for (p in PROVIDERS) runCatching {
            if (enable) {
                runCatching { manager.removeTestProvider(p) }
                manager.addTestProvider(
                    p, false, false, false, false, true, true, true,
                    ProviderProperties.POWER_USAGE_LOW, ProviderProperties.ACCURACY_FINE,
                )
                manager.setTestProviderEnabled(p, true)
            } else {
                manager.removeTestProvider(p)
            }
        }.onFailure {
            // Häufigster Grund: Gleisbuch ist nicht als Standort-Simulations-App erlaubt (siehe oben, appops).
            Trace.event("sim.error", "message" to "mock provider $p: ${it.javaClass.simpleName} ${it.message}")
        }
        Trace.event("sim.mock", "enabled" to enable)
    }

    private fun push(context: Context, lat: Double, lon: Double, acc: Float, speed: Float?, bearing: Float?, at: kotlin.time.Instant) {
        val manager = context.getSystemService(LocationManager::class.java) ?: return
        for (p in PROVIDERS) runCatching {
            val l = Location(p).apply {
                latitude = lat
                longitude = lon
                accuracy = acc
                // Simulationszeit, nicht Wanduhr: Im Zeitraffer müssen Ortung und Fahrplan zusammenpassen.
                time = at.toEpochMilliseconds()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                speed?.let { setSpeed(it) }
                bearing?.let { setBearing(it) }
            }
            runCatching { manager.setTestProviderLocation(p, l) }.recoverCatching {
                // Provider weg (z. B. ein zweiter Simulator hat "stop" geschickt): neu anlegen, einmal nachreichen.
                if (it !is IllegalArgumentException || !controller.dryRun) throw it
                mock(context, enable = true)
                manager.setTestProviderLocation(p, l)
            }.getOrThrow()
        }.onFailure { Trace.event("sim.error", "message" to "gps $p: ${it.javaClass.simpleName} ${it.message}") }
    }

    // ------------------------------------------------------------------ Netz für den Simulator

    /**
     * Schreibt das echte Netz rundherum nach files/sim/net.json: nächste Halte, Abfahrten der nächsten Stunde und je
     * Abfahrt die Fahrt mit allen Halten, Koordinaten und Zeiten. Dieselben Daten, die der Autopilot sieht.
     */
    private suspend fun dump(context: Context, lat: Double?, lon: Double?, station: Long?, time: kotlin.time.Instant? = null) {
        val stations = when {
            station != null -> listOfNotNull(checkin.departures(station, null, null).data.firstOrNull()?.station)
            // Alles rundherum, wie im echten Leben: Bahnhof, Bushaltestellen, Straßenbahn, bis 800 m.
            lat != null && lon != null -> checkin.stopsAround(lat, lon, 800, limit = 30)
                .filter { it.latitude != null }
            else -> emptyList()
        }
        val departures = kotlinx.coroutines.coroutineScope {
            stations.map { s ->
                async {
                    // Zwei Blöcke: jetzt und in 30 min, damit es genug Auswahl gibt.
                    // Ab [time] (z. B. Ankunft beim Umstieg) oder ab jetzt.
                    val from = time ?: Clock.System.now()
                    listOf(from, from + 30.minutes).flatMap { t ->
                        runCatching { checkin.departures(s.id, t, null).data }.getOrDefault(emptyList())
                    }
                }
            }.awaitAll().flatten().distinctBy { it.tripId + it.station.id }.filter { !it.cancelled }
        }
        // Alle Verbindungen der Stunde, jede mit ihrer Fahrt (Halte, Zeiten, Koordinaten). Grenze nur gegen Ausreißer.
        val chosen = departures.sortedBy { it.plannedWhen }.take(200)
        val trips = kotlinx.coroutines.coroutineScope {
            chosen.map { d -> async { d to runCatching { checkin.trip(d.tripId, d.line.name) }.getOrNull() } }.awaitAll()
        }
        val json = buildJsonObject {
            put("createdAt", Clock.System.now().toString())
            putJsonArray("stations") {
                stations.forEach { s ->
                    add(buildJsonObject { put("id", s.id); put("name", s.name); put("lat", s.latitude); put("lon", s.longitude) })
                }
            }
            putJsonArray("departures") {
                trips.forEach { (d, t) ->
                    if (t == null) return@forEach
                    add(departureJson(d, t))
                }
            }
        }
        val file = File(context.filesDir, "sim/net.json").apply { parentFile?.mkdirs() }
        file.writeText(json.toString())
        Trace.event("sim.dump", "path" to file.absolutePath, "stations" to stations.size, "departures" to trips.count { it.second != null })
    }

    private fun departureJson(d: TrwlDeparture, t: io.github.axon05.gleisbuch.shared.TrwlTrip): JsonObject = buildJsonObject {
        put("tripId", d.tripId)
        put("line", d.line.name)
        put("product", d.line.product)
        put("direction", d.direction)
        put("planned", d.plannedWhen)
        put("real", d.`when`)
        put("platform", d.platform ?: d.plannedPlatform)
        put("boardId", d.station.id)
        put("color", t.routeColor ?: d.line.color)
        put("stops", JsonArray(t.stopovers.map { s ->
            buildJsonObject {
                put("id", s.station.id)
                put("name", s.station.name)
                put("lat", s.station.latitude)
                put("lon", s.station.longitude)
                put("arrP", s.arrivalPlanned)
                put("arrR", s.arrivalReal)
                put("depP", s.departurePlanned)
                put("depR", s.departureReal)
                put("cancelled", JsonPrimitive(s.cancelled))
            }
        }))
    }

    private companion object {
        /** Zuletzt gezeigte Simulationszeit: Die Uhr läuft nie rückwärts. */
        @Volatile var shown: kotlin.time.Instant = kotlin.time.Instant.DISTANT_PAST
        val PROVIDERS = listOf(LocationManager.GPS_PROVIDER, LocationManager.FUSED_PROVIDER)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
