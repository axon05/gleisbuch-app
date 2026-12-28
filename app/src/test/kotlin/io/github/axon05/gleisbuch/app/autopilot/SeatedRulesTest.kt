package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Was der Körper weiß und der Fahrplan nicht: Wer sitzt, steigt nicht aus, wer geht, sitzt nicht, und wer nie losfuhr,
 * steht auch nicht auf der Strecke. Erfundene Linien und Halte, Zeiten in Minuten ab 10:00.
 */
class SeatedRulesTest {
    private val a = TestWorld.Station(1, "Adorf", LatLon(50.0000, 8.0000))
    private val b = TestWorld.Station(2, "Bheim", LatLon(50.0000, 8.0800))
    private val c = TestWorld.Station(3, "Cstadt", LatLon(50.0000, 8.1800))
    private val d = TestWorld.Station(4, "Dhausen", LatLon(50.0000, 8.3000))
    private val e = TestWorld.Station(5, "Ebach", LatLon(50.0700, 8.1800))

    private fun call(s: TestWorld.Station, arr: Int?, dep: Int?, delay: Int = 0) = TestWorld.Call(s, arr, dep, delay)
    private fun world(vararg runs: TestWorld.Run) = TestWorld().apply { stations.clear(); stations += listOf(a, b, c, d, e); this.runs += runs }

    /** Wegpunkt: um [min] Minuten (mit Bruchteil) dort. Dazwischen geht es geradeaus. */
    private class Way(val min: Double, val at: LatLon)

    /** [walks]: von bis in Minuten, da wird gegangen. [offline]: so lange gibt es keinen Fahrplan. [board]: dann ändert sich die Tafel. [blind]: keine Ortung. [hand]: Das Handy liegt unruhig in der Hand. */
    private fun ride(w: TestWorld, way: List<Way>, walks: List<ClosedFloatingPointRange<Double>> = emptyList(), offline: Double = 0.0, live: Map<Double, Pair<String, Int>> = emptyMap(), board: Map<Double, () -> Unit> = emptyMap(), blind: ClosedFloatingPointRange<Double>? = null, hand: Boolean = false, watch: (Double, JourneyState) -> Unit = { _, _ -> }): List<String> = runBlocking {
        var now = w.t0
        val timetable = object : Timetable by w.timetable {
            fun off() = now < w.t0 + (offline * 60).toInt().seconds
            override suspend fun stationsNear(p: LatLon, radiusM: Double) = if (off()) error("offline") else w.timetable.stationsNear(p, radiusM)
            override suspend fun departures(station: StationArea, around: Instant) = if (off()) error("offline") else w.timetable.departures(station, around)
        }
        val pilot = Autopilot(CachingTimetable(timetable), w.t0 + (way.first().min * 60).toInt().seconds, modelDecides = true)
        val out = mutableListOf<String>()
        val lines = HashMap<Long, String>()
        var status = 1L
        fun place(s: Int): LatLon {
            val m = s / 60.0
            val i = way.indexOfLast { it.min <= m }.coerceIn(0, way.lastIndex - 1)
            val (p, q) = way[i] to way[i + 1]
            val x = ((m - p.min) / (q.min - p.min)).coerceIn(0.0, 1.0)
            return LatLon(p.at.lat + (q.at.lat - p.at.lat) * x, p.at.lon + (q.at.lon - p.at.lon) * x)
        }
        for (s in (way.first().min * 60).toInt()..(way.last().min * 60).toInt()) {
            now = w.t0 + s.seconds
            board.entries.firstOrNull { (it.key * 60).toInt() == s }?.value?.invoke()
            val v = Geo.distanceM(place(s - 1), place(s)).toFloat()
            val walking = walks.any { s / 60.0 in it }
            val inputs = ArrayDeque<AutopilotInput>()
            if (s % 10 == 0) inputs += AutopilotInput.Shaking(now, if (walking || hand && v > 0.5f && s % 70 == 0) Shake.Walking else if (v > (if (hand) 0.5f else 3f)) Shake.Rolling else Shake.Still)
            if (walking && s % 5 == 0) inputs += AutopilotInput.Steps(now)
            if (s % (if (hand && v < 3f) 20 else 5) == 0 && blind?.contains(s / 60.0) != true) inputs += AutopilotInput.Position(Fix(place(s), now, 10f, v))
            if (s % 15 == 0) inputs += AutopilotInput.Tick(now)
            live.entries.firstOrNull { (it.key * 60).toInt() == s }?.value?.let { (id, delay) ->
                inputs += AutopilotInput.TripTimes(now, id, with(w) { runs.first { it.id == id }.calls.map { it.copy(delay = delay).stop() } })
            }
            while (inputs.isNotEmpty()) for (x in pilot.handle(inputs.removeFirst())) when (x) {
                is AutopilotEffect.CheckIn -> {
                    lines[status] = x.trip.departure.id
                    out += "+${x.trip.departure.id}"
                    inputs += AutopilotInput.CheckedIn(now, x.trip.departure.id, status++)
                }
                is AutopilotEffect.DeleteStatus -> out += "-${lines[x.statusId]}"
                is AutopilotEffect.SetDestination -> out += "${lines[x.statusId]}>${x.stop.name}"
                else -> Unit
            }
            watch(s / 60.0, pilot.state)
        }
        out
    }

