package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Fahrplan mit Gedächtnis: Was einmal geladen war, bleibt für die Fahrt da. Ohne Netz (Tunnel,
 * Funkloch) antwortet der Speicher statt einer Fehlermeldung. [prefetch] lädt am Bahnsteig vor, solange es noch Netz
 * gibt: Abfahrten der nächsten Viertelstunde und jede Fahrt dazu mit allen Halten.
 */
class CachingTimetable(private val inner: Timetable, private val memory: Memory = Memory()) : Timetable {
    /** Das Gedächtnis selbst. Die wichtige und die nachrangige Quelle teilen es sich: Was eine kennt, kennt auch die andere. */
    class Memory {
        internal val boards = ConcurrentHashMap<Long, MutableMap<Long, List<BoardDeparture>>>()
        internal val trips = ConcurrentHashMap<Pair<Long, String>, CandidateTrip>()

        /** Abfahrtszeit laut Tafel, als die Fahrt geladen wurde: Hat sie sich seither geändert, sind ihre Zeiten alt. */
        internal val loadedFor = ConcurrentHashMap<Pair<Long, String>, Instant>()
        internal val near = ConcurrentHashMap<Pair<Long, Long>, List<StationArea>>()
    }

    private val boards get() = memory.boards
    private val trips get() = memory.trips
    private val near get() = memory.near

    override suspend fun stationsNear(p: LatLon, radiusM: Double): List<StationArea> {
        // Auf etwa 100 m gerundet: Der Tunnel bewegt sich nicht.
        val key = Math.round(p.lat * 1000) to Math.round(p.lon * 600)
        return runCatching { inner.stationsNear(p, radiusM) }
            .onSuccess { if (radiusM <= 400.0) near[key] = it }
            .getOrElse { e -> near[key] ?: failed("stations", e, emptyList()) }
    }

    override suspend fun departures(station: StationArea, around: Instant): List<BoardDeparture> {
        val bucket = around.epochSeconds / 300
        return runCatching { inner.departures(station, around) }
            .onSuccess { boards.getOrPut(station.id) { ConcurrentHashMap() }[bucket] = it }
            .getOrElse { e ->
                // Offline: alles Bekannte von diesem Halt, was um [around] herum abfährt.
                val known = boards[station.id]?.values?.flatten()?.distinctBy { it.id }
                    ?.filter { it.time >= around - 15.minutes && it.time <= around + 15.minutes }
                if (known.isNullOrEmpty()) return failed("departures ${station.name}", e, emptyList())
                Trace.event("timetable.offline", "what" to "departures", "station" to station.name, "known" to known.size)
                known
            }
    }

    override suspend fun trip(station: StationArea, departure: BoardDeparture): CandidateTrip? {
        val key = station.id to departure.id
        trips[key]?.takeIf { memory.loadedFor[key]?.let { (it - departure.time).absoluteValue < 1.minutes } != false }?.let { return it }
        return runCatching { inner.trip(station, departure) }
            .onSuccess { t -> if (t != null) { trips[key] = t; memory.loadedFor[key] = departure.time } }
            .getOrElse { e ->
                trips.entries.firstOrNull { it.key.second == departure.id }?.value?.boardedAt(station)
                    ?.also { Trace.event("timetable.offline", "what" to "trip", "line" to departure.line) }
                    ?: failed("trip ${departure.line}", e, null)
            }
    }

    /**
     * Netz weg, Anmeldung abgelaufen, Träwelling hustet: dann eben keine Daten, aber nie die ganze Fahrt abbrechen.
     * Vorher flog der Fehler bis ganz nach oben, und ein abgelaufenes Token beendete die Fahrt mitten im Zug.
     */
    private fun <T> failed(what: String, e: Throwable, fallback: T): T {
        if (e is kotlinx.coroutines.CancellationException) throw e
        Trace.event("timetable.error", "what" to what, "error" to e.javaClass.simpleName, "message" to e.message)
        return fallback
    }

    override suspend fun refresh(trip: CandidateTrip): List<TripStop>? {
        val fresh = runCatching { inner.refresh(trip) }.getOrElse { failed("refresh ${trip.departure.line}", it, null) } ?: return null
        for ((k, t) in trips.entries.toList()) if (k.second == trip.departure.id) trips[k] = t.withTimes(fresh)
        return fresh
    }

    override suspend fun platforms(station: StationArea): Map<String, LatLon> =
        runCatching { inner.platforms(station) }.getOrDefault(emptyMap())

