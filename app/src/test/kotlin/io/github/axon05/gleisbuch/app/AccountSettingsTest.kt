package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.shared.TrwlTag
import io.github.axon05.gleisbuch.app.data.editable
import io.github.axon05.gleisbuch.app.data.*
import io.github.axon05.gleisbuch.app.ui.checkin.CheckinDraft
import io.github.axon05.gleisbuch.app.ui.checkin.checkinRequest
import io.github.axon05.gleisbuch.app.ui.posts.rideFraction
import io.github.axon05.gleisbuch.app.ui.posts.stopPosition
import io.github.axon05.gleisbuch.shared.*
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Instant

/** Einstellungen, Standard-Angaben, Sichtbarkeit und der Fortschritt laufender Fahrten. */
class AccountSettingsTest {
    private val start = TrwlSettings(username = "a", displayName = "A", defaultStatusVisibility = 2, privacyHideDays = 30)

    @Test
    fun `null geht ausdruecklich mit`() {
        assertEquals("""{"privacyHideDays":null}""", settingsPatch("privacyHideDays", null).toString())
        assertNull(start.with(settingsPatch("privacyHideDays", null)).privacyHideDays)
    }

    @Test
    fun `Schalter springt sofort um und bei Ablehnung zurueck`() = runBlocking {
        val editor = SettingsEditor({ start }, { delay(50); throw TraewellingException(403, "no") })
        editor.refresh()
        val error = async { editor.errors.first() }
        yield()
        val change = async { editor.change(settingsPatch("privateProfile", true)) }
        yield()
        assertTrue(editor.state.value.shown!!.privateProfile)
        assertFalse(change.await())
        assertFalse(editor.state.value.shown!!.privateProfile)
        assertEquals(SettingsError.SignInAgain, error.await())
    }

    @Test
    fun `schnelle Aenderungen kommen der Reihe nach an`() = runBlocking {
        var server = start
        val sent = mutableListOf<JsonObject>()
        val editor = SettingsEditor({ server }, { p -> sent += p; delay(if (sent.size == 1) 40 else 1); server = server.with(p); server })
        editor.refresh()
        listOf(0, 3, 1).map { async { editor.change(settingsPatch("defaultStatusVisibility", it)) } }.forEach { assertTrue(it.await()) }
        assertEquals(1, editor.state.value.shown!!.defaultStatusVisibility)
        assertEquals(3, sent.size)
        assertTrue(editor.state.value.pending.isEmpty())
    }

    @Test
    fun `still ignorierte Aenderung wird gemeldet`() = runBlocking {
        val editor = SettingsEditor({ start }, { start })
        editor.refresh()
        val error = async { editor.errors.first() }
        yield()
        assertFalse(editor.change(settingsPatch("privateProfile", true)))
        assertEquals(SettingsError.NotApplied, error.await())
        // Ein zurechtgeschnittener Text ist dagegen in Ordnung.
        assertTrue(editor.change(settingsPatch("bio", "<b>hi</b>")))
    }

    @Test
    fun `Sichtbarkeit ist im Zweifel privat`() {
        assertEquals(2, chooseVisibility(2, 0))
        assertEquals(1, chooseVisibility(null, 1))
        assertEquals(TrwlVisibility.PRIVATE, chooseVisibility(null, null))
        assertTrue(mayToot(0) && mayToot(1))
        assertFalse(mayToot(2) || mayToot(3) || mayToot(5))
    }

    @Test
    fun `Check-in ohne bekannte Sichtbarkeit geht privat und ohne Mastodon raus`() {
        val trip = TrwlTrip(id = 1, tripId = "t", category = "bus", lineName = "1", origin = null, destination = null)
        val stop = TrwlStopover(id = 1, station = TrwlStation(1, "X"), departurePlanned = "2026-12-25T10:00:00Z", arrivalPlanned = "2026-12-25T10:00:00Z")
        val request = checkinRequest(trip, stop, stop, CheckinDraft(toot = true), force = false)
        assertEquals(TrwlVisibility.PRIVATE, request.visibility)
        assertFalse(request.toot)
        assertTrue(checkinRequest(trip, stop, stop, CheckinDraft(toot = true, visibility = 0), force = false).toot)
    }

