package io.github.axon05.gleisbuch.app.data

import io.github.axon05.gleisbuch.shared.TrwlCheckinRequest
import io.github.axon05.gleisbuch.shared.TrwlCheckinResult
import io.github.axon05.gleisbuch.shared.TrwlConflicts
import io.github.axon05.gleisbuch.shared.TrwlData
import io.github.axon05.gleisbuch.shared.TrwlDepartures
import io.github.axon05.gleisbuch.shared.TrwlEvent
import io.github.axon05.gleisbuch.shared.TrwlEventSuggestion
import io.github.axon05.gleisbuch.shared.TrwlLightUser
import io.github.axon05.gleisbuch.shared.TrwlNotAllowed
import io.github.axon05.gleisbuch.shared.TrwlStation
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.TrwlStatusUpdate
import io.github.axon05.gleisbuch.shared.TrwlStopover
import io.github.axon05.gleisbuch.shared.TrwlTag
import io.github.axon05.gleisbuch.shared.TrwlTagSuggestion
import io.github.axon05.gleisbuch.shared.TrwlTagRequest
import io.github.axon05.gleisbuch.shared.TrwlTrip
import io.github.axon05.gleisbuch.shared.TrwlTrustedBy
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import io.ktor.client.call.body
import io.ktor.client.request.parameter
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Der Check-in überschneidet sich mit [conflicts]. Mit force geht es trotzdem, aber ohne Punkte. */
class CheckinConflictException(val conflicts: List<TrwlStatus>) : Exception("check-in collision")

/** Diese Mitfahrenden ([users], Träwelling-IDs) lassen sich nicht mit einchecken. Eingecheckt wurde dann niemand. */
class FriendsNotAllowedException(val users: List<Long>) : Exception("friends not allowed: $users")

/** Ein eigener Check-in hat sich geändert oder ist weg. Feed, Profil und Fahrtseite ziehen damit nach. */
sealed interface StatusChange {
    val id: Long
    data class Updated(val status: TrwlStatus) : StatusChange { override val id get() = status.id }
    data class Deleted(override val id: Long) : StatusChange
}

/** Tag-Schlüssel von Gleisbuch. Träwelling zeigt eigene Schlüssel so an, wie sie sind. */
object GleisbuchTags {
    const val AUTOPILOT = "gleisbuch:autopilot"
    const val AUTOPILOT_VALUE = "Gleisbuch Autopilot"
    /** Event, das Träwelling nicht kennt: vom Nutzer selbst eingetippt. */
    const val EVENT = "gleisbuch:event"
    const val VALUE_MAX = 255
}

/** Das Event einer Fahrt: aus Träwellings Liste (per ID) oder ein freies (als Tag). */
sealed interface EventChoice {
    val name: String
    data class Traewelling(val event: TrwlEvent) : EventChoice { override val name get() = event.name }
    data class Open(override val name: String) : EventChoice
}

/** Welches Event an einem Check-in hängt, null ohne. */
fun TrwlStatus.eventChoice(): EventChoice? =
    event?.let { EventChoice.Traewelling(it) }
        ?: tags.firstOrNull { it.key == GleisbuchTags.EVENT && it.value.isNotBlank() }?.let { EventChoice.Open(it.value) }

/** Was man an einem eigenen Check-in ändern kann. [destination] null = Ziel bleibt. */
data class EditDraft(
    val body: String,
    val visibility: Int,
    val business: Int,
    val event: EventChoice?,
    val destination: TrwlStopover? = null,
    /** Tags (Schlüssel → Wert) ohne die von Gleisbuch selbst. null = nicht anfassen. */
    val tags: Map<String, String>? = null,
)

/** So viele Haltestellen holt eine Suche höchstens. */
private const val STOPS_MAX = 100

/** So weit kann die gerundete Mitte höchstens daneben liegen. */
const val ROUNDING_M = 350

/** Auf 0,005° gerundet, rund 500 m: Träwelling erfährt die Gegend, nicht den Ort. */
fun coarse(degrees: Double): Double = Math.round(degrees / 0.005) * 0.005

/** Ein Ereignis nach einem Check-in, damit Feed und Profil die neue Fahrt sofort zeigen. */
fun interface CheckinListener {
    fun onCheckin(status: TrwlStatus)
}

