package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.data.readPages
import io.github.axon05.gleisbuch.shared.TrwlLinks
import io.github.axon05.gleisbuch.shared.TrwlPage
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReadPagesTest {
    private fun page(n: Int, last: Int) = TrwlPage(data = if (n <= last) listOf(n) else emptyList(), links = TrwlLinks(next = if (n < last) "more" else null))

    @Test
    fun `reads to the last page and keeps the order`() = runBlocking {
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7) to true, readPages(30, 5) { page(it, last = 7) })
    }

    @Test
    fun `one page costs one request`() = runBlocking {
        var asked = 0
        assertEquals(listOf(1) to true, readPages(30, 5) { asked++; page(it, last = 1) })
        assertEquals(1, asked)
    }

    @Test
    fun `stops at the limit and says there is more`() = runBlocking {
        val asked = mutableListOf<Int>()
        val (all, complete) = readPages(8, 5) { asked += it; page(it, last = 50) }
        assertEquals((1..8).toList(), all)
        assertEquals((1..8).toList(), asked.sorted())
        assertTrue(!complete)
    }
}
