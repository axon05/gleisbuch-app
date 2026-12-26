package io.github.axon05.gleisbuch.app.autopilot

import androidx.compose.ui.geometry.Offset
import io.github.axon05.gleisbuch.app.ui.autopilot.Scene
import io.github.axon05.gleisbuch.app.ui.autopilot.StageCues
import io.github.axon05.gleisbuch.app.ui.autopilot.Tilt
import io.github.axon05.gleisbuch.app.ui.autopilot.journeyParts
import io.github.axon05.gleisbuch.app.ui.autopilot.journeyScale
import io.github.axon05.gleisbuch.app.ui.autopilot.sceneOf
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Nachkorrektur des Ausstiegs: nur, wenn es knapp war, und dann genau einmal. */
class ExitReviewTest {
    private val t0 = Instant.parse("2026-12-26T10:00:00Z")
    private fun north(m: Double) = LatLon(50.90 + m / 111_195, 6.90)
    private fun stop(i: Int, m: Double) = TripStop(100L + i, "Halt ${'A' + i}", north(m), t0 + (60 * i).seconds, null, t0 + (60 * i).seconds, null, null)

    /** A, B, C, D, E; C und D liegen nur 120 m auseinander, die übrigen 600 m. */
    private val stops = listOf(0.0, 600.0, 1_200.0, 1_320.0, 1_920.0).mapIndexed(::stop)
    private val trip = CandidateTrip(BoardDeparture("bus", "NE 9", t0, product = "bus"), stops, 0)
    private fun fix(m: Double, s: Int) = Fix(north(m), t0 + s.seconds, 8f, 1f)
    private fun names(l: List<TripStop>) = l.map { it.name.last() }.joinToString("")

    @Test
    fun `a clear exit is not questioned`() =
        assertEquals("", names(ExitReview.options(trip, stops[1], fix(560.0, 50), fix(600.0, 55), guessed = false)))

    @Test
    fun `two stops close together are both offered in riding order`() =
        assertEquals("CD", names(ExitReview.options(trip, stops[3], fix(1_200.0, 170), fix(1_280.0, 175), guessed = false)))

    @Test
    fun `a gap in the positions makes the neighbours possible`() =
        assertEquals("BCD", names(ExitReview.options(trip, stops[2], fix(500.0, 50), fix(1_200.0, 130), guessed = false)))

    @Test
    fun `a guess offers the neighbours but never the boarding stop`() =
        assertEquals("BC", names(ExitReview.options(trip, stops[1], null, null, guessed = true)))

    @Test
    fun `ending the journey on board offers the stops around and the terminus`() =
        assertEquals("BCDE", names(ExitReview.unknown(trip, next = 2)))

    private fun legs(status: Long? = 7) = listOf(Leg(trip, status, exit = stops[3], review = listOf(stops[2], stops[3])))

    @Test
    fun `correcting sets the new destination and asks no more`() {
        val (after, effects) = assertNotNull(correctExit(legs(), "bus", stops[2].stationId))
        assertEquals(listOf<AutopilotEffect>(AutopilotEffect.SetDestination(7, stops[2])), effects)
        assertEquals(stops[2], after.single().exit)
        assertNull(correctExit(after, "bus", stops[3].stationId))
    }

    @Test
    fun `confirming changes nothing at Traewelling`() {
        val (after, effects) = assertNotNull(correctExit(legs(), "bus", stops[3].stationId))
        assertTrue(effects.isEmpty())
        assertTrue(after.single().review.isEmpty())
    }

    @Test
    fun `other rides and unknown stops are refused`() {
        assertNull(correctExit(legs(), "tram", stops[2].stationId))
        assertNull(correctExit(legs(), "bus", stops[0].stationId))
    }

    @Test
    fun `before the check-in is answered the correction waits for it`() {
        val (after, effects) = assertNotNull(correctExit(legs(status = null), "bus", stops[2].stationId))
        assertTrue(effects.isEmpty())
        assertEquals(stops[2], after.single().exit)
    }

    @Test
    fun `the journal remembers a correction`() {
        val dir = File(System.getProperty("java.io.tmpdir"), "review-${System.nanoTime()}")
        val journal = Journal(dir)
        journal.start(Journal.Header(t0.toEpochMilliseconds()))
        val input = AutopilotInput.CorrectExit(t0, "bus", 102)
        journal.append(input)
        assertEquals(listOf<AutopilotInput>(input), journal.read())
        journal.delete()
    }

    @Test
    fun `without a ride there is nothing to correct`() = runBlocking {
        val pilot = Autopilot(TestWorld().timetable, t0)
        assertTrue(pilot.handle(AutopilotInput.CorrectExit(t0, "bus", 102)).isEmpty())
    }

