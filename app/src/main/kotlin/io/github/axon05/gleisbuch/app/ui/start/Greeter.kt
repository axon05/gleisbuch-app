package io.github.axon05.gleisbuch.app.ui.start

import android.content.res.Resources
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.data.FriendFaces
import io.github.axon05.gleisbuch.app.data.RideRepository
import io.github.axon05.gleisbuch.app.data.SessionStore
import io.github.axon05.gleisbuch.app.data.SocialRepository
import io.github.axon05.gleisbuch.app.data.TraewellingApi
import io.github.axon05.gleisbuch.app.ui.posts.lineLabel
import io.github.axon05.gleisbuch.app.ui.posts.parseTime
import io.github.axon05.gleisbuch.shared.TrwlPage
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.User
import io.github.axon05.gleisbuch.shared.UserSummary
import io.ktor.client.request.parameter
import java.text.NumberFormat
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.toJavaInstant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Eine Begrüßung: Der erste Satz braucht kein Netz, die übrigen kommen, sobald etwas geladen ist. */
class Greeting(
    val part: DayPart,
    /** Der besondere Tag, wie er aussieht; auch dann, wenn der Satz gerade ein anderer ist. */
    val feast: Pool?,
    /** Bei Kerzen: so viele brennen, von so vielen. */
    val lit: Int, val candles: Int,
    val opener: Deferred<Line>, val lines: Deferred<List<Line>>,
    /** Dein Bild trägt eine Weihnachtsmütze. */
    val hat: Boolean = false,
)

/** So lange wartet der Film höchstens auf Träwelling, gerechnet ab dem Öffnen. */
private const val PATIENCE_MS = 4_300L

/**
 * Sammelt für den Film beim Öffnen, was deine Leute gerade machen. Liest nur: Benachrichtigungen bleiben ungelesen.
 * Die erste Seite des Feeds lädt er einmal und gibt sie an die Startseite weiter ([firstPage]).
 */
@Singleton
class Greeter @Inject constructor(
    private val sessions: SessionStore,
    private val traewelling: TraewellingApi,
    private val social: SocialRepository,
    private val rides: RideRepository,
    private val friends: FriendFaces,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var page: Deferred<TrwlPage<TrwlStatus>>? = null

    /** Die schon angefragte erste Seite des Feeds, genau einmal; null, wenn keine unterwegs ist. */
    @Synchronized
    fun firstPage(): Deferred<TrwlPage<TrwlStatus>>? = page.also { page = null }

    /** [hour], [seed] und [day] nur zum Ausprobieren. */
    fun open(me: User, res: Resources, hour: Int? = null, seed: Int? = null, day: String? = null): Greeting {
        val random = seed?.let { Random(it) } ?: Random
        val zone = ZoneId.systemDefault()
        val now = Clock.System.now().let { t -> hour?.let { h -> t + (h - t.toJavaInstant().atZone(zone).hour).hours } ?: t }
        val local = now.toJavaInstant().atZone(zone).toLocalDateTime().let { t -> day?.let { runCatching { java.time.LocalDate.parse(it).atTime(t.toLocalTime()) }.getOrNull() } ?: t }
        val date = local.toLocalDate()
        // Fallen zwei Anlässe auf einen Tag, wird einmal gezogen: Satz und Bild gehören zusammen.
        val feast = feasts(date).randomOrNull(random)
        // Das Fahrzeug des Tages schon hier lesen, nicht erst mitten im Film.
        feast?.let(::rideOf)?.model?.run { parts; wheels }
        val feed = scope.async { traewelling.get<TrwlPage<TrwlStatus>>("/v1/dashboard") { parameter("page", 1) } }
        synchronized(this) { page = feed }
        val memory = scope.async { sessions.greeting() }
        val opener = scope.async {
            val m = memory.await()
            val seen = m.seenAt.takeIf { it > 0 }?.let { java.time.Instant.ofEpochSecond(it).atZone(zone).toLocalDate() }
            val pool = opener(local, seen, random, feast).let { it.unlessWorn(res.getStringArray(sentences(it)).size, m.said, local) }
            say(Story(pool, listOf(firstName(me.displayName))), res.getStringArray(sentences(pool)).toList(), m.said, random)
        }
        val lines = scope.async {
            val m = memory.await()
            var fresh: List<GreetingRide>? = null
            var hidden: Set<String>? = null
            var aboard = emptyList<GreetingRide>()
            var like: GreetingLike? = null
            withTimeoutOrNull(PATIENCE_MS) {
                listOf(
                    launch { runCatching { feed.await() }.onSuccess { p -> fresh = p.data.mapNotNull { it.toGreetingRide() } } },
                    launch { hidden = friends.hidden.filterNotNull().first() },
                    launch { runCatching { rides.active()?.let { rides.people(it).coRiders.mapNotNull { s -> s.toGreetingRide() } } }.onSuccess { aboard = it.orEmpty() } },
                    launch {
                        runCatching { social.notifications().data }.onSuccess { all ->
                            like = all.firstOrNull { it.type == "StatusLiked" && it.id != m.toldLike && (parseTime(it.createdAt)?.let { at -> now - at < 24.hours } ?: false) }?.let { n ->
                                val handle = n.username ?: return@let null
                                GreetingLike(UserSummary(handle, handle, n.displayName ?: handle), n.line?.let(::lineLabel), n.id)
                            }
                        }
                    },
                ).joinAll()
            }
            val known = (fresh ?: m.rides)
            // Benachrichtigungen kennen kein Bild. Wer im Feed oder im Freundeskreis ist, bekommt seins.
            like = like?.let { l ->
                val face = (friends.friends.value + known.map { it.user }).firstOrNull { it.handle.equals(l.user.handle, ignoreCase = true) }
                if (face != null) l.copy(user = l.user.copy(avatarUrl = face.avatarUrl)) else l
            }
            val out = hidden ?: m.hidden
            val number = NumberFormat.getIntegerInstance(res.configuration.locales[0])
            val told = stories(GreetingFacts(known, aboard, like, out, fresh != null), me.handle, now, zone, random) { number.format(it) }
            val first = opener.await()
            val said = told.runningFold(listOf<Line>()) { done, s ->
                done + say(s, res.getStringArray(sentences(s.pool)).toList(), m.said + first.id + done.map { it.id }, random)
            }.last()
            // Für das nächste Mal: nur Fahrten, die dann noch etwas zu erzählen haben.
            val keep = known.filter { it.until > now.epochSeconds }.take(20)
            sessions.saveGreeting(
                GreetingMemory(keep, out, (m.said + first.id + said.map { it.id }).takeLast(REMEMBER), if (told.any { it.pool == Pool.Like }) like?.at else m.toldLike, now.epochSeconds),
            )
            said
        }
        val (lit, candles) = candles(feast, date)
        return Greeting(dayPart(local.hour), feast, lit, candles, opener, lines, hatOn(date))
    }
}