    private fun near(s: TestWorld.Station, m: Double) = LatLon(s.at.lat + m / 111_195, s.at.lon)

    @Test
    fun `a train held at a stop is not left without a step`() {
        val w = world(TestWorld.Run("re", "RE", listOf(call(a, null, 6), call(b, 10, 11), call(c, 16, 17), call(d, 24, null))))
        // In Bheim acht Minuten länger, und niemand meldet es.
        val out = ride(w, listOf(Way(0.0, a.at), Way(6.2, a.at), Way(10.2, b.at), Way(19.5, b.at), Way(24.5, c.at), Way(25.5, c.at), Way(32.5, d.at), Way(35.0, near(d, 200.0))), walks = listOf(32.6..35.0))
        assertEquals(listOf("+re"), out.filter { it != "re>Dhausen" })
    }

    @Test
    fun `who walks at a stop has got off, even when the train came in late`() {
        val w = world(TestWorld.Run("re", "RE", listOf(call(a, null, 6), call(b, 10, 11), call(c, 16, 17), call(d, 24, null))))
        val out = ride(w, listOf(Way(0.0, a.at), Way(6.3, a.at), Way(10.7, b.at), Way(11.2, b.at), Way(16.9, c.at), Way(17.1, c.at), Way(22.0, near(c, 300.0)), Way(26.0, near(c, 310.0))), walks = listOf(17.1..22.0))
        assertEquals(listOf("+re", "re>Cstadt"), out)
    }

    @Test
    fun `after getting off, the train that left before is no longer an option`() {
        val w = world(
            TestWorld.Run("re", "RE", listOf(call(a, null, 6), call(b, 10, 11), call(c, 16, null))),
            TestWorld.Run("ice", "ICE", listOf(call(b, null, 11), call(c, 16, 17), call(d, 24, null))),
        )
        val out = ride(w, listOf(Way(0.0, a.at), Way(6.3, a.at), Way(10.3, b.at), Way(11.3, b.at), Way(16.3, c.at), Way(20.0, near(c, 200.0)), Way(24.0, near(c, 210.0))), walks = listOf(16.4..20.0))
        assertEquals(listOf("+re"), out.filter { it.startsWith("+") })
    }

