package io.github.axon05.gleisbuch.app.autopilot

import io.github.axon05.gleisbuch.app.data.EventChoice
import io.github.axon05.gleisbuch.shared.TrwlEvent
import kotlinx.serialization.Serializable
import java.time.LocalDate

/**
 * Was man dem Autopiloten vor dem Start sagt: Anlass, Mitfahrende, Event. Gilt für jeden Check-in der Reise und
 * steht im Kopf des Fahrtenbuchs, damit es Umstiege und einen App-Neustart übersteht.
 */
@Serializable
data class JourneySetup(
    /** 0 privat, 1 geschäftlich, 2 Arbeitsweg. */
    val business: Int = 0,
    /** Träwelling-IDs. */
    val friends: List<Long> = emptyList(),
    /** Entweder ein Träwelling-Event oder ein selbst eingetipptes, nie beides. */
    val event: TrwlEvent? = null,
    val openEvent: String? = null,
) {
    val choice: EventChoice?
        get() = event?.let { EventChoice.Traewelling(it) } ?: openEvent?.let { EventChoice.Open(it) }

    /** Für "Wie letztes Mal": Ein Event, das schon vorbei ist, nimmt man nicht noch einmal mit. */
    fun stillValid(today: LocalDate): JourneySetup {
        val end = event?.end?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
        return if (openEvent != null || (end != null && end < today)) copy(event = null, openEvent = null) else this
    }

    companion object {
        fun of(business: Int, friends: Collection<Long>, choice: EventChoice?) = JourneySetup(
            business, friends.toList(),
            event = (choice as? EventChoice.Traewelling)?.event,
            openEvent = (choice as? EventChoice.Open)?.name,
        )
    }
}