    // ------------------------------------------------------------------ Bühne

    @Test
    fun `the tilted stage projects back and forth and shrinks what is far away`() {
        val tilt = Tilt(Offset(500f, 2_000f), 38f, 1_300f, 1.2f)
        for (p in listOf(Offset(500f, 2_000f), Offset(100f, 1_500f), Offset(900f, 300f))) {
            val back = tilt.unproject(tilt.project(p))
            assertEquals(p.x, back.x, 0.5f)
            assertEquals(p.y, back.y, 0.5f)
        }
        fun width(y: Float) = tilt.project(Offset(600f, y)).x - tilt.project(Offset(400f, y)).x
        assertTrue(width(500f) < width(1_500f))
    }

    @Test
    fun `big moments play once and not when the page opens during a ride`() {
        var now = 0L
        val riding = JourneyState.OnTrain(emptyList(), Leg(trip, 7))
        StageCues { now }.also { it.see(riding); assertTrue(it.sinceFound > 60_000) }
        val cues = StageCues { now }
        cues.see(JourneyState.Waiting(emptyList(), null))
        cues.see(riding)
        assertEquals(0, cues.sinceFound)
        assertNull(cues.corrected)
        now = 5_000
        cues.see(riding.copy(confidence = 0.99))
        assertEquals(5_000, cues.sinceFound)
        // Derselbe Abschnitt, andere Fahrt: eine Korrektur.
        cues.see(JourneyState.OnTrain(emptyList(), Leg(trip.copy(departure = trip.departure.copy(id = "x", line = "12")), 8)))
        assertEquals("NE 9", cues.corrected)
        // Nach dem Umstieg ist eine andere Fahrt keine Korrektur.
        val done = listOf(Leg(trip, 7, exit = stops[2]))
        cues.see(JourneyState.Changing(done, StationArea(102, "Halt C", north(1_200.0))))
        assertEquals(0, cues.sinceLeft)
        cues.see(JourneyState.OnTrain(done, Leg(trip.copy(departure = trip.departure.copy(id = "y")), 9)))
        assertNull(cues.corrected)
    }

    @Test
    fun `every state has its scene and big moments go first`() {
        val long = 60_000L
        val area = StationArea(102, "Halt C", north(1_200.0))
        val riding = JourneyState.OnTrain(emptyList(), Leg(trip, 7))
        assertEquals(Scene.Search, sceneOf(JourneyState.Waiting(emptyList(), null), long, long))
        assertEquals(Scene.Found, sceneOf(riding, 100, long))
        assertEquals(Scene.Riding, sceneOf(riding, long, long))
        assertEquals(Scene.Left, sceneOf(JourneyState.Changing(legs(), area), long, 100))
        // Die Nachfrage kommt nach dem Satz zum Ausstieg und verschwindet mit der Antwort.
        assertEquals(Scene.Review, sceneOf(JourneyState.Changing(legs(), area), long, long))
        assertEquals(Scene.Search, sceneOf(JourneyState.Changing(legs().map { it.copy(review = emptyList()) }, area), long, long))
    }

    @Test
    fun `the journey map starts at the viewer and leads away to the goal`() {
        // Eine Fahrt nach Süden: Auf der Karte führt auch sie nach oben.
        val south = stops.mapIndexed { i, it -> it.copy(at = LatLon(50.90 - i * 0.01, 6.90 + (i % 2) * 0.002)) }
        val parts = journeyParts(listOf(Leg(trip.copy(stops = south), 7, exit = south[3]))) { androidx.compose.ui.graphics.Color.Red }
        val points = parts.single().points
        assertEquals(4, points.size)
        assertEquals(0f, points.first().getDistance(), 0.1f)
        assertEquals(0f, points.last().x, 1f)
        assertTrue(points.last().y < -3_000)
        val scale = journeyScale(parts, up = 300f, side = 200f)
        assertTrue(points.all { -it.y * scale <= 301f && kotlin.math.abs(it.x * scale) <= 201f })
        assertTrue(journeyParts(emptyList()) { androidx.compose.ui.graphics.Color.Red }.isEmpty())
    }

    @Test
    fun `a round trip still points upwards and walks between rides are shown`() {
        val back = CandidateTrip(BoardDeparture("back", "NE 9", t0, product = "bus"), listOf(stops[4], stops[0]), 0)
        val parts = journeyParts(listOf(Leg(trip, 7, exit = stops[3]), Leg(back, 8, exit = stops[0]))) { androidx.compose.ui.graphics.Color.Red }
        assertEquals(listOf(false, true, false), parts.map { it.color == null })
        assertTrue(parts.flatMap { it.points }.minOf { it.y } < -1_500)
    }
}
