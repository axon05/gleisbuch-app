package io.github.axon05.gleisbuch.app.data

import io.github.axon05.gleisbuch.app.ui.posts.parseTime
import io.github.axon05.gleisbuch.shared.TrwlData
import io.github.axon05.gleisbuch.shared.TrwlLightUser
import io.github.axon05.gleisbuch.shared.TrwlPage
import io.github.axon05.gleisbuch.shared.TrwlStatus
import io.ktor.client.request.parameter
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Jemand, der mit dir im selben Zug saß: wie oft, und deine letzte gemeinsame Fahrt. */
data class FellowRider(val user: TrwlLightUser, val rides: Int, val last: TrwlStatus)

/** Saßen beide zur selben Zeit im Zug? Dieselbe Fahrt allein reicht nicht: Der eine steigt oft aus, bevor der andere einsteigt. */
fun together(mine: TrwlStatus, other: TrwlStatus): Boolean {
    fun TrwlStatus.from() = checkin.origin.let { parseTime(it.departurePlanned ?: it.arrivalPlanned) }
    fun TrwlStatus.to() = checkin.destination.let { parseTime(it.arrivalPlanned ?: it.departurePlanned) }
    val start = maxOf(mine.from() ?: return false, other.from() ?: return false)
    val end = minOf(mine.to() ?: return false, other.to() ?: return false)
    return start < end
}

/** Aus eigenen Fahrten und den Check-ins darin: jede Person einmal, die jüngste Begegnung zuerst. [rides] ist neu nach alt. */
fun companions(rides: List<Pair<TrwlStatus, List<TrwlStatus>>>): List<FellowRider> =
    rides.flatMap { (mine, others) -> others.filter { it.user.id != mine.user.id && together(mine, it) }.distinctBy { it.user.id }.map { it.user to mine } }
        .groupBy { it.first.id }.values.map { met -> FellowRider(met.first().first, met.size, met.first().second) }

/** Wer in den letzten eigenen Fahrten mit im Zug saß. Träwelling sagt das nur Fahrt für Fahrt, deshalb kommt die Liste nach und nach. */
@Singleton
class CompanionRepository @Inject constructor(private val traewelling: TraewellingApi, private val sessions: SessionStore) {
    /** Eine beendete Fahrt bekommt kaum noch neue Mitfahrende; einmal fragen reicht, bis die App neu startet. */
    private val known = ConcurrentHashMap<Long, List<TrwlStatus>>()

    fun recent(): Flow<List<FellowRider>> = flow {
        val handle = sessions.session.first()?.user?.handle ?: return@flow
        val mine = traewelling.get<TrwlPage<TrwlStatus>>("/v1/user/$handle/statuses").data.toMutableList()
        runCatching { traewelling.getInBackground<TrwlPage<TrwlStatus>>("/v1/user/$handle/statuses") { parameter("page", 2) }.data }.onSuccess { mine += it }
        val rides = mine.distinctBy { it.id }.filter { it.checkin.tripUuid != null }.take(RIDES)
        for (chunk in rides.chunked(AT_ONCE)) {
            coroutineScope { chunk.filter { !known.containsKey(it.id) }.map { async { load(it) } }.awaitAll() }
            emit(companions(rides.mapNotNull { r -> known[r.id]?.let { r to it } }))
        }
    }

    private suspend fun load(ride: TrwlStatus) {
        runCatching { traewelling.getInBackground<TrwlData<List<TrwlStatus>>>("/v1/trips/${ride.checkin.tripUuid}/statuses").data }.onSuccess { known[ride.id] = it }
    }

    private companion object {
        const val RIDES = 30
        const val AT_ONCE = 5
    }
}
