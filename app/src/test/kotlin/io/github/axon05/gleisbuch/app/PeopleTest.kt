package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.data.FellowRider
import io.github.axon05.gleisbuch.app.ui.social.KnownPeople
import io.github.axon05.gleisbuch.app.ui.social.Like
import io.github.axon05.gleisbuch.app.ui.social.PeopleFilter
import io.github.axon05.gleisbuch.app.ui.social.hits
import io.github.axon05.gleisbuch.app.ui.social.latestLikes
import io.github.axon05.gleisbuch.app.ui.social.match
import io.github.axon05.gleisbuch.app.ui.social.only
import io.github.axon05.gleisbuch.app.ui.social.travellers
import io.github.axon05.gleisbuch.shared.TrwlLightUser
import io.github.axon05.gleisbuch.shared.TrwlNotification
import io.github.axon05.gleisbuch.shared.TrwlStation
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.TrwlStopover
import io.github.axon05.gleisbuch.shared.TrwlTransport
import io.github.axon05.gleisbuch.shared.TrwlUser
import io.github.axon05.gleisbuch.shared.UserSummary
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

/** Die Regeln der Suche: jede Person einmal, mit dem stärksten Grund, die Wichtigsten zuerst. */
class PeopleTest {
    @Test
    fun `nur Likes, neueste zuerst, jede Person einmal`() {
        val list = listOf(note("1", "StatusLiked", "liker", "Mira", "2026-12-24T10:00:00Z"), note("2", "UserFollowed", "follower", "Noa", "2026-12-26T10:00:00Z"), note("3", "StatusLiked", "liker", "tarek", "2026-12-25T10:00:00Z"), note("4", "StatusLiked", "liker", "mira", "2026-12-26T09:00:00Z"))
        assertEquals(listOf("4", "3"), latestLikes(list).map { it.id })
    }

    private val now = Instant.parse("2026-12-26T12:00:00Z")
    private val jonte = person(2, "jonte")
    private val mira = person(3, "mira")
    private val tarek = person(4, "tarek")

    @Test
    fun `jede Person einmal, wer mit dir faehrt zuerst, dann wer faehrt`() {
        val running = ride(tarek, "11:00", "12:40")
        val known = KnownPeople(
            aboard = listOf(ride(mira, "11:30", "13:00")), feed = listOf(running, ride(mira, "11:30", "13:00"), ride(jonte, "09:00", "10:00")),
            companions = listOf(FellowRider(light(jonte), 3, running)), likes = listOf(Like(mira, "RE 5", null), Like(jonte, null, null)), followings = listOf(jonte, tarek), searched = listOf(mira),
        )
        val list = travellers(known, "ich", now)
        assertEquals(listOf("mira", "tarek", "jonte"), list.map { it.name })
        assertEquals(true, list[0].withYou)
        assertNull(list[2].ride, "Eine beendete Fahrt zählt nicht als unterwegs")
        assertEquals(3, list[2].met?.rides)
    }

    @Test
    fun `weder ich selbst noch Stummgeschaltete tauchen auf`() {
        val known = KnownPeople(followings = listOf(person(1, "Ich"), jonte, mira), hidden = setOf("jonte"))
        assertEquals(listOf("mira"), travellers(known, "ich", now).map { it.name })
    }

    @Test
    fun `Folgen wird erst angeboten, wenn das Konto bekannt ist`() {
        val likes = listOf(Like(mira, null, null))
        assertEquals(false, travellers(KnownPeople(likes = likes), "ich", now).single().fresh)
        assertEquals(true, travellers(KnownPeople(likes = likes, accounts = mapOf("mira" to account(3, "mira", following = false))), "ich", now).single().fresh)
        assertEquals(false, travellers(KnownPeople(likes = likes, accounts = mapOf("mira" to account(3, "mira", following = true))), "ich", now).single().fresh)
    }

    @Test
    fun `Letzte Likes stehen nach Zeit, das neueste zuerst`() {
        val known = KnownPeople(likes = listOf(Like(jonte, null, "2026-12-25T10:00:00Z"), Like(mira, null, "2026-12-26T10:00:00Z")), followings = listOf(tarek))
        assertEquals(listOf("mira", "jonte"), travellers(known, "ich", now).only(PeopleFilter.Likes).map { it.name })
    }

    @Test
    fun `der genaue Benutzername zuerst, dann Bekannte, dann andere`() {
        val known = travellers(KnownPeople(followings = listOf(person(5, "emil", "Emil Mirow"), mira)), "ich", now)
        val (near, others) = hits("mir", known, listOf(account(3, "mira"), account(8, "mirko"), account(9, "mir")))
        assertEquals(listOf("mir", "emil", "mira"), near.map { it.name })
        assertEquals(listOf("mirko"), others.map { it.name })
    }

    @Test
    fun `mit At-Zeichen zaehlt nur der Benutzername`() {
        assertNull(match("@berg", person(6, "tal", "Berg")))
        assertEquals(1, match("berg", person(6, "tal", "Anna Berg")))
        assertEquals(0, match("@TAL", person(6, "tal", "Berg")))
    }

    private fun person(id: Int, handle: String, name: String = handle) = UserSummary("trwl-$id", handle, name)
    private fun account(id: Long, handle: String, following: Boolean = false) = TrwlUser(id, handle, following = following)
    private fun light(u: UserSummary) = TrwlLightUser(u.id.removePrefix("trwl-").toLong(), u.handle, u.displayName)
    private fun ride(u: UserSummary, from: String, to: String): TrwlStatus {
        val stop = { at: String -> TrwlStopover(station = TrwlStation(1, "Köln Hbf"), departurePlanned = "2026-12-26T$at:00Z", arrivalPlanned = "2026-12-26T$at:00Z") }
        return TrwlStatus(id = 1, checkin = TrwlTransport(origin = stop(from), destination = stop(to)), user = light(u), createdAt = "2026-12-26T$from:00Z")
    }

    private fun note(id: String, type: String, role: String, name: String, at: String) =
        TrwlNotification(id = id, type = type, createdAt = at, data = Json.parseToJsonElement("""{"$role":{"username":"$name"}}"""))
}
