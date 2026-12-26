package io.github.axon05.gleisbuch.app.data

import io.github.axon05.gleisbuch.shared.TrwlData
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.TrwlStopover
import io.github.axon05.gleisbuch.shared.TrwlUser
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import io.ktor.http.HttpMethod
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import javax.inject.Inject
import javax.inject.Singleton

/** Wer eine Fahrt geliked hat und wer im selben Zug saß. */
data class RidePeople(val likers: List<TrwlUser> = emptyList(), val coRiders: List<TrwlStatus> = emptyList())

/** Check-ins von Träwelling: ein einzelner, seine Halte, seine Strecke, Likes, Mitfahrende. */
@Singleton
class RideRepository @Inject constructor(private val traewelling: TraewellingApi) {

    // Kurzer Zwischenspeicher: Beim Scrollen durch den Feed fragt jede Karte sonst immer wieder. Zwei Minuten
    // reichen, länger hält sich in einem Zug ohnehin niemand an seinen Sitzplatz.
    private val people = ConcurrentHashMap<Long, Pair<Instant, RidePeople>>()

    /**
     * Liker und Mitfahrende einer Fahrt. Kostet bis zu zwei Anfragen, deshalb nur, wo es etwas zu holen gibt:
     * Liker nur bei Likes, Mitfahrende nur mit bekannter Fahrt.
     */
    suspend fun people(status: TrwlStatus, fresh: Boolean = false): RidePeople {
        val cached = people[status.id]
        if (!fresh && cached != null && cached.first > Clock.System.now() - 2.minutes) return cached.second
        val likers = if (status.likes > 0) runCatching { likers(status.id) }.getOrDefault(emptyList()) else emptyList()
        val coRiders = status.checkin.tripUuid?.let { trip ->
            runCatching { traewelling.getInBackground<TrwlData<List<TrwlStatus>>>("/v1/trips/$trip/statuses").data }.getOrDefault(emptyList())
        }.orEmpty().filter { it.id != status.id && it.user.id != status.user.id }
        return RidePeople(likers, coRiders).also { people[status.id] = Clock.System.now() to it }
    }

    /** Was schon geladen ist, ohne zu fragen: Beim Zurückkommen steht die Zeile gleich da, und nichts rückt nach. */
    fun knownPeople(id: Long): RidePeople? = people[id]?.second

    suspend fun likers(id: Long): List<TrwlUser> = traewelling.getInBackground<TrwlData<List<TrwlUser>>>("/v1/status/$id/likes").data

    /** Ein Konto mit Folgen-Status aus Sicht des angemeldeten Kontos. */
    suspend fun user(username: String): TrwlUser = traewelling.get<TrwlData<TrwlUser>>("/v1/user/$username").data

    fun forget(id: Long) {
        people.remove(id)
    }

    /** Die Fahrt, in der man gerade eingecheckt ist. null, wenn keine läuft (Träwelling sagt dann 404). */
    suspend fun active(): TrwlStatus? = try {
        traewelling.get<TrwlData<TrwlStatus>>("/v1/user/statuses/active").data
    } catch (e: TraewellingException) {
        if (e.status == 404) null else throw e
    }

    suspend fun status(id: Long): TrwlStatus = traewelling.get<TrwlData<TrwlStatus>>("/v1/status/$id").data

    /** Alle Halte der Fahrt, vom Start bis zur Endstation des Zuges, nicht nur der eigene Abschnitt. */
    suspend fun stopovers(tripUuid: String): List<TrwlStopover> =
        traewelling.get<TrwlData<Map<String, List<TrwlStopover>>>>("/v1/stopovers/$tripUuid").data.values.firstOrNull().orEmpty()

    /**
     * Die gefahrene Strecke als GeoJSON (FeatureCollection mit einer LineString). Als Text, weil MapLibre
     * GeoJSON direkt lesen kann. null, wenn Träwelling keine Strecke kennt.
     */
    suspend fun polyline(id: Long): String? {
        val data = traewelling.get<TrwlData<JsonObject>>("/v1/polyline/$id").data
        val features = data["features"]?.jsonArray ?: return null
        return data.takeIf { features.any { it.jsonObject["geometry"] != null } }?.toString()
    }

    suspend fun setLike(id: Long, liked: Boolean) {
        traewelling.call(if (liked) HttpMethod.Post else HttpMethod.Delete, "/v1/status/$id/like")
        forget(id)
    }
}
