package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.runBlocking
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Kurze U-Bahn-Fahrten in einer erfundenen Stadt: jede Minute fährt etwas, zwischen den Halten gibt es keine Ortung, und
 * nach anderthalb Minuten ist man wieder draußen. Zweimal, mit Umstieg. Der ganze Autopilot entscheidet, nicht nur das Modell.
 */
class UndergroundTest {
    /** Nordtor – Markt (550 m) – Westend (700 m); am Markt kreuzt die Linie nach Westend. */
    private class City {
        val w = TestWorld().apply { stations.clear() }
        val nordtor = station(1, "Nordtor", 51.0000, 7.0000)
        val markt = station(2, "Markt", 51.0049, 7.0010)
        val museum = station(3, "Museum", 51.0100, 7.0020)
        val westend = station(4, "Westend", 51.0050, 6.9910)
        val hafen = station(5, "Hafen", 51.0052, 6.9800)
        val ostpark = station(6, "Ostpark", 51.0047, 7.0120)
        private fun station(id: Long, name: String, lat: Double, lon: Double) =
            TestWorld.Station(id, name, LatLon(lat, lon)).also { w.stations += it }

        init {
            // Ab Nordtor: jede Minute eine Bahn zum Markt, U5 um 12 ist die richtige.
            listOf("U1" to 8, "U2" to 9, "U3" to 10, "U4" to 11, "U5" to 12, "U6" to 13, "U7" to 14, "U8" to 15).forEach { (l, d) ->
                w.run(l, l, c(nordtor, null, d), c(markt, d + 2, d + 2), c(museum, d + 4, null))
            }
            // Ab Markt nach Westen: W2 um 17 ist die richtige; in beide Richtungen fährt noch mehr.
            listOf("W1" to 15, "W2" to 17, "W3" to 20).forEach { (l, d) ->
                w.run(l, l, c(ostpark, null, d - 2), c(markt, d, d), c(westend, d + 1, d + 1), c(hafen, d + 3, null))
            }
            listOf("E1" to 16, "E2" to 17, "E3" to 19).forEach { (l, d) ->
                w.run(l, l, c(hafen, null, d - 4), c(westend, d - 2, d - 2), c(markt, d, d), c(ostpark, d + 2, null))
            }
            // Am Westend hält oben ein Bus, jede Minute oder zwei: Wer daran vorbeigeht, fährt nicht mit.
            for (d in 18..30) w.run("B$d", "B$d", c(westend, null, d), c(hafen, d + 3, null))
        }
        private fun c(s: TestWorld.Station, arr: Int?, dep: Int?) = TestWorld.Call(s, arr, dep)
    }

    private class Seen(val line: String, val to: String, val at: Instant)
    private class Result(val booked: List<Seen>, val legs: List<Leg>, val peakWaiting: Double, val effects: List<AutopilotEffect>, val askedWaiting: Int) {
        fun lines() = legs.map { "${it.trip.departure.line}>${it.exit?.name ?: "?"}" }
    }