    @Test
    fun `Ticket haengt am Verkehrsmittel`() {
        val rules = listOf(
            DefaultTag(TagKeys.TICKET, "BahnCard 50"),
            DefaultTag(TagKeys.TICKET, "Deutschlandticket", setOf(Transport.REGIONAL, Transport.BUS)),
            DefaultTag(TagKeys.TRAVEL_CLASS, "2", on = false),
        )
        assertEquals(mapOf(TagKeys.TICKET to "Deutschlandticket"), tagsFor(rules, "regionalExp"))
        assertEquals(mapOf(TagKeys.TICKET to "BahnCard 50"), tagsFor(rules, "nationalExpress"))
        assertEquals(mapOf(TagKeys.TICKET to "BahnCard 50"), tagsFor(rules, "zeppelin"))
        assertEquals(emptyMap<String, String>(), tagsFor(rules.drop(1), "nationalExpress"))
    }

    @Test
    fun `nur geaenderte Tags werden geschickt`() {
        val changes = tagChanges(mapOf("a" to "1", "b" to "2", "c" to "3"), mapOf("a" to "1", "b" to " 5 ", "c" to " ", "d" to "4"))
        assertEquals(listOf(TagChange.Remove("c"), TagChange.Update("b", "5"), TagChange.Add("d", "4")), changes)
        assertFalse(TagKeys.valid("a/b"))
        assertFalse(TagKeys.valid(GleisbuchTags.AUTOPILOT))
    }

    @Test
    fun `der Autopilot-Tag laesst sich entfernen, das Event nicht als Tag`() {
        val tags = listOf(TrwlTag(GleisbuchTags.AUTOPILOT, "Gleisbuch Autopilot"), TrwlTag(GleisbuchTags.EVENT, "Fest"), TrwlTag(TagKeys.SEAT, "42"))
        val form = tags.editable()
        assertEquals(setOf(GleisbuchTags.AUTOPILOT, TagKeys.SEAT), form.keys)
        assertEquals(emptyList<TagChange>(), tagChanges(form, form))
        assertEquals(listOf(TagChange.Remove(GleisbuchTags.AUTOPILOT)), tagChanges(form, form - GleisbuchTags.AUTOPILOT))
    }

    @Test
    fun `Fahrzeug steht am Halt und faehrt dazwischen`() {
        fun t(m: Int) = "2026-12-25T10:%02d:00Z".format(m)
        fun at(m: Int, s: Int = 0) = Instant.parse("2026-12-25T10:%02d:%02dZ".format(m, s))
        val stops = listOf(
            TrwlStopover(id = 1, station = TrwlStation(1, "A"), departurePlanned = t(0)),
            // Zwei Minuten Aufenthalt, und zwei Minuten später als geplant.
            TrwlStopover(id = 2, station = TrwlStation(2, "B"), arrivalPlanned = t(8), arrivalReal = t(10), departurePlanned = t(10), departureReal = t(12)),
            TrwlStopover(id = 3, station = TrwlStation(3, "C"), arrivalPlanned = t(22)),
        )
        assertNull(stopPosition(stops, Instant.parse("2026-12-25T09:59:00Z")))
        assertEquals(0.5f, stopPosition(stops, at(5))!!, 0.01f)
        assertEquals(1f, stopPosition(stops, at(11))!!, 0.01f)
        assertEquals(1.5f, stopPosition(stops, at(17))!!, 0.01f)
        assertNull(stopPosition(stops, at(22)))
        assertEquals(0.25f, rideFraction(at(0), at(20), at(5))!!, 0.01f)
        assertNull(rideFraction(at(0), at(0), at(0)))
    }
}
