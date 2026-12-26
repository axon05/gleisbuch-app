package io.github.axon05.gleisbuch.app.ui.autopilot

import io.github.axon05.gleisbuch.app.autopilot.JourneySetup
import io.github.axon05.gleisbuch.app.data.EventChoice

/** Die Fragen vor dem Start, in dieser Reihenfolge. */
enum class ChatStep { Purpose, Friends, Event, Ready }

/**
 * Das Startgespräch des Autopiloten. Reine Logik, getestet in StartChatTest: wo man gerade ist, was schon
 * beantwortet wurde. Fragen ohne Antwort (übersprungen) gelten als privat, allein, kein Event.
 */
data class StartChatState(
    val open: Boolean = false,
    val step: ChatStep = ChatStep.Purpose,
    val purpose: Int? = null,
    val friends: Set<Long> = emptySet(),
    val event: EventChoice? = null,
    /** false: Es gibt niemanden, den man mitnehmen dürfte. Dann entfällt die Frage. null: noch unbekannt. */
    val hasFriends: Boolean? = null,
    /** Gestartet: Das Licht läuft zurück in den Plan, danach fährt der Autopilot los. */
    val launching: Boolean = false,
) {
    /** Alle bisher gestellten Fragen, die aktuelle zuletzt. */
    val asked: List<ChatStep>
        get() = ChatStep.entries.filter { it <= step && !(it == ChatStep.Friends && hasFriends == false) }

    fun answerPurpose(value: Int) = copy(purpose = value).next()

    fun next(): StartChatState {
        val following = ChatStep.entries.getOrElse(step.ordinal + 1) { ChatStep.Ready }
        return copy(step = if (following == ChatStep.Friends && hasFriends == false) ChatStep.Event else following)
    }

    /** Freundesliste ist da. Steht die Frage gerade und es gibt keine, geht es gleich weiter. */
    fun friendsKnown(any: Boolean): StartChatState {
        val s = copy(hasFriends = any)
        return if (!any && step == ChatStep.Friends) s.copy(step = ChatStep.Event) else s
    }

    /** Antwort ändern: zurück zu dieser Frage. Was man schon gesagt hat, bleibt vorgewählt. */
    fun back(to: ChatStep) = if (to < step) copy(step = to) else this

    /** Die Frage vor der aktuellen, null bei der ersten. */
    fun previous(): ChatStep? = asked.getOrNull(asked.lastIndex - 1)

    fun use(last: JourneySetup) = copy(step = ChatStep.Ready, purpose = last.business, friends = last.friends.toSet(), event = last.choice)

    fun skip() = copy(step = ChatStep.Ready)

    /** Nur Freunde, die es noch erlauben; ist die Liste unbekannt, entscheidet Träwelling. */
    fun setup(allowed: Set<Long>?) = JourneySetup.of(purpose ?: 0, if (allowed == null) friends else friends.intersect(allowed), event)
}
