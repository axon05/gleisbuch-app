package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.ui.posts.Mark
import io.github.axon05.gleisbuch.app.ui.posts.marksIn
import io.github.axon05.gleisbuch.app.ui.social.nextCursor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SpeechTextTest {
    private fun marks(text: String) = marksIn(text).map { (range, mark) -> text.substring(range) to mark }

    @Test
    fun `finds links, mentions and hashtags without the punctuation around them`() {
        assertEquals(
            listOf("@some_one" to Mark.MENTION, "#Zügeln" to Mark.HASHTAG, "https://example.org/a?b=1" to Mark.LINK),
            marks("Mit @some_one beim #Zügeln (https://example.org/a?b=1)."),
        )
    }

    @Test
    fun `leaves mail addresses and plain text alone`() {
        assertEquals(emptyList(), marks("mail@example.org, Wagen 14280 & Gleis 7"))
    }

    @Test
    fun `reads the cursor out of the next page link`() {
        assertEquals("abc=", nextCursor("https://example.org/api/v2/notifications?cursor=abc%3D&x=1"))
        assertNull(nextCursor(null))
        assertNull(nextCursor("https://example.org/api/v2/notifications"))
    }
}
