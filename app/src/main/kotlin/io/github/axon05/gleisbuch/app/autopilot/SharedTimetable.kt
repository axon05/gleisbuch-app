package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Sparsam fragen: ein Zwischenspeicher für alle Fahrten dieses App-Laufs, vor der eigentlichen Fahrplanquelle.
 *
 * - Halte und Bahnsteige ändern sich kaum: einen Tag lang gültig.
 * - Abfahrten je Halt und 5-Minuten-Fenster, Fahrtverläufe je Fahrt: nahe an jetzt zwei Minuten (Verspätungen ändern
 *   sich), weiter weg eine halbe Stunde.
 * - Dieselbe Frage zweimal gleichzeitig geht nur einmal raus.
 * - Zwei Budgets in echter Zeit: Wichtiges wartet nie, nur eine harte Grenze ([hardPerMinute], knapp unter dem
 *   Limit von Träwelling) bremst. Nebensachen ([background], etwa mögliche Anschlüsse) haben ein eigenes kleines Budget
 *   ([softPerMinute]) und verzichten, wenn es leer ist, statt die wichtigen Fragen warten zu lassen. Vorher galt ein
 *   gemeinsames Budget von 30 pro Minute: Nach dem Start war es leer, und die App stand am Bahnsteig wie ein Zug ohne
 *   Fahrdienstleiter.
 *
 * Die Zeit für "nahe an jetzt" kommt von [now]: im Simulator die Simulationszeit, sonst die echte.
 */
class SharedTimetable(
    private val inner: Timetable,
    private val now: () -> Instant,
    private val hardPerMinute: Int = 80,
    private val softPerMinute: Int = 20,
) : Timetable {
    private class Entry(val value: Any?, val until: Instant)

    private val entries = ConcurrentHashMap<String, Entry>()
    private val flying = ConcurrentHashMap<String, CompletableDeferred<Any?>>()

    // Budgets als Eimer mit Marken: füllen sich gleichmäßig nach, in echter Zeit (schützt Träwelling, nicht die Uhr).
    private var hard = hardPerMinute.toDouble()
    private var soft = softPerMinute.toDouble()
    private var refilled = System.nanoTime()
    private val lock = Any()

    var hits = 0; private set
    var asked = 0; private set
    var skipped = 0; private set
    private var lastStats = 0L

    /** Dieselbe Quelle, aber nachrangig: lieber nichts oder Altes als das Budget der wichtigen Fragen aufbrauchen. */
    val background: Timetable = object : Timetable {
        override suspend fun stationsNear(p: LatLon, radiusM: Double) = stations(p, radiusM, low = true)
        override suspend fun departures(station: StationArea, around: Instant) = board(station, around, low = true)
        override suspend fun trip(station: StationArea, departure: BoardDeparture) = journey(station, departure, low = true)
        override suspend fun platforms(station: StationArea) = this@SharedTimetable.platforms(station)
    }

    override suspend fun stationsNear(p: LatLon, radiusM: Double) = stations(p, radiusM, low = false)
    override suspend fun departures(station: StationArea, around: Instant) = board(station, around, low = false)
    override suspend fun trip(station: StationArea, departure: BoardDeparture) = journey(station, departure, low = false)

    /** Immer neu gefragt, aber mit einer Marke aus dem harten Budget. */
    override suspend fun refresh(trip: CandidateTrip): List<TripStop>? {
        if (!take(low = false)) return null
        asked++
        return inner.refresh(trip)
    }

    override suspend fun platforms(station: StationArea): Map<String, LatLon> =
        cached("platforms/${station.id}", 1.days, low = true, empty = emptyMap()) { inner.platforms(station) }

    private suspend fun stations(p: LatLon, radiusM: Double, low: Boolean): List<StationArea> {
        // Auf etwa 50 m gerundet: Wer am Bahnsteig auf und ab geht, fragt nicht jedes Mal neu.
        val key = "near/${Math.round(p.lat * 2000)}/${Math.round(p.lon * 1300)}/${radiusM.toInt()}"
        return cached(key, 1.days, low, emptyList()) { inner.stationsNear(p, radiusM) }
    }

    private suspend fun board(station: StationArea, around: Instant, low: Boolean): List<BoardDeparture> {
        val key = "board/${station.id}/${around.epochSeconds / 300}"
        return cached(key, fresh(around), low, emptyList()) { inner.departures(station, around) }
    }

    private suspend fun journey(station: StationArea, departure: BoardDeparture, low: Boolean): CandidateTrip? =
        cached("trip/${station.id}/${departure.id}", fresh(departure.time), low, null) { inner.trip(station, departure) }

    /** Wie lange gilt eine Antwort über [at]: nahe an jetzt kurz (Echtzeit), sonst länger. */
    private fun fresh(at: Instant): Duration = if ((at - now()).absoluteValue < 2.hours) 2.minutes else 30.minutes

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> cached(key: String, ttl: Duration, low: Boolean, empty: T, load: suspend () -> T): T {
        val t = now()
        val hit = entries[key]
        if (hit != null && hit.until > t) {
            hits++
            return hit.value as T
        }
        flying[key]?.let { return it.await() as T }
        if (!take(low)) {
            skipped++
            stats()
            return (hit?.value as T?) ?: empty
        }
        val mine = CompletableDeferred<Any?>()
        val other = flying.putIfAbsent(key, mine)
        if (other != null) return other.await() as T
        return try {
            asked++
            val v = load()
            entries[key] = Entry(v, now() + ttl)
            mine.complete(v)
            v
        } catch (e: Throwable) {
            mine.completeExceptionally(e)
            throw e
        } finally {
            flying.remove(key)
            stats()
        }
    }

    /**
     * Eine Marke nehmen. Wichtiges braucht nur eine harte Marke (wartet höchstens, wenn 80 pro Minute erreicht sind).
     * Nebensachen brauchen eine weiche Marke und lassen der harten Grenze die Hälfte für das Wichtige.
     */
    private suspend fun take(low: Boolean): Boolean {
        repeat(40) {
            synchronized(lock) {
                val n = System.nanoTime()
                val minutes = (n - refilled) / 60e9
                hard = minOf(hardPerMinute.toDouble(), hard + minutes * hardPerMinute)
                soft = minOf(softPerMinute.toDouble(), soft + minutes * softPerMinute)
                refilled = n
                if (low) {
                    if (soft < 1 || hard < hardPerMinute / 2.0) return false
                    soft -= 1
                    hard -= 1
                    return true
                }
                if (hard >= 1) {
                    hard -= 1
                    return true
                }
            }
            delay(250)
        }
        return false
    }

    private fun stats() {
        val n = System.currentTimeMillis()
        if (n - lastStats < 60_000) return
        lastStats = n
        Trace.event("timetable.stats", "asked" to asked, "hits" to hits, "skipped" to skipped, "entries" to entries.size,
            "hard" to synchronized(lock) { hard.toInt() }, "soft" to synchronized(lock) { soft.toInt() })
    }
}
