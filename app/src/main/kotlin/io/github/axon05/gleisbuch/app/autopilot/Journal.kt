package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.time.Instant

/**
 * Das Fahrtenbuch auf dem Handy: alle Eingaben der laufenden Fahrt, eine Zeile pro Eingabe.
 * Daraus baut [Autopilot.restore] die Fahrt nach einem App-Neustart wieder auf.
 * Es verlässt das Handy nie und wird am Ende gelöscht.
 */
class Journal(private val dir: File) {
    @Serializable
    data class Header(
        val started: Long,
        val planned: Set<String> = emptySet(),
        val destination: Long? = null,
        val destinationName: String? = null,
        /** Debug-Simulation: nach einem Neustart nicht fortsetzen, sonst führe sie mit echtem GPS weiter. */
        val simulated: Boolean = false,
        /** Anlass, Mitfahrende und Event aus dem Startgespräch. */
        val setup: JourneySetup = JourneySetup(),
    )

    @Serializable
    private sealed interface Line {
        @Serializable @SerialName("fix")
        data class F(val t: Long, val lat: Double, val lon: Double, val acc: Float, val v: Float? = null) : Line

        @Serializable @SerialName("tick")
        data class T(val t: Long) : Line

        @Serializable @SerialName("pick")
        data class P(val t: Long, val id: String) : Line

        @Serializable @SerialName("other")
        data class O(val t: Long) : Line

        @Serializable @SerialName("exit")
        data class E(val t: Long, val station: Long? = null) : Line

        @Serializable @SerialName("fixExit")
        data class K(val t: Long, val id: String, val station: Long) : Line

        @Serializable @SerialName("whereTo")
        data class W(val t: Long, val station: Long) : Line

        @Serializable @SerialName("trainSays")
        data class N(val t: Long, val train: String, val number: String) : Line

        @Serializable @SerialName("sensorStop")
        data class S(val t: Long, val from: Long) : Line

        @Serializable @SerialName("aboard")
        data class A(val t: Long) : Line

        @Serializable @SerialName("checkedIn")
        data class C(val t: Long, val id: String, val status: Long) : Line

        @Serializable @SerialName("finish")
        data class X(val t: Long) : Line

        @Serializable @SerialName("peer")
        data class R(val t: Long, val tag: Int, val confidence: Double) : Line

        @Serializable @SerialName("wrong")
        data class Q(val t: Long, val id: String) : Line

        @Serializable @SerialName("steps")
        data class G(val t: Long) : Line

        @Serializable @SerialName("shake")
        data class H(val t: Long, val shake: Shake) : Line
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val headerFile get() = File(dir, "journey.json")
    private val linesFile get() = File(dir, "journal.jsonl")

    fun exists(): Boolean = headerFile.exists()

    fun start(header: Header) {
        dir.mkdirs()
        linesFile.delete()
        headerFile.writeText(json.encodeToString(Header.serializer(), header))
    }

    fun header(): Header? = runCatching { json.decodeFromString(Header.serializer(), headerFile.readText()) }.getOrNull()

    /** Ticks werden nicht gespeichert: Die Uhr läuft nach dem Neustart ohnehin weiter. */
    fun append(input: AutopilotInput) {
        val line: Line = when (input) {
            is AutopilotInput.Position -> input.fix.let { Line.F(it.time.ms, it.at.lat, it.at.lon, it.accuracyM, it.speedMs) }
            is AutopilotInput.Tick -> return
            is AutopilotInput.TripTimes -> return // Nach einem Neustart kommen ohnehin frische Zeiten.
            is AutopilotInput.Steps -> Line.G(input.time.ms)
            is AutopilotInput.Shaking -> Line.H(input.time.ms, input.shake)
            is AutopilotInput.PickTrain -> Line.P(input.time.ms, input.departureId)
            is AutopilotInput.OtherTrain -> Line.O(input.time.ms)
            is AutopilotInput.ConfirmExit -> Line.E(input.time.ms, input.stationId)
            is AutopilotInput.CorrectExit -> Line.K(input.time.ms, input.departureId, input.stationId)
            is AutopilotInput.PickExit -> Line.W(input.time.ms, input.stationId)
            is AutopilotInput.StillOnBoard -> Line.A(input.time.ms)
            is AutopilotInput.CheckedIn -> Line.C(input.time.ms, input.departureId, input.statusId)
            is AutopilotInput.Finish -> Line.X(input.time.ms)
            is AutopilotInput.VehicleStop -> Line.S(input.time.ms, input.from.ms)
            is AutopilotInput.TrainSays -> Line.N(input.time.ms, input.trainType, input.number)
            is AutopilotInput.PeerSays -> Line.R(input.time.ms, input.tripTag, input.confidence)
            is AutopilotInput.WrongTrip -> Line.Q(input.time.ms, input.departureId)
        }
        linesFile.appendText(json.encodeToString(Line.serializer(), line) + "\n")
    }

    fun read(): List<AutopilotInput> {
        if (!linesFile.exists()) return emptyList()
        return linesFile.readLines().filter { it.isNotBlank() }.mapNotNull { text ->
            // Eine halb geschriebene letzte Zeile (Absturz mitten im Schreiben) wird übersprungen.
            val line = runCatching { json.decodeFromString(Line.serializer(), text) }.getOrNull() ?: return@mapNotNull null
            when (line) {
                is Line.F -> AutopilotInput.Position(Fix(LatLon(line.lat, line.lon), line.t.instant, line.acc, line.v))
                is Line.T -> AutopilotInput.Tick(line.t.instant)
                is Line.P -> AutopilotInput.PickTrain(line.t.instant, line.id)
                is Line.O -> AutopilotInput.OtherTrain(line.t.instant)
                is Line.E -> AutopilotInput.ConfirmExit(line.t.instant, line.station)
                is Line.K -> AutopilotInput.CorrectExit(line.t.instant, line.id, line.station)
                is Line.W -> AutopilotInput.PickExit(line.t.instant, line.station)
                is Line.A -> AutopilotInput.StillOnBoard(line.t.instant)
                is Line.C -> AutopilotInput.CheckedIn(line.t.instant, line.id, line.status)
                is Line.X -> AutopilotInput.Finish(line.t.instant)
                is Line.S -> AutopilotInput.VehicleStop(line.t.instant, line.from.instant)
                is Line.N -> AutopilotInput.TrainSays(line.t.instant, line.train, line.number)
                is Line.R -> AutopilotInput.PeerSays(line.t.instant, line.tag, line.confidence)
                is Line.H -> AutopilotInput.Shaking(line.t.instant, line.shake)
                is Line.G -> AutopilotInput.Steps(line.t.instant)
                is Line.Q -> AutopilotInput.WrongTrip(line.t.instant, line.id)
            }
        }
    }

    /** Alles weg: Spur und Kopf. */
    fun delete() {
        linesFile.delete()
        headerFile.delete()
        dir.delete()
    }

    private val Instant.ms get() = toEpochMilliseconds()
    private val Long.instant get() = Instant.fromEpochMilliseconds(this)
}
