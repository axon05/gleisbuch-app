package io.github.axon05.gleisbuch.app.data

import io.github.axon05.gleisbuch.shared.Page
import io.github.axon05.gleisbuch.shared.TrwlPage
import io.github.axon05.gleisbuch.shared.TrwlStatus
import kotlin.time.Instant

/** Ein Eintrag der Zeitleiste: eine Fahrt aus Träwelling. */
sealed interface FeedItem {
    val key: String
    val time: Instant

    data class Ride(val status: TrwlStatus) : FeedItem {
        override val key get() = "ride-${status.id}"
        /** Abfahrt, wie sie war; sonst wie geplant; sonst wann eingecheckt wurde. */
        override val time: Instant = with(status.checkin.origin) {
            (departureReal ?: departurePlanned)?.let { runCatching { Instant.parse(it) }.getOrNull() }
        } ?: runCatching { Instant.parse(status.createdAt) }.getOrElse { Instant.DISTANT_PAST }
    }
}

/**
 * Blättert durch die Fahrten von Träwelling und gibt sie in Portionen heraus. Verschiebt sich dort etwas zwischen
 * zwei Seiten, kommt keine Fahrt doppelt an.
 */
class Timeline(
    private val rides: suspend (page: Int) -> TrwlPage<TrwlStatus>,
    private val pageSize: Int = 15,
) {
    private val buffer = ArrayDeque<FeedItem.Ride>()
    private var next = 1
    private var done = false
    private val seen = HashSet<Long>()

    /** [cursor] null = von vorn. Sonst weiter, wo die letzte Seite aufgehört hat (der Wert selbst ist egal). */
    suspend fun load(cursor: String?): Page<FeedItem> {
        if (cursor == null) {
            buffer.clear(); seen.clear()
            next = 1; done = false
        }
        val out = ArrayList<FeedItem>()
        while (out.size < pageSize) {
            if (buffer.isEmpty() && !done) fetch(first = cursor == null && out.isEmpty())
            out += buffer.removeFirstOrNull() ?: break
        }
        return Page(out, if (buffer.isNotEmpty() || !done) "more" else null)
    }

    private suspend fun fetch(first: Boolean) {
        val page = try {
            rides(next)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            DebugLog.w("timeline", "Träwelling page $next failed", e)
            // Ganz am Anfang ist das ein Fehler, den man sehen soll; später endet die Liste einfach hier.
            if (first) throw e
            done = true
            return
        }
        val fresh = page.data.filter { seen.add(it.id) }
        DebugLog.d("timeline", "rides page $next: ${page.data.size} (${fresh.size} new), next=${page.links?.next != null}")
        buffer.addAll(fresh.map { FeedItem.Ride(it) }.sortedByDescending { it.time })
        next++
        // Nichts Neues auf der Seite: Träwelling blättert nicht weiter, wir auch nicht. Sonst Endlosschleife.
        done = page.links?.next == null || fresh.isEmpty()
    }
}
