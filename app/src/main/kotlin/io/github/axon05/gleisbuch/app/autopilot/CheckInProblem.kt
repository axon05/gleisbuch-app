package io.github.axon05.gleisbuch.app.autopilot

import io.github.axon05.gleisbuch.app.data.CheckinConflictException
import io.github.axon05.gleisbuch.app.data.TraewellingException
import java.io.IOException

/** Warum der Check-in des Autopiloten nicht angekommen ist. Ein Satz für alles hilft niemandem beim Suchen. */
sealed interface CheckInProblem {
    /** Überschneidet sich mit eigenen Check-ins; [lines] nennt deren Linien. */
    data class Overlap(val lines: List<String>) : CheckInProblem
    data object Offline : CheckInProblem
    /** Zu viele Anfragen, Träwelling will eine Pause. */
    data object Pause : CheckInProblem
    data object SignedOut : CheckInProblem
    /** Störung auf Träwellings Seite. */
    data class Down(val status: Int) : CheckInProblem
    data class Refused(val status: Int) : CheckInProblem
    /** Träwelling kennt die Fahrt oder einen ihrer Halte nicht. */
    data object Unknown : CheckInProblem

    companion object {
        fun of(e: Throwable): CheckInProblem = when (e) {
            is CheckinConflictException -> Overlap(e.conflicts.map { it.checkin.lineName }.filter { it.isNotBlank() }.distinct())
            is TraewellingException -> when (e.status) {
                401 -> SignedOut
                429 -> Pause
                in 500..599 -> Down(e.status)
                else -> Refused(e.status)
            }
            is IOException -> Offline
            else -> Unknown
        }
    }
}