    @Test
    fun `waiting at the station never becomes a ride that stands on the line`() {
        val far = TestWorld.Station(6, "Adorf ZOB", LatLon(50.0031, 8.0000))
        val w = world(TestWorld.Run("ev", "EV", listOf(call(far, null, 3), call(b, 12, 13), call(d, 40, null)))).apply { stations += far }
        assertEquals(emptyList(), ride(w, listOf(Way(0.0, a.at), Way(28.0, a.at))))
    }

    @Test
    fun `one report that takes back all the delay changes nothing`() {
        val w = world(
            TestWorld.Run("late", "RE 11", listOf(call(a, null, -12, 18), call(b, -8, -7, 18), call(c, -2, -1, 18), call(d, 6, null, 18))),
            TestWorld.Run("next", "RE 1", listOf(call(a, null, 8), call(b, 12, 13), call(c, 18, 19), call(d, 26, null))),
        )
        val out = ride(w, listOf(Way(0.0, a.at), Way(6.2, a.at), Way(10.2, b.at), Way(11.2, b.at), Way(16.2, c.at), Way(17.2, c.at), Way(24.2, d.at), Way(27.0, near(d, 200.0))),
            walks = listOf(24.3..27.0), live = mapOf(11.0 to ("late" to 0), 14.0 to ("late" to 18)))
        assertEquals(listOf("+late"), out.filter { it != "late>Dhausen" })
    }

    @Test
    fun `started without a timetable, the ride is worked out as soon as there is one`() {
        val w = world(
            TestWorld.Run("re", "RE", listOf(call(a, null, 6), call(b, 10, 11), call(c, 16, 17), call(d, 24, null))),
            TestWorld.Run("s", "S 3", listOf(call(b, null, 9), call(c, 15, 16), call(d, 23, null))),
        )
        val out = ride(w, listOf(Way(4.0, a.at), Way(6.2, a.at), Way(10.2, b.at), Way(11.2, b.at), Way(16.2, c.at), Way(17.2, c.at), Way(24.2, d.at)), offline = 9.0)
        assertEquals("+re", out.firstOrNull())
        assertTrue("-re" !in out, "$out")
    }

    @Test
    fun `live times that fall back to the plan do not add the train from the next track`() {
        val w = world(
            TestWorld.Run("own", "RE 11", listOf(call(a, null, -12, 18), call(b, -8, -7, 18), call(c, -2, -1, 18), call(d, 6, null, 18))),
            TestWorld.Run("next", "RE 1", listOf(call(a, null, 7), call(b, 11, 12), call(c, 17, 18), call(d, 25, null))),
        )
        val out = ride(w, listOf(Way(0.0, a.at), Way(6.2, a.at), Way(10.2, b.at), Way(11.2, b.at), Way(16.2, c.at), Way(17.2, c.at), Way(24.2, d.at), Way(34.0, near(d, 250.0))),
            walks = listOf(24.3..27.0), live = mapOf(19.0 to ("own" to 0), 24.3 to ("own" to 0)))
        assertEquals(listOf("+own"), out.filter { it.startsWith("+") })
    }

    @Test
    fun `a train reported as cancelled that runs anyway is still found`() {
        val calls = listOf(call(a, null, 6), call(b, 10, 11), call(c, 16, 17), call(d, 24, null)).map { it.copy(cancelled = true) }
        val out = ride(world(TestWorld.Run("re", "RE", calls)), listOf(Way(0.0, a.at), Way(6.2, a.at), Way(10.2, b.at), Way(11.2, b.at), Way(16.2, c.at), Way(17.2, c.at), Way(24.2, d.at)))
        assertEquals("+re", out.firstOrNull())
    }

    @Test
    fun `already riding at the start means watching first`() {
        val w = world(
            TestWorld.Run("re", "RE", listOf(call(a, null, 6), call(b, 10, 11), call(c, 16, 17), call(d, 24, null))),
        )
        // Erst auf halbem Weg nach Bheim gestartet: Eineinhalb Minuten später ist noch nichts eingecheckt, am Ende schon.
        val half = LatLon(50.0000, 8.0400)
        assertEquals(emptyList(), ride(w, listOf(Way(8.2, half), Way(9.7, LatLon(50.0000, 8.0700)))))
        val out = ride(w, listOf(Way(8.2, half), Way(10.2, b.at), Way(11.2, b.at), Way(16.2, c.at), Way(17.2, c.at), Way(24.2, d.at)))
        assertEquals("+re", out.firstOrNull())
    }