/**
 * Einchecken bei Träwelling: Bahnhof finden, Abfahrten, Fahrt mit Halten, Check-in.
 * Abfahrten und Fahrten werden 30 Sekunden gemerkt: Wer zwischen Tafel und Fahrt hin und her springt,
 * fragt nicht jedes Mal neu. Länger nicht, sonst ist die Verspätung schon wieder eine andere.
 */
@Singleton
class CheckinRepository @Inject constructor(private val traewelling: TraewellingApi) {

    private val cache = ConcurrentHashMap<String, Pair<Instant, Any>>()
    private val listeners = mutableListOf<CheckinListener>()

    private val _changes = MutableSharedFlow<StatusChange>(extraBufferCapacity = 16)
    /** Geänderte und gelöschte eigene Check-ins. */
    val changes: SharedFlow<StatusChange> = _changes.asSharedFlow()

    private val removed = ConcurrentHashMap.newKeySet<Long>()

    /** In dieser App schon gelöscht? Dann soll der Autopilot nicht noch das Ziel nachtragen. */
    fun isRemoved(statusId: Long): Boolean = statusId in removed

    /**
     * Wen darf man mit einchecken? Träwelling liefert nur Freunde, die es erlauben (gegenseitiges Folgen oder
     * eigene Vertrauensliste). Wer fehlt, hat es in seinen Träwelling-Einstellungen nicht freigegeben.
     */
    suspend fun friends(): List<TrwlLightUser> = cached("friends", CACHE_FRIENDS) {
        traewelling.get<TrwlData<List<TrwlTrustedBy>>>("/v1/user/self/trusted-by").data.map { it.user }.distinctBy { it.id }
    }

    /** Träwellings Events, für die man an [day] einchecken kann. */
    suspend fun events(day: LocalDate): List<TrwlEvent> = cached("events:$day", CACHE_EVENTS) {
        traewelling.get<TrwlData<List<TrwlEvent>>>("/v1/events") { parameter("timestamp", "${day}T12:00:00Z") }.data
    }

    /** Schlägt Träwelling ein Event vor. Dort prüft es jemand; erst danach steht es für alle in der Liste. */
    suspend fun suggestEvent(suggestion: TrwlEventSuggestion) {
        traewelling.call(HttpMethod.Post, "/v1/event") {
            contentType(ContentType.Application.Json)
            setBody(suggestion)
        }
    }

    fun addListener(listener: CheckinListener) {
        synchronized(listeners) { listeners += listener }
    }

    fun removeListener(listener: CheckinListener) {
        synchronized(listeners) { listeners -= listener }
    }

