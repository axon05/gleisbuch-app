package io.github.axon05.gleisbuch.app.live

import io.github.axon05.gleisbuch.app.autopilot.progressAt
import io.github.axon05.gleisbuch.app.ui.navigation.AutopilotBadge
import android.content.Context
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoMode
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.autopilot.Followed
import io.github.axon05.gleisbuch.app.autopilot.JourneyState
import io.github.axon05.gleisbuch.app.autopilot.Leg
import io.github.axon05.gleisbuch.app.autopilot.ProgressView
import io.github.axon05.gleisbuch.app.ui.checkin.transportIcon
import io.github.axon05.gleisbuch.app.ui.posts.lineLabel
import io.github.axon05.gleisbuch.app.ui.posts.lineLook
import io.github.axon05.gleisbuch.app.ui.posts.parseTime
import io.github.axon05.gleisbuch.app.ui.posts.readableOn
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.github.axon05.gleisbuch.shared.TrwlStopover
import kotlin.time.Duration
import kotlin.time.Instant

/*
 * Was Autopilot und Check-in von Hand gemeinsam haben: der Text der Pille in der Statusleiste und der Balken darunter.
 * Beides ist eine normale Android-Live-Benachrichtigung; Samsung macht daraus Pille und Now Bar.
 */

/** So viele Zeichen zeigt die Pille sicher. Längeres lässt Android ganz weg, dann stünde nur noch das Symbol da. */
const val CHIP_MAX = 7

/** Was in der Pille steht. Text wird daraus erst mit der Sprache des Handys, siehe [chipText]. */
sealed interface Chip {
    data object Ready : Chip
    data object Finding : Chip
    /** Der Autopilot hat einen klaren Favoriten, ist aber noch nicht sicher. */
    data class Maybe(val line: String) : Chip
    data object Question : Chip
    data object Changing : Chip
    data class Minutes(val left: Long) : Chip
    /** Uhrzeit der Abfahrt, solange der Zug noch nicht fährt. */
    data class At(val time: String) : Chip
    data class Line(val name: String) : Chip
    data object Arrived : Chip
}

/** Ab diesem Anteil nennt die Pille einen Favoriten beim Namen. */
const val FAVOURITE = 0.6

fun JourneyState.chip(now: Instant): Chip = if (missed != null) Chip.Question else when (this) {
    is JourneyState.Waiting -> prospects.filter { it.ruledOut == null }.maxByOrNull { it.confidence }
        ?.takeIf { it.confidence >= FAVOURITE }?.let { Chip.Maybe(lineLabel(it.trip.departure.line)) }
        ?: if (prospects.isEmpty()) Chip.Ready else Chip.Finding
    is JourneyState.WhichTrain -> when {
        !quiet -> Chip.Question
        else -> options.filter { it.ruledOut == null }.maxByOrNull { it.confidence }
            ?.takeIf { it.confidence >= FAVOURITE }?.let { Chip.Maybe(lineLabel(it.trip.departure.line)) } ?: Chip.Finding
    }
    is JourneyState.OnTrain -> when {
        exitCheck?.visible == true -> Chip.Question
        // Ziel unbekannt: Minuten bis zur Endstation sagten nichts, also steht die Linie da.
        leg.plannedExit == null -> Chip.Line(lineLabel(leg.trip.departure.line))
        else -> leg.plannedExit.arrival?.let { Chip.Minutes(minutesUntil(it + (progress?.delay ?: Duration.ZERO), now)) }
            ?: Chip.Line(lineLabel(leg.trip.departure.line))
    }
    is JourneyState.WhichExit -> Chip.Question
    is JourneyState.Changing -> Chip.Changing
    is JourneyState.Finished -> Chip.Arrived
}

fun LiveRide.chip(now: Instant): Chip = when {
    arrived(now) -> Chip.Arrived
    now < origin.time -> Chip.At(clock(origin.time))
    else -> Chip.Minutes(minutesUntil(destination.time, now))
}

