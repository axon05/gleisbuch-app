package io.github.axon05.gleisbuch.app.autopilot.trainer

import io.github.axon05.gleisbuch.app.autopilot.Autopilot
import io.github.axon05.gleisbuch.app.autopilot.AutopilotEffect
import io.github.axon05.gleisbuch.app.autopilot.AutopilotInput
import io.github.axon05.gleisbuch.app.autopilot.BoardDeparture
import io.github.axon05.gleisbuch.app.autopilot.CandidateTrip
import io.github.axon05.gleisbuch.app.autopilot.Fix
import io.github.axon05.gleisbuch.app.autopilot.JourneyState
import io.github.axon05.gleisbuch.app.autopilot.LatLon
import io.github.axon05.gleisbuch.app.autopilot.ModelParams
import io.github.axon05.gleisbuch.app.autopilot.ModelParams.Companion.encode
import io.github.axon05.gleisbuch.app.autopilot.StationArea
import io.github.axon05.gleisbuch.app.autopilot.Timetable
import io.github.axon05.gleisbuch.app.debug.SimHttpTimetable
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.runner.JUnitCore
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.CRC32
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random
import kotlin.time.Instant

/**
 * Der Trainer: verbessert die Stellschrauben des Fahrtmodells ([ModelParams]) endlos an simulierten Fahrten.
 *
 * - Fahrten kommen von tools/autopilot-trainer/world.py (Spur, Wahrheit, Fahrplan-Server).
 * - Bewertung wie ein Fahrgast sie erlebt. Er will vor allem wissen, dass er eingecheckt ist; korrigieren geht
 *   immer. Darum: verpasster Check-in 40, jede Minute nach der Abfahrt 3, nach der Ankunft 20, falscher Check-in,
 *   der später korrigiert wird, nur 4, falscher, der bleibt, 30, falscher Ausstieg 6, jede Frage 4. Kleiner ist besser.
 * - Suche: (1+λ)-Evolutionsstrategie. Anteile verändern sich im Logit-Raum, alles andere im Log-Raum, damit nichts
 *   negativ oder über 1 wird. Schrittweite nach der 1/5-Regel.
 * - Fahrten nach Plan geteilt: Training und Prüfung sehen nie dieselbe Verbindung.
 * - Übernommen wird ein Modell nur, wenn es in beiden besser ist und alle Autopilot-Tests damit bestehen. Dann landet
 *   es in app/src/main/assets/autopilot-model.json, also in der nächsten App.
 *
 * Start: ./gradlew :app:autopilotTrainer (world.py muss laufen). Stand in tools/autopilot-trainer/data/state.json.
 * Startpunkt ist das Modell, das die App gerade hat: alles bisher von Hand Gelernte geht nicht verloren. Wie bei der
 * Bahn wird nichts schlechter, ohne dass es jemand merkt; hier merkt es nur der Trainer zuerst.
 */
fun main(args: Array<String>) {
    val root = File(args.getOrNull(0) ?: ".").absoluteFile
    Trainer(root).run(maxRounds = args.getOrNull(1)?.toIntOrNull() ?: Int.MAX_VALUE)
}

class Trainer(private val root: File) {
    private val data = File(root, "tools/autopilot-trainer/data")
    private val asset = File(root, "app/src/main/assets/autopilot-model.json")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    @Serializable
    data class State(val round: Int = 0, val sigma: Double = 0.15, val best: Double? = null, val bestValidation: Double? = null)

    class Scenario(val id: String, val plan: String, val truth: List<Truth>, val fixes: List<Fix>)
    class Truth(val trip: String, val line: String, val exit: String, val dep: Instant, val arr: Instant, val delayMin: Int)

    // Anteile: verändern sich im Logit-Raum. Ganzzahlen und Name bleiben, wie sie sind.
    private val shares = setOf("boardShare", "alightShare", "detour", "leftFactor", "proxCut", "transferMin", "walkDecay", "sure", "likely")
    private val fixed = setOf("source", "maxHyps")

