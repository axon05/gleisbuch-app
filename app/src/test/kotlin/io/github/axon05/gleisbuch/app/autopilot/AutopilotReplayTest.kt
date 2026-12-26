package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.runBlocking
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Die Wiedergabe-Testreihe: neun schwere Fälle aus TESTING.md auf künstlichen Spuren.
 * Gemessen wird wie im Release-Protokoll: richtiger Zug unter den Kandidaten, vorne, Fehler bei Ein- und Ausstieg,
 * falsche Ausstiegsfragen und Check-ins ohne Tipp.
 */
class AutopilotReplayTest {

    /** Ein Fall: Welt, Spur, und was ein Mensch notiert hätte. */
    private class Case(
        val name: String,
        val world: TestWorld,
        val track: List<Fix>,
        /** Abschnitte: Zug-ID, Einstieg (echte Abfahrt), Ausstieg-Bahnhof, echte Ankunft dort. */
        val legs: List<Expected>,
        val destination: Long? = null,
    )

    private data class Expected(val run: String, val departure: Instant, val exit: Long, val arrival: Instant)

    /** Ergebnis eines Falls für die Messung. */
    private data class Result(
        val name: String,
        val among: Int,
        val first: Int,
        val legs: Int,
        val boardErrors: List<Long>,
        val exitErrors: List<Long>,
        val askDelays: List<Long>,
        val wrongExitQuestions: Int,
        val checkIns: Int,
        val picks: Int,
    )

    // ------------------------------------------------------------------ Bausteine

    /** 600 m westlich zu Fuß zum Bahnhof, Ankunft 10:08, dort warten bis [until]. */
    private fun TestWorld.walkIn(station: TestWorld.Station, until: Instant): TrackSynth {
        val start = LatLon(station.at.lat, station.at.lon - 0.0086)
        return TrackSynth(start, t0).moveTo(LatLon(station.at.lat, station.at.lon - 0.0003), 8.minutes).stay(until - at(8))
    }

    /** Nach dem Ausstieg 4 min langsam weg vom Bahnhof (nach Süden). */
    private fun TrackSynth.walkOut(): TrackSynth {
        val here = build().last().at
        return moveTo(LatLon(here.lat - 0.0025, here.lon), 4.minutes)
    }

    private fun TestWorld.realDep(run: TestWorld.Run, station: TestWorld.Station): Instant {
        val c = run.calls.first { it.station.id == station.id }
        return at(c.dep!!) + c.delay.minutes
    }

    private fun TestWorld.realArr(run: TestWorld.Run, index: Int): Instant {
        val c = run.calls[index]
        return at(c.arr!!) + c.delay.minutes
    }

    private fun TestWorld.realArr(run: TestWorld.Run, station: TestWorld.Station): Instant =
        realArr(run, run.calls.indexOfFirst { it.station.id == station.id && it.arr != null && run.calls.indexOf(it) > 0 })

    // ------------------------------------------------------------------ Die neun Fälle

