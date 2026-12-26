package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.ui.checkin.CHECKIN_BODY_MAX
import io.github.axon05.gleisbuch.app.ui.checkin.CheckinDraft
import io.github.axon05.gleisbuch.app.ui.checkin.boardingIndex
import io.github.axon05.gleisbuch.app.ui.checkin.checkinRequest
import io.github.axon05.gleisbuch.app.ui.checkin.delayMinutes
import io.github.axon05.gleisbuch.app.ui.checkin.exits
import io.github.axon05.gleisbuch.shared.TrwlCheckinRequest
import io.github.axon05.gleisbuch.app.data.EditDraft
import io.github.axon05.gleisbuch.app.data.EventChoice
import io.github.axon05.gleisbuch.app.data.editRequest
import io.github.axon05.gleisbuch.app.data.eventChoice
import io.github.axon05.gleisbuch.app.ui.checkin.eventsNearFirst
import io.github.axon05.gleisbuch.shared.TrwlEvent
import io.github.axon05.gleisbuch.shared.TrwlTagRequest
import io.github.axon05.gleisbuch.shared.TrwlConflicts
import io.github.axon05.gleisbuch.shared.TrwlData
import io.github.axon05.gleisbuch.shared.TrwlDepartures
import io.github.axon05.gleisbuch.shared.TrwlStation
import io.github.axon05.gleisbuch.shared.TrwlStopover
import io.github.axon05.gleisbuch.shared.TrwlTrip
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Einchecken: aufgezeichnete Träwelling-Antworten lesen, Einstieg finden, Anfrage bauen. */
class CheckinLogicTest {
    // Gleiche Einstellungen wie TraewellingApi.
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private fun resource(name: String) = requireNotNull(javaClass.getResource("/trwl/$name")) { name }.readText()

    private val departures = json.decodeFromString<TrwlDepartures>(resource("departures.json"))
    private val trip = json.decodeFromString<TrwlData<TrwlTrip>>(resource("trip.json")).data

    @Test
    fun `recorded departures and trip decode`() {
        assertEquals(6, departures.data.size)
        val first = departures.data.first()
        assertEquals("S11", first.line.name)
        assertEquals(4L, first.station.id)
        assertEquals("032194", first.line.journeyNumber)
        assertTrue(departures.meta?.times?.next != null)
        assertEquals("S11", trip.lineName)
        assertEquals(36, trip.stopovers.size)
    }

    @Test
    fun `boarding stop is found by station and planned time`() {
        val dep = departures.data.first()
        val index = boardingIndex(trip.stopovers, dep.station.id, dep.plannedWhen)
        assertEquals("Köln Hbf", trip.stopovers[index].station.name)
        val canExit = exits(trip.stopovers, index)
        assertEquals(trip.stopovers.size - index - 1 - trip.stopovers.drop(index + 1).count { it.cancelled }, canExit.size)
        assertFalse(canExit.any { it.station.id == dep.station.id && it.departurePlanned == trip.stopovers[index].departurePlanned })
    }

    @Test
    fun `ring line picks the right visit of the same station`() {
        fun stop(id: Long, time: String) = TrwlStopover(
            station = TrwlStation(id, "Halt $id"),
            arrivalPlanned = "2026-12-22T$time:00+00:00",
            departurePlanned = "2026-12-22T$time:00+00:00",
        )
        val ring = listOf(stop(1, "10:00"), stop(2, "10:10"), stop(3, "10:20"), stop(1, "10:30"), stop(2, "10:40"))
        assertEquals(3, boardingIndex(ring, 1, "2026-12-22T10:30:00Z"))
        assertEquals(0, boardingIndex(ring, 1, null))
        assertEquals(-1, boardingIndex(ring, 99, null))
        assertEquals(listOf(4), exits(ring, 3).map { ring.indexOf(it) })
        assertTrue(exits(ring, -1).isEmpty())
    }

    @Test
    fun `delay in minutes`() {
        assertEquals(3, delayMinutes("2026-12-22T10:00:00+00:00", "2026-12-22T10:03:00+00:00"))
        assertEquals(-1, delayMinutes("2026-12-22T10:00:00Z", "2026-12-22T09:59:00Z"))
        assertNull(delayMinutes("2026-12-22T10:00:00Z", null))
    }