    @Test
    fun `who steps off a bus after the timetable minute has got off`() {
        val stops = (0..6).map { TestWorld.Station(20L + it, "Allee $it", LatLon(50.0, 8.0 + it * 0.014)) }
        val bus = TestWorld.Run("bus", "NE 1", stops.mapIndexed { i, s -> call(s, if (i == 0) null else 6 + i * 2, if (i == 6) null else 6 + i * 2) }, product = "bus")
        val w = world(bus).apply { stations += stops }
        // Laut Plan um 10 an Allee 2, wirklich eine halbe Minute später. Dann ein paar Schritte und warten.
        val out = ride(w, listOf(Way(0.0, stops[0].at), Way(6.2, stops[0].at), Way(8.3, stops[1].at), Way(8.6, stops[1].at), Way(10.5, stops[2].at), Way(10.7, stops[2].at), Way(11.2, near(stops[2], 40.0)), Way(22.0, near(stops[2], 41.0))),
            walks = listOf(10.7..11.2))
        assertEquals(listOf("+bus", "bus>Allee 2"), out)
    }

    @Test
    fun `driving beside the railway line is not a train ride`() {
        val w = world(TestWorld.Run("re", "RE", listOf(call(a, null, 6), call(b, 10, 11), call(c, 16, 17), call(d, 24, null))))
        fun beside(s: TestWorld.Station) = near(s, 320.0)
        assertEquals(emptyList(), ride(w, listOf(Way(3.0, beside(a)), Way(6.1, beside(a)), Way(24.0, beside(d)), Way(26.0, beside(d)))))
    }

    @Test
    fun `a delay that grows while waiting does not lose the train`() {
        val run = TestWorld.Run("re", "RE", listOf(call(a, null, 6, 5), call(b, 10, 11, 5), call(c, 16, 17, 5), call(d, 24, null, 5)))
        val w = world(run)
        // Um 10:08 meldet die Tafel plötzlich 14 statt 5 Minuten. Abfahrt also 10:20.
        val out = ride(w, listOf(Way(0.0, a.at), Way(20.2, a.at), Way(24.2, b.at), Way(25.2, b.at), Way(30.2, c.at), Way(31.2, c.at), Way(38.2, d.at)),
            board = mapOf(8.0 to { w.runs[0] = run.copy(calls = run.calls.map { it.copy(delay = 14) }) }))
        assertEquals("+re", out.firstOrNull())
    }

    @Test
    fun `a gap in the fixes after getting off does not check in twice`() {
        val w = world(TestWorld.Run("re", "RE", listOf(call(a, null, 6), call(b, 10, 11), call(c, 16, 17), call(d, 24, null))))
        val out = ride(w, listOf(Way(0.0, a.at), Way(6.2, a.at), Way(10.2, b.at), Way(11.2, b.at), Way(16.2, c.at), Way(16.5, c.at), Way(19.5, near(c, 200.0)), Way(24.0, near(c, 210.0))),
            walks = listOf(16.5..19.5), blind = 17.8..18.7)
        assertEquals(listOf("+re"), out.filter { it.startsWith("+") })
    }

