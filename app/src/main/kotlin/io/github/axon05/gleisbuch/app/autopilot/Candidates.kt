package io.github.axon05.gleisbuch.app.autopilot

import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Eine Abfahrt von der Tafel, so wie der Autopilot sie braucht. [nextStop] ist die Lage des nächsten Halts:
 * daraus ergibt sich die Richtung, in die der Zug den Bahnhof verlässt.
 */
data class BoardDeparture(
    val id: String,
    val line: String,
    val planned: Instant,
    val real: Instant? = null,
    val platform: String? = null,
    val cancelled: Boolean = false,
    val nextStop: LatLon? = null,
    /** Träwelling-Produkt: bus, tram, subway, suburban, regional, national … null = unbekannt, gilt als Schiene. */
    val product: String? = null,
) {
    val time: Instant get() = real ?: planned

    /**
     * Fährt im Straßenverkehr oder hält nur bei Bedarf (Bus, Tram, Fähre, Rufbus): Dann sagt Anhalten nichts über
     * Halte (rote Ampel, Stau) und Durchfahren nichts über die Linie (Bedarfshalt, niemand drückt).
     */
    val onRoad: Boolean get() = product in ROAD_PRODUCTS

    /**
     * Schlüssel für den Abgleich mit einer geplanten Verbindung: Linie und planmäßige Abfahrtsminute.
     * Fahrt-IDs wechseln mit dem Fahrplanstand; "RE 5 um 10:12" bleibt dasselbe.
     */
    val planKey: String get() = planKey(line, planned)

    companion object {
        fun planKey(line: String, planned: Instant): String = line.replace(" ", "").uppercase() + "@" + planned.epochSeconds / 60
    }
}

/** Ein möglicher Zug mit [confidence] von 0 bis 1 (alle Kandidaten zusammen ergeben 1). */
data class Candidate(val departure: BoardDeparture, val score: Double, val confidence: Double)

/**
 * Welcher Zug war das? Aus der erkannten Abfahrt und der Abfahrtstafel eine sortierte Vorschlagsliste.
 *
 * Wichtig: Das ist nur ein Vorschlag. Eingecheckt wird erst nach einem Tipp;
 * nichts in diesem Paket kennt die Check-in-Schnittstelle.
 */
object Candidates {
    /** Ab hier heißt der erste Kandidat "wahrscheinlich" und steht als erster Knopf da. */
    const val LIKELY = 0.6

    /** Abweichung der Richtung, ab der ein Zug in die andere Richtung gefahren sein muss. */
    private const val MAX_ANGLE = 45.0

    /** Ab dieser Entfernung zum nächsten Halt ist die Luftlinie keine verlässliche Richtung mehr. */
    private const val FAR_NEXT_M = 4_000.0

    /**
     * [stale]: die Echtzeitdaten sind alt, dann ist das Zeitfenster größer.
     * [planned]: IDs der Abfahrten aus der gewählten Verbindung; sie zählen mehr, entscheiden aber nicht allein.
     * [platforms]: Lage der Bahnsteige (Gleisnummer → Mitte), wenn OSM sie kennt; [waitedAt]: letzte Ortung vor der
     * Abfahrt. Nur wenn die auf 20 m genau ist, verliert ein Zug an einem anderen Bahnsteig an Gewicht.
     */
    fun rank(
        departed: StationEvent.Departed,
        board: List<BoardDeparture>,
        stale: Boolean = false,
        planned: Set<String> = emptySet(),
        platforms: Map<String, LatLon> = emptyMap(),
        waitedAt: Fix? = null,
    ): List<Candidate> =
        rank(departed, board, stale, planned, platforms, waitedAt, strict = true)
            // Lieber ein unsicherer Kandidat als gar keiner: Die Prüfung unterwegs sortiert ihn notfalls aus.
            .ifEmpty { rank(departed, board, true, planned, platforms, waitedAt, strict = false) }

    private fun rank(
        departed: StationEvent.Departed,
        board: List<BoardDeparture>,
        stale: Boolean,
        planned: Set<String>,
        platforms: Map<String, LatLon>,
        waitedAt: Fix?,
        strict: Boolean,
    ): List<Candidate> {
        val closestPlatform = waitedAt?.takeIf { it.accuracyM <= 20f && platforms.isNotEmpty() }
            ?.let { w -> platforms.minBy { Geo.distanceM(it.value, w.at) }.key }
        val window: Duration = if (!strict) 8.minutes else if (stale) 5.minutes else 3.minutes
        val scored = board.mapNotNull { d ->
            if (d.cancelled) return@mapNotNull null
            val off = abs((departed.at - d.time).inWholeSeconds).toDouble()
            if (off > window.inWholeSeconds) return@mapNotNull null
            // Pünktlich auf die Sekunde: 1. Am Rand des Fensters: 0,5.
            var score = 1.0 - 0.5 * off / window.inWholeSeconds
            val next = d.nextStop
            if (next != null) {
                val angle = Geo.angleBetween(Geo.bearingDeg(departed.area.center, next), departed.bearingDeg)
                // Richtung zählt, entscheidet aber nicht allein: Viele Strecken machen gleich hinter dem Bahnhof
                // einen Bogen (Luftlinie zum nächsten Halt zeigt woandershin). Nur die Gegenrichtung fliegt raus.
                // Liegt der nächste Halt weit weg (IC Köln–Bonn ohne Halt), sagt die Luftlinie fast nichts: Der Zug
                // verlässt Köln nach Nordwesten und fährt erst dann nach Süden. Dann nie raus, nur leiser.
                val far = Geo.distanceM(departed.area.center, next) > FAR_NEXT_M
                when {
                    angle <= MAX_ANGLE -> Unit
                    far -> score *= 0.6
                    angle <= 150.0 -> score *= 0.5
                    strict -> return@mapNotNull null
                    else -> score *= 0.2
                }
            } else {
                // Richtung unbekannt: bleibt drin, aber hinter Zügen, deren Richtung passt.
                score *= 0.6
            }
            if (d.id in planned || d.planKey in planned) score *= 1.5
            // Nie eine harte Regel: Bahnsteigdaten fehlen oft oder sind veraltet.
            if (closestPlatform != null && d.platform != null && d.platform in platforms && d.platform != closestPlatform) score *= 0.5
            d to score
        }
        val total = scored.sumOf { it.second }
        return scored
            .map { (d, s) -> Candidate(d, s, if (total > 0) s / total else 0.0) }
            .sortedByDescending { it.score }
    }

    /** Der erste Kandidat, wenn er sicher genug ist; sonst null (dann fragt die App mit mehreren Knöpfen). */
    fun likely(ranked: List<Candidate>): Candidate? = ranked.firstOrNull()?.takeIf { it.confidence >= LIKELY }
}

/** Produkte, bei denen das Haltemuster nichts beweist. */
private val ROAD_PRODUCTS = setOf("bus", "tram", "ferry", "taxi")