    @Test
    fun `check-in request uses planned times and trims the text`() {
        val index = boardingIndex(trip.stopovers, 4, "2026-12-22T13:47:00Z")
        val boarding = trip.stopovers[index]
        val exit = exits(trip.stopovers, index).first()
        val request = checkinRequest(trip, boarding, exit, CheckinDraft(body = "  " + "x".repeat(300), visibility = 2, business = 2), force = false)
        assertEquals(trip.tripId, request.tripId)
        assertEquals(4L, request.start)
        assertEquals(exit.station.id, request.destination)
        assertEquals(boarding.departurePlanned, request.departure)
        assertEquals(exit.arrivalPlanned, request.arrival)
        assertEquals(CHECKIN_BODY_MAX, request.body?.length)
        assertEquals(2, request.visibility)
        assertEquals(2, request.business)
        // Leerer Text geht gar nicht erst mit, force nur auf Wunsch.
        val plain = checkinRequest(trip, boarding, exit, CheckinDraft(body = "   "), force = true)
        assertNull(plain.body)
        val sent = json.encodeToJsonElement(TrwlCheckinRequest.serializer(), plain).jsonObject
        assertFalse("body" in sent)
        assertEquals("true", sent["force"].toString())
    }

    @Test
    fun `conflict answer decodes`() {
        val body = """{"data":{"conflicts":[{"id":7,"checkin":{"lineName":"RE 1","origin":{"station":{"id":1,"name":"A"}},
            "destination":{"station":{"id":2,"name":"B"}}},"user":{"id":1,"username":"someone"},"createdAt":"2026-12-22T10:00:00Z"}]}}"""
        val conflicts = json.decodeFromString<TrwlData<TrwlConflicts>>(body).data.conflicts
        assertEquals(7L, conflicts.single().id)
        assertEquals("RE 1", conflicts.single().checkin.lineName)
    }

    private fun status() = io.github.axon05.gleisbuch.shared.TrwlStatus(
        id = 42, body = "Hallo", visibility = 2, business = 1, createdAt = "2026-12-22T12:00:00Z",
        user = io.github.axon05.gleisbuch.shared.TrwlLightUser(1, "test"),
        checkin = io.github.axon05.gleisbuch.shared.TrwlTransport(origin = trip.stopovers.first(), destination = trip.stopovers.last()),
    )

    @Test
    fun `edit sends zeros and leaves out unchanged destination and event`() {
        val s = status()
        val body = editRequest(s, EditDraft("", 0, 0, null, trip.stopovers.last()))
        assertEquals("""{"body":"","business":0,"visibility":0}""", json.encodeToString(body))
    }

    @Test
    fun `edit removes an event with an explicit null and moves the destination`() {
        val s = status().copy(event = TrwlEvent(7, "u-7", "InnoTrans"))
        val stop = trip.stopovers[trip.stopovers.size - 2]
        val body = json.encodeToString(editRequest(s, EditDraft("Hallo", 2, 1, EventChoice.Open("Klassentreffen"), stop)))
        assertTrue("\"eventId\":null" in body, body)
        assertTrue("\"destinationId\":${stop.station.id}" in body, body)
        assertFalse("eventId" in json.encodeToString(editRequest(s, EditDraft("x", 2, 1, s.eventChoice()))))
    }

    @Test
    fun `tag and destination update always carry the zero values`() {
        assertEquals("""{"key":"k","value":"v","visibility":0}""", json.encodeToString(TrwlTagRequest("k", "v", 0)))
        val update = json.encodeToString(io.github.axon05.gleisbuch.app.data.destinationUpdate(status().copy(business = 0, visibility = 0), 5, "2026-12-22T12:00:00Z"))
        assertTrue("\"business\":0" in update && "\"visibility\":0" in update, update)
    }

    @Test
    fun `friends and a Träwelling event go into the request, an own event does not`() {
        val a = trip.stopovers.first(); val b = trip.stopovers.last()
        val with = checkinRequest(trip, a, b, CheckinDraft(friends = (1L..12L).toSet(), event = EventChoice.Traewelling(TrwlEvent(7, "u-7", "InnoTrans"))), false)
        assertEquals(10, with.with?.size)
        assertEquals("u-7", with.eventId)
        val alone = json.encodeToString(checkinRequest(trip, a, b, CheckinDraft(event = EventChoice.Open("Party")), false))
        assertFalse("with" in alone || "eventId" in alone, alone)
    }

    @Test
    fun `events near the destination come first`() {
        fun e(id: Long, lat: Double?, lon: Double?) = TrwlEvent(id, name = "E$id", station = lat?.let { TrwlStation(id, "S", it, lon) })
        val sorted = eventsNearFirst(listOf(e(1, null, null), e(2, 52.5, 13.4), e(3, 50.9, 7.0), e(4, 50.941, 6.958)), TrwlStation(9, "Köln Hbf", 50.943, 6.959))
        assertEquals(listOf(4L, 3L, 1L, 2L), sorted.map { it.id })
    }
}
