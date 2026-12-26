package io.github.axon05.gleisbuch.app.ui.start

import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.UserSummary
import io.github.axon05.gleisbuch.shared.toSummary
import io.github.axon05.gleisbuch.app.ui.posts.parseTime
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.random.Random
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlinx.serialization.Serializable

/*
 * Die Regeln der Begrüßung, ohne Oberfläche: welche Tageszeit gilt, was es von deinen Leuten zu erzählen gibt und welcher
 * Satz dran ist. Gesagt wird nur, was stimmt. Die Sätze selbst stehen in dem Ordner res in greetings.xml.
 */

enum class DayPart { Morning, Day, Evening, Night }

internal fun dayPart(hour: Int) = when (hour) {
    in 5..9 -> DayPart.Morning
    in 10..16 -> DayPart.Day
    in 17..21 -> DayPart.Evening
    else -> DayPart.Night
}

/** Die Töpfe, aus denen gezogen wird. */
enum class Pool { Morning, Day, Evening, Night, Monday, Friday, Weekend, Back, Riding, Many, Aboard, Like, Far, Today, Closer, Quiet,
    // Besondere Tage, siehe Feasts.kt
    NewYear, Kings, Valentine, Carnival, Women, GoodFriday, Easter, April, Labour, Mothers, Ascension, Pentecost, Corpus, Pride, PrideSeason, TransDay, Idahobit, ComingOut, October, Halloween, AllSaints, Nicholas, Railway, Advent, Timetable, Hanukkah, EidFitr, EidAdha, ChristmasEve, Christmas, NewYearsEve, ClockOn, ClockOff, Leap,
    // Jubiläen von Bus und Bahn, je ein Satz
    Rail1825, Rail1863, Rail1869, Rail1879, Rail1881, Rail1883, Rail1895, Rail1901, Rail1902, Rail1924, Rail1964, Rail1981, Rail1991, Rail1994, Rail2007, Rail2016, Rail1971, Rail2002, Rail2006, Rail2017 }

/** Eine Fahrt aus dem Feed, so knapp, dass sie bis zum nächsten Öffnen auf dem Gerät bleiben kann. Zeiten in Sekunden. */
@Serializable
data class GreetingRide(
    val id: Long, val user: UserSummary, val line: String, val category: String? = null, val operator: String? = null, val color: String? = null, val textColor: String? = null,
    val to: String, val from: Long, val until: Long, val meters: Long = 0,
)

/** Was bis zum nächsten Öffnen bleibt. Liegt bei der Sitzung und verschwindet mit dem Abmelden. */
@Serializable
data class GreetingMemory(
    val rides: List<GreetingRide> = emptyList(),
    /** Stummgeschaltet oder blockiert. null: noch nie geladen, dann wird niemand mit Namen genannt. */
    val hidden: Set<String>? = null,
    /** Zuletzt gesagte Sätze, der neueste hinten. */
    val said: List<String> = emptyList(),
    /** Das Like, von dem schon erzählt wurde. */
    val toldLike: String? = null,
    val seenAt: Long = 0,
)

data class GreetingLike(val user: UserSummary, val line: String?, val at: String)

/** Alles, was die App in diesem Moment weiß. */
data class GreetingFacts(
    val rides: List<GreetingRide> = emptyList(),
    val aboard: List<GreetingRide> = emptyList(),
    val like: GreetingLike? = null,
    val hidden: Set<String>? = null,
    /** Der Feed ist frisch geladen: Erst dann darf die App sagen, dass niemand unterwegs ist. */
    val fresh: Boolean = false,
)

/** Etwas zu erzählen: der Topf, die Angaben für den Satz und wessen Gesicht am Halt steht. */
data class Story(val pool: Pool, val args: List<String> = emptyList(), val user: UserSummary? = null, val ride: GreetingRide? = null)

/** Ein fertiger Satz. */
data class Line(val id: String, val text: String, val story: Story)

internal fun TrwlStatus.toGreetingRide(): GreetingRide? {
    val from = checkin.origin.let { parseTime(it.departureReal ?: it.departurePlanned) } ?: return null
    val until = checkin.destination.let { parseTime(it.arrivalReal ?: it.arrivalPlanned) } ?: return null
    return GreetingRide(
        id, user.toSummary(), checkin.lineName, checkin.category, checkin.operator?.name, checkin.routeColor, checkin.routeTextColor,
        checkin.destination.station.name, from.epochSeconds, until.epochSeconds, checkin.distance,
    )
}

internal fun firstName(name: String) = name.trim().split(Regex("\\s+")).first().take(16)

/** Womit die App dich anspricht. Besondere Tage gehen vor, sonst mischt sich der Wochentag nur manchmal unter die Tageszeit. */
internal fun opener(now: LocalDateTime, lastSeen: LocalDate?, random: Random, feast: Pool? = feasts(now.toLocalDate()).randomOrNull(random)): Pool {
    return when {
        // Beim ersten Öffnen des Tages sicher, danach nur noch manchmal.
        feast != null && (lastSeen != now.toLocalDate() || random.nextInt(3) == 0) -> feast
        lastSeen != null && lastSeen.isBefore(now.toLocalDate().minusDays(6)) -> Pool.Back
        random.nextInt(4) == 0 && now.hour in 5..21 -> when (now.dayOfWeek) {
            DayOfWeek.MONDAY -> Pool.Monday
            DayOfWeek.FRIDAY -> Pool.Friday
            DayOfWeek.SATURDAY, DayOfWeek.SUNDAY -> Pool.Weekend
            else -> now.pool()
        }
        else -> now.pool()
    }
}

