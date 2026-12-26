package io.github.axon05.gleisbuch.shared

import kotlinx.serialization.Serializable

/*
 * Antworten der Träwelling-API (https://traewelling.de/api/v1/…), nur die Felder, die Gleisbuch braucht.
 * Selbst geschrieben nach der öffentlichen OpenAPI-Beschreibung. Unbekannte Felder ignoriert der Leser.
 */

/** Träwelling packt fast jede Antwort in {"data": …}. */
@Serializable
data class TrwlData<T>(val data: T)

/** Eine Seite einer Liste. Weiter geht es, solange [links].next gesetzt ist. */
@Serializable
data class TrwlPage<T>(val data: List<T> = emptyList(), val links: TrwlLinks? = null)

@Serializable
data class TrwlLinks(val next: String? = null)

/** Ein Träwelling-Konto, aus Sicht des angemeldeten Kontos (following, muted … gelten für "mich"). */
@Serializable
data class TrwlUser(
    val id: Long,
    val username: String,
    val displayName: String = username,
    val profilePicture: String? = null,
    /** Meter. */
    val totalDistance: Long = 0,
    /** Minuten. */
    val totalDuration: Long = 0,
    /** Nur die letzten 7 Tage. */
    val points: Long = 0,
    /** false: Dieses Konto sammelt keine Punkte, [points] ist dann immer 0. */
    val pointsEnabled: Boolean = true,
    val privateProfile: Boolean = false,
    val bio: String? = null,
    val following: Boolean = false,
    val followPending: Boolean = false,
    val followedBy: Boolean = false,
    val muted: Boolean = false,
    val blocked: Boolean = false,
)

/** Träwelling-Konto als Gleisbuch-Kurzform, damit Listen und Karten in der App gleich aussehen. */
fun TrwlUser.toSummary(): UserSummary = UserSummary(
    id = "trwl-$id",
    handle = username,
    displayName = displayName,
    avatarUrl = profilePicture,
)

/** Ein Check-in auf Träwelling: wer, mit welchem Zug, von wo nach wo. */
@Serializable
data class TrwlStatus(
    val id: Long,
    val uuid: String? = null,
    val body: String? = null,
    val likes: Int = 0,
    val liked: Boolean = false,
    val isLikable: Boolean = true,
    /** Siehe [TrwlVisibility]. */
    val visibility: Int = 0,
    /** 0 privat, 1 geschäftlich, 2 Pendeln. */
    val business: Int = 0,
    val checkin: TrwlTransport,
    val user: TrwlLightUser,
    val createdAt: String,
    /** Tags am Check-in: Baureihe, Wagen, Sitzplatz, Ticket … (trwl:*) oder eigene. */
    val tags: List<TrwlTag> = emptyList(),
    /** Träwelling-Event, zu dem diese Fahrt gehört. */
    val event: TrwlEvent? = null,
)

/** Ein Event aus Träwellings eigener Liste (GET /api/v1/events). [begin] und [end] sind Tage, z. B. "2026-09-22". */
@Serializable
data class TrwlEvent(
    val id: Long,
    val uuid: String? = null,
    val name: String,
    val hashtag: String? = null,
    val url: String? = null,
    val begin: String? = null,
    val end: String? = null,
    val station: TrwlStation? = null,
) {
    /** So will Träwelling das Event im Check-in genannt haben: UUID, sonst die alte Nummer. */
    val key: String get() = uuid ?: id.toString()
}

/** Inhalt von POST /api/v1/event: ein Vorschlag, den Träwellings Team prüft. [begin] und [end] sind ISO 8601 mit Zeitzone. */
@Serializable
data class TrwlEventSuggestion(
    val name: String,
    val begin: String,
    val end: String,
    val url: String? = null,
    val nearestStationId: Long? = null,
)

@Serializable
data class TrwlLightUser(
    val id: Long,
    val username: String,
    val displayName: String = username,
    val profilePicture: String? = null,
)

@Serializable
data class TrwlTransport(
    /** Die Fahrt selbst (alle Halte): GET /api/v1/stopovers/{tripUuid}. */
    val tripUuid: String? = null,
    /** Fahrt-ID der Datenquelle, wie sie POST /v1/trains/checkin als tripId will. Damit kann man derselben Fahrt beitreten. */
    val hafasId: String? = null,
    /** suburban, regional, regionalExp, nationalExpress, national, bus, tram, subway, ferry, taxi, plane … */
    val category: String? = null,
    val lineName: String = "",
    val journeyNumber: Long? = null,
    val routeColor: String? = null,
    val routeTextColor: String? = null,
    /** Meter. */
    val distance: Long = 0,
    /** Minuten. */
    val duration: Long = 0,
    val points: Int = 0,
    val origin: TrwlStopover,
    val destination: TrwlStopover,
    val operator: TrwlOperator? = null,
)

@Serializable
data class TrwlStopover(
    val id: Long? = null,
    val station: TrwlStation,
    val arrivalPlanned: String? = null,
    val arrivalReal: String? = null,
    val departurePlanned: String? = null,
    val departureReal: String? = null,
    val platform: String? = null,
    val arrivalPlatformPlanned: String? = null,
    val arrivalPlatformReal: String? = null,
    val departurePlatformPlanned: String? = null,
    val departurePlatformReal: String? = null,
    val cancelled: Boolean = false,
)

@Serializable
data class TrwlStation(
    val id: Long,
    val name: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    /** Betriebsstellen-Kürzel (RL100), z. B. "KK". Kennt nicht jede Station. */
    val rilIdentifier: String? = null,
)

@Serializable
data class TrwlOperator(val name: String)

fun TrwlLightUser.toSummary(): UserSummary = UserSummary(
    id = "trwl-$id",
    handle = username,
    displayName = displayName,
    avatarUrl = profilePicture,
)

/** Ein Tag an einem Check-in, z. B. trwl:locomotive_class = "412". */
@Serializable
data class TrwlTag(val key: String, val value: String = "")
