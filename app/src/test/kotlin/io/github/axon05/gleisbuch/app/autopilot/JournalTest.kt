package io.github.axon05.gleisbuch.app.autopilot

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class JournalTest {
    @Test
    fun `every input survives a round trip through the journal`() {
        val t = Instant.parse("2026-12-22T10:00:00Z")
        val inputs = listOf(
            AutopilotInput.Position(Fix(LatLon(50.943, 6.9586), t, 8f, 12f)),
            AutopilotInput.PickTrain(t, "trip-1"),
            AutopilotInput.OtherTrain(t),
            AutopilotInput.ConfirmExit(t, 8000207),
            AutopilotInput.PickExit(t, 8000208),
            AutopilotInput.StillOnBoard(t),
            AutopilotInput.CheckedIn(t, "trip-1", 42),
            AutopilotInput.VehicleStop(t, Instant.parse("2026-12-22T09:59:30Z")),
            AutopilotInput.TrainSays(t, "ICE", "1074"),
            AutopilotInput.Finish(t),
        )
        val journal = Journal(Files.createTempDirectory("journal").toFile())
        journal.start(Journal.Header(t.toEpochMilliseconds(), emptySet(), null, null))
        inputs.forEach { journal.append(it) }
        assertEquals(inputs, journal.read())
    }

    @Test
    fun `answers from the start chat survive a restart, old journals still open`() {
        val dir = Files.createTempDirectory("journal").toFile()
        val setup = JourneySetup(2, listOf(1, 2), openEvent = "Party")
        Journal(dir).start(Journal.Header(0, setup = setup))
        assertEquals(setup, Journal(dir).header()?.setup)
        dir.resolve("journey.json").writeText("""{"started":5}""")
        assertEquals(JourneySetup(), Journal(dir).header()?.setup)
    }
}
