package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.ui.navigation.AutopilotBadge
import io.github.axon05.gleisbuch.app.live.badge
import io.github.axon05.gleisbuch.app.autopilot.BoardDeparture
import io.github.axon05.gleisbuch.app.autopilot.CandidateTrip
import io.github.axon05.gleisbuch.app.autopilot.Followed
import io.github.axon05.gleisbuch.app.autopilot.JourneyState
import io.github.axon05.gleisbuch.app.autopilot.Leg
import io.github.axon05.gleisbuch.app.autopilot.ProgressView
import io.github.axon05.gleisbuch.app.autopilot.StationArea
import io.github.axon05.gleisbuch.app.autopilot.TripStop
import io.github.axon05.gleisbuch.app.live.CHIP_MAX
import io.github.axon05.gleisbuch.app.live.Chip
import io.github.axon05.gleisbuch.app.live.LiveRide
import io.github.axon05.gleisbuch.app.live.LiveStop
import io.github.axon05.gleisbuch.app.live.alarmFor
import io.github.axon05.gleisbuch.app.live.chip
import io.github.axon05.gleisbuch.app.live.hours
import io.github.axon05.gleisbuch.app.live.liveRide
import io.github.axon05.gleisbuch.app.live.nextTick
import io.github.axon05.gleisbuch.app.live.race
import io.github.axon05.gleisbuch.app.live.shortLine
import io.github.axon05.gleisbuch.app.live.unitsAt
import io.github.axon05.gleisbuch.shared.TrwlLightUser
import io.github.axon05.gleisbuch.shared.TrwlStation
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.TrwlStopover
import io.github.axon05.gleisbuch.shared.TrwlTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Die Pille: Was steht drin, passt es hinein, und wann wird neu gezeichnet? */
class LiveRideTest {
    private val t0 = Instant.parse("2026-12-25T10:00:00Z")

    private val ride = LiveRide("RE 5", "regional", null, listOf(
        LiveStop("A", t0), LiveStop("B", t0 + 10.minutes), LiveStop("C", t0 + 30.minutes, t0 + 33.minutes),
    ))

    private fun stop(id: Long, minute: Int) = TripStop(id, "S$id", null, arrivalPlanned = t0 + minute.minutes, departurePlanned = t0 + minute.minutes)
    private val trip = CandidateTrip(BoardDeparture("x", "RE 5", t0 + 10.minutes, product = "regional"), listOf(stop(1, 0), stop(2, 10), stop(3, 20), stop(4, 40)), boardIndex = 1)

    @Test
    fun `button counts to the next stop, whether the exit is known or not`() {
        val now = t0 + 12.minutes
        fun minutes(leg: Leg) = (JourneyState.OnTrain(emptyList(), leg).badge(now) as AutopilotBadge.Riding).minutes
        assertEquals(8, minutes(Leg(trip)))
        assertTrue(Leg(trip).liveRide().openEnd)
        assertEquals("S3", Leg(trip).liveRide().target(now).name)
        assertEquals("S4", Leg(trip, plannedExit = trip.last).liveRide().target(now).name)
        assertEquals(8, minutes(Leg(trip, plannedExit = trip.last)))
        assertEquals(AutopilotBadge.Idle, (null as JourneyState?).badge(now))
    }

    @Test
    fun `chip shows departure, minutes and arrival`() {
        assertTrue(ride.chip(t0 - 5.minutes) is Chip.At)
        assertEquals(Chip.Minutes(33), ride.chip(t0))
        assertEquals(Chip.Minutes(1), ride.chip(t0 + 32.minutes + 5.seconds))
        assertEquals(Chip.Arrived, ride.chip(t0 + 33.minutes))
    }

    @Test
    fun `redraw when the minute changes, at each stop and never after arrival`() {
        assertEquals(t0 - 30.minutes, nextTick(ride, t0 - 120.minutes))
        // Um :20 nach voller Minute springt die Restzeit 40 Sekunden später um.
        val at = t0 + 2.minutes + 20.seconds
        val next = nextTick(ride, at)!!
        assertEquals(ride.chip(at), Chip.Minutes(31))
        assertEquals(ride.chip(next), Chip.Minutes(30))
        assertTrue(next - at <= 61.seconds)
        assertNull(nextTick(ride, t0 + 33.minutes))
        // Jeder Schritt kommt voran, auch kurz vor der Ankunft.
        var now = t0
        var steps = 0
        while (true) { now = nextTick(ride, now)?.also { assertTrue(it > now) } ?: break; steps++ }
        assertTrue(steps in 30..45, "$steps redraws")
    }

