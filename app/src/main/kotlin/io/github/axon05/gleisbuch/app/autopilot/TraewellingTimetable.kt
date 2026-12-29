package io.github.axon05.gleisbuch.app.autopilot

import io.github.axon05.gleisbuch.app.data.CheckinRepository
import io.github.axon05.gleisbuch.app.data.ROUNDING_M
import io.github.axon05.gleisbuch.app.data.coarse
import io.github.axon05.gleisbuch.shared.TrwlDeparture
import io.github.axon05.gleisbuch.shared.TrwlStation
import io.github.axon05.gleisbuch.shared.TrwlStopover
import io.github.axon05.gleisbuch.shared.TrwlTrip
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Der Fahrplan für den Autopiloten: Halte, Abfahrten und Fahrten von Träwelling, dieselben, in die er danach
 * eincheckt. Streckenverlauf und Lage der Bahnsteige kennt Träwelling nicht; dann rechnet der Autopilot mit geraden
 * Linien von Halt zu Halt ([routeDistance]). Anfragen laufen nachrangig über das gemeinsame Limit der App, damit
 * Seiten und Check-ins Vorfahrt haben: Güterzüge warten im Überholgleis.
 */
class TraewellingTimetable @Inject constructor(
    private val checkin: CheckinRepository,
) : Timetable {
    private val stations = ConcurrentHashMap<Long, TrwlStation>()
    private val trips = ConcurrentHashMap<String, Pair<Long, TrwlTrip>>()

    override suspend fun stationsNear(p: LatLon, radiusM: Double): List<StationArea> {
        // Mitte auf 0,005° (rund 500 m) gerundet und dafür weiter gesucht: Träwelling erfährt die Gegend, nicht den Ort.
        val area = checkin.stopsAround(coarse(p.lat), coarse(p.lon), radiusM.toInt() + ROUNDING_M, background = true)
            .filter { it.latitude != null && it.longitude != null }
        area.forEach { stations[it.id] = it }
        val found = area.filter { Geo.distanceM(LatLon(it.latitude!!, it.longitude!!), p) <= radiusM }
            .sortedBy { Geo.distanceM(LatLon(it.latitude!!, it.longitude!!), p) }
        // In der Stadt liegen zu viele Bushalte dazwischen: Bahnhöfe bleiben trotzdem dabei.
        return (found.take(30) + found.drop(30).filter { it.rilIdentifier != null }.take(5))
            .map { s -> StationArea(id = s.id, name = s.name, center = LatLon(s.latitude!!, s.longitude!!), radiusM = 250.0, rail = s.rilIdentifier != null) }
    }

    override suspend fun departures(station: StationArea, around: Instant): List<BoardDeparture> {
        // Ein Ort, viele Einträge: Träwelling führt denselben Halt oft mehrfach (Bahnhof, Bushaltestelle, Dublette
        // ohne eine einzige Abfahrt). Darum die Abfahrten aller Einträge bis 300 m um den Halt zusammennehmen, so
        // finden sich Bus und Bahn, auch wenn der nächste Eintrag leer ist. Wie am echten Bahnhof: Das Gleis steht
        // selten da, wo das Schild hängt.
        val siblings = stations.values
            .filter { it.id != station.id && it.latitude != null && it.longitude != null }
            .filter { Geo.distanceM(LatLon(it.latitude!!, it.longitude!!), station.center) <= 300.0 }
            .sortedBy { Geo.distanceM(LatLon(it.latitude!!, it.longitude!!), station.center) }
            .take(3)
        // Auf fünf Minuten gerundet: Dann trifft der Speicher, wenn der Autopilot dieselbe Tafel kurz danach nochmal
        // liest (Korrektur, Umstieg, Simulator im Zeitraffer). Alle Einträge gleichzeitig, nicht nacheinander.
        val bucket = Instant.fromEpochSeconds(around.epochSeconds / 300 * 300) - 10.minutes
        val board = kotlinx.coroutines.coroutineScope {
            val answers = (listOf(station.id) + siblings.map { it.id })
                .map { id -> async { runCatching { checkin.departures(id, bucket, null, background = true).data } } }
                .awaitAll()
            // Gar keine Antwort ist etwas anderes als eine leere Tafel: Der Fehler geht weiter, statt als "hier fährt
            // nichts" zwei Minuten im Speicher zu liegen.
            if (answers.all { it.isFailure }) throw answers.first().exceptionOrNull()!!
            boardAround(answers.flatMap { it.getOrDefault(emptyList()) }, around)
        }
        Trace.event("board", "station" to station.name, "siblings" to siblings.map { it.name }, "departures" to board.size)
        // Für die Richtung braucht es den nächsten Halt, und den kennt nur die Fahrt. Darum nur die Abfahrten nah am
        // Moment, höchstens acht: Wir wollen den Fahrplan lesen, nicht Träwelling auswendig lernen.
        val close = board.sortedBy { d -> (d.leaves()!! - around).absoluteValue }.take(8).map { it.tripId }.toSet()
        val loaded = kotlinx.coroutines.coroutineScope {
            board.filter { it.tripId in close }.map { d -> async { d.tripId to runCatching { trip(d) }.getOrNull() } }.awaitAll().toMap()
        }
        return board.map { d ->
            val trip = loaded[d.tripId]
            val next = trip?.let { t ->
                val i = t.stopovers.indexOfFirst { it.station.id == d.station.id }
                t.stopovers.drop(i + 1).firstOrNull { it.station.latitude != null }?.station?.let { LatLon(it.latitude!!, it.longitude!!) }
            }
            BoardDeparture(
                id = d.tripId,
                line = d.line.name,
                planned = d.planned()!!,
                real = d.`when`?.let(Instant::parse),
                platform = d.platform ?: d.plannedPlatform,
                cancelled = d.cancelled,
                nextStop = next,
                product = d.line.product,
            ).also { boardStation[d.tripId] = d.station.id }
        }
    }

    private val boardStation = ConcurrentHashMap<String, Long>()

    override suspend fun trip(station: StationArea, departure: BoardDeparture): CandidateTrip? {
        val t = runCatching { load(departure.id, departure.line, FRESH_MS) }.getOrNull() ?: trips[departure.id]?.second ?: return null
        val boardId = boardStation[departure.id] ?: station.id
        val board = t.stopovers.indexOfFirst { it.station.id == boardId }.takeIf { it >= 0 }
            ?: t.stopovers.indexOfFirst { it.station.name == station.name }.takeIf { it >= 0 }
            ?: return null
        return CandidateTrip(departure, t.stopovers.map { it.toStop() }, board)
    }

    override suspend fun platforms(station: StationArea): Map<String, LatLon> = emptyMap()

    /** Die Zeiten von jetzt, für Verspätungen unterwegs. */
    override suspend fun refresh(trip: CandidateTrip): List<TripStop>? =
        load(trip.departure.id, trip.departure.line, 15_000).stopovers.map { it.toStop() }

    /** Nur für den nächsten Halt: Der ändert sich nicht, also darf die Fahrt beliebig alt sein. */
    private suspend fun trip(d: TrwlDeparture): TrwlTrip = load(d.tripId, d.line.name, Long.MAX_VALUE)

    /** Eine Fahrt, höchstens [maxAgeMs] alt: Verspätungen ändern sich, der Verlauf nicht. */
    private suspend fun load(id: String, line: String, maxAgeMs: Long): TrwlTrip {
        val now = System.currentTimeMillis()
        trips[id]?.let { (at, t) -> if (now - at < maxAgeMs) return t }
        return checkin.trip(id, line, background = true).also { trips[id] = now to it }
    }

    private val kotlin.time.Duration.absoluteValue get() = if (isNegative()) -this else this

    private companion object {
        const val FRESH_MS = 60_000L
    }
}