    @Test
    fun `off for the forgotten bag and back into the same train is one ride`() {
        val w = world(TestWorld.Run("re", "RE", listOf(call(a, null, 6), call(b, 10, 14), call(c, 19, 20), call(d, 27, null))))
        val out = ride(w, listOf(Way(0.0, a.at), Way(6.2, a.at), Way(10.2, b.at), Way(10.4, b.at), Way(11.4, near(b, 70.0)), Way(12.6, near(b, 70.0)), Way(13.4, b.at), Way(14.1, b.at), Way(19.1, c.at), Way(20.1, c.at), Way(27.1, d.at), Way(27.3, d.at), Way(31.0, near(d, 250.0))),
            walks = listOf(10.4..11.4, 12.6..13.4, 27.3..31.0))
        assertEquals(listOf("+re"), out.filter { !it.contains(">") })
        assertEquals("re>Dhausen", out.last())
    }

    @Test
    fun `a car that rolls up to the station and on in time with the train is no ride`() {
        val w = world(TestWorld.Run("re", "RE", listOf(call(a, null, 6), call(b, 10, 11), call(c, 16, 17), call(d, 24, null))))
        val home = LatLon(50.0, 7.98)
        fun road(s: TestWorld.Station) = near(s, 50.0)
        val out = ride(w, listOf(Way(0.0, home), Way(2.5, home), Way(5.0, road(a)), Way(6.1, road(a)), Way(10.2, road(b)), Way(11.1, road(b)), Way(16.2, road(c)), Way(17.1, road(c)), Way(24.0, road(d))))
        assertEquals(emptyList(), out)
    }

    @Test
    fun `a train that leaves before its minute still counts`() {
        val w = world(TestWorld.Run("re", "RE", listOf(call(a, null, 6), call(b, 10, 11), call(c, 16, 17), call(d, 24, null))))
        val out = ride(w, listOf(Way(0.0, a.at), Way(5.2, a.at), Way(9.8, b.at), Way(11.0, b.at), Way(16.0, c.at), Way(17.0, c.at), Way(24.0, d.at)))
        assertEquals("+re", out.firstOrNull())
    }

    @Test
    fun `underground without a position it is the train that left when the phone began to roll`() {
        val w = world(*listOf(4, 9, 14).map { m -> TestWorld.Run("u$m", "U1", listOf(call(a, null, m), call(b, m + 5, m + 5), call(c, m + 11, m + 11), call(d, m + 18, null)), product = "subway") }.toTypedArray())
        val out = ride(w, listOf(Way(0.0, near(a, 150.0)), Way(2.0, a.at), Way(9.2, a.at), Way(14.0, b.at), Way(14.5, b.at), Way(20.0, c.at), Way(20.3, c.at), Way(24.0, near(c, 260.0))),
            walks = listOf(0.0..2.0, 20.3..24.0), blind = 2.0..21.3)
        assertEquals(listOf("+u9"), out.filter { !it.contains(">") })
        assertEquals("u9>Cstadt", out.last())
    }

    @Test
    fun `a change in the tunnel is found again from entrance, exit and the shaking`() {
        val w = world(
            TestWorld.Run("one", "U1", listOf(call(a, null, 6), call(b, 11, 11), call(c, 17, 17), call(d, 25, null)), product = "subway"),
            TestWorld.Run("two", "U2", listOf(call(b, null, 0), call(c, 20, 20), call(e, 28, null)), product = "subway"),
            TestWorld.Run("three", "U2", listOf(call(c, null, 30), call(e, 38, null)), product = "subway"),
        )
        val out = ride(w, listOf(Way(0.0, near(a, 150.0)), Way(2.0, a.at), Way(6.2, a.at), Way(11.1, b.at), Way(11.5, b.at), Way(17.1, c.at), Way(17.4, c.at), Way(18.0, near(c, 30.0)), Way(20.3, near(c, 30.0)), Way(28.2, e.at), Way(28.4, e.at), Way(33.0, near(e, 260.0))),
            walks = listOf(0.0..2.0, 17.4..18.0, 28.4..33.0), blind = 2.0..29.4)
        assertEquals(listOf("+one", "+two"), out.filter { !it.contains(">") })
        // Ebach ist die Endstation und steht schon im Check-in.
        assertTrue("one>Cstadt" in out, "$out")
    }

