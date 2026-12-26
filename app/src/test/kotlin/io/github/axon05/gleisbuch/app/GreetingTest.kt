package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.ui.start.hatOn
import io.github.axon05.gleisbuch.app.ui.start.unlessWorn
import io.github.axon05.gleisbuch.app.ui.start.DayPart
import io.github.axon05.gleisbuch.app.ui.start.GreetingFacts
import io.github.axon05.gleisbuch.app.ui.start.GreetingLike
import io.github.axon05.gleisbuch.app.ui.start.GreetingRide
import io.github.axon05.gleisbuch.app.ui.start.Pool
import io.github.axon05.gleisbuch.app.ui.start.easter
import io.github.axon05.gleisbuch.app.ui.start.feasts
import io.github.axon05.gleisbuch.app.ui.start.hanukkah
import io.github.axon05.gleisbuch.app.ui.start.Story
import io.github.axon05.gleisbuch.app.ui.start.dayPart
import io.github.axon05.gleisbuch.app.ui.start.opener
import io.github.axon05.gleisbuch.app.ui.start.say
import io.github.axon05.gleisbuch.app.ui.start.stories
import io.github.axon05.gleisbuch.shared.UserSummary
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Die Begrüßung: genug verschiedene Sätze, und jeder davon stimmt. */
class GreetingTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val noon = Instant.parse("2026-11-18T11:00:00Z")

    private fun sentences(folder: String): Map<String, List<String>> {
        val file = listOf("src/main/res", "app/src/main/res").map { File("$it/$folder/greetings.xml") }.first { it.exists() }
        val arrays = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string-array")
        return (0 until arrays.length).associate { i ->
            val a = arrays.item(i) as org.w3c.dom.Element
            val items = a.getElementsByTagName("item")
            a.getAttribute("name") to (0 until items.length).map { items.item(it).textContent }
        }
    }

    @Test
    fun `hundert Saetze in beiden Sprachen, und keine zwei aehneln sich zu sehr`() {
        for (folder in listOf("values-de", "values")) {
            val pools = sentences(folder)
            assertEquals(Pool.entries.map { "greet_" + it.name.lowercase() }.toSet(), pools.keys)
            val all = pools.values.flatten()
            assertTrue(all.size >= 100)
            // Kurz genug, um ihn im Vorbeifahren zu lesen.
            all.forEach { assertTrue(it.length <= 72, it) }
            // Jeder besondere Tag hat mehr als einen Satz.
            Pool.entries.filter { it >= Pool.NewYear }.forEach { assertEquals(if (it >= Pool.Rail1825) 1 else if (it == Pool.Pride) 6 else 3, pools["greet_" + it.name.lowercase()]!!.size, it.name) }
            val words = all.map { s -> s.lowercase().replace(Regex("%\\d\\\$s"), " ").split(Regex("[^\\p{L}]+")).filter { it.length > 3 }.toSet() }
            for (i in all.indices) for (j in 0 until i) {
                val alike = (words[i] intersect words[j]).size.toDouble() / (words[i] union words[j]).size.coerceAtLeast(1)
                assertTrue(alike < 0.5, "Zu ähnlich: „${all[i]}“ und „${all[j]}“")
            }
        }
        // Dieselben Angaben in beiden Sprachen, sonst fehlt in einer der Name oder das Ziel.
        fun marks(folder: String) = sentences(folder).mapValues { (_, l) -> l.map { s -> Regex("%\\d").findAll(s).map { it.value }.toSortedSet() } }
        assertEquals(marks("values-de"), marks("values"))
    }

    @Test
    fun `kein Topf verlangt mehr Angaben, als seine Geschichte liefert`() {
        val given = mapOf("riding" to 3, "many" to 1, "aboard" to 1, "like" to 2, "far" to 2, "today" to 2, "closer" to 0, "quiet" to 0)
        sentences("values-de").forEach { (name, list) ->
            val max = list.flatMap { s -> Regex("%(\\d)").findAll(s).map { it.groupValues[1].toInt() } }.maxOrNull() ?: 0
            assertTrue(max <= (given[name.removePrefix("greet_")] ?: 1), name)
        }
    }

    @Test
    fun `besondere Tage liegen richtig`() {
        fun on(y: Int, m: Int, d: Int) = feasts(LocalDate.of(y, m, d))
        assertEquals(listOf(LocalDate.of(2026, 4, 5), LocalDate.of(2027, 3, 28), LocalDate.of(2028, 4, 16)), listOf(2026, 2027, 2028).map(::easter))
        assertEquals(listOf(LocalDate.of(2024, 12, 26), LocalDate.of(2025, 12, 15), LocalDate.of(2026, 12, 5), LocalDate.of(2027, 12, 25)), (2024..2027).map(::hanukkah))
        assertTrue(Pool.Carnival in on(2027, 2, 8) && Pool.Ascension in on(2027, 5, 6) && Pool.Pentecost in on(2027, 5, 17) && Pool.Mothers in on(2027, 5, 9))
        assertTrue(Pool.EidFitr in on(2026, 3, 20) && Pool.EidAdha in on(2026, 5, 27))
        assertEquals(setOf(Pool.Easter, Pool.ClockOn), on(2027, 3, 28).toSet())
        assertEquals(setOf(Pool.Advent, Pool.Timetable), on(2026, 12, 13).toSet())
        assertEquals(listOf(Pool.Advent), on(2026, 11, 29))
        assertEquals(listOf(Pool.ChristmasEve), on(2028, 12, 24))
        assertEquals(emptyList(), on(2026, 11, 18))
        assertEquals(listOf(Pool.Rail1991), on(2027, 6, 2))
        for (y in 2026..2036) assertEquals(listOf(Pool.Pride), on(y, 6, 28))
        assertEquals(listOf(Pool.PrideSeason), on(2027, 7, 3))
        assertTrue(Pool.TransDay in on(2027, 3, 31) && Pool.Idahobit in on(2027, 5, 17) && Pool.ComingOut in on(2027, 10, 11))
        // Jeder besondere Tag kommt im Lauf der Jahre vor und hat ein eigenes Bild.
        val seen = (0L until 366 * 6).flatMap { feasts(LocalDate.of(2027, 1, 1).plusDays(it)) }.toSet()
        assertEquals(Pool.entries.filter { it >= Pool.NewYear }.toSet(), seen)
        assertTrue(seen.all { io.github.axon05.gleisbuch.app.ui.start.feastLook(it) != null })
        assertEquals(listOf(1, 2, 3, 4), listOf(LocalDate.of(2026, 11, 29), LocalDate.of(2026, 12, 6), LocalDate.of(2026, 12, 13), LocalDate.of(2026, 12, 20)).map { io.github.axon05.gleisbuch.app.ui.start.candles(Pool.Advent, it).first })
        // Beim ersten Öffnen des Tages immer.
        repeat(20) { assertEquals(Pool.October, opener(LocalDateTime.of(2027, 10, 3, 9, 0), LocalDate.of(2027, 10, 2), Random(it))) }
    }

    @Test
    fun `Tageszeiten`() {
        assertEquals(listOf(DayPart.Night, DayPart.Morning, DayPart.Day, DayPart.Evening, DayPart.Night), listOf(4, 5, 10, 17, 22).map(::dayPart))
        assertEquals(Pool.NewYear, opener(LocalDateTime.of(2027, 1, 1, 9, 0), null, Random(1)))
        assertEquals(Pool.Back, opener(LocalDateTime.of(2026, 11, 18, 9, 0), LocalDate.of(2026, 11, 10), Random(1)))
    }

    @Test
    fun `wer in deinem Zug sitzt, kommt immer zuerst`() {
        val facts = GreetingFacts(rides = listOf(ride(1, "mira"), ride(2, "tarek"), ride(3, "noa")), aboard = listOf(ride(1, "mira")), hidden = emptySet(), fresh = true)
        repeat(20) {
            val told = stories(facts, "ich", noon, zone, Random(it))
            assertEquals(Pool.Aboard, told.first().pool)
            assertEquals(2, told.size)
            assertEquals(told.size, told.mapNotNull { s -> s.user?.handle }.distinct().size + told.count { s -> s.user == null })
        }
    }

    @Test
    fun `Stummgeschaltete und ich selbst kommen nicht vor`() {
        val facts = GreetingFacts(rides = listOf(ride(1, "Mira"), ride(2, "ich")), like = GreetingLike(user("mira"), "RE 5", "2026-11-18T10:00:00Z"), hidden = setOf("mira"), fresh = true)
        assertEquals(listOf(Pool.Quiet), stories(facts, "Ich", noon, zone, Random(1)).map { it.pool })
        // Solange unbekannt ist, wer stummgeschaltet ist, wird niemand genannt.
        assertEquals(listOf(Pool.Closer), stories(facts.copy(hidden = null), "Ich", noon, zone, Random(1)).map { it.pool })
    }

    @Test
    fun `dass niemand faehrt, sagt sie nur mit frischem Feed`() {
        val old = GreetingFacts(rides = listOf(ride(1, "mira", from = -600, until = -500)), hidden = emptySet())
        assertEquals(Pool.Closer, stories(old, "ich", noon, zone, Random(1)).single().pool)
        assertEquals(Pool.Quiet, stories(old.copy(fresh = true), "ich", noon, zone, Random(1)).single().pool)
    }

    @Test
    fun `die Kilometer gehoeren zum heutigen Tag`() {
        val facts = GreetingFacts(rides = listOf(ride(1, "mira", -300, -200, 120), ride(2, "mira", -150, -100, 30), ride(3, "mira", -1500, -1400, 900)), hidden = emptySet(), fresh = true)
        val far = stories(facts, "ich", noon, zone, Random(1)).first { it.pool == Pool.Far }
        assertEquals(listOf("Mira", "150"), far.args)
    }

    @Test
    fun `kein Satz wiederholt sich, solange andere frei sind`() {
        val list = List(9) { "Satz $it" }
        val said = mutableListOf<String>()
        repeat(9) { said += say(Story(Pool.Day), list, said, Random(it)).id }
        assertEquals(9, said.distinct().size)
        assertEquals(said.first(), say(Story(Pool.Day), list, said, Random(3)).id)
    }

    private fun user(handle: String) = UserSummary("trwl-$handle", handle, handle.replaceFirstChar { it.uppercase() })
    /** Zeiten in Minuten ab jetzt. */
    private fun ride(id: Long, handle: String, from: Int = -20, until: Int = 40, km: Int = 20) =
        GreetingRide(id, user(handle), "RE 5", to = "Koblenz Hbf", from = noon.epochSeconds + from * 60, until = noon.epochSeconds + until * 60, meters = km * 1000L)

    @Test
    fun `ein Anlass mit nur einem Satz wiederholt sich nicht`() {
        val now = java.time.LocalDateTime.of(2026, 12, 25, 8, 0)
        assertEquals(Pool.Christmas, Pool.Christmas.unlessWorn(1, emptyList(), now))
        assertEquals(Pool.Morning, Pool.Christmas.unlessWorn(1, listOf("Christmas-0"), now))
        assertEquals(Pool.Monday, Pool.Monday.unlessWorn(2, listOf("Monday-0"), now))
    }

    @Test
    fun `the santa hat is worn from 1 to 26 December`() {
        val worn = (0L until 365).map { LocalDate.of(2026, 1, 1).plusDays(it) }.filter(::hatOn)
        assertEquals((1..26).map { LocalDate.of(2026, 12, it) }, worn)
    }
}