    /**
     * Von Nordtor mit [first] zum Markt, dort mit W2 nach Westend, dann [walk] Minuten zu Fuß. [late]: alles so viele
     * Sekunden später als im Plan. [ride] aus: nur am Bahnsteig warten und wieder gehen.
     */
    private fun play(late: Int = 0, ride: Boolean = true, seed: Int = 1, walk: Int = 8, sensor: Boolean = true): Result = runBlocking {
        val city = City()
        val w = city.w
        val rnd = Random(seed)
        val pilot = Autopilot(w.timetable, w.at(4), modelDecides = true)
        val booked = mutableListOf<Seen>()
        val all = mutableListOf<AutopilotEffect>()
        var peak = 0.0
        var asked = 0
        val windows = ShakeWindows()
        val steps = StepSense()
        val queue = ArrayDeque<AutopilotInput>()
        var status = 1L
        // Abschnitte: bis wann (Sekunden), wo von/bis, Rütteln, Ortung ja/nein.
        class Part(val until: Int, val from: LatLon, val to: LatLon, val shake: Double, val gps: Boolean)
        val away = LatLon(51.0060, 6.9850)
        val street = LatLon(50.9985, 7.0005)
        fun m(min: Int, sec: Int = 0) = min * 60 + sec
        val parts = if (ride) listOf(
            Part(m(5), street, city.nordtor.at, 1.6, true),
            Part(m(12, 25) + late, city.nordtor.at, city.nordtor.at, 0.05, true),
            Part(m(14) + late, city.nordtor.at, city.markt.at, 0.35, false),
            Part(m(14, 30) + late, city.markt.at, city.markt.at, 1.6, true),
            Part(m(17, 20) + late, city.markt.at, city.markt.at, 0.05, true),
            Part(m(18) + late, city.markt.at, city.westend.at, 0.35, false),
            Part(m(18 + walk) + late, city.westend.at, away, 1.6, true),
        ) else listOf(
            Part(m(5), street, city.nordtor.at, 1.6, true),
            Part(m(14), city.nordtor.at, city.nordtor.at, 0.05, true),
            Part(m(20), city.nordtor.at, street, 1.6, true),
        )
        var s = m(4)
        var start = s
        for (p in parts) {
            while (s < p.until) {
                val t = w.t0 + s.seconds
                val f = (s - start).toDouble() / (p.until - start)
                if (sensor) MotionSample(t, p.shake + rnd.nextDouble(-0.02, 0.02)).let { m ->
                    windows.onSample(m)?.let { queue += it }
                    if (steps.onSample(m)) queue += AutopilotInput.Steps(t)
                }
                if (p.gps && s % 3 == 0) {
                    val at = LatLon(p.from.lat + (p.to.lat - p.from.lat) * f, p.from.lon + (p.to.lon - p.from.lon) * f)
                    queue += AutopilotInput.Position(Fix(shaky(at, rnd), t, 5f + rnd.nextInt(10), if (p.shake > 1) 1.3f else 0.2f))
                }
                if (s % 15 == 0) queue += AutopilotInput.Tick(t)
                while (queue.isNotEmpty()) {
                    for (e in pilot.handle(queue.removeFirst())) {
                        all += e
                        if (e is AutopilotEffect.CheckIn) {
                            booked += Seen(e.trip.departure.line, e.destination.name, t)
                            queue += AutopilotInput.CheckedIn(t, e.trip.departure.id, status++)
                        }
                    }
                }
                if (s in m(9)..m(12)) peak = maxOf(peak, pilot.model.belief().riding)
                // Am Umstieg, erste Fahrt gebucht, zweite noch nicht da: Hier gibt es nichts zu fragen.
                if (s in m(14, 30)..m(17) && (pilot.state as? JourneyState.WhichTrain)?.quiet == false && pilot.state.legs.isNotEmpty()) asked++
                s++
            }
            start = s
        }
        val legs = pilot.state.legs + listOfNotNull((pilot.state as? JourneyState.OnTrain)?.leg, (pilot.state as? JourneyState.WhichExit)?.leg)
        Result(booked, legs, peak, all, asked).also { r ->
            println("late $late ride $ride seed $seed sensor $sensor: legs ${r.lines()} booked " +
                r.booked.joinToString { "${it.line}->${it.to} ${(it.at - w.t0).inWholeSeconds.let { x -> "%d:%02d".format(x / 60, x % 60) }}" } + " waiting ${"%.2f".format(peak)}")
        }
    }

    private fun shaky(p: LatLon, rnd: Random): LatLon {
        val r = rnd.nextDouble(20.0) / 111_195
        val a = rnd.nextDouble(2 * Math.PI)
        return LatLon(p.lat + r * Math.cos(a), p.lon + r * Math.sin(a) / Math.cos(Math.toRadians(p.lat)))
    }

    @Test
    fun `both short rides are booked, in order and up to the stop where one got off`() {
        for (seed in 1..3) {
            val r = play(seed = seed)
            assertEquals(listOf("U5>Markt", "W2>Westend"), r.lines(), "seed $seed")
        }
    }

    @Test
    fun `the second ride is booked within two minutes after getting off`() {
        val r = play()
        assertTrue(r.booked.last().at <= City().w.at(20), "${r.booked.map { it.line to it.at }}")
    }

    /** Im Minutentakt passt eine verspätete U5 bald genauso gut auf die U6. Raten darf die App dann nicht, weglassen schon. */
    @Test
    fun `what cannot be told apart is left out, not guessed`() {
        for (late in listOf(-10, 10, 20, 40)) {
            val lines = play(late = late).lines()
            assertEquals("W2>Westend", lines.last(), "late $late")
            assertTrue(lines.dropLast(1).all { it == "U5>Markt" }, "late $late: $lines")
        }
    }

    @Test
    fun `no question while waiting for the connection`() {
        assertEquals(0, play().askedWaiting)
    }

    @Test
    fun `rides already over are checked in only as far as one went`() {
        val r = play()
        val board = r.effects.filterIsInstance<AutopilotEffect.CheckIn>().map { it.trip.stops[it.trip.boardIndex].name }
        assertEquals(listOf("Nordtor", "Markt"), board)
    }

    @Test
    fun `waiting and walking away books nothing`() {
        for (seed in 1..3) {
            val r = play(ride = false, seed = seed)
            assertTrue(r.booked.isEmpty(), "${r.lines()}")
            assertTrue(r.peakWaiting < 0.4, "riding while waiting: ${r.peakWaiting}")
        }
    }
}