    fun run(maxRounds: Int) {
        val world = Json.parseToJsonElement(File(data, "world.json").readText()).jsonObject["timetable"]!!.jsonPrimitive.content
        val timetable = Memo(SimHttpTimetable(world))
        var state = File(data, "state.json").takeIf { it.exists() }?.let { json.decodeFromString<State>(it.readText()) } ?: State()
        var best = asset.takeIf { it.exists() }?.let { ModelParams.parse(it.readText()) } ?: ModelParams()
        val rnd = Random(System.nanoTime())
        var successes = 0
        var tries = 0
        repeat(maxRounds) {
            val all = scenarios()
            if (all.size < 4) {
                println("waiting for scenarios (${all.size}) from world.py …")
                Thread.sleep(30_000)
                return@repeat
            }
            // Teilen nach Plan: ein Fünftel zur Prüfung.
            val (validation, train) = all.partition { crc(it.plan) % 5 == 0L }
            val sample = train.shuffled(rnd).take(40)
            val base = score(best, sample, timetable)
            val children = List(6) { mutate(best, state.sigma, rnd) }
            val scored = children.map { it to score(it, sample, timetable) }
            val (child, s) = scored.minBy { it.second }
            tries++
            val round = state.round + 1
            if (s < base) {
                successes++
                val v = if (validation.isEmpty()) s else score(child, validation, timetable)
                val vBest = state.bestValidation ?: (if (validation.isEmpty()) base else score(best, validation, timetable))
                if (v <= vBest && gate(child)) {
                    best = child.copy(source = "trainer round $round")
                    asset.writeText(best.encode())
                    state = state.copy(best = s, bestValidation = v)
                    println("round $round: new model, train $base → $s, validation $vBest → $v (exported)")
                } else {
                    println("round $round: better in training ($base → $s) but not in validation or tests ($v vs $vBest)")
                }
            } else {
                println("round $round: no improvement ($base, best child $s, sigma ${"%.3f".format(state.sigma)})")
            }
            // 1/5-Regel: Klappt mehr als jeder fünfte Versuch, größere Schritte, sonst kleinere.
            var sigma = state.sigma
            if (tries >= 10) {
                sigma = (if (successes * 5 > tries) sigma * 1.22 else sigma / 1.22).coerceIn(0.01, 0.8)
                tries = 0
                successes = 0
            }
            state = state.copy(round = round, sigma = sigma)
            File(data, "state.json").writeText(json.encodeToString(State.serializer(), state))
        }
    }

    private fun crc(s: String) = CRC32().apply { update(s.toByteArray()) }.value

    private fun mutate(p: ModelParams, sigma: Double, rnd: Random): ModelParams {
        val o = Json.parseToJsonElement(p.encode()).jsonObject
        val out = o.mapValues { (k, v) ->
            if (k in fixed || v !is JsonPrimitive || v.isString) return@mapValues v
            val x = v.double
            val g = rnd.nextGaussian() * sigma
            JsonPrimitive(
                if (k in shares) {
                    val c = x.coerceIn(1e-6, 1 - 1e-6)
                    1 / (1 + exp(-(ln(c / (1 - c)) + g)))
                } else if (x > 0) x * exp(g) else x,
            )
        }
        return ModelParams.parse(JsonObject(out).toString())
    }

    private fun Random.nextGaussian(): Double {
        val u = nextDouble().coerceAtLeast(1e-12)
        return kotlin.math.sqrt(-2 * ln(u)) * kotlin.math.cos(2 * Math.PI * nextDouble())
    }

    /** Alle Autopilot-Tests mit diesem Modell: Ein besseres Modell darf keine alte Lektion vergessen. */
    private fun gate(p: ModelParams): Boolean {
        val before = ModelParams.current
        ModelParams.current = p
        return try {
            val classes = listOf("AutopilotCoreTest", "AutopilotReplayTest", "AutopilotRulesTest", "RideModelTest", "RouteAheadTest", "StopCounterTest")
                .map { Class.forName("io.github.axon05.gleisbuch.app.autopilot.$it") }
            val r = JUnitCore.runClasses(*classes.toTypedArray())
            if (!r.wasSuccessful()) println("  tests: ${r.failureCount} failed, e.g. ${r.failures.first().testHeader}")
            r.wasSuccessful()
        } finally {
            ModelParams.current = before
        }
    }