    @Test
    fun `waiting below while trains leave is no ride`() {
        val w = world(*listOf(4, 9, 14).map { m -> TestWorld.Run("u$m", "U1", listOf(call(a, null, m), call(b, m + 5, m + 5), call(c, m + 11, null)), product = "subway") }.toTypedArray())
        assertEquals(emptyList(), ride(w, listOf(Way(0.0, near(a, 150.0)), Way(2.0, a.at), Way(17.0, a.at), Way(22.0, near(a, 300.0))), walks = listOf(0.0..2.0, 17.0..22.0), blind = 2.0..17.5))
    }

    @Test
    fun `a tram that crawls past a work site is not left while the step counter is silent`() {
        val stops = (0..6).map { TestWorld.Station(20L + it, "Halt ${it + 1}", LatLon(50.0000, 8.0000 + 0.0126 * it)) }
        fun tram(id: String, from: Int) = TestWorld.Run(id, "5", stops.mapIndexed { i, s -> call(s, if (i == 0) null else from + 3 * i, if (i == stops.lastIndex) null else from + 3 * i) }, product = "tram")
        val w = TestWorld().apply { stations.clear(); stations += stops; runs += listOf(tram("t3", 3), tram("t13", 13), tram("t23", 23)) }
        val way = listOf(Way(0.0, near(stops[0], 120.0)), Way(1.5, stops[0].at), Way(3.1, stops[0].at), Way(5.8, stops[1].at), Way(6.1, stops[1].at), Way(8.8, stops[2].at), Way(9.2, stops[2].at),
            Way(18.8, stops[3].at), Way(19.2, stops[3].at), Way(21.5, stops[4].at), Way(21.8, stops[4].at), Way(24.0, stops[5].at), Way(24.3, stops[5].at), Way(28.0, near(stops[5], 250.0)))
        val out = ride(w, way, walks = listOf(0.0..1.5, 24.3..28.0), hand = true, live = mapOf(12.0 to ("t3" to 4), 15.0 to ("t3" to 7), 18.0 to ("t3" to 7), 20.5 to ("t3" to 7), 21.6 to ("t3" to 7)))
        assertEquals(listOf("+t3"), out.filter { !it.contains(">") })
        assertEquals("t3>Halt 6", out.last())
    }

    @Test
    fun `the next tram on the same tracks is no change without a counted step`() {
        val stops = (0..6).map { TestWorld.Station(20L + it, "Halt ${it + 1}", LatLon(50.0000, 8.0000 + 0.0126 * it)) }
        fun tram(id: String, from: Int) = TestWorld.Run(id, "5", stops.mapIndexed { i, s -> call(s, if (i == 0) null else from + 3 * i, if (i == stops.lastIndex) null else from + 3 * i) }, product = "tram")
        // Vier Minuten zu spät, niemand meldet es. Ab Halt 4 passt die nächste Tram besser zur Uhr als die eigene.
        val w = TestWorld().apply { stations.clear(); stations += stops; runs += listOf(tram("t3", 3), tram("t8", 8), tram("t13", 13)) }
        val way = listOf(Way(0.0, near(stops[0], 120.0)), Way(1.5, stops[0].at), Way(3.1, stops[0].at), Way(5.8, stops[1].at), Way(6.1, stops[1].at), Way(8.8, stops[2].at), Way(9.2, stops[2].at),
            Way(16.0, stops[3].at), Way(17.2, stops[3].at), Way(19.8, stops[4].at), Way(20.2, stops[4].at), Way(22.8, stops[5].at), Way(23.1, stops[5].at), Way(27.0, near(stops[5], 250.0)))
        val out = ride(w, way, walks = listOf(0.0..1.5, 23.1..27.0), hand = true)
        assertEquals(listOf("+t3"), out.filter { !it.contains(">") })
        assertEquals("t3>Halt 6", out.last())
    }

