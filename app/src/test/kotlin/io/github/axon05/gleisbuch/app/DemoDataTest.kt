package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.data.DemoData
import io.github.axon05.gleisbuch.shared.TrwlData
import io.github.axon05.gleisbuch.shared.TrwlPage
import io.github.axon05.gleisbuch.shared.TrwlSettings
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.TrwlStopover
import io.github.axon05.gleisbuch.shared.TrwlTrustedBy
import io.github.axon05.gleisbuch.shared.TrwlUser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Der Demomodus muss dieselben Formate liefern wie Träwelling, sonst sieht die Prüfung bei Google nur Fehler. */
class DemoDataTest {
    private val demo = DemoData(german = true)
    private val json = Json { ignoreUnknownKeys = true }
    private inline fun <reified T> get(path: String): T = json.decodeFromString(demo.answer("https://demo.invalid/api/v1/$path".toHttpUrl()))

    @Test
    fun `feed has rides on the first page and ends after it`() {
        val feed = get<TrwlPage<TrwlStatus>>("dashboard")
        assertTrue(feed.data.size > 5)
        assertEquals(null, feed.links?.next)
        assertTrue(get<TrwlPage<TrwlStatus>>("dashboard?page=2").data.isEmpty())
    }

    @Test
    fun `every ride opens with its stops and its people`() {
        for (ride in get<TrwlPage<TrwlStatus>>("dashboard").data) {
            assertEquals(ride.id, get<TrwlData<TrwlStatus>>("status/${ride.id}").data.id)
            val stops = get<TrwlData<Map<String, List<TrwlStopover>>>>("stopovers/${ride.checkin.tripUuid}").data.values.single()
            assertTrue(stops.any { it.station.id == ride.checkin.destination.station.id })
            assertEquals(ride.user.username, get<TrwlData<TrwlUser>>("user/${ride.user.username}").data.username)
        }
    }

    @Test
    fun `keeps a changed setting`() {
        assertEquals(0, get<TrwlData<TrwlSettings>>("settings/profile").data.defaultStatusVisibility)
        demo.change("""{"defaultStatusVisibility":3}""")
        val after = get<TrwlData<TrwlSettings>>("settings/profile").data
        assertEquals(3, after.defaultStatusVisibility)
        assertTrue(after.username.isNotEmpty())
    }

    @Test
    fun `offers only mutual friends as co-riders`() {
        val friends = get<TrwlData<List<TrwlTrustedBy>>>("user/self/trusted-by").data.map { it.user }
        assertEquals(listOf("jonte.unterwegs", "mira_faehrt"), friends.map { it.username })
        for (f in friends) {
            val user = get<TrwlData<TrwlUser>>("user/${f.username}").data
            assertTrue(user.following && user.followedBy)
        }
    }
}
