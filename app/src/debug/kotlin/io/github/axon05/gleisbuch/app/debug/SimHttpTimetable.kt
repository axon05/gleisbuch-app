package io.github.axon05.gleisbuch.app.debug

import io.github.axon05.gleisbuch.app.autopilot.BoardDeparture
import io.github.axon05.gleisbuch.app.autopilot.CandidateTrip
import io.github.axon05.gleisbuch.app.autopilot.Geo
import io.github.axon05.gleisbuch.app.autopilot.LatLon
import io.github.axon05.gleisbuch.app.autopilot.StationArea
import io.github.axon05.gleisbuch.app.autopilot.Timetable
import io.github.axon05.gleisbuch.app.autopilot.Trace
import io.github.axon05.gleisbuch.app.autopilot.TripStop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Fahrplan aus dem Simulator am PC (der fragt Transitous). Nur im Simulationsmodus: Der Autopilot erkennt den Zug
 * dann ohne Träwelling; Träwelling bleibt fürs Einchecken, und das ist in der Simulation ohnehin nur gespielt.
 * Erreichbar über `adb reverse tcp:8765 tcp:8765`.
 */
class SimHttpTimetable(private val base: String, private val clock: () -> Instant = { Clock.System.now() }) : Timetable {
    private val json = Json { ignoreUnknownKeys = true }
    /** Kurz gemerkt, nach der Uhr der Nachstellung: Bei Tempo 1000 wären 10 echte Sekunden alte Zeiten von vor einer Viertelstunde. */
    private val trips = ConcurrentHashMap<String, Pair<Instant, SimTrip>>()
    private val tracks = ConcurrentHashMap<Long, MutableMap<String, LatLon>>()
    private val boardStop = ConcurrentHashMap<String, Long>()

    @Serializable data class SimStop(val id: Long, val name: String, val lat: Double, val lon: Double, val radius: Double? = null)

    @Serializable data class SimDeparture(
        val id: String, val line: String, val planned: String, val real: String? = null, val platform: String? = null,
        val cancelled: Boolean = false, val product: String? = null, val next: List<Double>? = null, val stop: Long? = null,
        val at: List<Double?>? = null,
    )

    @Serializable data class SimCall(
        val id: Long, val name: String, val lat: Double? = null, val lon: Double? = null,
        val arrP: String? = null, val arrR: String? = null, val depP: String? = null, val depR: String? = null,
        val platform: String? = null, val cancelled: Boolean = false,
    )

    @Serializable data class SimTrip(val stops: List<SimCall>, val route: List<List<Double>>? = null)

    private suspend fun get(path: String, vararg q: Pair<String, Any>): String = withContext(Dispatchers.IO) {
        val query = q.joinToString("&") { (k, v) -> "$k=" + URLEncoder.encode(v.toString(), "UTF-8") }
        val c = URL("$base$path?$query").openConnection() as HttpURLConnection
        c.connectTimeout = 5_000
        c.readTimeout = 60_000
        try {
            if (c.responseCode != 200) error("sim timetable $path: ${c.responseCode}")
            c.inputStream.bufferedReader().readText()
        } finally {
            c.disconnect()
        }
    }

    override suspend fun stationsNear(p: LatLon, radiusM: Double): List<StationArea> =
        runCatching { json.decodeFromString<List<SimStop>>(get("/stops", "lat" to p.lat, "lon" to p.lon, "radius" to radiusM)) }
            .onFailure { Trace.event("sim.error", "message" to "stops: ${it.message}") }
            .getOrDefault(emptyList())
            .sortedBy { Geo.distanceM(LatLon(it.lat, it.lon), p) }
            .map { StationArea(it.id, it.name, LatLon(it.lat, it.lon), it.radius ?: 250.0) }

    override suspend fun departures(station: StationArea, around: Instant): List<BoardDeparture> {
        val list = runCatching { json.decodeFromString<List<SimDeparture>>(get("/departures", "stop" to station.id, "time" to around.toString())) }
            .onFailure { Trace.event("sim.error", "message" to "departures: ${it.message}") }
            .getOrDefault(emptyList())
        Trace.event("board", "station" to station.name, "source" to "transitous", "departures" to list.size)
        return list.map { d ->
            boardStop[d.id] = d.stop ?: station.id
            // Lage des Bahnsteigs, wie in der App mit Transitous.
            val lat = d.at?.getOrNull(0)
            val lon = d.at?.getOrNull(1)
            if (d.platform != null && lat != null && lon != null) tracks.getOrPut(station.id) { ConcurrentHashMap() }[d.platform] = LatLon(lat, lon)
            BoardDeparture(
                id = d.id, line = d.line, planned = Instant.parse(d.planned), real = d.real?.let(Instant::parse),
                platform = d.platform, cancelled = d.cancelled,
                nextStop = d.next?.takeIf { it.size == 2 }?.let { LatLon(it[0], it[1]) }, product = d.product,
            )
        }
    }

    private fun SimTrip.stops() = stops.map { c ->
        TripStop(
            stationId = c.id, name = c.name, at = c.lat?.let { lat -> c.lon?.let { LatLon(lat, it) } },
            arrivalPlanned = c.arrP?.let(Instant::parse), arrivalReal = c.arrR?.let(Instant::parse),
            departurePlanned = c.depP?.let(Instant::parse), departureReal = c.depR?.let(Instant::parse),
            platform = c.platform, cancelled = c.cancelled,
        )
    }

    /** Neue Live-Zeiten, wie beim echten Fahrplan. Ohne das blieb in der Simulation jede Fahrt bei den Zeiten vom Einsteigen. */
    override suspend fun refresh(trip: CandidateTrip): List<TripStop>? =
        json.decodeFromString<SimTrip>(get("/trip", "id" to trip.departure.id)).stops()

    override suspend fun platforms(station: StationArea): Map<String, LatLon> = tracks[station.id].orEmpty()

    override suspend fun trip(station: StationArea, departure: BoardDeparture): CandidateTrip? {
        val now = clock()
        val t = trips[departure.id]?.takeIf { (now - it.first).absoluteValue < 10.seconds }?.second ?: runCatching { json.decodeFromString<SimTrip>(get("/trip", "id" to departure.id)) }
            .onFailure { Trace.event("sim.error", "message" to "trip: ${it.message}") }
            .getOrNull()?.also { trips[departure.id] = now to it } ?: return null
        val stops = t.stops()
        // Einstieg: derselbe Halt, sonst der nächstgelegene mit passender Abfahrtszeit.
        val want = boardStop[departure.id] ?: station.id
        val board = stops.indexOfFirst { it.stationId == want }.takeIf { it >= 0 }
            ?: stops.indices.filter { stops[it].at != null }.minByOrNull { i ->
                Geo.distanceM(stops[i].at!!, station.center) + ((stops[i].departure?.let { (it - departure.planned).absoluteValue.inWholeSeconds } ?: 3600) * 2.0)
            } ?: return null
        val route = t.route?.filter { it.size == 2 }?.map { LatLon(it[0], it[1]) }?.takeIf { it.size >= 2 }
        return CandidateTrip(departure, stops, board, route)
    }
}