/** Aufgerundet und nie unter 0: Im Zug sind es erst null Minuten, wenn man da ist. */
fun minutesUntil(time: Instant, now: Instant): Long = ((time - now).inWholeSeconds + 59).coerceAtLeast(0) / 60

/** Der Text der Pille. Passt er nicht in [CHIP_MAX], kommt die kürzeste Form: nur der Linienname oder "1:05". */
fun chipText(context: Context, chip: Chip): String = when (chip) {
    Chip.Ready -> context.getString(R.string.live_chip_ready)
    Chip.Finding -> context.getString(R.string.live_chip_finding)
    is Chip.Maybe -> shortLine(chip.line, CHIP_MAX - 1) + "?"
    Chip.Question -> context.getString(R.string.live_chip_question)
    Chip.Changing -> context.getString(R.string.live_chip_changing)
    is Chip.Minutes -> if (chip.left < 100) context.getString(R.string.live_chip_minutes, chip.left) else hours(chip.left)
    is Chip.At -> chip.time
    is Chip.Line -> shortLine(chip.name)
    Chip.Arrived -> context.getString(R.string.live_chip_arrived)
}

/** 125 Minuten → "2:05 h". */
fun hours(minutes: Long): String = "%d:%02d h".format(minutes / 60, minutes % 60)

/** "RE 5 (10523)" → "RE 5"; was dann noch zu lang ist, verliert erst die Leerzeichen, dann das Ende. */
fun shortLine(name: String, max: Int = CHIP_MAX): String =
    lineLabel(name).let { if (it.length <= max) it else it.replace(" ", "").take(max) }

internal fun clock(time: Instant): String = io.github.axon05.gleisbuch.app.ui.posts.clockOf(time)

/** Linienfarbe für den Balken. Weiß (ICE) und Schwarz verschwänden je nach Hintergrund, dafür ein Grau. */
fun railArgb(line: String, category: String?, operator: String?, color: String?): Int {
    val argb = lineLook(line, category, operator, color, null).background.toInt()
    val light = 0.2126 * (argb shr 16 and 0xFF) + 0.7152 * (argb shr 8 and 0xFF) + 0.0722 * (argb and 0xFF)
    return if (light > 225 || light < 18) 0xFF8F979F.toInt() else argb
}

/** Mehr Abschnitte wären auf Handybreite nur noch Krümel: dann ein durchgehender Balken. */
private const val MAX_SEGMENTS = 14

/**
 * Der Balken: ein Abschnitt je Strecke zwischen zwei Halten, die Lücken dazwischen sind die Halte. Eigene Punkte setzen
 * wir nicht, Android zeigt davon höchstens vier, und ein Zug mit acht Halten sähe aus, als ließe er die Hälfte aus.
 */
fun progressStyle(context: Context, ride: LiveRide, units: Int): NotificationCompat.ProgressStyle {
    val accent = ContextCompat.getColor(context, R.color.live_accent)
    val line = ride.lineColor ?: accent
    val lengths = ride.sectionLengths().ifEmpty { listOf(1) }
    val parts = if (lengths.size > MAX_SEGMENTS) listOf(lengths.sum()) else lengths
    return NotificationCompat.ProgressStyle()
        .setStyledByProgress(true)
        .setProgressSegments(parts.map { NotificationCompat.ProgressStyle.Segment(it).setColor(line) })
        .setProgress(units.coerceIn(0, lengths.sum()))
        .setProgressTrackerIcon(
            // Beim Autopiloten fährt sein Zeichen mit, sonst das Verkehrsmittel in Linienfarbe.
            IconCompat.createWithBitmap(
                if (ride.autopilot) TrackerIcon.autopilot(context, 96)
                else TrackerIcon.bitmap(ride.category, line, readableOn(line.toLong() and 0xFFFFFFFF or 0xFF000000).toInt()),
            ),
        )
}

