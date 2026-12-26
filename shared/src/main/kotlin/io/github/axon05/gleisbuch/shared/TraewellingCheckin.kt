package io.github.axon05.gleisbuch.shared

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * Einchecken bei Träwelling: Bahnhof suchen, Abfahrten, Fahrt mit Halten, Check-in, Ergebnis.
 * Selbst geschrieben nach der öffentlichen OpenAPI-Beschreibung, nur die Felder, die Gleisbuch braucht.
 */

/** Antwort von GET /api/v1/station/{id}/departures: Abfahrten plus Zeitfenster zum Blättern. */
@Serializable
data class TrwlDepartures(val data: List<TrwlDeparture> = emptyList(), val meta: TrwlDeparturesMeta? = null)

@Serializable
data class TrwlDeparturesMeta(
    val station: TrwlStation? = null,
    val times: TrwlDepartureTimes? = null,
    /** So viele Abfahrten hat Träwelling aus Lizenzgründen weggelassen. */
    val removedCount: Int = 0,
)

@Serializable
data class TrwlDepartureTimes(val now: String? = null, val prev: String? = null, val next: String? = null)

/** Eine Abfahrt. [tripId] und [line].name braucht man, um danach die Fahrt zu laden. */
@Serializable
data class TrwlDeparture(
    val tripId: String,
    /** Tatsächliche Abfahrt (mit Verspätung), null wenn ausgefallen. */
    val `when`: String? = null,
    val plannedWhen: String? = null,
    val platform: String? = null,
    val plannedPlatform: String? = null,
    val direction: String? = null,
    val line: TrwlLine,
    val cancelled: Boolean = false,
    /** Der Halt, an dem die Abfahrt stattfindet. Kann ein Nachbarhalt der gesuchten Station sein. */
    val station: TrwlStation,
    val operator: TrwlOperator? = null,
)

@Serializable
data class TrwlLine(
    val name: String = "",
    @SerialName("fahrtNr") val journeyNumber: String? = null,
    val color: String? = null,
    val textColor: String? = null,
    /** suburban, regional, regionalExp, nationalExpress, national, bus, tram, subway, ferry … */
    val product: String? = null,
)

/** Antwort von GET /api/v1/trains/trip: die Fahrt mit allen Halten. */
@Serializable
data class TrwlTrip(
    val id: Long,
    val tripId: String? = null,
    val category: String? = null,
    val lineName: String = "",
    val journeyNumber: Long? = null,
    val routeColor: String? = null,
    val routeTextColor: String? = null,
    val origin: TrwlStation? = null,
    val destination: TrwlStation? = null,
    val operator: TrwlOperator? = null,
    val stopovers: List<TrwlStopover> = emptyList(),
)

/** Inhalt von POST /api/v1/trains/checkin. Nicht gesetzte Felder schickt der Client nicht mit. */
@Serializable
data class TrwlCheckinRequest(
    val tripId: String,
    val lineName: String,
    /** Träwelling-Stations-ID des Einstiegs. */
    val start: Long,
    val destination: Long,
    /** Geplante Abfahrt am Einstieg, ISO 8601. Damit findet Träwelling den richtigen Halt bei Ringfahrten. */
    val departure: String,
    val arrival: String,
    val body: String? = null,
    /** 0 privat, 1 geschäftlich, 2 Pendeln. */
    val business: Int = 0,
    /**
     * Siehe [TrwlVisibility]. Die 0 schickt der Client nicht mit; ohne Angabe macht Träwelling den Check-in
     * öffentlich, egal was im Konto eingestellt ist. Wer den Standard des Kontos will, muss ihn also hier setzen.
     */
    val visibility: Int = TrwlVisibility.PUBLIC,
    val eventId: String? = null,
    /** true: trotz Überschneidung mit einem anderen Check-in. Gibt keine Punkte. */
    val force: Boolean = false,
    val toot: Boolean = false,
    val chainPost: Boolean = false,
    /** Freunde, die mitfahren und gleich mit eingecheckt werden (Träwelling-IDs, höchstens 10). */
    val with: List<Long>? = null,
)

/** Antwort auf einen Check-in. */
@Serializable
data class TrwlCheckinResult(
    val status: TrwlStatus,
    val points: TrwlPoints? = null,
    val alsoOnThisConnection: List<TrwlStatus> = emptyList(),
)

@Serializable
data class TrwlPoints(val points: Int = 0, val calculation: TrwlPointsCalculation? = null)

@Serializable
data class TrwlPointsCalculation(
    val base: Double = 0.0,
    val distance: Double = 0.0,
    val factor: Double = 1.0,
    /** 0 pünktlich eingecheckt (100 %), 1 noch gut (25 %), 2 zu spät (1 Punkt), 3 erzwungen, 4 manuelle Fahrt, 5 aus. */
    val reason: Int = 0,
)

/** 409 beim Check-in: Diese Check-ins überschneiden sich mit dem neuen. */
@Serializable
data class TrwlConflicts(val conflicts: List<TrwlStatus> = emptyList())

/**
 * Body für PUT /api/v1/status/{id}: Ziel eines Check-ins nachträglich setzen (Autopilot).
 * Träwelling verlangt business und visibility bei jeder Änderung; sie bleiben, wie sie waren.
 */
@Serializable
data class TrwlStatusUpdate(
    val body: String? = null,
    // Ohne Vorgabewert: Der Client lässt Vorgaben weg, und dann fehlte ausgerechnet die 0 (privat, öffentlich).
    val business: Int,
    val visibility: Int,
    val destinationId: Long? = null,
    /** Planmäßige Ankunft am neuen Ziel, ISO-8601. Pflicht, wenn destinationId gesetzt ist. */
    val destinationArrivalPlanned: String? = null,
)

/** Body für POST /api/v1/status/{id}/tags. Alle Felder sind Pflicht, deshalb ohne Vorgabewerte. */
@Serializable
data class TrwlTagRequest(val key: String, val value: String, val visibility: Int)

/** Ein Eintrag aus GET /api/v1/user/self/trusted-by: Diesen Menschen darf man mit einchecken. */
@Serializable
data class TrwlTrustedBy(val user: TrwlLightUser, val expiresAt: String? = null)

/** 403 beim Check-in: Diese Mitfahrenden erlauben es nicht. */
@Serializable
data class TrwlNotAllowed(val meta: Meta? = null) {
    @Serializable
    data class Meta(val invalidUsers: List<Long> = emptyList())
}