    private fun parallel(): Case = TestWorld().run {
        val s6 = run("s6", "S 6",
            TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 14, 15), TestWorld.Call(muelheim, 19, 20),
            TestWorld.Call(stammheim, 23, 24), TestWorld.Call(leverkusen, 30, null))
        run("re1", "RE 1",
            TestWorld.Call(hbf, null, 13), TestWorld.Call(deutz, 15, 16), TestWorld.Call(muelheim, 19, 20),
            TestWorld.Call(leverkusen, 27, null))
        val track = walkIn(hbf, at(12)).apply { with(this@run) { ride(s6, hbf, leverkusen) } }.walkOut().build()
        Case("parallel S-Bahn and RE", this, track, listOf(Expected("s6", realDep(s6, hbf), leverkusen.id, realArr(s6, leverkusen))))
    }

    private fun tunnelBoarding(): Case = TestWorld().run {
        val s11 = run("s11", "S 11",
            TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 14, 15), TestWorld.Call(muelheim, 19, 20),
            TestWorld.Call(leverkusen, 28, null))
        run("s12", "S 12", TestWorld.Call(hbf, null, 12), TestWorld.Call(ehrenfeld, 15, 16), TestWorld.Call(sued, 22, null))
        val full = walkIn(hbf, at(12)).apply { with(this@run) { ride(s11, hbf, leverkusen) } }.walkOut().build()
        // Unterirdisch: von einer Minute vor der Abfahrt bis kurz nach Deutz keine Ortung.
        val track = full.filter { it.time < at(11) || it.time > at(16) }
        Case("tunnel station at boarding", this, track, listOf(Expected("s11", realDep(s11, hbf), leverkusen.id, realArr(s11, leverkusen))))
    }

    private fun tunnelAlighting(): Case = TestWorld().run {
        val s6 = run("s6", "S 6",
            TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 14, 15), TestWorld.Call(muelheim, 19, 20),
            TestWorld.Call(stammheim, 23, 24), TestWorld.Call(leverkusen, 30, null))
        val full = walkIn(hbf, at(12)).apply { with(this@run) { ride(s6, hbf, muelheim) } }.walkOut().build()
        // Ausstieg im Tunnel: ab einer Minute vor Mülheim bis zwei Minuten danach nichts.
        val track = full.filter { it.time < at(18) || it.time > at(21) }
        Case("tunnel station at alighting", this, track, listOf(Expected("s6", realDep(s6, hbf), muelheim.id, realArr(s6, muelheim))))
    }

    private fun bigHub(): Case = TestWorld().run {
        val s6 = run("s6", "S 6",
            TestWorld.Call(hbf, null, 12, platform = "10"), TestWorld.Call(deutz, 14, 15), TestWorld.Call(muelheim, 19, 20),
            TestWorld.Call(leverkusen, 28, null))
        run("re1", "RE 1", TestWorld.Call(hbf, null, 13, platform = "5"), TestWorld.Call(deutz, 15, 16), TestWorld.Call(muelheim, 19, 21),
            TestWorld.Call(leverkusen, 27, null))
        run("rb25", "RB 25", TestWorld.Call(hbf, null, 12, platform = "3"), TestWorld.Call(ehrenfeld, 15, 16), TestWorld.Call(sued, 21, null))
        run("ice", "ICE 10", TestWorld.Call(hbf, null, 13, platform = "2"), TestWorld.Call(sued, 18, null))
        run("re9", "RE 9", TestWorld.Call(hbf, null, 11, delay = 2, platform = "8"), TestWorld.Call(deutz, 13, 14), TestWorld.Call(muelheim, 18, 19),
            TestWorld.Call(leverkusen, 26, null))
        // Bahnsteige nebeneinander, je 25 m. Gewartet wird genau an Gleis 10.
        val base = LatLon(hbf.at.lat, hbf.at.lon - 0.0003)
        platforms[hbf.id] = mapOf("2" to -4, "3" to -3, "5" to -2, "8" to -1, "10" to 0)
            .mapValues { (_, k) -> LatLon(base.lat + k * 0.000225, base.lon) }
        val track = walkIn(hbf, at(12)).apply { with(this@run) { ride(s6, hbf, leverkusen) } }.walkOut().build()
        Case("big hub with many platforms", this, track, listOf(Expected("s6", realDep(s6, hbf), leverkusen.id, realArr(s6, leverkusen))))
    }

    private fun samePlatformChange(): Case = TestWorld().run {
        val s6 = run("s6", "S 6",
            TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 14, 15), TestWorld.Call(muelheim, 19, 20),
            TestWorld.Call(stammheim, 23, 24), TestWorld.Call(leverkusen, 30, null))
        val rb48 = run("rb48", "RB 48", TestWorld.Call(muelheim, null, 23), TestWorld.Call(leverkusen, 29, null))
        // In Mülheim raus, am selben Bahnsteig 3 min warten, RB 48 weiter.
        val track = walkIn(hbf, at(12)).apply {
            with(this@run) { ride(s6, hbf, muelheim) }
            stay(at(23) - at(19))
            with(this@run) { ride(rb48, muelheim, leverkusen) }
        }.walkOut().build()
        Case("change on the same platform", this, track, listOf(
            Expected("s6", realDep(s6, hbf), muelheim.id, realArr(s6, muelheim)),
            Expected("rb48", realDep(rb48, muelheim), leverkusen.id, realArr(rb48, leverkusen)),
        ), destination = leverkusen.id)
    }

    private fun longStopOnBoard(): Case = TestWorld().run {
        // 6 min Halt in Deutz (Lokwechsel, Anschlüsse abwarten): sitzen bleiben ist kein Ausstieg.
        val re = run("re5", "RE 5",
            TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 14, 20), TestWorld.Call(muelheim, 24, 25),
            TestWorld.Call(leverkusen, 32, null))
        val track = walkIn(hbf, at(12)).apply { with(this@run) { ride(re, hbf, leverkusen) } }.walkOut().build()
        Case("long stop staying on board", this, track, listOf(Expected("re5", realDep(re, hbf), leverkusen.id, realArr(re, leverkusen))))
    }

    private fun cancelledStop(): Case = TestWorld().run {
        val s6 = run("s6", "S 6",
            TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 14, 15), TestWorld.Call(muelheim, 19, 20),
            TestWorld.Call(stammheim, 23, 23, cancelled = true), TestWorld.Call(leverkusen, 29, null))
        val track = walkIn(hbf, at(12)).apply { with(this@run) { ride(s6, hbf, leverkusen) } }.walkOut().build()
        Case("cancelled stop", this, track, listOf(Expected("s6", realDep(s6, hbf), leverkusen.id, realArr(s6, leverkusen))))
    }

    private fun turningTrain(): Case = TestWorld().run {
        // Fährt bis Mülheim, macht dort 5 min Kopf und fährt zurück; Ausstieg beim zweiten Halt in Deutz.
        val rb = run("rb27", "RB 27",
            TestWorld.Call(hbf, null, 12), TestWorld.Call(deutz, 14, 15), TestWorld.Call(muelheim, 19, 24),
            TestWorld.Call(deutz, 28, 29), TestWorld.Call(sued, 36, null))
        val track = walkIn(hbf, at(12)).apply { with(this@run) { ride(rb, 0, 3) } }.walkOut().build()
        Case("train that turns and goes back", this, track, listOf(Expected("rb27", realDep(rb, hbf), deutz.id, realArr(rb, 3))))
    }

    private fun busLeg(): Case = TestWorld().run {
        val b1 = TestWorld.Station(900001, "Köln, Neumarkt", LatLon(50.9365, 6.9470))
        val b2 = TestWorld.Station(900002, "Köln, Mauritiuskirche", LatLon(50.9275, 6.9470))
        val b3 = TestWorld.Station(900003, "Köln, Eifelplatz", LatLon(50.9185, 6.9470))
        stations += listOf(b1, b2, b3)
        val bus = run("bus136", "Bus 136", TestWorld.Call(b1, null, 12), TestWorld.Call(b2, 14, 15), TestWorld.Call(b3, 17, null))
        val track = walkIn(b1, at(12)).apply { with(this@run) { ride(bus, b1, b3) } }.walkOut().build()
        Case("bus leg", this, track, listOf(Expected("bus136", realDep(bus, b1), b3.id, realArr(bus, b3))))
    }

    private fun cases() = listOf(
        parallel(), tunnelBoarding(), tunnelAlighting(), bigHub(), samePlatformChange(),
        longStopOnBoard(), cancelledStop(), turningTrain(), busLeg(),
    )

    // ------------------------------------------------------------------ Abspielen und messen

    /**
     * Der Mensch tippt den richtigen Zug, sobald die App einen als "wahrscheinlich" zeigt, nur noch einer übrig ist,
     * oder spätestens nach 10 Minuten. Beim Ausstieg sagt er die Wahrheit.
     */
    /** Stadtrauschen wie in TESTING.md: σ 15 m, dazu passende Genauigkeitsangabe. Fester Startwert, damit reproduzierbar. */
    private fun noisy(track: List<Fix>, seed: Int): List<Fix> {
        val random = java.util.Random(seed.toLong())
        return track.map { f ->
            val dy = random.nextGaussian() * 15 / 111_000
            val dx = random.nextGaussian() * 15 / (111_000 * kotlin.math.cos(Math.toRadians(f.at.lat)))
            f.copy(at = LatLon(f.at.lat + dy, f.at.lon + dx), accuracyM = 12f + random.nextFloat() * 10f)
        }
    }

    private fun play(case: Case, tap: Boolean = true): Result = runBlocking {
        val pilot = Autopilot(case.world.timetable, case.world.t0, destinationStationId = case.destination)
        val replay = Replay(case.world, pilot)
        var leg = 0
        val boardErrors = mutableListOf<Long>()
        var among = 0
        var first = 0
        replay.play(
            case.track,
            pick = if (!tap) null else { s, now ->
                val want = case.legs.getOrNull(leg) ?: return@play null
                val alive = s.options.filter { it.ruledOut == null }
                val decide = s.likely != null || alive.size == 1 || now - s.askedAt >= 10.minutes
                if (!decide) return@play null
                if (alive.any { it.trip.departure.id == want.run }) among++
                if (alive.firstOrNull()?.trip?.departure?.id == want.run) first++
                boardErrors += abs((s.departedAt - want.departure).inWholeSeconds)
                leg++
                want.run
            },
            exit = { q -> case.legs.firstOrNull { e -> q.options.any { it.stationId == e.exit } && q.leg.trip.departure.id == e.run }?.exit },
        )
        // Von selbst eingecheckt (eindeutig nach dem Tunnel): zählt wie ein richtiger Tipp, wenn es der richtige Zug war.
        var autos = 0
        for (want in case.legs.drop(leg)) {
            val c = replay.checkIns.firstOrNull { it.trip.departure.id == want.run } ?: continue
            among++; first++; autos++
            boardErrors += abs((c.trip.departure.time - want.departure).inWholeSeconds)
        }
        // Ausstiegsfragen messen: richtig, wenn der erste Vorschlag der echte Ausstieg ist und zur rechten Zeit kommt.
        val exitErrors = mutableListOf<Long>()
        val askDelays = mutableListOf<Long>()
        var wrong = 0
        for (q in replay.exitQuestions) {
            val e = case.legs.firstOrNull { it.run == q.leg.trip.departure.id }
            if (e == null || q.likely?.stationId != e.exit) {
                wrong++
            } else {
                exitErrors += abs((q.likely!!.arrival!! - e.arrival).inWholeSeconds)
                askDelays += (q.askedAt - e.arrival).inWholeSeconds
            }
        }
        Result(case.name, among, first, case.legs.size, boardErrors, exitErrors, askDelays, wrong, replay.checkIns.size, replay.picks.size + autos)
    }

    @Test
    fun `fixture set meets the release targets`() = check(cases().map { play(it) })

    @Test
    fun `fixture set with city noise meets the release targets`() =
        check(cases().mapIndexed { i, c -> play(Case(c.name, c.world, noisy(c.track, 17 + i), c.legs, c.destination)) })

    private fun check(results: List<Result>) {
        val report = results.joinToString("\n") {
            "${it.name}: among ${it.among}/${it.legs}, first ${it.first}/${it.legs}, board ${it.boardErrors} s, " +
                "exit ${it.exitErrors} s, asked after ${it.askDelays} s, wrong exit questions ${it.wrongExitQuestions}"
        }
        println(report)
        val legs = results.sumOf { it.legs }
        assertEquals(legs, results.sumOf { it.among }, "right train among candidates\n$report")
        assertTrue(results.sumOf { it.first } >= 0.9 * legs, "right train first\n$report")
        val board = results.flatMap { it.boardErrors }.sorted()
        val exit = results.flatMap { it.exitErrors }.sorted()
        assertEquals(legs, exit.size, "every exit asked once, at the right station\n$report")
        assertTrue(board[board.size / 2] <= 60 && board.last() <= 180, "boarding error\n$report")
        assertTrue(exit[exit.size / 2] <= 60 && exit.last() <= 180, "alighting error\n$report")
        // Gefragt wird, wenn der Zug weg sein müsste: höchstens 5 min nach der Ankunft.
        assertTrue(results.flatMap { it.askDelays }.all { it in 0..300 }, "exit question timing\n$report")
        assertEquals(0, results.sumOf { it.wrongExitQuestions }, "wrong exit questions\n$report")
        // Jeder Check-in kam aus einem Tipp.
        assertEquals(results.sumOf { it.picks }, results.sumOf { it.checkIns }, report)
    }

    @Test
    fun `without a single tap it checks in by itself, but never into a wrong train`() {
        for (case in cases()) {
            val pilot = Autopilot(case.world.timetable, case.world.t0, destinationStationId = case.destination)
            val replay = Replay(case.world, pilot)
            runBlocking { replay.play(case.track, pick = null, exit = { null }) }
            val wrong = replay.checkIns.filter { c -> case.legs.none { it.run == c.trip.departure.id } }
            assertEquals(emptyList(), wrong.map { it.trip.departure.line }, "${case.name}: checked into a wrong train")
            assertTrue(replay.checkIns.size <= case.legs.size, "${case.name}: more check-ins than legs")
        }
    }

    /** Ohne Tipp: Wie viele Abschnitte checkt wer richtig ein, Regeln allein oder Modell? Falsch zählt doppelt schlecht. */
    private fun autoScore(case: Case, model: Boolean): Triple<Int, Int, String> = runBlocking {
        val pilot = Autopilot(case.world.timetable, case.world.t0, destinationStationId = case.destination, modelDecides = model)
        val replay = Replay(case.world, pilot)
        replay.play(case.track, pick = null, exit = { null })
        val right = case.legs.count { e -> replay.checkIns.any { it.trip.departure.id == e.run } }
        val wrong = replay.checkIns.count { c -> case.legs.none { it.run == c.trip.departure.id } }
        Triple(right, wrong, replay.checkIns.joinToString { it.trip.departure.line })
    }

    @Test
    fun `the whole-ride model checks in at least as often as the rules, and never wrong`() {
        val all = cases() + cases().mapIndexed { i, c -> Case(c.name + " (noise)", c.world, noisy(c.track, 17 + i), c.legs, c.destination) }
        var rules = 0
        var model = 0
        val report = StringBuilder()
        for (case in all) {
            val r = autoScore(case, false)
            val m = autoScore(case, true)
            rules += r.first
            model += m.first
            report.append("${case.name}: legs ${case.legs.size}, rules ${r.first} [${r.third}], model ${m.first} wrong ${m.second} [${m.third}]\n")
            assertEquals(0, m.second, "${case.name}: model checked into a wrong train\n$report")
        }
        println(report)
        assertTrue(model >= rules, "model $model vs rules $rules\n$report")
    }

}
