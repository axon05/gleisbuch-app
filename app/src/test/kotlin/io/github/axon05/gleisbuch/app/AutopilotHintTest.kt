package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.ui.navigation.NearHint
import io.github.axon05.gleisbuch.app.ui.navigation.NearStop
import io.github.axon05.gleisbuch.app.ui.navigation.autopilotHint
import io.github.axon05.gleisbuch.app.ui.navigation.nearHint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class AutopilotHintTest {
    private val stops = listOf(NearStop("Markt", 384), NearStop("Hbf", 127), NearStop("Hbf", 140), NearStop("Weit weg", 900))

    @Test
    fun `names the nearest stop or counts them, never far ones`() {
        assertEquals(NearHint.Name(NearStop("Hbf", 120)), nearHint(1, stops))
        assertEquals(NearHint.Count(2), nearHint(3, stops))
        assertEquals(NearHint.Name(NearStop("Hbf", 120)), nearHint(3, stops.drop(1)))
        assertNull(nearHint(1, listOf(NearStop("Weit weg", 900))))
    }

    @Test
    fun `starts with its name and does not repeat itself`() {
        assertEquals(R.string.hint_name, autopilotHint(0, 7))
        for (hour in listOf(7, 12, 17, 23)) for (turn in 0..20) assertNotEquals(autopilotHint(turn, hour), autopilotHint(turn + 1, hour))
    }
}
