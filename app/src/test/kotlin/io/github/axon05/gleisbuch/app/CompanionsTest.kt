package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.data.companions
import io.github.axon05.gleisbuch.shared.TrwlStatus
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class CompanionsTest {
    private val json = Json { ignoreUnknownKeys = true }

    /** Ein Check-in von [from] bis [to] Uhr, wie Träwelling ihn schickt. */
    private fun ride(id: Long, user: Long, from: Int, to: Int): TrwlStatus {
        fun stop(hour: Int) = """{"id":$hour,"station":{"id":$hour,"name":"S$hour"},"name":"S$hour","arrivalPlanned":"2026-12-20T$hour:00:00+01:00","departurePlanned":"2026-12-20T$hour:00:00+01:00"}"""
        return json.decodeFromString("""{"id":$id,"createdAt":"2026-12-20T10:00:00+01:00","user":{"id":$user,"username":"u$user"},"checkin":{"tripUuid":"t","lineName":"RE 1","origin":${stop(from)},"destination":${stop(to)}}}""")
    }

    @Test
    fun `only people aboard at the same time count, newest meeting first`() {
        val new = ride(1, 1, 10, 12)
        val old = ride(2, 1, 14, 16)
        val met = companions(listOf(
            // u3 steigt aus, als ich einsteige; u1 bin ich selbst mit einem zweiten Check-in.
            new to listOf(ride(10, 2, 11, 13), ride(11, 3, 9 + 1, 10), ride(12, 1, 10, 12)),
            old to listOf(ride(13, 2, 14, 15), ride(14, 4, 15, 18)),
        ))
        assertEquals(listOf(2L to 2, 4L to 1), met.map { it.user.id to it.rides })
        assertEquals(1L, met.first().last.id)
    }
}
