package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.data.Timeline
import io.github.axon05.gleisbuch.shared.TrwlLightUser
import io.github.axon05.gleisbuch.shared.TrwlLinks
import io.github.axon05.gleisbuch.shared.TrwlPage
import io.github.axon05.gleisbuch.shared.TrwlStation
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.TrwlStopover
import io.github.axon05.gleisbuch.shared.TrwlTransport
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class TimelineTest {
    private val start = Instant.parse("2026-12-22T12:00:00Z")

    private fun ride(n: Int) = TrwlStatus(
        id = n.toLong(), user = TrwlLightUser(1, "u", "U"), createdAt = "2026-12-22T00:00:00Z",
        checkin = TrwlTransport(
            origin = TrwlStopover(station = TrwlStation(1, "A"), departurePlanned = (start - kotlin.time.Duration.parse("${n}m")).toString()),
            destination = TrwlStopover(station = TrwlStation(2, "B")),
        ),
    )

    @Test
    fun `pages through all rides`() = runBlocking {
        val timeline = Timeline(
            rides = { page ->
                TrwlPage((1..15).map { ride((page - 1) * 15 + it) }, TrwlLinks(if (page < 3) "next" else null))
            },
        )
        val ids = mutableListOf<Long>()
        var cursor: String? = null
        var first = true
        while (first || cursor != null) {
            val page = timeline.load(cursor)
            first = false
            ids += page.items.map { (it as io.github.axon05.gleisbuch.app.data.FeedItem.Ride).status.id }
            cursor = page.nextCursor
        }
        assertEquals((1L..45L).toList(), ids)
        assertNull(cursor)
    }

    @Test
    fun `stops when Träwelling keeps sending the same page`() = runBlocking {
        val timeline = Timeline(
            rides = { TrwlPage((1..15).map { ride(it) }, TrwlLinks("next")) },
        )
        assertEquals(15, timeline.load(null).items.size)
        val second = timeline.load("more")
        assertEquals(0, second.items.size)
        assertNull(second.nextCursor)
    }

    @Test
    fun `a failing first page is an error, a later one just ends the list`() = runBlocking {
        val broken = Timeline(rides = { error("offline") })
        assertEquals(true, runCatching { broken.load(null) }.isFailure)
        val half = Timeline(rides = { page -> if (page == 1) TrwlPage((1..15).map { ride(it) }, TrwlLinks("next")) else error("offline") })
        assertEquals(15, half.load(null).items.size)
        assertNull(half.load("more").nextCursor)
    }
}
