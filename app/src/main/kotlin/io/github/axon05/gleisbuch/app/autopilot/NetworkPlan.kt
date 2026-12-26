package io.github.axon05.gleisbuch.app.autopilot

import io.github.axon05.gleisbuch.app.data.DebugLog
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToLong
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** Ein Halt auf dem Netzplan. */
data class NetStop(val stationId: Long, val name: String, val at: LatLon)

/**
 * Eine Linie auf dem Netzplan: so, wie sie durch die Umgebung fährt, von Halt zu Halt.
 * [color] als ARGB, wenn die echte Linienfarbe bekannt ist; sonst entscheidet [product].
 */
data class NetLine(val name: String, val product: String?, val color: Long?, val stops: List<NetStop>)

/** Der Netzplan rund um [center]: die Linien, die dort in der nächsten Zeit abfahren. */
data class NetworkPlan(val center: LatLon, val lines: List<NetLine>)

/**
 * Baut den echten Netzplan für einen Ort aus dem Fahrplan des Autopiloten: nächste Haltestellen, deren Abfahrten, und je Linie
 * eine Fahrt mit ihren Halten. Keine Karte, keine Kacheln, keine fremden Dienste: nur der Fahrplan, gezeichnet
 * wie ein Liniennetzplan. Hält pro Ort (auf etwa 500 m gerundet) sechs Stunden, denn Linien ändern sich seltener
 * als Gleiswechsel in Köln Hbf.
 */
@Singleton
class NetworkPlanRepository @Inject constructor() {
    private val cache = HashMap<Pair<Long, Long>, Pair<Instant, NetworkPlan>>()
    private val lock = Mutex()

    /**
     * Netzplan rund um [at] aus genau dem Fahrplan, den auch der Autopilot sieht (Träwelling, im Simulator vom PC), zur
     * Uhrzeit [now]. Träwelling fragt der Plan nicht mehr: Träwelling liest nur beim Check-in. [sim]: nicht merken,
     * die Simulationszeit springt.
     */
    suspend fun around(at: LatLon, timetable: Timetable, now: Instant = Clock.System.now(), sim: Boolean = false): NetworkPlan? = lock.withLock {
        val key = (at.lat * 200).roundToLong() to (at.lon * 120).roundToLong()
        if (!sim) cache[key]?.takeIf { Clock.System.now() - it.first < 6.hours }?.let { return@withLock it.second }
        val plan = runCatching { loadFrom(timetable, at, now) }
            .onFailure { DebugLog.w("plan", "network plan failed", it) }
            .getOrNull() ?: return@withLock null
        DebugLog.d("plan", "network plan: ${plan.lines.size} lines (${plan.lines.joinToString { it.name }})")
        if (!sim) cache[key] = Clock.System.now() to plan
        plan
    }

    /** Zwei nächste Halte, je Linie eine Fahrt für die Form. */
    private suspend fun loadFrom(timetable: Timetable, at: LatLon, now: Instant): NetworkPlan = coroutineScope {
        val stations = timetable.stationsNear(at, 700.0).distinctBy { it.name }.take(2)
        val departures = stations.map { s ->
            async { runCatching { timetable.departures(s, now).filter { !it.cancelled }.map { s to it } }.getOrDefault(emptyList()) }
        }.awaitAll().flatten()
        val perLine = departures.groupBy { it.second.line }.values.map { it.first() }.take(MAX_LINES)
        val lines = perLine.map { (station, d) ->
            async {
                val trip = runCatching { timetable.trip(station, d) }.getOrNull() ?: return@async null
                val stops = trip.stops.mapNotNull { s -> s.at?.let { NetStop(s.stationId, s.name, it) } }
                if (stops.size < 2) null else NetLine(d.line, d.product, null, stops)
            }
        }.awaitAll().filterNotNull()
        NetworkPlan(at, lines)
    }

    private companion object {
        const val MAX_LINES = 10
    }
}