private fun sentences(pool: Pool): Int = when (pool) {
    Pool.Morning -> R.array.greet_morning
    Pool.Day -> R.array.greet_day
    Pool.Evening -> R.array.greet_evening
    Pool.Night -> R.array.greet_night
    Pool.Monday -> R.array.greet_monday
    Pool.Friday -> R.array.greet_friday
    Pool.Weekend -> R.array.greet_weekend
    Pool.NewYear -> R.array.greet_newyear
    Pool.Christmas -> R.array.greet_christmas
    Pool.Kings -> R.array.greet_kings
    Pool.Valentine -> R.array.greet_valentine
    Pool.Carnival -> R.array.greet_carnival
    Pool.Women -> R.array.greet_women
    Pool.GoodFriday -> R.array.greet_goodfriday
    Pool.Easter -> R.array.greet_easter
    Pool.April -> R.array.greet_april
    Pool.Labour -> R.array.greet_labour
    Pool.Mothers -> R.array.greet_mothers
    Pool.Ascension -> R.array.greet_ascension
    Pool.Pentecost -> R.array.greet_pentecost
    Pool.Corpus -> R.array.greet_corpus
    Pool.Pride -> R.array.greet_pride
    Pool.October -> R.array.greet_october
    Pool.Halloween -> R.array.greet_halloween
    Pool.AllSaints -> R.array.greet_allsaints
    Pool.Nicholas -> R.array.greet_nicholas
    Pool.Railway -> R.array.greet_railway
    Pool.Advent -> R.array.greet_advent
    Pool.Timetable -> R.array.greet_timetable
    Pool.Hanukkah -> R.array.greet_hanukkah
    Pool.EidFitr -> R.array.greet_eidfitr
    Pool.EidAdha -> R.array.greet_eidadha
    Pool.ChristmasEve -> R.array.greet_christmaseve
    Pool.NewYearsEve -> R.array.greet_newyearseve
    Pool.ClockOn -> R.array.greet_clockon
    Pool.ClockOff -> R.array.greet_clockoff
    Pool.Leap -> R.array.greet_leap
    Pool.Rail1825 -> R.array.greet_rail1825
    Pool.Rail1863 -> R.array.greet_rail1863
    Pool.Rail1869 -> R.array.greet_rail1869
    Pool.Rail1879 -> R.array.greet_rail1879
    Pool.Rail1881 -> R.array.greet_rail1881
    Pool.Rail1883 -> R.array.greet_rail1883
    Pool.Rail1895 -> R.array.greet_rail1895
    Pool.Rail1901 -> R.array.greet_rail1901
    Pool.Rail1902 -> R.array.greet_rail1902
    Pool.Rail1924 -> R.array.greet_rail1924
    Pool.Rail1964 -> R.array.greet_rail1964
    Pool.Rail1981 -> R.array.greet_rail1981
    Pool.Rail1991 -> R.array.greet_rail1991
    Pool.Rail1994 -> R.array.greet_rail1994
    Pool.Rail2007 -> R.array.greet_rail2007
    Pool.Rail2016 -> R.array.greet_rail2016
    Pool.PrideSeason -> R.array.greet_prideseason
    Pool.TransDay -> R.array.greet_transday
    Pool.Idahobit -> R.array.greet_idahobit
    Pool.ComingOut -> R.array.greet_comingout
    Pool.Rail1971 -> R.array.greet_rail1971
    Pool.Rail2002 -> R.array.greet_rail2002
    Pool.Rail2006 -> R.array.greet_rail2006
    Pool.Rail2017 -> R.array.greet_rail2017
    Pool.Back -> R.array.greet_back
    Pool.Riding -> R.array.greet_riding
    Pool.Many -> R.array.greet_many
    Pool.Aboard -> R.array.greet_aboard
    Pool.Like -> R.array.greet_like
    Pool.Far -> R.array.greet_far
    Pool.Today -> R.array.greet_today
    Pool.Closer -> R.array.greet_closer
    Pool.Quiet -> R.array.greet_quiet
}
