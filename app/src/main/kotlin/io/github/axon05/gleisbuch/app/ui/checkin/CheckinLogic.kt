package io.github.axon05.gleisbuch.app.ui.checkin

import io.github.axon05.gleisbuch.app.ui.posts.parseTime
import io.github.axon05.gleisbuch.app.data.EventChoice
import io.github.axon05.gleisbuch.app.data.mayToot
import io.github.axon05.gleisbuch.shared.TrwlVisibility
import io.github.axon05.gleisbuch.shared.TrwlCheckinRequest
import io.github.axon05.gleisbuch.shared.TrwlEvent
import io.github.axon05.gleisbuch.shared.TrwlStation
import io.github.axon05.gleisbuch.shared.TrwlStopover
import io.github.axon05.gleisbuch.shared.TrwlTrip
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Reine Logik des Eincheckens, ohne Android: welcher Halt der Einstieg ist, wohin man fahren kann,
 * was an Träwelling geht. Getestet in CheckinLogicTest.
 */

/**
 * Index des Einstiegs in [stops]. Eine Fahrt kann eine Station zweimal anfahren (Ringlinien, Flügelzüge,
 * die Kölner S-Bahn an schlechten Tagen), deshalb zählt die geplante Abfahrt mit. -1, wenn nichts passt.
 */
fun boardingIndex(stops: List<TrwlStopover>, stationId: Long, plannedDeparture: String?): Int {
    val planned = parseTime(plannedDeparture)
    if (planned != null) {
        val exact = stops.indexOfFirst { it.station.id == stationId && parseTime(it.departurePlanned) == planned }
        if (exact >= 0) return exact
        // Gleiche Abfahrtszeit, anderer Halt der Station (z. B. Tief- statt Hauptbahnhof): Zeit gewinnt.
        val byTime = stops.indexOfFirst { parseTime(it.departurePlanned) == planned }
        if (byTime >= 0) return byTime
    }
    return stops.indexOfFirst { it.station.id == stationId }
}

/** Halte nach dem Einstieg, an denen man aussteigen kann: nicht ausgefallen und mit Ankunftszeit. */
fun exits(stops: List<TrwlStopover>, boarding: Int): List<TrwlStopover> =
    if (boarding < 0) emptyList()
    else stops.drop(boarding + 1).filter { !it.cancelled && (it.arrivalPlanned ?: it.departurePlanned) != null }

/** Verspätung in Minuten zwischen Plan und echter Zeit, null wenn eine fehlt. Verfrühung ist negativ. */
fun delayMinutes(planned: String?, real: String?): Int? {
    val p = parseTime(planned) ?: return null
    val r = parseTime(real) ?: return null
    return (r - p).inWholeMinutes.toInt()
}

/** Was im Check-in-Formular steht. */
data class CheckinDraft(
    val body: String = "",
    /** Siehe TrwlVisibility. null: Der Standard des Kontos lädt noch. */
    val visibility: Int? = null,
    /** 0 privat, 1 geschäftlich, 2 Pendeln. */
    val business: Int = 0,
    /** Mitfahrende Freunde (Träwelling-IDs), werden gleich mit eingecheckt. */
    val friends: Set<Long> = emptySet(),
    val event: EventChoice? = null,
    /** Bei Mastodon mitposten; zählt nur, wenn die Sichtbarkeit es erlaubt. */
    val toot: Boolean = false,
    /** Tags (Schlüssel → Wert), vorbelegt nach den Regeln für das Verkehrsmittel. */
    val tags: Map<String, String> = emptyMap(),
)

const val CHECKIN_BODY_MAX = 280

/** Mehr Mitfahrende nimmt Träwelling nicht auf einmal. */
const val FRIENDS_MAX = 10

/** Baut die Anfrage an Träwelling aus Fahrt, Einstieg, Ausstieg und Formular. */
fun checkinRequest(trip: TrwlTrip, boarding: TrwlStopover, exit: TrwlStopover, draft: CheckinDraft, force: Boolean): TrwlCheckinRequest {
    // Unbekannt heißt nur ich, nie alle.
    val visibility = draft.visibility ?: TrwlVisibility.PRIVATE
    return TrwlCheckinRequest(
        tripId = requireNotNull(trip.tripId) { "trip without id" },
        lineName = trip.lineName,
        start = boarding.station.id,
        destination = exit.station.id,
        departure = requireNotNull(boarding.departurePlanned ?: boarding.arrivalPlanned),
        arrival = requireNotNull(exit.arrivalPlanned ?: exit.departurePlanned),
        body = draft.body.trim().take(CHECKIN_BODY_MAX).ifBlank { null },
        business = draft.business,
        visibility = visibility,
        toot = draft.toot && mayToot(visibility),
        // Nur Träwellings eigene Events gehen hier mit; freie kommen danach als Tag.
        eventId = (draft.event as? EventChoice.Traewelling)?.event?.key,
        force = force,
        with = draft.friends.take(FRIENDS_MAX).ifEmpty { null },
    )
}

/** Eine Haltestelle mit Abstand zum Standort. */
data class NearbyStop(val station: TrwlStation, val meters: Int)

/** Abstand in Metern (Haversine). Für ein paar hundert Meter reicht das dicke, die Erde ist hier flach genug. */
fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6_371_000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    return 2 * r * asin(sqrt(a))
}

/**
 * Haltestellen um einen Standort, nächste zuerst. Träwelling kennt viele Halte doppelt ("Heumarkt, Köln" und
 * "Köln Heumarkt", aus verschiedenen Quellen): Gleiche Wörter im Namen und weniger als 150 m Abstand gelten
 * als derselbe Halt, der nähere bleibt.
 */
fun nearbyStops(stations: List<TrwlStation>, latitude: Double, longitude: Double, limit: Int = 15): List<NearbyStop> {
    fun words(name: String) = name.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }.toSortedSet()
    val sorted = stations
        .filter { it.latitude != null && it.longitude != null }
        .map { NearbyStop(it, distanceMeters(latitude, longitude, it.latitude!!, it.longitude!!).toInt()) }
        .sortedBy { it.meters }
    val kept = mutableListOf<NearbyStop>()
    for (stop in sorted) {
        val w = words(stop.station.name)
        val duplicate = kept.any { k ->
            words(k.station.name) == w &&
                distanceMeters(k.station.latitude!!, k.station.longitude!!, stop.station.latitude!!, stop.station.longitude!!) < 150
        }
        if (!duplicate) kept += stop
        if (kept.size >= limit) break
    }
    return kept
}

/** Events nahe am Ziel zuerst (bis 50 km, nächstes vorn), danach die übrigen in Träwellings Reihenfolge. */
fun eventsNearFirst(events: List<TrwlEvent>, station: TrwlStation?): List<TrwlEvent> {
    val lat = station?.latitude ?: return events
    val lon = station.longitude ?: return events
    val near = events.mapNotNull { e ->
        val eLat = e.station?.latitude ?: return@mapNotNull null
        val eLon = e.station?.longitude ?: return@mapNotNull null
        distanceMeters(lat, lon, eLat, eLon).takeIf { it <= 50_000 }?.let { e to it }
    }.sortedBy { it.second }.map { it.first }
    return near + (events - near.toSet())
}
