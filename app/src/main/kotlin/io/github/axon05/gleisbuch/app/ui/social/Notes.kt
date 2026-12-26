package io.github.axon05.gleisbuch.app.ui.social

import io.github.axon05.gleisbuch.shared.TrwlNotification
import java.time.LocalDate
import java.time.ZoneId
import kotlin.time.Instant
import kotlin.time.toJavaInstant

/*
 * Benachrichtigungen als Besuch an deiner Linie: Alles zu einer Fahrt sammelt sich auf ihrer Strecke, jede Person ist ein
 * Gesicht darauf. Neue Follower sammeln sich auf deiner eigenen Linie.
 */

/** Eine Person auf der Strecke und warum sie da ist. */
data class Guest(val handle: String, val name: String, val type: String, val fresh: Boolean)

/** Ein Tag hat mehrere davon. [status] ist die Fahrt; ohne sie geht es um dich. */
data class NoteGroup(val day: LocalDate, val status: Long?, val type: String, val guests: List<Guest>, val latest: Instant, val note: TrwlNotification) {
    val fresh: Boolean get() = guests.any { it.fresh } || guests.isEmpty() && note.readAt == null
    /** Wer aus welchem Anlass da ist, das Wichtigste zuerst: Jeder Anlass bekommt seinen eigenen Satz. */
    val reasons: List<Pair<String, List<Guest>>> get() = guests.groupBy { it.type }.toList().sortedBy { WEIGHT.indexOf(it.first) }
    val key: String get() = "$day-${status ?: type}-${if (guests.isEmpty()) note.id else ""}"
}

/** Hier geht es um dich, nicht um eine Fahrt. */
private val ABOUT_YOU = setOf("FollowRequestIssued", "UserFollowed", "FollowRequestApproved")

private val TrwlNotification.ride: Long? get() = statusId.takeIf { type !in ABOUT_YOU }

/** Was in einer gemischten Gruppe den Satz bestimmt: je weiter vorn, desto wichtiger. */
private val WEIGHT = listOf("YouHaveBeenCheckedIn", "UserJoinedConnection", "UserMentioned", "StatusLiked", "FollowRequestIssued", "UserFollowed", "FollowRequestApproved")

/** Fasst zusammen, was an einem Tag zur selben Fahrt oder zum selben Anlass gehört. Neues zuerst, wie es kam. */
fun noteGroups(items: List<TrwlNotification>, zone: ZoneId): List<NoteGroup> = items
    .mapNotNull { n -> runCatching { Instant.parse(n.createdAt) }.getOrNull()?.let { n to it } }
    .sortedByDescending { it.second }
    .groupBy { (n, at) ->
        val day = at.toJavaInstant().atZone(zone).toLocalDate()
        // Unbekannte Arten und Meldungen ohne Person stehen für sich.
        day to (if (n.username == null || n.type !in WEIGHT) n.id else n.ride?.toString() ?: n.type)
    }
    .map { (key, list) ->
        val known = list.filter { (n, _) -> n.username != null && n.type in WEIGHT }
        val guests = known.groupBy { it.first.username!!.lowercase() }.values.map { of ->
            val first = of.minBy { WEIGHT.indexOf(it.first.type) }.first
            Guest(first.username!!, first.displayName ?: first.username!!, first.type, of.any { it.first.readAt == null })
        }
        val lead = known.minByOrNull { WEIGHT.indexOf(it.first.type) }?.first ?: list.first().first
        NoteGroup(key.first, list.firstNotNullOfOrNull { it.first.ride }, lead.type, guests, list.first().second, lead)
    }
