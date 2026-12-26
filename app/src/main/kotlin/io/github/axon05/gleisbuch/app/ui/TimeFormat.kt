package io.github.axon05.gleisbuch.app.ui

import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.axon05.gleisbuch.app.R
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.time.toJavaInstant

/**
 * "Gerade eben", "vor 5 Minuten", "gestern" … in der Sprache des Geräts.
 * Relativ zur Echtzeit, nicht zur Fahrplanzeit.
 */
@Composable
fun Instant.relativeToNow(now: Instant = Clock.System.now()): String {
    // Unter einer Minute klingt "vor 0 Minuten" nach Verspätungsanzeige. Dann lieber "Gerade eben".
    if ((now - this).inWholeSeconds in 0..59) return stringResource(R.string.just_now).replaceFirstChar { it.lowercase() }
    return DateUtils.getRelativeTimeSpanString(
        toEpochMilliseconds(),
        now.toEpochMilliseconds(),
        DateUtils.MINUTE_IN_MILLIS,
    ).toString().let { text ->
        // Android schreibt "Vor 3 Tagen" groß; mitten in der Zeile gehört es klein. Nach einer Woche steht dort ein Datum.
        if ((now - this).inWholeDays < 7) text.replaceFirstChar { it.lowercase() } else text
    }
}

/** Datum und Uhrzeit in der Zeitzone und Schreibweise des Geräts, z. B. "22.12.2026, 14:20". */
fun Instant.formatDateTime(): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .format(toJavaInstant().atZone(ZoneId.systemDefault()))
