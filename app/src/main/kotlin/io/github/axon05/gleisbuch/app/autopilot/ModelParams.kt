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
    val rolledS: Double = 60.0,
    val sureForRolledS: Double = 30.0,
    val likely: Double = 0.9,
    /** Ausgestiegen, auch wenn gerade wieder etwas abfährt: so sicher, und so lange (s) ununterbrochen gegangen. */
    val leftSure: Double = 0.9,
    /** Umbuchen auf den Zug daneben: Eine einzige Minute Unterschied, die zur Fahrt passt, reicht dafür. */
    val rivalSure: Double = 0.85,
    /** Ab hier reicht die halbe Minute. Zwischen [sure] und hier muss der Vorsprung [sureEarlyS] halten: Dort war jeder vierte Check-in falsch. */
    val sureEarly: Double = 0.85,
    val sureEarlyS: Double = 30.0,
    /** So weit muss das Modell einer Fahrt zustimmen, die sonst als Frage erschiene. */
    val noQuestion: Double = 0.75,
    val rivalOwn: Double = 0.15,
    /** So lange ununterbrochen sicher heißt: angekommen in dieser Fahrt. Danach muss ein Rivale länger vorn liegen. */
    val settledS: Double = 600.0,
    val settledRivalS: Double = 180.0,
    /** Weiter weg als das (nach Abzug der Ungenauigkeit) war niemand am Einstieg. */
    val boardSeenM: Double = 200.0,
    val leftWalkS: Double = 60.0,
    /** So weit (m) zittert eine Ortung im Stehen über ihre eigene Angabe hinaus. */
    val jitterM: Double = 25.0,
    /** Rütteln: übliche Abweichung vom Fahrplan (s), und wie viel ein Fenster von 10 s zählt (1 = voller Beweis). */
    val delaySigmaS: Double = 35.0,
    /** So viel zu früh (s) fährt eine Bahn höchstens üblicherweise ab. */
    val earlySigmaS: Double = 12.0,
    val shakeTemper: Double = 0.5,
    /** Anteil "sitzt in etwas, das wir nicht kennen", und wie gut es jede Ortung erklärt: mäßig, dafür immer. */
    val strangerShare: Double = 0.02,
    val strangerFit: Double = 0.3,
    /** Fährt später ab als gemeldet: Anteil aller zusammen, übliche Größe (min) und das Äußerste (min). */
    val lateShare: Double = 0.3,
    val lateTypicalMin: Double = 5.0,
    val lateMaxMin: Double = 30.0,
    /** Springt eine Live-Zeit um mehr Minuten, muss sie sich erst so lange halten, bevor das Modell sie glaubt. */
    val leapMin: Double = 5.0,
    val leapHoldS: Double = 300.0,
    /** Man entfernt sich vom nächsten Halt der Fahrt: so viel bleibt je 30 s. Busse fahren öfter erst einen Bogen. */
    val wrongWayRail: Double = 0.1,
    val wrongWayRoad: Double = 0.5,
    /** Der Zug steht auf freier Strecke, laut Plan führe er: Das passt trotzdem fast so gut wie fahren. */
    val haltedFit: Double = 0.7,
    /** An- und Abfahrt an den Halten: Streuung um die gemeldete Minute, und was selbst bei völlig falscher Zeit bleibt. */
    val haltSigmaS: Double = 35.0,
    val haltFloor: Double = 0.15,
    /** Fährt die Fahrt angeblich, aber das Handy hat sich seit der Abfahrt nicht bewegt: so viel bleibt je Beweis. */
    val unmovedFit: Double = 0.2,
    /** An einem Halt der eigenen Bahn Schritte gespürt: so viel davon steigt gerade aus. */
    val stepOutShare: Double = 0.05,
    /** Wie nah man an einer Bushaltestelle gehen muss, damit es ein Ausstieg sein kann. */
    val stepOutRoadM: Double = 120.0,
    /** Gehalten, wo die Fahrt gar keinen Halt hat: so viel bleibt, wenn eine andere dort hält. Ein Signal gibt es überall. */
    val haltElsewhere: Double = 0.6,
    /** So lange über die gemeldete Abfahrt am Halt gestanden, ohne Schritte: Ab hier wächst die Verspätung mit. */
    val standAfterS: Double = 90.0,
    /** Dasselbe für Bus und Tram, viel weicher: Ampeln halten sie öfter auf als Fahrgäste. */
    val haltSigmaRoadS: Double = 75.0,
    val haltFloorRoad: Double = 0.5,
    /** Umstieg in einen Zug, der nur weiterfährt wie der alte: so viel seltener als jeder andere Umstieg. */
    val sameWayShare: Double = 0.03,
    /** Kein Umstieg, solange die eingecheckte Fahrt weiter genau zum Weg passt. Aus nur in Tests, die den Irrtum brauchen. */
    val keepFitting: Boolean = true,

    /** Der Blick zurück bucht einen Ausstieg unterwegs nur mit echten Schritten oder echtem Weg, nicht bei zitternder Ortung. */
    val stepsProveExit: Boolean = true,

    /** Fährt das Handy nach dem gebuchten Ausstieg im selben Fahrzeug weiter und hält später an, wandert der Ausstieg dorthin. */
    val exitFollowsRide: Boolean = true,
    /** Angeblich ausgestiegen, aber keinen Schritt gegangen: So schlecht passt das je halber Minute. */
    val seatedFit: Double = 0.2,
    /** Als ausgefallen gemeldet: so viel seltener fährt der Zug doch. Kein Verbot, die Meldung ist manchmal falsch. */
    val cancelledShare: Double = 0.1,
    /** Dasselbe, wenn wir schon drin sitzen: Dann spricht die Fahrt selbst gegen die Meldung. */
    val cancelledRiding: Double = 0.3,
    /** Schon beim Start des Autopiloten in Fahrt: Der Einstieg ist geraten, also so lange (s) erst einmal zusehen. */
    val hurryHoldS: Double = 120.0,
    /** Es rollt ohne Ortung: so viel bleibt einem Bus oder einer Tram je zehn Sekunden. */
    val darkRoad: Double = 0.8,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

        /** Was die App gerade benutzt. Beim Start aus assets/autopilot-model.json gesetzt, sonst die Werte von Hand. */
        @Volatile var current: ModelParams = ModelParams()

        fun parse(text: String): ModelParams = json.decodeFromString(serializer(), text)
        fun ModelParams.encode(): String = json.encodeToString(serializer(), this)
    }
}
