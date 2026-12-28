package io.github.axon05.gleisbuch.app.autopilot

import io.github.axon05.gleisbuch.app.data.CheckinConflictException
import io.github.axon05.gleisbuch.app.data.TraewellingException
import io.github.axon05.gleisbuch.shared.TrwlDeparture
import io.github.axon05.gleisbuch.shared.TrwlLine
import io.github.axon05.gleisbuch.shared.TrwlStation
import java.net.UnknownHostException
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verspätete Züge gehören auf die Tafel, wenn sie fahren, nicht wenn sie fahren sollten. */
class LateTrainTest {
    private val now = Instant.parse("2026-12-26T11:35:00Z")

    private fun departure(line: String, planned: Int, real: Int?, cancelled: Boolean = false) = TrwlDeparture(
        tripId = line, `when` = real?.let { (now + it.minutes).toString() }, plannedWhen = (now + planned.minutes).toString(),
        line = TrwlLine(name = line), cancelled = cancelled, station = TrwlStation(id = 1, name = "Musterstadt"),
    )

    @Test fun lateTrainLeavingNowIsOnTheBoard() {
        val board = boardAround(listOf(departure("RE 1", planned = -25, real = 0), departure("X10", planned = -2, real = -2)), now)
        assertEquals(listOf("RE 1", "X10"), board.map { it.tripId })
    }

    @Test fun trainThatLeftLongAgoIsNot() {
        assertTrue(boardAround(listOf(departure("RE 1", planned = -25, real = -25)), now).isEmpty())
    }

    @Test fun trainThatWillLeaveMuchLaterIsNotYet() {
        assertTrue(boardAround(listOf(departure("RE 1", planned = 0, real = 40)), now).isEmpty())
    }

    @Test fun withoutRealTimeThePlanCounts() {
        assertEquals(1, boardAround(listOf(departure("RE 1", planned = 3, real = null, cancelled = true)), now).size)
        assertTrue(boardAround(listOf(departure("RE 1", planned = -25, real = null)), now).isEmpty())
    }

    @Test fun failedCheckInNamesItsReason() {
        fun status(code: Int) = CheckInProblem.of(TraewellingException(code, "test"))
        assertEquals(CheckInProblem.Overlap(emptyList()), CheckInProblem.of(CheckinConflictException(emptyList())))
        assertEquals(CheckInProblem.Offline, CheckInProblem.of(UnknownHostException()))
        assertEquals(CheckInProblem.Pause, status(429))
        assertEquals(CheckInProblem.SignedOut, status(401))
        assertEquals(CheckInProblem.Down(503), status(503))
        assertEquals(CheckInProblem.Refused(422), status(422))
        assertEquals(CheckInProblem.Unknown, CheckInProblem.of(IllegalStateException("not on the trip")))
    }
}