    suspend fun search(query: String): List<TrwlStation> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        return cached("search:$q", CACHE_STATIONS) {
            traewelling.get<TrwlData<List<TrwlStation>>>("/v1/trains/station/autocomplete/${q.encodeURLPathPart()}").data
        }
    }

    /** Nächste Station zu einem Standort, null wenn Träwelling in der Nähe keine kennt. */
    suspend fun nearby(latitude: Double, longitude: Double): TrwlStation? = runCatching {
        traewelling.get<TrwlData<TrwlStation>>("/v1/trains/station/nearby") {
            parameter("latitude", latitude)
            parameter("longitude", longitude)
        }.data
    }.getOrElse { if (it is TraewellingException && it.status == 404) null else throw it }

    /**
     * Alle Haltestellen in einem Kasten um den Standort: Bahn, S-Bahn, U-Bahn, Tram, Bus, Fähre.
     * [radiusMeters] ist die halbe Kantenlänge. Träwelling schneidet bei [limit] ab, unsortiert.
     */
    suspend fun stopsAround(latitude: Double, longitude: Double, radiusMeters: Int, limit: Int = STOPS_MAX, background: Boolean = false): List<TrwlStation> {
        val dLat = radiusMeters / 111_320.0
        val dLon = radiusMeters / (111_320.0 * kotlin.math.cos(Math.toRadians(latitude)).coerceAtLeast(0.1))
        return read<TrwlData<List<TrwlStation>>>("/v1/stations", background) {
            parameter("min_lat", latitude - dLat)
            parameter("max_lat", latitude + dLat)
            parameter("min_lon", longitude - dLon)
            parameter("max_lon", longitude + dLon)
            parameter("limit", limit)
        }.data
    }

    /**
     * Wie [stopsAround], aber für den eigenen Standort: Träwelling erfährt nur die gerundete Gegend, gesucht wird
     * dafür etwas weiter. Ist der Kasten zu voll (Träwelling schneidet unsortiert ab), wird er geviertelt, sonst
     * fehlte in der Innenstadt womöglich genau der Halt vor der Nase.
     */
    suspend fun stopsNearMe(latitude: Double, longitude: Double, radiusMeters: Int): List<TrwlStation> {
        val lat = coarse(latitude)
        val lon = coarse(longitude)
        val radius = radiusMeters + ROUNDING_M
        val all = stopsAround(lat, lon, radius)
        if (all.size < STOPS_MAX) return all
        val dLat = radius / 2 / 111_320.0
        val dLon = radius / 2 / (111_320.0 * kotlin.math.cos(Math.toRadians(lat)).coerceAtLeast(0.1))
        val quarters = listOf(-1, 1).flatMap { a -> listOf(-1, 1).map { b -> stopsAround(lat + a * dLat, lon + b * dLon, radius / 2 + 1) } }
        return (all + quarters.flatten()).distinctBy { it.id }
    }

    /** Zuletzt benutzte Stationen, neueste zuerst. */
    suspend fun history(): List<TrwlStation> =
        cached("history", CACHE_SHORT) { traewelling.get<TrwlData<List<TrwlStation>>>("/v1/trains/station/history").data }

    /**
     * Abfahrten ab [stationId] um [time] (null = jetzt). [travelType] wie bei Träwelling:
     * express, regional, suburban, bus, tram, subway, ferry; null = alles.
     * [background] (Autopilot): stellt sich hinten an, damit Seiten und Check-ins nie auf den Fahrplan warten.
     */
    suspend fun departures(stationId: Long, time: Instant?, travelType: String?, background: Boolean = false): TrwlDepartures =
        cached("dep:$stationId:$time:$travelType", CACHE_SHORT) {
            read<TrwlDepartures>("/v1/station/$stationId/departures", background) {
                if (time != null) parameter("when", time.toString())
                if (travelType != null) parameter("travelType", travelType)
            }
        }

    suspend fun trip(tripId: String, lineName: String, background: Boolean = false): TrwlTrip = cached("trip:$tripId:$lineName", CACHE_SHORT) {
        read<TrwlData<TrwlTrip>>("/v1/trains/trip", background) {
            parameter("hafasTripId", tripId)
            parameter("lineName", lineName)
        }.data
    }

    /** Checkt ein. Bei Überschneidung kommt [CheckinConflictException] mit den betroffenen Check-ins. */
    suspend fun checkin(request: TrwlCheckinRequest): TrwlCheckinResult {
        DebugLog.i("checkin", "send trip=${request.tripId} line=${request.lineName} ${request.start}→${request.destination} " +
            "dep=${request.departure} arr=${request.arrival} visibility=${request.visibility} business=${request.business} force=${request.force}")
        val result = try {
            traewelling.call(HttpMethod.Post, "/v1/trains/checkin") {
                contentType(ContentType.Application.Json)
                setBody(request)
            }.body<TrwlData<TrwlCheckinResult>>().data
        } catch (e: TraewellingException) {
            DebugLog.w("checkin", "rejected: ${e.status} ${e.message}")
            if (e.status == 409) throw CheckinConflictException(conflicts(e.body))
            if (e.status == 403) notAllowed(e.body).takeIf { it.isNotEmpty() }?.let { throw FriendsNotAllowedException(it) }
            throw e
        }
        DebugLog.i("checkin", "ok status=${result.status.id} visibility=${result.status.visibility} points=${result.points?.points} " +
            "also=${result.alsoOnThisConnection.size} listeners=${synchronized(listeners) { listeners.size }}")
        cache.remove("history")
        synchronized(listeners) { listeners.toList() }.forEach { it.onCheckin(result.status) }
        return result
    }

    suspend fun status(id: Long): TrwlStatus = traewelling.get<TrwlData<TrwlStatus>>("/v1/status/$id").data

    /**
     * Ziel eines Check-ins ändern (Autopilot: "ausgestiegen in …"). Text, Anlass und Sichtbarkeit bleiben,
     * wie sie sind, deshalb erst lesen, dann schreiben.
     */
    suspend fun updateDestination(statusId: Long, stationId: Long, arrivalPlanned: String): TrwlStatus {
        val current = status(statusId)
        return traewelling.call(HttpMethod.Put, "/v1/status/$statusId") {
            contentType(ContentType.Application.Json)
            setBody(destinationUpdate(current, stationId, arrivalPlanned))
        }.body<TrwlData<TrwlStatus>>().data.also { _changes.emit(StatusChange.Updated(it)) }
    }

    /**
     * Eigenen Check-in ändern: erst die Fahrt selbst, dann Tags und freies Event. Klappt nur das Erste, erfahren
     * die Bildschirme trotzdem davon, und ein zweiter Versuch holt den Rest nach.
     */
    suspend fun edit(current: TrwlStatus, draft: EditDraft): TrwlStatus = withContext(NonCancellable) {
        DebugLog.i("checkin", "edit status=${current.id} visibility=${draft.visibility} business=${draft.business} destination=${draft.destination?.station?.id}")
        val saved = traewelling.call(HttpMethod.Put, "/v1/status/${current.id}") {
            contentType(ContentType.Application.Json)
            setBody(editRequest(current, draft))
        }.body<TrwlData<TrwlStatus>>().data.copy(tags = current.tags)
        _changes.emit(StatusChange.Updated(saved))
        val before = current.tags.associate { it.key to it.value }
        val event = (draft.event as? EventChoice.Open)?.name?.trim()?.take(GleisbuchTags.VALUE_MAX)?.ifBlank { null }
        val wanted = before.filterKeys { it in TagKeys.OWN && it != GleisbuchTags.EVENT } +
            (draft.tags ?: current.tags.editable()) + listOfNotNull(event?.let { GleisbuchTags.EVENT to it })
        var now = saved
        val path = "/v1/status/${current.id}/tags"
        // Ein Schlüssel darf nur einmal vorkommen, deshalb je Tag: neu, ändern oder löschen. Nach jedem Schritt
        // Bescheid geben: Bricht es mittendrin ab, stimmt die Anzeige trotzdem mit Träwelling überein.
        for (change in tagChanges(before, wanted)) {
            when (change) {
                is TagChange.Remove -> traewelling.call(HttpMethod.Delete, "$path/${change.key.encodeURLPathPart()}")
                is TagChange.Add -> postTag(current.id, change.key, change.value, saved.visibility)
                is TagChange.Update -> traewelling.call(HttpMethod.Put, "$path/${change.key.encodeURLPathPart()}") {
                    contentType(ContentType.Application.Json)
                    setBody(TrwlTagRequest(change.key, change.value, saved.visibility))
                }
            }
            now = now.copy(tags = now.tags.filterNot { it.key == change.key } + listOfNotNull(change.tag))
            _changes.emit(StatusChange.Updated(now))
        }
        now
    }

    /**
     * Tags an einen frischen Check-in hängen. Beiwerk: Scheitert einer, bleibt der Check-in gültig.
     * Gibt die Schlüssel zurück, die nicht geklappt haben.
     */
    suspend fun addTags(status: TrwlStatus, tags: Map<String, String>): List<String> {
        var current = status
        return tags.filter { (key, value) ->
            runCatching { addTag(current, key, value) }
                .onSuccess { current = it }
                .onFailure { DebugLog.w("checkin", "tag $key not saved", it) }
                .isFailure
        }.keys.toList()
    }

    /** Vorschläge für Tag-Werte: was man zuletzt benutzt hat und was gerade häufig ist. */
    suspend fun tagSuggestions(): List<TrwlTagSuggestion> = cached("tags", CACHE_FRIENDS) {
        traewelling.get<TrwlData<List<TrwlTagSuggestion>>>("/v1/tags/suggestions").data
    }

    /** Hängt einen Tag an einen frischen Check-in, so sichtbar wie der Check-in selbst. */
    suspend fun addTag(status: TrwlStatus, key: String, value: String): TrwlStatus {
        postTag(status.id, key, value.trim().take(GleisbuchTags.VALUE_MAX), status.visibility)
        return status.copy(tags = status.tags.filterNot { it.key == key } + TrwlTag(key, value))
            .also { _changes.emit(StatusChange.Updated(it)) }
    }

    private suspend fun postTag(id: Long, key: String, value: String, visibility: Int) {
        traewelling.call(HttpMethod.Post, "/v1/status/$id/tags") {
            contentType(ContentType.Application.Json)
            setBody(TrwlTagRequest(key, value, visibility))
        }
    }

    /** Check-in löschen (falscher Zug). Die Punkte sind damit weg; die App warnt vorher. */
    suspend fun deleteStatus(statusId: Long): Unit = withContext(NonCancellable) {
        try {
            traewelling.call(HttpMethod.Delete, "/v1/status/$statusId")
        } catch (e: TraewellingException) {
            // 404: schon weg, z. B. auf der Webseite gelöscht. Genau das wollten wir ja.
            if (e.status != 404) throw e
        }
        DebugLog.i("checkin", "deleted status=$statusId")
        removed += statusId
        _changes.emit(StatusChange.Deleted(statusId))
    }

    private fun notAllowed(body: String?): List<Long> = body?.let {
        runCatching { traewelling.json.decodeFromString<TrwlNotAllowed>(it).meta?.invalidUsers }.getOrNull()
    }.orEmpty()

    private fun conflicts(body: String?): List<TrwlStatus> = body?.let {
        runCatching { traewelling.json.decodeFromString<TrwlData<TrwlConflicts>>(it).data.conflicts }.getOrNull()
    }.orEmpty()

    @Suppress("UNCHECKED_CAST")
    private suspend inline fun <reified T> read(path: String, background: Boolean, noinline configure: io.ktor.client.request.HttpRequestBuilder.() -> Unit): T =
        if (background) traewelling.getInBackground(path, configure) else traewelling.get(path, configure)

    private suspend fun <T : Any> cached(key: String, ttl: Duration, load: suspend () -> T): T {
        val hit = cache[key]
        if (hit != null && hit.first > Clock.System.now() - ttl) return hit.second as T
        return load().also { cache[key] = Clock.System.now() to it }
    }

    private companion object {
        val CACHE_SHORT = 30.seconds
        val CACHE_STATIONS = 3600.seconds
        val CACHE_FRIENDS = 300.seconds
        val CACHE_EVENTS = 600.seconds
    }
}

