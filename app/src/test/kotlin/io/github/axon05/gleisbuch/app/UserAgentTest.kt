package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.data.TRAEWELLING_USER_AGENT
import io.github.axon05.gleisbuch.app.data.USER_AGENT
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UserAgentTest {
    @Test
    fun `Träwelling gets name, version and a mail address`() =
        assertTrue(Regex("""Gleisbuch-Android/\d+\.\d+\.\d+ \([^@ ]+@[^@ ]+\)""").matches(TRAEWELLING_USER_AGENT), TRAEWELLING_USER_AGENT)

    @Test
    fun `other services do not get the mail address`() = assertFalse('@' in USER_AGENT)
}