    private fun scenarios(): List<Scenario> = File(data, "scenarios").listFiles { f -> f.name.endsWith(".json") }.orEmpty().mapNotNull { f ->
        runCatching {
            val o = Json.parseToJsonElement(f.readText()).jsonObject
            Scenario(
                o["id"]!!.jsonPrimitive.content, o["plan"]!!.jsonPrimitive.content,
                o["truth"]!!.jsonArray.map { it.jsonObject }.map { t ->
                    Truth(
                        t["trip"]!!.jsonPrimitive.content, t["line"]!!.jsonPrimitive.content, t["exit"]!!.jsonPrimitive.content,
                        Instant.parse(t["dep"]!!.jsonPrimitive.content), Instant.parse(t["arr"]!!.jsonPrimitive.content),
                        t["delayMin"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
                    )
                },
                o["fixes"]!!.jsonArray.map { it.jsonArray }.map { a ->
                    val speed = a[4].jsonPrimitive.double
                    Fix(
                        LatLon(a[1].jsonPrimitive.double, a[2].jsonPrimitive.double),
                        Instant.fromEpochMilliseconds((a[0].jsonPrimitive.double * 1000).toLong()),
                        a[3].jsonPrimitive.double.toFloat(), speed.takeIf { it >= 0 }?.toFloat(),
                    )
                },
            )
        }.getOrNull()
    }

    /** Mittlere Strafe pro Fahrt. */
    fun score(p: ModelParams, list: List<Scenario>, timetable: Timetable): Double =
        list.sumOf { ride(p, it, timetable) } / list.size.coerceAtLeast(1)

    private fun ride(p: ModelParams, sc: Scenario, timetable: Timetable): Double = runBlocking {
        val pilot = Autopilot(timetable, sc.fixes.first().time, modelDecides = true, params = p)
        val checkIns = mutableListOf<Pair<AutopilotEffect.CheckIn, Instant>>()
        val deleted = mutableSetOf<Long>()
        val status = HashMap<Long, String>()
        var asks = 0
        var lastExit: Instant? = null
        var lastPick: Instant? = null
        var counter = 1L
        // Gesampelt wie auf dem Handy: nicht jede Sekunde, sonst rechnet der Trainer, wo Android schläft.
        var last: Instant? = null
        for ((i, fix) in sc.fixes.withIndex()) {
            if (last != null && fix.time - last < kotlin.time.Duration.parse("5s") && i != sc.fixes.lastIndex) continue
            last = fix.time
            val out = pilot.handle(AutopilotInput.Position(fix)) + pilot.handle(AutopilotInput.Tick(fix.time))
            for (e in out) when (e) {
                is AutopilotEffect.CheckIn -> {
                    checkIns += e to fix.time
                    val id = counter++
                    status[id] = e.trip.departure.id
                    pilot.handle(AutopilotInput.CheckedIn(fix.time, e.trip.departure.id, id))
                }
                is AutopilotEffect.DeleteStatus -> deleted += e.statusId
                else -> {}
            }
            // Fragen beantwortet die Wahrheit, aber jede kostet: Der Autopilot soll wenig fragen.
            when (val s = pilot.state) {
                // Still (quiet): Das Modell sammelt noch, niemand wird gefragt.
                is JourneyState.WhichTrain -> if (!s.quiet && s.askedAt != lastPick) {
                    lastPick = s.askedAt
                    val want = sc.truth.firstOrNull { t -> s.options.any { it.trip.departure.id == t.trip && it.ruledOut == null } }
                    if (want != null) {
                        asks++
                        for (e in pilot.handle(AutopilotInput.PickTrain(fix.time, want.trip))) if (e is AutopilotEffect.CheckIn) {
                            checkIns += e to fix.time
                            val id = counter++
                            status[id] = e.trip.departure.id
                            pilot.handle(AutopilotInput.CheckedIn(fix.time, e.trip.departure.id, id))
                        }
                    }
                }
                is JourneyState.WhichExit -> if (s.askedAt != lastExit) {
                    lastExit = s.askedAt
                    val t = sc.truth.firstOrNull { it.trip == s.leg.trip.departure.id }
                    val stop = t?.let { tr -> s.options.firstOrNull { it.name == tr.exit } }
                    if (stop != null) {
                        asks++
                        pilot.handle(AutopilotInput.ConfirmExit(fix.time, stop.stationId))
                    }
                }
                else -> {}
            }
        }
        var penalty = 4.0 * asks
        for (t in sc.truth) {
            val c = checkIns.firstOrNull { it.first.trip.departure.id == t.trip }
            if (c == null) {
                penalty += 40
                continue
            }
            val real = t.dep + kotlin.time.Duration.parse("${t.delayMin}m")
            penalty += 3 * ((c.second - real).inWholeSeconds / 60.0).coerceAtLeast(0.0)
            if (c.second > t.arr + kotlin.time.Duration.parse("${t.delayMin}m")) penalty += 20
            val exit = pilot.state.legs.firstOrNull { it.trip.departure.id == t.trip }?.let { it.exit ?: it.plannedExit }
            if (exit != null && exit.name != t.exit) penalty += 6
        }
        for ((id, trip) in status) if (sc.truth.none { it.trip == trip }) penalty += if (id in deleted) 4 else 30
        penalty
    }

    /** Fahrplan-Antworten merken: Jedes Kind fragt dasselbe, und der PC-Server soll nicht hundertmal antworten. */
    private class Memo(private val inner: Timetable) : Timetable {
        private val m = ConcurrentHashMap<String, Any?>()
        private val none = Any()

        @Suppress("UNCHECKED_CAST")
        private suspend fun <T> memo(key: String, load: suspend () -> T): T {
            val v = m[key]
            if (v != null) return (if (v === none) null else v) as T
            val x = load()
            m[key] = x ?: none
            return x
        }

        override suspend fun stationsNear(p: LatLon, radiusM: Double) =
            memo("n/${"%.4f".format(p.lat)}/${"%.4f".format(p.lon)}/$radiusM") { inner.stationsNear(p, radiusM) }
        override suspend fun departures(station: StationArea, around: Instant) =
            memo("d/${station.id}/${around.epochSeconds / 60}") { inner.departures(station, around) }
        override suspend fun trip(station: StationArea, departure: BoardDeparture): CandidateTrip? =
            memo("t/${station.id}/${departure.id}") { inner.trip(station, departure) }
        override suspend fun platforms(station: StationArea) = memo("p/${station.id}") { inner.platforms(station) }
    }
}