/** Ein Schritt von den alten zu den gewünschten Tags. */
sealed interface TagChange {
    val key: String
    val tag: TrwlTag?
    data class Add(override val key: String, val value: String) : TagChange { override val tag get() = TrwlTag(key, value) }
    data class Update(override val key: String, val value: String) : TagChange { override val tag get() = TrwlTag(key, value) }
    data class Remove(override val key: String) : TagChange { override val tag get() = null }
}

/** Nur was sich wirklich unterscheidet. Leere Werte zählen als gelöscht. */
fun tagChanges(before: Map<String, String>, wanted: Map<String, String>): List<TagChange> {
    val after = wanted.mapValues { it.value.trim().take(GleisbuchTags.VALUE_MAX) }.filterValues { it.isNotEmpty() }
    return (before.keys - after.keys).map { TagChange.Remove(it) } + after.mapNotNull { (key, value) ->
        when (before[key]) {
            null -> TagChange.Add(key, value)
            value -> null
            else -> TagChange.Update(key, value)
        }
    }
}

/** Body fürs Ziel-Ändern: alles Übrige vom bestehenden Check-in übernehmen. */
fun destinationUpdate(current: TrwlStatus, stationId: Long, arrivalPlanned: String) = TrwlStatusUpdate(
    body = current.body,
    business = current.business,
    visibility = current.visibility,
    destinationId = stationId,
    destinationArrivalPlanned = arrivalPlanned,
)

/**
 * Body fürs Bearbeiten. Als JSON-Objekt von Hand, weil Träwelling zwischen "fehlt" (bleibt) und null (entfernen)
 * unterscheidet, und der normale Weg lässt null weg. Ziel und Event gehen nur mit, wenn sie sich geändert haben:
 * Ein neues Ziel lässt Träwelling die Punkte neu rechnen.
 */
fun editRequest(current: TrwlStatus, draft: EditDraft): JsonObject = buildJsonObject {
    put("body", draft.body.trim())
    put("business", draft.business)
    put("visibility", draft.visibility)
    val event = (draft.event as? EventChoice.Traewelling)?.event
    if (event?.id != current.event?.id) if (event == null) put("eventId", JsonNull) else put("eventId", event.key)
    val stop = draft.destination
    val arrival = stop?.arrivalPlanned ?: stop?.departurePlanned
    if (stop != null && arrival != null && stop.station.id != current.checkin.destination.station.id) {
        put("destinationId", stop.station.id)
        put("destinationArrivalPlanned", arrival)
    }
}
