package io.github.axon05.gleisbuch.app.ui.posts

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Wann die nächste Seite einer Liste geladen wird. */
class LoadMoreTest {
    @Test
    fun `an empty screen is not the end of the list`() = assertFalse(nearEnd(lastVisible = null, total = 0, loaded = 0))

    @Test
    fun `placeholders during the greeting are not the end of the list`() =
        // Kopf, Linie und drei Platzhalter, während 15 Fahrten schon geladen sind.
        assertFalse(nearEnd(lastVisible = 4, total = 5, loaded = 15))

    @Test
    fun `the old layout does not count once a new page is there`() = assertFalse(nearEnd(lastVisible = 17, total = 18, loaded = 30))

    @Test
    fun `scrolled close to the end loads more`() {
        assertFalse(nearEnd(lastVisible = 14, total = 18, loaded = 15))
        assertTrue(nearEnd(lastVisible = 15, total = 18, loaded = 15))
    }
}
