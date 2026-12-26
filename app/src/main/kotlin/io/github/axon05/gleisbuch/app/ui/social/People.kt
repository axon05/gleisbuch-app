package io.github.axon05.gleisbuch.app.ui.social

import io.github.axon05.gleisbuch.app.data.FellowRider
import io.github.axon05.gleisbuch.app.ui.posts.parseTime
import io.github.axon05.gleisbuch.shared.TrwlNotification
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.TrwlUser
import io.github.axon05.gleisbuch.shared.UserSummary
import io.github.axon05.gleisbuch.shared.toSummary
import kotlin.time.Instant

/*
 * Die Regeln hinter der Suche, ohne Oberfläche: Aus allem, was die App über Menschen weiß, wird eine einzige Liste.
 * Jede Person steht genau einmal darin, mit dem stärksten Grund, und die Wichtigsten zuerst.
 */

/** Jemand, der zuletzt eine deiner Fahrten geliked hat. [line] und [at] nur, wenn Träwelling sie nennt. */
data class Like(val user: UserSummary, val line: String?, val at: String?)

/** Alles, was die Suche schon weiß. null heißt: lädt noch. */
data class KnownPeople(
    val searched: List<UserSummary> = emptyList(),
    val companions: List<FellowRider>? = null,
    val likes: List<Like>? = null,
    val followings: List<UserSummary>? = null,
    /** Fahrten aus dem Feed, gerade laufende und andere. */
    val feed: List<TrwlStatus>? = null,
    /** Wer jetzt in deinem Zug eingecheckt ist. */
    val aboard: List<TrwlStatus> = emptyList(),
    /** Konten, wie Träwelling sie dir zeigt: Nur damit steht fest, ob du jemandem schon folgst. */
    val accounts: Map<String, TrwlUser> = emptyMap(),
    /** Stummgeschaltet oder blockiert: taucht ungefragt nie auf. */
    val hidden: Set<String> = emptySet(),
    val offline: Boolean = false,
) {
    val loading get() = companions == null || likes == null || followings == null || feed == null
}

/** Ein Mensch in der Liste. [ride] nur, solange die Fahrt läuft; [account] null: Folgen-Status noch unbekannt. */
internal data class Traveller(
    val user: UserSummary,
    val ride: TrwlStatus? = null,
    val withYou: Boolean = false,
    val met: FellowRider? = null,
    val like: Like? = null,
    val followed: Boolean = false,
    val searched: Boolean = false,
    val account: TrwlUser? = null,
) {
    val name get() = user.handle.lowercase()
    val follows get() = account?.following ?: followed
    /** Hattet miteinander zu tun, aber du folgst noch nicht. */
    val fresh get() = account != null && !account.following && (met != null || like != null || withYou)
}

internal enum class PeopleFilter { All, Riding, Likes, Rode, Following }

/** Läuft diese Fahrt gerade? */
internal fun TrwlStatus.running(now: Instant): Boolean {
    val from = checkin.origin.let { parseTime(it.departureReal ?: it.departurePlanned) } ?: return false
    val to = arrival() ?: return false
    return now >= from && now < to
}

internal fun TrwlStatus.arrival(): Instant? = checkin.destination.let { parseTime(it.arrivalReal ?: it.arrivalPlanned) }

/** Die Likes darin, das neueste zuerst und jede Person einmal. */
internal fun latestLikes(items: List<TrwlNotification>): List<TrwlNotification> =
    items.filter { it.type == "StatusLiked" && it.username != null }.sortedByDescending { parseTime(it.createdAt) }.distinctBy { it.username!!.lowercase() }

/** Die eine Liste: alle, die du kennst, jeder einmal, ohne dich selbst und ohne Stummgeschaltete. */
internal fun travellers(known: KnownPeople, me: String, now: Instant): List<Traveller> {
    val all = LinkedHashMap<String, Traveller>()
    fun put(user: UserSummary, change: (Traveller) -> Traveller) {
        val key = user.handle.lowercase()
        if (key == me.lowercase() || key in known.hidden) return
        all[key] = change(all[key] ?: Traveller(user, account = known.accounts[key]))
    }
    known.aboard.filter { it.running(now) }.forEach { s -> put(s.user.toSummary()) { it.copy(ride = s, withYou = true) } }
    known.feed.orEmpty().filter { it.running(now) }.forEach { s -> put(s.user.toSummary()) { if (it.ride == null) it.copy(ride = s) else it } }
    known.companions.orEmpty().forEach { c -> put(c.user.toSummary()) { it.copy(met = c) } }
    known.likes.orEmpty().forEach { l -> put(l.user) { it.copy(like = l) } }
    known.followings.orEmpty().forEach { u -> put(u) { it.copy(followed = true) } }
    known.searched.forEach { u -> put(u) { it.copy(searched = true) } }
    return all.values.sortedWith(
        compareBy<Traveller>({ !it.withYou }, { it.ride == null }, { it.ride?.arrival() }, { -(it.met?.rides ?: 0) }, { it.like == null }).thenByDescending { it.like?.let { l -> parseTime(l.at) } }.thenBy { !it.follows },
    )
}

internal fun List<Traveller>.only(filter: PeopleFilter): List<Traveller> = when (filter) {
    PeopleFilter.All -> this
    PeopleFilter.Riding -> filter { it.ride != null }
    PeopleFilter.Rode -> filter { it.met != null || it.withYou }.sortedByDescending { it.met?.rides ?: 0 }
    PeopleFilter.Following -> filter { it.follows }
    PeopleFilter.Likes -> filter { it.like != null }.sortedByDescending { parseTime(it.like?.at) }
}

/** Wie gut [user] zu [query] passt: 0 genau dieser Benutzername, 1 fängt so an, 2 kommt darin vor, null gar nicht. „@“ sucht nur im Benutzernamen. */
internal fun match(query: String, user: UserSummary): Int? {
    val q = query.trim().removePrefix("@")
    if (q.isEmpty()) return null
    val names = if (query.trim().startsWith("@")) listOf(user.handle) else listOf(user.handle, user.displayName)
    return when {
        user.handle.equals(q, true) -> 0
        names.any { n -> n.startsWith(q, true) || n.split(' ').any { it.startsWith(q, true) } } -> 1
        names.any { it.contains(q, true) } -> 2
        else -> null
    }
}

/** Treffer beim Tippen: erst Bekannte, dann alle anderen von Träwelling. Nur der genaue Benutzername darf ganz nach vorn. */
internal fun hits(query: String, known: List<Traveller>, found: List<TrwlUser>): Pair<List<Traveller>, List<Traveller>> {
    val near = known.mapNotNull { t -> match(query, t.user)?.let { it to t } }.sortedBy { it.first }.map { it.second }
    val names = near.mapTo(HashSet()) { it.name }
    val byName = known.associateBy { it.name }
    val others = found.distinctBy { it.id }.filter { it.username.lowercase() !in names }.map { u -> byName[u.username.lowercase()] ?: Traveller(u.toSummary(), account = u) }
    val exact = others.filter { match(query, it.user) == 0 }
    return (exact + near) to (others - exact.toSet())
}
