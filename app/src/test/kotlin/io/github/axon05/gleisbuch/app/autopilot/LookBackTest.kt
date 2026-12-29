package io.github.axon05.gleisbuch.app.autopilot

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** Der Blick zurück rechnet nur: ein Weg, ein paar Fahrten, und welche davon ihn erklärt. */
class LookBackTest {
    private val w = TestWorld()

    private fun trip(id: String, vararg calls: TestWorld.Call): CandidateTrip = with(w) {
        val run = run(id, id, *calls)
        CandidateTrip(BoardDeparture(id, id, at(calls[0].dep!!)), run.calls.map { it.stop() }, 0)
    }

    private fun timed(track: TrackSynth): List<Fix> = track.build().zipWithNext { a, b ->
        b.copy(speedMs = (Geo.distanceM(a.at, b.at) * 1000 / (b.time - a.time).inWholeMilliseconds).toFloat())
    }

    private val early = with(w) { trip("early", TestWorld.Call(ehrenfeld, null, 8), TestWorld.Call(hbf, 12, 13), TestWorld.Call(deutz, 15, 16), TestWorld.Call(muelheim, 20, null)) }
    private val late = with(w) { trip("late", TestWorld.Call(ehrenfeld, null, 14), TestWorld.Call(hbf, 18, 19), TestWorld.Call(deutz, 21, 22), TestWorld.Call(muelheim, 26, null)) }

    private fun ride() = with(w) { TrackSynth(ehrenfeld.at, at(4)).stay(4.minutes).moveTo(hbf.at, 4.minutes).stay(1.minutes).moveTo(deutz.at, 2.minutes) }

    @Test fun `the ride that fits the whole way wins`() {
        val found = LookBack.explain(listOf(early, late), timed(ride().stay(1.minutes).moveTo(w.muelheim.at, 3.minutes)), w.at(4), w.at(19))
        assertEquals("early", found.first().trip.departure.id)
        assertNull(found.first().exit, "still riding")
        assertTrue(found.filter { it.trip.departure.id == "early" }.sumOf { it.p } > 0.9)
    }

    @Test fun `staying behind means the ride ended here`() {
        val found = LookBack.explain(listOf(early, late), timed(ride().stay(8.minutes)), w.at(4), w.at(23))
        assertEquals("early", found.first().trip.departure.id)
        assertEquals(w.deutz.id, found.first().exit?.stationId)
    }

    @Test fun `standing at the station explains nothing`() {
        assertTrue(LookBack.explain(listOf(early, late), timed(TrackSynth(w.ehrenfeld.at, w.at(4)).stay(15.minutes)), w.at(4), w.at(19)).isEmpty())
    }

    @Test fun `the opposite direction is no explanation`() {
        val back = with(w) { trip("back", TestWorld.Call(muelheim, null, 8), TestWorld.Call(deutz, 12, 13), TestWorld.Call(hbf, 15, 16), TestWorld.Call(ehrenfeld, 20, null)) }
        val found = LookBack.explain(listOf(back), timed(ride().stay(1.minutes).moveTo(w.muelheim.at, 3.minutes)), w.at(4), w.at(19))
        assertTrue(found.none { it.p > 0.5 && it.fit < 0.4 }, "$found")
    }
}
