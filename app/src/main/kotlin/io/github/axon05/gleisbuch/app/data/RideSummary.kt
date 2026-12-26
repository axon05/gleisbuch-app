package io.github.axon05.gleisbuch.app.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import io.github.axon05.gleisbuch.shared.TrwlData
import io.github.axon05.gleisbuch.shared.TrwlPage
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.ktor.client.request.parameter
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Zahlen über alle Check-ins eines Kontos, soweit die App sie lesen darf. */
data class RideSummary(
    val rides: Int,
    val likes: Int,
    /** false: nach [RideSummaryRepository.MAX_PAGES] Seiten abgebrochen, die Zahlen sind "mindestens". */
    val complete: Boolean,
)

/**
 * Punkte zählen nur die letzten 7 Tage. Wer schon gefahren ist und trotzdem 0 hat, sammelt keine oder fährt gerade
 * nicht: "Inaktiv". Ein neues Konto ohne Fahrt behält seine 0.
 */
fun pointsOff(enabled: Boolean, points: Long, distance: Long): Boolean = points == 0L && (!enabled || distance > 0)

/** Fasst Check-ins zusammen. Rein, damit es ohne Netz testbar ist. */
fun summarize(statuses: List<TrwlStatus>, complete: Boolean): RideSummary {
    val unique = statuses.distinctBy { it.id }
    return RideSummary(rides = unique.size, likes = unique.sumOf { it.likes }, complete = complete)
}

/**
 * Liest die erste Seite, dann immer [atOnce] gleichzeitig, bis eine die letzte ist oder [max] erreicht ist.
 * Zurück kommen die Einträge in Reihenfolge, und ob es alle sind.
 */
suspend fun <T> readPages(max: Int, atOnce: Int, read: suspend (Int) -> TrwlPage<T>): Pair<List<T>, Boolean> = coroutineScope {
    val all = mutableListOf<T>()
    var next = 1
    while (next <= max) {
        val numbers = if (next == 1) 1..1 else next..minOf(max, next + atOnce - 1)
        for (page in numbers.map { async { read(it) } }.awaitAll()) {
            all += page.data
            if (page.links?.next == null || page.data.isEmpty()) return@coroutineScope all to true
        }
        next = numbers.last + 1
    }
    all to false
}

/**
 * Liest die Check-ins eines Kontos seitenweise und holt ihre Tags in Sammelanfragen.
 * Höchstens [MAX_PAGES] Seiten, und das Ergebnis bleibt 10 Minuten liegen: Ein Profil ist kein Grund,
 * Träwelling den Fahrplan zu zerschießen.
 */
@Singleton
class RideSummaryRepository @Inject constructor(private val traewelling: TraewellingApi) {
    private val cache = ConcurrentHashMap<String, Pair<Instant, RideSummary>>()

    /**
     * Die erste Seite allein, der Rest in Gruppen gleichzeitiger Anfragen und im Hintergrund, damit das nächste Profil nicht am Anfragelimit warten muss.
     */
    suspend fun summary(username: String, fresh: Boolean = false): RideSummary {
        val key = username.lowercase()
        val hit = cache[key]
        if (!fresh && hit != null && hit.first > Clock.System.now() - 10.minutes) return hit.second
        val (statuses, complete) = readPages(MAX_PAGES, AT_ONCE) { page(username, it) }
        return summarize(statuses, complete).also { cache[key] = Clock.System.now() to it }
    }

    /** Eine Seite; bei einem Aussetzer (kein Netz, Serverfehler) einmal nochmal. Ein Nein (403, 404) bleibt ein Nein. */
    private suspend fun page(username: String, number: Int): TrwlPage<TrwlStatus> {
        suspend fun read(): TrwlPage<TrwlStatus> = traewelling.getInBackground("/v1/user/$username/statuses") { parameter("page", number) }
        return try {
            read()
        } catch (e: TraewellingException) {
            if (e.status in 400..499) throw e
            delay(1_000)
            read()
        }
    }

    companion object {
        const val MAX_PAGES = 30
        const val AT_ONCE = 5
    }
}
