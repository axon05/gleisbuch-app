package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Alle Stellschrauben des Fahrtmodells an einem Ort. Die Werte hier sind die von Hand gesetzten; der Trainer auf dem
 * PC (tools/autopilot-trainer) sucht bessere und schreibt sie nach assets/autopilot-model.json, das die App lädt.
 * Fehlt ein Feld in der Datei, gilt der Wert von hier: Ältere Modelldateien bleiben lesbar, wie alte Fahrpläne auch.
 */
@Serializable
data class ModelParams(
    /** Woher die Werte stammen ("hand" oder Trainerlauf), nur zur Anzeige im Protokoll. */
    val source: String = "hand",
    /** Schnellste Gehgeschwindigkeit in m/s, darüber ist man nicht mehr zu Fuß. */
    val walkMs: Double = 2.5,
    /** Anteil der Fußgänger-Masse, der an einer nahen Abfahrt einsteigt. */
    val boardShare: Double = 0.6,
    /** Dasselbe, wenn das Handy bei der Abfahrt still lag oder getragen wurde: Rollt es danach, holt die Fahrt schnell auf. */
    val boardShareStill: Double = 0.25,
    val boardShareWalking: Double = 0.12,
    /** Anteil, der an jedem Halt aussteigt. */
    val alightShare: Double = 0.15,
    /** Untergrenze der Wahrscheinlichkeit einer Ortung abseits der Strecke (Umleitung, Ausreißer). */
    val detour: Double = 1e-4,
    val maxHyps: Int = 200,
    /** Wie stark ein Mitfahrer per Bluetooth zählt. */
    val peerMax: Double = 4.0,
    /** Fahrplan-Spielraum in Sekunden: Bus und Bahn. */
    val slackRoadS: Double = 150.0,
    val slackRailS: Double = 90.0,
    /** Grundunschärfe der Position auf der Strecke in Metern: Bus und Bahn. */
    val sigmaRoadM: Double = 120.0,
    val sigmaRailM: Double = 80.0,
    /** Ab so viel Sekunden zwischen zwei Ortungen zählt eine Ortung voll (dichter: gedämpft). */
    val temperS: Double = 30.0,
    /** Zurückgelassen: Zug so weit weg (m), Handy so nah am Einstieg (m), dann Faktor je voller Ortung. */
    val leftGoneM: Double = 150.0,
    val leftHereM: Double = 60.0,
    val leftFactor: Double = 0.05,
    /** Abfahrten so weit im Voraus (min) und ab dieser Nähe (0..1) überhaupt einsteigen lassen. */
    val boardAheadMin: Double = 30.0,
    val proxCut: Double = 0.02,
    /** Anschlüsse an einem Halt erst laden, wenn die Ausgestiegenen dort so viel Gewicht haben (nach 20 s Ortungen). */
    val transferMin: Double = 0.05,
    /** Abklingen bei zu schnell zum Gehen (m/s) und zu schnell für das Fahrzeug (m/s). */
    val walkDecay: Double = 0.7,
    val topDecay: Double = 5.0,
    /**
     * Entscheidung: sicher ab, so lange (s) ununterbrochen, so weit vom Einstieg (m); wahrscheinlich ab. Früh statt
     * perfekt: Der Fahrgast will wissen, dass er eingecheckt ist, und ein falscher Check-in lässt sich korrigieren.
     * Ein zu später nicht: Die Minuten sind dann schon ohne Gewissheit vergangen.
     */
    val sure: Double = 0.75,
    val sureForS: Double = 30.0,
    val awayM: Double = 250.0,
    /** Im Tunnel misst niemand Meter: So lange (s) gerollt heißt weg vom Bahnsteig, dann reicht diese Geduld (s). */
    val rolledS: Double = 40.0,
    val sureForRolledS: Double = 10.0,
    val likely: Double = 0.9,
    /** Ausgestiegen, auch wenn gerade wieder etwas abfährt: so sicher, und so lange (s) ununterbrochen gegangen. */
    val leftSure: Double = 0.9,
    val leftWalkS: Double = 60.0,
    /** So weit (m) zittert eine Ortung im Stehen über ihre eigene Angabe hinaus. */
    val jitterM: Double = 25.0,
    /** Rütteln: übliche Abweichung vom Fahrplan (s), und wie viel ein Fenster von 10 s zählt (1 = voller Beweis). */
    val delaySigmaS: Double = 35.0,
    /** So viel zu früh (s) fährt eine Bahn höchstens üblicherweise ab. */
    val earlySigmaS: Double = 12.0,
    val shakeTemper: Double = 0.5,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

        /** Was die App gerade benutzt. Beim Start aus assets/autopilot-model.json gesetzt, sonst die Werte von Hand. */
        @Volatile var current: ModelParams = ModelParams()

        fun parse(text: String): ModelParams = json.decodeFromString(serializer(), text)
        fun ModelParams.encode(): String = json.encodeToString(serializer(), this)
    }
}