    @Test
    fun `still rolling towards the terminus is not there yet, even when its minute has passed`() {
        val stops = (0..4).map { TestWorld.Station(20L + it, "Allee $it", LatLon(50.0, 8.0 + it * 0.014)) }
        val w = TestWorld().apply { stations.clear(); stations += stops; runs += TestWorld.Run("bus", "21", stops.mapIndexed { i, s -> call(s, if (i == 0) null else 6 + i * 3, if (i == 4) null else 6 + i * 3) }, product = "bus") }
        val seen = mutableMapOf<Double, JourneyState>()
        // Laut Plan um 18 am Ende, dort sind es aber noch 170 m. Die nächste Ortung kommt erst nach einer Viertelminute.
        ride(w, listOf(Way(0.0, near(stops[0], 120.0)), Way(1.5, stops[0].at), Way(6.1, stops[0].at), Way(8.8, stops[1].at), Way(9.2, stops[1].at), Way(11.8, stops[2].at), Way(12.2, stops[2].at), Way(14.8, stops[3].at), Way(15.3, stops[3].at), Way(18.35, stops[4].at), Way(22.0, near(stops[4], 200.0))),
            walks = listOf(0.0..1.5, 18.6..22.0), blind = 18.0..18.27) { m, state -> seen[m] = state }
        val then = seen.filterKeys { it in 18.0..18.26 }.values
        assertTrue(then.isNotEmpty() && then.all { it is JourneyState.OnTrain }, "${then.map { it::class.simpleName }.distinct()}")
        assertTrue(seen.getValue(21.5) !is JourneyState.OnTrain)
    }

    @Test
    fun `an emergency stop before the station is no exit, the held up train goes on as the same ride`() {
        val w = world(TestWorld.Run("held", "RE 4", listOf(call(a, null, 6), call(b, 11, 12), call(c, 18, 19), call(d, 27, null))))
        // 180 m vor Bheim steht er fünf Minuten, im Gang geht jemand auf und ab. Gemeldet wird davon nichts.
        val halt = LatLon(b.at.lat, b.at.lon - 180 / 71_500.0)
        val out = ride(w, listOf(Way(0.0, near(a, 150.0)), Way(2.0, a.at), Way(6.2, a.at), Way(11.0, halt), Way(16.5, halt), Way(17.0, b.at), Way(17.5, b.at), Way(23.5, c.at), Way(24.5, c.at), Way(32.5, d.at), Way(36.0, near(d, 250.0))),
            walks = listOf(0.0..2.0, 11.4..15.8, 32.7..36.0))
        assertEquals(listOf("+held"), out.filter { !it.contains(">") }, "$out")
        assertEquals("held>Dhausen", out.last(), "$out")
    }

    @Test
    fun `who gets on a bike right after the train has got off at that stop`() {
        val w = world(TestWorld.Run("sb", "S 2", listOf(call(a, null, 6), call(b, 12, 12), call(c, 18, 18), call(d, 25, null))))
        var out18 = false
        // Zwanzig Sekunden über den Bahnsteig, dann mit 5 m/s neben den Gleisen her. Am Rad zählt niemand Schritte.
        val out = ride(w, listOf(Way(0.0, near(a, 100.0)), Way(2.0, a.at), Way(6.2, a.at), Way(12.0, b.at), Way(12.3, b.at), Way(18.0, c.at), Way(18.2, c.at), Way(18.5, near(c, 25.0)), Way(34.5, LatLon(c.at.lat + 0.0002, c.at.lon + 4_800 / 71_500.0))),
            walks = listOf(0.0..2.0, 18.2..18.5)) { min, s -> if (min < 25 && s is JourneyState.Changing) out18 = true }
        assertEquals(listOf("+sb", "sb>Cstadt"), out)
        assertTrue(out18, "Der Ausstieg kam erst nach der Radfahrt")
    }
}
