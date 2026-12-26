package io.github.axon05.gleisbuch.app.ui.posts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LineStyleTest {
    @Test
    fun `ohne Angabe verraet der Name die Verkehrsart`() {
        for ((name, kind) in listOf("ICE 847" to "national", "RE 5" to "regional", "RB 6" to "regional", "S11" to "suburban", "S 6" to "suburban", "U6" to "subway")) {
            assertEquals(name, lineLook(name, kind, null, null, null), lineLook(name, null, null, null, null))
        }
    }

    @Test
    fun `Bus- und Tramnummern bleiben ohne Art`() {
        for (name in listOf("701", "M41", "SB 50", "?")) assertNull(name, categoryOf(name))
    }

    @Test
    fun `eine mitgegebene Farbe gilt auch ohne Angabe`() {
        assertEquals(0xFF112233, lineLook("ICE 847", null, null, "112233", null).background)
    }

    @Test
    fun `S-Bahn ohne Leertaste, andere mit`() {
        assertEquals("S11", lineLabel("S 11"))
        assertEquals("RE 5", lineLabel("RE 5 (26823)"))
    }
}