/** Eine mögliche Fahrt beim Erkennen, mit ihrem Anteil in Prozent. */
data class Runner(val line: String, val color: Int, val percent: Int)

/** Die Favoriten beim Erkennen, höchstens drei. Dieselbe Linie zweimal (zwei Abfahrten) zählt zusammen. */
fun List<Followed>.race(): List<Runner> = filter { it.ruledOut == null }
    .groupBy { lineLabel(it.trip.departure.line) }
    .map { (line, same) -> Runner(line, railArgb(line, same.first().trip.departure.product, null, null), Math.round(same.sumOf { it.confidence } * 100).toInt()) }
    .filter { it.percent > 0 }.sortedByDescending { it.percent }.take(3)

/** Das Rennen als geteilter Balken: jede Linie in ihrer Farbe, so breit wie ihre Wahrscheinlichkeit. */
fun raceStyle(race: List<Runner>): NotificationCompat.ProgressStyle = NotificationCompat.ProgressStyle()
    .setStyledByProgress(false)
    .setProgressSegments(race.map { NotificationCompat.ProgressStyle.Segment(it.percent).setColor(it.color) })
    .setProgress(race.sumOf { it.percent })

/** "S11 52 %   RB25 48 %", der Favorit fett. */
fun raceText(race: List<Runner>): CharSequence = SpannableStringBuilder().apply {
    race.forEachIndexed { i, r ->
        if (i > 0) append("  ·  ")
        val from = length
        append("${r.line} ${r.percent} %")
        if (i == 0) setSpan(StyleSpan(Typeface.BOLD), from, length, 0)
    }
}

/** "Autopilot · …" mit dem Namen in Signalgrün: Wer hier fährt, steht in jeder Meldung vorn. */
fun autopilotText(context: Context, rest: CharSequence?): CharSequence = SpannableStringBuilder().apply {
    append(context.getString(R.string.header_autopilot))
    setSpan(ForegroundColorSpan(ContextCompat.getColor(context, R.color.live_accent)), 0, length, 0)
    setSpan(StyleSpan(Typeface.BOLD), 0, length, 0)
    if (rest != null) append(" · ").append(rest)
}

/** "Ankunft 10:12 · +3 Min.": Verspätung in der Farbe, die sie auch in der App hat. */
fun arrivalText(context: Context, at: Instant, late: Long): CharSequence = SpannableStringBuilder().apply {
    append(context.getString(R.string.live_arrival, clock(at)))
    if (late > 0) {
        append(" · ")
        val from = length
        append(context.getString(R.string.live_late, late))
        setSpan(ForegroundColorSpan(ContextCompat.getColor(context, R.color.live_late)), from, length, 0)
        setSpan(StyleSpan(Typeface.BOLD), from, length, 0)
    }
}

/** Das Zeichen in Pille und Statusleiste: beim Autopiloten sein Kreis mit Stern, sonst das Verkehrsmittel. */
fun smallIcon(category: String?, autopilot: Boolean): IconCompat = IconCompat.createWithBitmap(
    if (autopilot) TrackerIcon.glyph("autopilot", Icons.Filled.AutoMode) else TrackerIcon.glyph("$category", transportIcon(category)),
)

/** Die Fahrt des Autopiloten in der Form der Live-Anzeige: ab dem Einstieg bis zum Ausstieg, soweit bekannt. */
fun Leg.liveRide(): LiveRide {
    val ahead = trip.ahead
    val end = plannedExit?.let { e -> ahead.indexOfFirst { it.stationId == e.stationId } }?.takeIf { it > 0 } ?: ahead.lastIndex
    var last = trip.departure.planned
    val stops = ahead.take(end + 1).mapIndexed { i, s ->
        val planned = (if (i == 0) s.departurePlanned else s.arrivalPlanned ?: s.departurePlanned) ?: last
        last = planned
        LiveStop(s.name, planned, if (i == 0) s.departureReal else s.arrivalReal, s.platform)
    }
    val d = trip.departure
    return LiveRide(d.line, d.product, io.github.axon05.gleisbuch.app.ui.autopilot.lineColor(d.line).let { (it.value shr 32).toInt() }, stops, autopilot = true, openEnd = plannedExit == null)
}