    @Test
    fun `a late alarm still comes in time`() {
        for (s in listOf(3, 9, 12, 30, 60, 600)) {
            val target = t0 + s.seconds
            val alarm = alarmFor(target, t0)
            val latest = if (alarm - t0 >= 10.seconds) alarm + (alarm - t0) * 0.75 else alarm
            assertTrue(alarm > t0 && latest <= target + 1.seconds, "$s s: $latest")
        }
    }

    @Test
    fun `everything in the chip fits`() {
        for (file in listOf("values", "values-de")) {
            val xml = java.io.File("src/main/res/$file/strings.xml").readText()
            val texts = Regex("""<string name="(live_chip_\w+)">([^<]*)<""").findAll(xml).toList()
            assertEquals(6, texts.size, file)
            texts.forEach { assertTrue(it.groupValues[2].replace("%1\$d", "99").length <= CHIP_MAX, "$file ${it.groupValues[1]}") }
        }
        assertEquals("RE 5", shortLine("RE 5 (10523)"))
        assertEquals("ICE1074", shortLine("ICE 1074"))
        assertEquals(CHIP_MAX, shortLine("Schienenersatzverkehr").length)
        assertEquals("2:05 h", hours(125))
    }

    @Test
    fun `autopilot chip follows its state`() {
        val now = t0 + 12.minutes
        val station = StationArea(2, "S2", io.github.axon05.gleisbuch.app.autopilot.LatLon(50.9, 6.9))
        fun state(p: Double) = JourneyState.Waiting(emptyList(), station, listOf(Followed(trip, p, confidence = p)))
        assertEquals(Chip.Ready, JourneyState.Waiting(emptyList(), null).chip(now))
        assertEquals(Chip.Finding, state(0.4).chip(now))
        assertEquals(Chip.Maybe("RE 5"), state(0.8).chip(now))
        assertEquals(Chip.Line("RE 5"), JourneyState.OnTrain(emptyList(), Leg(trip)).chip(now))
        assertEquals(Chip.Minutes(28), JourneyState.OnTrain(emptyList(), Leg(trip, plannedExit = trip.last)).chip(now))
        assertEquals(Chip.Question, JourneyState.WhichTrain(emptyList(), station, now, emptyList(), now).chip(now))
        assertEquals(Chip.Changing, JourneyState.Changing(emptyList(), station).chip(now))
    }

    @Test
    fun `race adds up the same line and drops what is ruled out`() {
        val other = trip.copy(departure = trip.departure.copy(id = "y", line = "S 11", product = "suburban"))
        val race = listOf(
            Followed(trip, 0.3, confidence = 0.3), Followed(trip.copy(departure = trip.departure.copy(id = "z", line = "RE 5 (99)")), 0.2, confidence = 0.2),
            Followed(other, 0.4, confidence = 0.4), Followed(other, 0.1, ruledOut = "missed", confidence = 0.1),
        ).race()
        assertEquals(listOf("RE 5" to 50, "S11" to 40), race.map { it.line to it.percent })
    }

    @Test
    fun `autopilot ride runs from boarding to the planned exit`() {
        val whole = Leg(trip).liveRide()
        assertEquals(listOf("S2", "S3", "S4"), whole.stops.map { it.name })
        val short = Leg(trip, plannedExit = trip.stops[2]).liveRide()
        assertEquals(listOf("S2", "S3"), short.stops.map { it.name })
        // Halber Weg vom zweiten zum dritten Halt: 10 Minuten hinter sich, 10 von 20 dazu.
        assertEquals(20, whole.unitsAt(ProgressView(2, 3, 0.5f, null, false), board = 1))
        assertEquals(0, whole.unitsAt(ProgressView(1, 2, 0f, null, false), board = 1))
    }

    @Test
    fun `check-in shows only its own part of the trip`() {
        fun s(id: Long, minute: Int, cancelled: Boolean = false) = (t0 + minute.minutes).toString().let {
            TrwlStopover(station = TrwlStation(id, "S$id"), arrivalPlanned = it, departurePlanned = it, cancelled = cancelled)
        }
        val all = listOf(s(1, 0), s(2, 5), s(3, 10), s(4, 15, cancelled = true), s(5, 20), s(6, 30))
        val status = TrwlStatus(7, checkin = TrwlTransport(lineName = "RE 5", origin = all[1], destination = all[4]), user = TrwlLightUser(1, "me"), createdAt = t0.toString())
        assertEquals(listOf("S2", "S3", "S5"), status.liveRide(all)!!.stops.map { it.name })
        // Ohne Halte oder mit fremden reichen Ein- und Ausstieg.
        assertEquals(listOf("S2", "S5"), status.liveRide()!!.stops.map { it.name })
        assertEquals(listOf("S2", "S5"), status.liveRide(listOf(s(8, 0), s(9, 5)))!!.stops.map { it.name })
    }
}
