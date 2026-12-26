package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.autopilot.AutopilotHistory.Entry
import io.github.axon05.gleisbuch.app.autopilot.AutopilotHistory.Kind
import io.github.axon05.gleisbuch.app.ui.autopilot.logbook
import io.github.axon05.gleisbuch.app.ui.social.noteGroups
import io.github.axon05.gleisbuch.shared.TrwlNotification
import kotlinx.serialization.json.Json
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NotesTest {
    private fun note(id: Int, type: String, who: String?, time: String, ride: Int? = null, read: Boolean = false) = TrwlNotification(
        id = "$id", type = type, createdAt = time, readAt = if (read) time else null,
        data = Json.parseToJsonElement("{" + listOfNotNull(who?.let { "\"user\":{\"username\":\"$it\",\"name\":\"$it\"}" }, ride?.let { "\"status\":{\"id\":$it}" }).joinToString(",") + "}"),
    )

    @Test
    fun `alles zu einer Fahrt sammelt sich auf ihrer Strecke`() {
        val groups = noteGroups(listOf(
            note(1, "StatusLiked", "mira", "2026-12-26T10:00:00Z", 7), note(2, "UserFollowed", "noa", "2026-12-26T09:30:00Z", 7),
            note(3, "UserJoinedConnection", "mira", "2026-12-26T09:00:00Z", 7, read = true), note(4, "StatusLiked", "tarek", "2026-12-26T08:00:00Z", 7),
            note(5, "StatusLiked", "jonte", "2026-12-25T08:00:00Z", 7, read = true),
        ), ZoneOffset.UTC)
        assertEquals(listOf(7L, null, 7L), groups.map { it.status })
        // Wer zweimal vorkommt, steht einmal da, mit dem wichtigeren Anlass, und zählt als neu.
        assertEquals(listOf("mira" to "UserJoinedConnection", "tarek" to "StatusLiked"), groups[0].guests.map { it.handle to it.type })
        assertTrue(groups[0].guests.first().fresh)
        assertEquals("UserJoinedConnection", groups[0].type)
        // Wer nur mochte, wird nicht als Mitfahrer genannt.
        assertEquals(listOf("UserJoinedConnection" to listOf("mira"), "StatusLiked" to listOf("tarek")), groups[0].reasons.map { (t, who) -> t to who.map { it.handle } })
        assertFalse(groups[2].fresh)
        assertEquals(groups.size, groups.map { it.key }.toSet().size)
    }

    @Test
    fun `Unbekanntes und Meldungen ohne Person stehen fuer sich`() {
        val groups = noteGroups(listOf(note(1, "Neuartig", "mira", "2026-12-26T10:00:00Z"), note(2, "EventSuggestionProcessed", null, "2026-12-26T09:00:00Z")), ZoneOffset.UTC)
        assertEquals(2, groups.size)
        assertTrue(groups.all { it.guests.isEmpty() && it.fresh })
    }

    private val min = 60_000L

    @Test
    fun `eine berichtigte Fahrt bleibt eine Fahrt`() {
        val rides = logbook(listOf(
            Entry(0, Kind.CheckIn, "S6", "Köln Hbf", 5, 84), Entry(3 * min, Kind.Corrected, "S11", other = "S6"), Entry(3 * min + 200, Kind.Deleted), Entry(3 * min + 400, Kind.CheckIn, "S11", "Köln Hbf", 6, 97),
            Entry(30 * min, Kind.Exit, station = "Köln-Mülheim", other = "got off"), Entry(30 * min + 90, Kind.Destination, station = "Köln-Mülheim", points = 4),
            Entry(50 * min, Kind.CheckIn, "RE 5", "Koblenz Hbf", 9, 99),
        ))
        assertEquals(listOf("RE 5", "S11"), rides.map { it.line })
        val old = rides.last()
        assertEquals(listOf("S6"), old.wrong)
        assertFalse(old.right)
        assertEquals("Köln-Mülheim", old.exit)
        assertEquals(4, old.points)
        assertTrue(rides.first().right)
        assertEquals(null, rides.first().end)
    }

    @Test
    fun `ein Ausstieg ohne Fahrt macht keine Fahrt`() = assertEquals(emptyList(), logbook(listOf(Entry(0, Kind.Exit, station = "Bonn Hbf"))))
}
