package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.ui.checkin.eventLink
import io.github.axon05.gleisbuch.app.ui.checkin.eventSuggestion
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EventSuggestTest {
    private val berlin = ZoneId.of("Europe/Berlin")

    @Test
    fun `a link may be missing or short but must be one`() {
        assertEquals(null, eventLink("  ").getOrThrow())
        assertEquals("https://messe.example/2027", eventLink("messe.example/2027").getOrThrow())
        assertEquals("http://messe.example", eventLink("http://messe.example").getOrThrow())
        listOf("messe", "ftp://messe.example", "zwei worte.example", "https://", "https://a.example/" + "x".repeat(255)).forEach { assertTrue(it, eventLink(it).isFailure) }
    }

    @Test
    fun `sends whole days with the offset of that day`() {
        val s = eventSuggestion(" Bahnhofsfest ", LocalDate.of(2027, 3, 27), LocalDate.of(2027, 3, 28), null, 7, berlin)
        assertEquals("Bahnhofsfest", s.name)
        assertEquals("2027-03-27T00:00:00+01:00", s.begin)
        // In dieser Nacht beginnt die Sommerzeit.
        assertEquals("2027-03-28T23:59:00+02:00", s.end)
    }

    @Test
    fun `leaves out what nobody entered`() {
        val day = LocalDate.of(2027, 5, 1)
        val json = Json { explicitNulls = false }.encodeToString(eventSuggestion("Fest", day, day, null, null, berlin))
        assertEquals("""{"name":"Fest","begin":"2027-05-01T00:00:00+02:00","end":"2027-05-01T23:59:00+02:00"}""", json)
    }
}