/** Fortschritt in den Einheiten von [sectionLengths], aber nach dem Standort statt nach der Uhr. [board]: Einstieg in der ganzen Fahrt. */
fun LiveRide.unitsAt(view: ProgressView, board: Int): Int {
    val lengths = sectionLengths()
    val i = (view.prev - board).coerceIn(0, lengths.size)
    return lengths.take(i).sum() + if (i < lengths.size && view.next > view.prev) (lengths[i] * view.fraction).toInt() else 0
}

private fun TrwlStopover.live(first: Boolean): LiveStop? {
    val planned = parseTime(if (first) departurePlanned ?: arrivalPlanned else arrivalPlanned ?: departurePlanned) ?: return null
    val real = parseTime(if (first) departureReal else arrivalReal)
    val track = if (first) departurePlatformReal ?: departurePlatformPlanned else arrivalPlatformReal ?: arrivalPlatformPlanned
    return LiveStop(station.name, planned, real, track ?: platform, if (first) departurePlatformPlanned else arrivalPlatformPlanned)
}

/**
 * Ein Check-in als laufende Fahrt. [all] sind alle Halte des Zuges; gezeigt wird nur der eigene Abschnitt. Fehlen sie
 * oder passen sie nicht, reichen Ein- und Ausstieg. null, wenn nicht einmal die Zeiten haben.
 */
fun TrwlStatus.liveRide(all: List<TrwlStopover> = emptyList()): LiveRide? {
    val c = checkin
    val from = all.indexOfFirst { it.station.id == c.origin.station.id && it.departurePlanned == c.origin.departurePlanned }
        .takeIf { it >= 0 } ?: all.indexOfFirst { it.station.id == c.origin.station.id }
    val to = if (from < 0) -1 else (from + 1..all.lastIndex).firstOrNull { all[it].station.id == c.destination.station.id } ?: -1
    val own = if (from >= 0 && to > from) all.subList(from, to + 1).filterIndexed { i, s -> i == 0 || i == to - from || !s.cancelled }
        else listOf(c.origin, c.destination)
    val stops = own.mapIndexedNotNull { i, s -> s.live(i == 0) }
    if (stops.size < 2) return null
    return LiveRide(
        lineLabel(c.lineName), c.category, railArgb(c.lineName, c.category, c.operator?.name, c.routeColor), stops,
        c.operator?.name, c.routeColor, points = c.points, distanceKm = c.distance / 1000.0,
    )
}

/** Der Zustand für den Autopilot-Knopf. [now] ist die Uhr des Autopiloten. */
fun JourneyState?.badge(now: Instant): AutopilotBadge = when (this) {
    null, is JourneyState.Finished -> AutopilotBadge.Idle
    is JourneyState.WhichExit -> AutopilotBadge.Asking
    is JourneyState.WhichTrain -> if (quiet) AutopilotBadge.Listening else AutopilotBadge.Asking
    is JourneyState.Waiting, is JourneyState.Changing -> if (missed != null) AutopilotBadge.Asking else AutopilotBadge.Listening
    is JourneyState.OnTrain -> if (exitCheck?.visible == true) AutopilotBadge.Asking else leg.liveRide().let { ride ->
        // Bis zum nächsten Halt: Wo man aussteigt, weiß der Autopilot unterwegs meistens nicht.
        val view = leg.trip.progressAt(progress, now)
        AutopilotBadge.Riding(
            ride.line, ride.lineColor ?: 0xFF5F6B7A.toInt(),
            view.fraction.coerceIn(0f, 1f),
            view.arrival?.let { minutesUntil(it, now).toInt() },
        )
    }
}
