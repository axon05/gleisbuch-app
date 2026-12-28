package io.github.axon05.gleisbuch.app.autopilot

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Eine kleine Testwelt: Bahnhöfe (öffentliche Lagen, gerundet) und Fahrten mit Plan- und Echtzeit.
 * Daraus entstehen Abfahrtstafeln, Fahrten für den Autopiloten und künstliche Spuren.
 */
class TestWorld {
    data class Station(val id: Long, val name: String, val at: LatLon) {
        val area get() = StationArea(id, name, at)
    }

    /** Halt einer Testfahrt: [arr]/[dep] in Minuten ab 10:00, [delay] Echtzeit-Verspätung in Minuten. */
    data class Call(val station: Station, val arr: Int?, val dep: Int?, val delay: Int = 0, val platform: String? = null, val cancelled: Boolean = false)

    data class Run(val id: String, val line: String, val calls: List<Call>, val product: String? = null)

    val t0: Instant = Instant.parse("2026-12-22T10:00:00Z")
    fun at(min: Int, sec: Int = 0): Instant = t0 + min.minutes + sec.seconds

    val hbf = Station(8000207, "Köln Hbf", LatLon(50.9430, 6.9586))
    val deutz = Station(8003368, "Köln Messe/Deutz", LatLon(50.9406, 6.9746))
    val muelheim = Station(8000208, "Köln-Mülheim", LatLon(50.9585, 7.0060))
    val stammheim = Station(8003390, "Köln-Stammheim", LatLon(50.9770, 7.0080))
    val leverkusen = Station(8006713, "Leverkusen Mitte", LatLon(51.0210, 7.0050))
    val ehrenfeld = Station(8000143, "Köln-Ehrenfeld", LatLon(50.9515, 6.9175))
    val sued = Station(8003392, "Köln Süd", LatLon(50.9227, 6.9388))
    val stations = mutableListOf(hbf, deutz, muelheim, stammheim, leverkusen, ehrenfeld, sued)

    val runs = mutableListOf<Run>()

    /** Bahnsteiglagen je Bahnhof (Gleis → Lage), wie sie später aus OSM kommen. */
    val platforms = mutableMapOf<Long, Map<String, LatLon>>()

    fun run(id: String, line: String, vararg calls: Call) = Run(id, line, calls.toList()).also { runs += it }

    val timetable = object : Timetable {
        override suspend fun stationsNear(p: LatLon, radiusM: Double) =
            stations.map { it to Geo.distanceM(it.at, p) }.filter { it.second <= radiusM }.sortedBy { it.second }.map { it.first.area }

        override suspend fun departures(station: StationArea, around: Instant): List<BoardDeparture> = runs.mapNotNull { run ->
            val i = run.calls.indexOfFirst { it.station.id == station.id }
            if (i < 0 || i == run.calls.lastIndex) return@mapNotNull null
            val c = run.calls[i]
            val planned = at(c.dep ?: return@mapNotNull null)
            if ((planned - around).absoluteValue > 20.minutes) return@mapNotNull null
            BoardDeparture(run.id, run.line, planned, planned + c.delay.minutes, c.platform, c.cancelled, run.calls[i + 1].station.at, run.product)
        }

        override suspend fun platforms(station: StationArea) = platforms[station.id].orEmpty()

        override suspend fun trip(station: StationArea, departure: BoardDeparture): CandidateTrip? {
            val run = runs.firstOrNull { it.id == departure.id } ?: return null
            val board = run.calls.indexOfFirst { it.station.id == station.id }
            return CandidateTrip(departure, run.calls.map { it.stop() }, board)
        }
    }

    fun Call.stop() = TripStop(
        station.id, station.name, station.at,
        arrivalPlanned = arr?.let { at(it) }, arrivalReal = arr?.let { at(it) + delay.minutes },
        departurePlanned = dep?.let { at(it) }, departureReal = dep?.let { at(it) + delay.minutes },
        platform = platform, cancelled = cancelled,
    )

    /**
     * Spur einer Fahrt: von [from] bis [to] im Zug [run], mit Echtzeiten. Fängt am Bahnsteig an (der muss vorher
     * schon erreicht sein) und endet mit dem Halt am Ausstieg.
     */
    fun TrackSynth.ride(run: Run, from: Station, to: Station): TrackSynth {
        val i = run.calls.indexOfFirst { it.station.id == from.id }
        return ride(run, i, run.calls.indexOfFirst { it.station.id == to.id && run.calls.indexOf(it) > i })
    }

    /** Wie oben, mit Halt-Indizes: für Fahrten, die einen Bahnhof zweimal anfahren (Kopfmachen). */
    fun TrackSynth.ride(run: Run, i: Int, j: Int): TrackSynth {
        val calls = run.calls
        for (k in i + 1..j) {
            val a = calls[k - 1]
            val b = calls[k]
            val dep = at(a.dep!!) + a.delay.minutes
            val arr = at(b.arr!!) + b.delay.minutes
            moveTo(b.station.at, arr - dep)
            if (k < j && !b.cancelled) {
                val leave = at(b.dep!!) + b.delay.minutes
                stay(leave - arr)
            }
        }
        return this
    }

    private val Duration.absoluteValue get() = if (isNegative()) -this else this
}

/** Lässt eine Spur durch den Autopiloten laufen, tippt dabei wie ein Mensch und sammelt alles für die Messung. */
class Replay(private val world: TestWorld, private val pilot: Autopilot) {
    val effects = mutableListOf<AutopilotEffect>()
    val states = mutableListOf<JourneyState>()
    /** Der Stand der Frage "welcher Zug?" in dem Moment, in dem getippt wurde (oder zuletzt, wenn nie). */
    var asked: JourneyState.WhichTrain? = null
        private set
    val picks = mutableListOf<JourneyState.WhichTrain>()
    var exitQuestions = mutableListOf<JourneyState.WhichExit>()
        private set

    /** [pick]: welcher Zug angetippt wird, sobald gefragt wird (null = nie tippen). [exit]: welcher Ausstieg. */
    suspend fun play(track: List<Fix>, pick: ((JourneyState.WhichTrain, Instant) -> String?)? = null, exit: ((JourneyState.WhichExit) -> Long?)? = null) {
        var lastExitAsked: JourneyState.WhichExit? = null
        var statusCounter = 1000L
        for (fix in track) {
            effects += pilot.handle(AutopilotInput.Position(fix))
            effects += pilot.handle(AutopilotInput.Tick(fix.time))
            val s = pilot.state
            states += s
            if (s is JourneyState.WhichTrain) {
                asked = s
                val id = pick?.invoke(s, fix.time)
                if (id != null && s.options.any { it.trip.departure.id == id && it.ruledOut == null }) {
                    picks += s
                    val out = pilot.handle(AutopilotInput.PickTrain(fix.time, id))
                    effects += out
                    if (out.any { it is AutopilotEffect.CheckIn }) {
                        effects += pilot.handle(AutopilotInput.CheckedIn(fix.time, id, statusCounter++))
                    }
                }
            }
            if (s is JourneyState.WhichExit && s.askedAt != lastExitAsked?.askedAt) {
                lastExitAsked = s
                exitQuestions += s
                val answer = exit?.invoke(s)
                if (answer != null) effects += pilot.handle(AutopilotInput.ConfirmExit(fix.time, answer))
            }
        }
    }

    val checkIns get() = effects.filterIsInstance<AutopilotEffect.CheckIn>()
}
