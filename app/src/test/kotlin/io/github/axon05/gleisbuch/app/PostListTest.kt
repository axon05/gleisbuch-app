package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.data.FeedItem
import io.github.axon05.gleisbuch.app.data.StatusChange
import io.github.axon05.gleisbuch.app.ui.posts.PostList
import io.github.axon05.gleisbuch.app.ui.posts.PostListState
import io.github.axon05.gleisbuch.shared.Page
import io.github.axon05.gleisbuch.shared.TrwlLightUser
import io.github.axon05.gleisbuch.shared.TrwlStation
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.TrwlStopover
import io.github.axon05.gleisbuch.shared.TrwlTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Prüft die Listenlogik von Feed und Profil. */
class PostListTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun cleanUp() = scope.cancel()

    private fun ride(id: Long, body: String? = null) = FeedItem.Ride(
        TrwlStatus(
            id = id, body = body, createdAt = "2026-12-22T12:00:00Z", user = TrwlLightUser(1, "test"),
            checkin = TrwlStopover(station = TrwlStation(1, "A")).let { TrwlTransport(origin = it, destination = it) },
        ),
    )

    private fun list(pages: Map<String?, Page<FeedItem>>) = PostList(scope) { pages.getValue(it) }

    private fun PostList.awaitIds(count: Int): List<Long> = runBlocking {
        withTimeout(5_000) { state.first { it is PostListState.Content && !it.loadingMore && it.posts.size == count } }
    }.let { (it as PostListState.Content).posts.map { p -> (p as FeedItem.Ride).status.id } }

    @Test
    fun `loads the first page and appends the next one`() {
        val list = list(mapOf(null to Page(listOf(ride(1), ride(2)), "more"), "more" to Page(listOf(ride(3)), null)))
        assertEquals(listOf(1L, 2L), list.awaitIds(2))
        list.loadMore()
        assertEquals(listOf(1L, 2L, 3L), list.awaitIds(3))
        assertEquals(null, (list.state.value as PostListState.Content).nextCursor)
    }

    @Test
    fun `an error gives the error state`() {
        val list = PostList(scope) { error("offline") }
        assertIs<PostListState.Error>(runBlocking { withTimeout(5_000) { list.state.first { it is PostListState.Error } } })
    }

    @Test
    fun `an edited check-in is replaced and a deleted one stays away`() {
        val list = list(mapOf(null to Page(listOf(ride(1)), null)))
        list.awaitIds(1)
        list.prepend(ride(7))
        list.apply(StatusChange.Updated(ride(7, "neu").status))
        val posts = (list.state.value as PostListState.Content).posts
        assertEquals("neu", (posts.first() as FeedItem.Ride).status.body)
        list.apply(StatusChange.Deleted(7))
        list.reload()
        assertEquals(listOf(1L), list.awaitIds(1))
    }
}
