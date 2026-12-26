package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.autopilot.JourneySetup
import io.github.axon05.gleisbuch.app.data.EventChoice
import io.github.axon05.gleisbuch.app.ui.autopilot.ChatStep
import io.github.axon05.gleisbuch.app.ui.autopilot.StartChatState
import io.github.axon05.gleisbuch.shared.TrwlEvent
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/** Das Startgespräch: Reihenfolge, Ändern, Überspringen, "Wie letztes Mal". */
class StartChatTest {
    private val fair = TrwlEvent(7, "u-7", "InnoTrans 2026", begin = "2026-09-22", end = "2026-09-25")

    @Test
    fun `all answers end up in the setup`() {
        val chat = StartChatState(hasFriends = true).answerPurpose(2)
        assertEquals(ChatStep.Friends, chat.step)
        val done = chat.copy(friends = setOf(1, 2)).next().copy(event = EventChoice.Traewelling(fair)).next()
        assertEquals(ChatStep.Ready, done.step)
        assertEquals(JourneySetup(2, listOf(1, 2), event = fair), done.setup(setOf(1, 2, 3)))
        assertEquals(listOf(2L), done.setup(setOf(2)).friends)
    }

    @Test
    fun `without friends the question is left out, even when known late`() {
        val early = StartChatState(hasFriends = false).answerPurpose(0)
        assertEquals(ChatStep.Event, early.step)
        val late = StartChatState().answerPurpose(0)
        assertEquals(ChatStep.Friends, late.step)
        assertEquals(ChatStep.Event, late.friendsKnown(false).step)
        assertEquals(listOf(ChatStep.Purpose, ChatStep.Event), late.friendsKnown(false).asked)
    }

    @Test
    fun `skipping means private, alone, no event`() {
        assertEquals(JourneySetup(), StartChatState(hasFriends = true).skip().setup(null))
    }

    @Test
    fun `changing an answer keeps the others`() {
        val chat = StartChatState(hasFriends = true).answerPurpose(1).copy(friends = setOf(5)).next().next().back(ChatStep.Purpose)
        assertEquals(ChatStep.Purpose, chat.step)
        assertEquals(setOf(5L), chat.friends)
        assertEquals(null, chat.previous())
        assertEquals(ChatStep.Purpose, StartChatState(step = ChatStep.Event, hasFriends = false).previous())
        assertEquals(1, chat.purpose)
    }

    @Test
    fun `last time drops an event that is over`() {
        val last = JourneySetup(1, listOf(3), event = fair)
        assertEquals(fair, last.stillValid(LocalDate.parse("2026-09-25")).event)
        assertEquals(null, last.stillValid(LocalDate.parse("2026-09-26")).event)
        assertEquals(ChatStep.Ready, StartChatState().use(last).step)
    }
}
