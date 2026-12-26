package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.data.faces
import io.github.axon05.gleisbuch.shared.UserSummary
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class FriendFacesTest {
    private fun user(name: String, picture: Boolean = true) = UserSummary("trwl-$name", name, name, if (picture) "https://example.invalid/$name.webp" else null)

    @Test
    fun `wer mir folgt und dem ich folge kommt zuerst`() {
        val all = faces(listOf(user("a"), user("b")), listOf(user("B"), user("c")), emptyList(), Random(1))
        assertEquals("b", all.first().handle)
        assertEquals(setOf("a", "b", "c"), all.map { it.handle }.toSet())
    }

    @Test
    fun `stummgeschaltet blockiert und ohne Bild tritt nie auf`() {
        val all = faces(listOf(user("a"), user("b"), user("ohne", picture = false)), listOf(user("c")), listOf(user("A"), user("c")), Random(1))
        assertEquals(listOf("b"), all.map { it.handle })
    }
}