/** Ein Anlass mit wenigen Sätzen (Weihnachten, Montag …) zählt nur, solange einer davon noch frisch ist. Sonst grüßt die Tageszeit. */
internal fun Pool.unlessWorn(count: Int, said: List<String>, now: LocalDateTime): Pool =
    if ((0 until count).all { "$name-$it" in said }) now.pool() else this

private fun LocalDateTime.pool() = when (dayPart(hour)) {
    DayPart.Morning -> Pool.Morning
    DayPart.Day -> Pool.Day
    DayPart.Evening -> Pool.Evening
    DayPart.Night -> Pool.Night
}

/** Weniger ist an einem Tag nichts Besonderes. */
private const val FAR_KM = 100
private const val MANY = 3

/**
 * Was die Halte erzählen, höchstens zwei Geschichten und nie zweimal dieselbe Person. Wer in deinem Zug sitzt, kommt immer zuerst.
 * Tagsüber geht es eher darum, wer gerade fährt, abends eher um den Tag. Ohne Neues schließt ein kurzer Satz den Film ab.
 */
internal fun stories(facts: GreetingFacts, me: String, now: Instant, zone: ZoneId, random: Random, number: (Long) -> String = Long::toString): List<Story> {
    val hidden = facts.hidden ?: return listOf(Story(Pool.Closer))
    fun ok(u: UserSummary) = !u.handle.equals(me, ignoreCase = true) && u.handle.lowercase() !in hidden
    val t = now.epochSeconds
    val today = now.toJavaInstant().atZone(zone).toLocalDate()
    val rides = facts.rides.distinctBy { it.id }.filter { ok(it.user) }
    val riding = rides.filter { t >= it.from && t < it.until - 60 }.distinctBy { it.user.handle.lowercase() }
    // Nur was heute losgefahren ist, und keine Fahrt, die erst noch kommt.
    val sinceMorning = rides.filter { it.from <= t && java.time.Instant.ofEpochSecond(it.from).atZone(zone).toLocalDate() == today }

    val first = facts.aboard.firstOrNull { ok(it.user) && t < it.until }?.let { Story(Pool.Aboard, listOf(firstName(it.user.displayName)), it.user, it) }
    val live = buildList {
        riding.shuffled(random).firstOrNull()?.let { add(Story(Pool.Riding, listOf(firstName(it.user.displayName), it.to, ((it.until - t + 59) / 60).toString()), it.user, it)) }
        if (riding.size >= MANY) add(Story(Pool.Many, listOf(riding.size.toString())))
    }
    val news = listOfNotNull(facts.like?.takeIf { ok(it.user) && !it.line.isNullOrBlank() }?.let { Story(Pool.Like, listOf(firstName(it.user.displayName), it.line!!), it.user) })
    val review = buildList {
        sinceMorning.groupBy { it.user.handle.lowercase() }.values.maxByOrNull { l -> l.sumOf { it.meters } }?.let { l ->
            val km = l.sumOf { it.meters } / 1000
            if (km >= FAR_KM) add(Story(Pool.Far, listOf(firstName(l[0].user.displayName), number(km)), l[0].user, l.maxBy { it.meters }))
        }
        if (sinceMorning.size >= MANY) add(Story(Pool.Today, listOf(number(sinceMorning.size.toLong()), number(sinceMorning.sumOf { it.meters } / 1000))))
    }
    val part = dayPart(now.toJavaInstant().atZone(zone).hour)
    // Innerhalb einer Gruppe entscheidet das Los: So erzählt derselbe Morgen nicht zweimal dasselbe.
    val order = if (part == DayPart.Evening || part == DayPart.Night) listOf(news + review, live) else listOf(live + news, review)
    val told = (listOfNotNull(first) + order.flatMap { it.shuffled(random) }).distinctBy { it.user?.handle?.lowercase() ?: it.pool }.take(2)
    return when {
        told.size == 2 -> told
        told.size == 1 -> told + Story(Pool.Closer)
        facts.fresh && riding.isEmpty() -> listOf(Story(Pool.Quiet))
        else -> listOf(Story(Pool.Closer))
    }
}

/** So viele zuletzt gesagte Sätze merkt sich die App. */
internal const val REMEMBER = 45

/** Zieht einen Satz, der länger nicht dran war; sind alle eines Topfes frisch verbraucht, den ältesten davon. */
internal fun say(story: Story, sentences: List<String>, said: List<String>, random: Random): Line {
    val ids = sentences.indices.map { "${story.pool.name}-$it" }
    val i = sentences.indices.filter { ids[it] !in said }.randomOrNull(random) ?: sentences.indices.minBy { said.lastIndexOf(ids[it]) }
    return Line(ids[i], sentences[i].format(*story.args.toTypedArray()), story)
}