    /** Am Bahnsteig: Abfahrten jetzt und in 10 Minuten, dazu die Fahrten der nächsten Viertelstunde. */
    suspend fun prefetch(station: StationArea, at: Instant) = coroutineScope {
        val board = listOf(at, at + 10.minutes).map { t -> async { runCatching { departures(station, t) }.getOrDefault(emptyList()) } }
            .awaitAll().flatten().distinctBy { it.id }
            .filter { !it.cancelled && it.time >= at - 2.minutes && it.time <= at + 15.minutes }
        val loaded = board.map { d -> async { runCatching { trip(station, d) }.getOrNull() } }.awaitAll().count { it != null }
        Trace.event("timetable.prefetch", "station" to station.name, "departures" to board.size, "trips" to loaded)
    }

    /** Fahrten, die in den nächsten Minuten an [station] abfahren und schon bekannt sind. */
    fun known(station: StationArea, at: Instant): List<CandidateTrip> = trips.entries
        .filter { it.key.first == station.id && it.value.departure.time >= at - 2.minutes && it.value.departure.time <= at + 10.minutes }
        .map { it.value }

    /**
     * Einen Schritt weiter gedacht: Wo kommt man mit [from] in den nächsten Minuten hin, und was fährt dort weiter? Unten
     * am Umstieg ist es zum Fragen zu spät. Nah vor fern, höchstens [MAX_REQUESTS] Anfragen und nur nachrangig: Diese
     * Quelle soll die mit dem kleinen Budget sein. Ist es leer, wird kurz gewartet statt aufgegeben.
     */
    suspend fun prefetchTransfers(from: List<CandidateTrip>, at: Instant) {
        val stops = from.flatMap { t ->
            t.stops.drop(t.boardIndex + 1).mapIndexedNotNull { i, s ->
                val arr = s.arrival ?: return@mapIndexedNotNull null
                if (s.at == null || s.cancelled || arr < at || arr > at + 20.minutes) null else Triple(i, arr, s)
            }
        }.groupBy { it.third.stationId }.values
            .sortedWith(compareBy({ v -> v.minOf { it.first } }, { v -> -v.size }))
            .take(MAX_STOPS)
        var asked = 0
        suspend fun <T> patient(empty: (T) -> Boolean, ask: suspend () -> T): T {
            asked++
            val first = ask()
            if (!empty(first)) return first
            delay(BUDGET_WAIT_MS)
            return ask()
        }
        val boardsLoaded = LinkedHashSet<StationArea>()
        var loaded = 0
        // Halt für Halt fertig laden, der nächste zuerst: Kommt der Tunnel früh, ist wenigstens der erste Umstieg ganz da.
        for (v in stops) {
            val arr = v.minOf { it.second }
            for (area in patient({ it.isEmpty() }) { stationsNear(v.first().third.at!!, 400.0) }.take(3)) {
                if (asked >= MAX_REQUESTS || !boardsLoaded.add(area)) continue
                patient({ it.isEmpty() }) { departures(area, arr) }
                val next = boards[area.id]?.values?.flatten().orEmpty().distinctBy { it.id }
                    .filter { !it.cancelled && it.time >= arr && it.time <= arr + 12.minutes }.sortedBy { it.time }
                for (d in next) {
                    if (asked >= MAX_REQUESTS) break
                    if (trips.keys.any { it.second == d.id }) continue
                    if (patient({ it == null }) { trip(area, d) } != null) loaded++
                }
            }
        }
        Trace.event("timetable.prefetch.transfers", "stops" to boardsLoaded.map { it.name }, "trips" to loaded, "asked" to asked)
    }

    /** Dieselbe Fahrt, aber an [station] eingestiegen: Der Speicher kennt sie vielleicht nur von einem Halt davor. */
    private fun CandidateTrip.boardedAt(station: StationArea): CandidateTrip? {
        val i = stops.indexOfFirst { it.stationId == station.id }.takeIf { it >= 0 }
            ?: stops.indices.filter { stops[it].at != null }.minByOrNull { Geo.distanceM(stops[it].at!!, station.center) }
                ?.takeIf { Geo.distanceM(stops[it].at!!, station.center) <= 250 }
        return i?.takeIf { it < stops.lastIndex }?.let { copy(boardIndex = it) }
    }

    private companion object {
        const val MAX_STOPS = 8
        const val MAX_REQUESTS = 60
        /** So lange (echte Zeit) braucht das kleine Budget für eine neue Marke. */
        const val BUDGET_WAIT_MS = 3_200L
    }
}