private fun TrwlDeparture.planned(): Instant? = (plannedWhen ?: `when`)?.let(Instant::parse)

/** Wann es wirklich losgeht: mit Verspätung, sonst nach Plan. */
private fun TrwlDeparture.leaves(): Instant? = (`when` ?: plannedWhen)?.let(Instant::parse)

/**
 * Was um [around] herum wirklich abfährt. Es zählt die echte Abfahrt, nicht die geplante: Wer in einen Zug mit 25 Minuten
 * Verspätung steigt, sucht ihn jetzt und nicht vor 25 Minuten.
 */
internal fun boardAround(departures: List<TrwlDeparture>, around: Instant): List<TrwlDeparture> = departures
    .filter { d -> d.leaves()?.let { (it - around).inWholeMinutes in -12..12 } == true }
    .distinctBy { it.tripId }

/** Träwelling-Halt in die Sprache des Autopiloten. */
fun TrwlStopover.toStop() = TripStop(
    stationId = station.id,
    name = station.name,
    at = station.latitude?.let { lat -> station.longitude?.let { LatLon(lat, it) } },
    arrivalPlanned = arrivalPlanned?.let(Instant::parse),
    arrivalReal = arrivalReal?.let(Instant::parse),
    departurePlanned = departurePlanned?.let(Instant::parse),
    departureReal = departureReal?.let(Instant::parse),
    platform = departurePlatformReal ?: departurePlatformPlanned ?: arrivalPlatformReal ?: arrivalPlatformPlanned ?: platform,
    cancelled = cancelled,
)
