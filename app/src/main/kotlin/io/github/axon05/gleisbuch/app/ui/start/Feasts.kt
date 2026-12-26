package io.github.axon05.gleisbuch.app.ui.start

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import java.time.temporal.TemporalAdjusters

/** Was an diesem Tag besonders ist, alles gerechnet und ohne Netz. Gedenktage ohne Gruß fehlen mit Absicht. */
internal fun feasts(d: LocalDate): List<Pool> = when {
    // Der CSD teilt seinen Tag mit keinem anderen Anlass.
    d.monthValue == 6 && d.dayOfMonth == 28 -> listOf(Pool.Pride)
    else -> others(d)
}

private fun others(d: LocalDate): List<Pool> = buildList {
    val easter = easter(d.year)
    fun on(date: LocalDate, pool: Pool) { if (d == date) add(pool) }
    fun day(month: Int, day: Int, pool: Pool) { if (d.monthValue == month && d.dayOfMonth == day) add(pool) }
    fun lastSunday(month: Int) = LocalDate.of(d.year, month, 1).with(TemporalAdjusters.lastInMonth(DayOfWeek.SUNDAY))
    day(1, 1, Pool.NewYear); day(1, 6, Pool.Kings); day(2, 14, Pool.Valentine); day(2, 29, Pool.Leap); day(3, 8, Pool.Women); day(4, 1, Pool.April)
    on(easter.minusDays(48), Pool.Carnival); on(easter.minusDays(47), Pool.Carnival)
    on(easter.minusDays(2), Pool.GoodFriday); on(easter, Pool.Easter); on(easter.plusDays(1), Pool.Easter)
    day(5, 1, Pool.Labour); on(LocalDate.of(d.year, 5, 1).with(TemporalAdjusters.dayOfWeekInMonth(2, DayOfWeek.SUNDAY)), Pool.Mothers)
    on(easter.plusDays(39), Pool.Ascension); on(easter.plusDays(49), Pool.Pentecost); on(easter.plusDays(50), Pool.Pentecost); on(easter.plusDays(60), Pool.Corpus)
    // Im Juni und Juli ist samstags fast immer irgendwo CSD. Welche Stadt dran ist, wechselt jedes Jahr, deshalb nennt der Satz keine.
    if (d.monthValue in 6..7 && d.dayOfWeek == DayOfWeek.SATURDAY) add(Pool.PrideSeason)
    day(3, 31, Pool.TransDay); day(5, 17, Pool.Idahobit); day(10, 11, Pool.ComingOut)
    day(10, 3, Pool.October); day(10, 31, Pool.Halloween); day(11, 1, Pool.AllSaints)
    on(lastSunday(3), Pool.ClockOn); on(lastSunday(10), Pool.ClockOff)
    day(12, 6, Pool.Nicholas); day(12, 7, Pool.Railway)
    // Der vierte Advent ist der letzte Sonntag vor dem 25. Dezember; an Heiligabend geht der vor.
    val fourth = LocalDate.of(d.year, 12, 25).with(TemporalAdjusters.previous(DayOfWeek.SUNDAY))
    for (w in 0L..3L) if (fourth.minusWeeks(w).dayOfMonth != 24) on(fourth.minusWeeks(w), Pool.Advent)
    // In Europa wechselt der Fahrplan in der Nacht nach dem zweiten Samstag im Dezember.
    on(LocalDate.of(d.year, 12, 1).with(TemporalAdjusters.dayOfWeekInMonth(2, DayOfWeek.SATURDAY)).plusDays(1), Pool.Timetable)
    day(12, 24, Pool.ChristmasEve); day(12, 25, Pool.Christmas); day(12, 26, Pool.Christmas); day(12, 31, Pool.NewYearsEve)
    on(hanukkah(d.year), Pool.Hanukkah)
    // Bus und Bahn
    day(9, 27, Pool.Rail1825)
    day(1, 10, Pool.Rail1863)
    day(5, 10, Pool.Rail1869)
    day(5, 31, Pool.Rail1879)
    day(5, 16, Pool.Rail1881)
    day(10, 4, Pool.Rail1883)
    day(3, 18, Pool.Rail1895)
    day(3, 1, Pool.Rail1901)
    day(2, 15, Pool.Rail1902)
    day(8, 8, Pool.Rail1924)
    day(10, 1, Pool.Rail1964)
    day(9, 22, Pool.Rail1981)
    day(6, 2, Pool.Rail1991)
    day(5, 6, Pool.Rail1994)
    day(4, 3, Pool.Rail2007)
    day(6, 1, Pool.Rail2016)
    day(9, 26, Pool.Rail1971)
    day(8, 1, Pool.Rail2002)
    day(5, 28, Pool.Rail2006)
    day(12, 10, Pool.Rail2017)
    // Nach dem vorausberechneten Kalender; je nach Mondsichtung feiern manche einen Tag früher oder später.
    runCatching { HijrahDate.from(d) }.getOrNull()?.let {
        val month = it.get(ChronoField.MONTH_OF_YEAR); val day = it.get(ChronoField.DAY_OF_MONTH)
        if (month == 10 && day == 1) add(Pool.EidFitr)
        if (month == 12 && day == 10) add(Pool.EidAdha)
    }
}

/** Wie viele Kerzen brennen und wie viele es sind. Bei der Zeitumstellung sagt die erste Zahl nur, ob die Uhr vorgeht. */
internal fun candles(feast: Pool?, d: LocalDate): Pair<Int, Int> = when (feast) {
    // Der vierte Advent liegt zwischen dem 18. und 24. Dezember, jeder davor sieben Tage früher.
    Pool.Advent -> 4 - (java.time.temporal.ChronoUnit.DAYS.between(d, LocalDate.of(d.year, 12, 24)) / 7).toInt() to 4
    // Alle brennen: Das Bild steht für das ganze Fest. Die mittlere Kerze ist die, mit der man die anderen anzündet.
    Pool.Hanukkah -> 9 to 9
    Pool.ClockOn -> 1 to 0
    else -> 6 to 6
}

/** Ostersonntag, gregorianisch. */
internal fun easter(year: Int): LocalDate {
    val a = year % 19; val b = year / 100; val c = year % 100
    val h = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30
    val l = (32 + 2 * (b % 4) + 2 * (c / 4) - h - c % 4) % 7
    val n = h + l - 7 * ((a + 11 * h + 22 * l) / 451) + 114
    return LocalDate.of(year, n / 31, n % 31 + 1)
}

/** Der erste Tag von Chanukka (25. Kislew) in diesem Jahr; das erste Licht brennt am Abend davor. */
internal fun hanukkah(year: Int): LocalDate {
    fun elapsed(y: Int): Long {
        val months = (235L * y - 234) / 19
        val day = 29 * months + (12_084 + 13_753 * months) / 25_920
        return if (3 * (day + 1) % 7 < 3) day + 1 else day
    }
    fun newYear(y: Int): Long {
        val before = elapsed(y - 1); val here = elapsed(y); val after = elapsed(y + 1)
        return here + if (after - here == 356L) 2 else if (here - before == 382L) 1 else 0
    }
    val y = year + 3761
    val long = (newYear(y + 1) - newYear(y)) % 10 == 5L
    return LocalDate.ofEpochDay(newYear(y) - 1_373_427 - 719_163).plusDays(if (long) 84 else 83)
}

/** Vom 1. bis zum 26. Dezember trägt dein Profilbild im Film eine Weihnachtsmütze. */
internal fun hatOn(date: LocalDate): Boolean = date.monthValue == 12 && date.dayOfMonth <= 26
