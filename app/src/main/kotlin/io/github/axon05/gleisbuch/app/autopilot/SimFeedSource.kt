package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow

/**
 * Ortungen direkt vom Simulator, ohne Umweg über Androids Ortungsdienst. Der liefert höchstens alle paar echten
 * Sekunden, im Zeitraffer 1000x also eine Ortung pro Stunde Fahrt. Genommen wird trotzdem nur, was der Autopilot
 * auch in echt anfordern würde: eine Ortung je Takt des [plan], gemessen in Simulationszeit.
 */
class SimFeedSource(private val feed: SharedFlow<Fix>, private val plan: StateFlow<SamplingRequest>) : LocationSource {
    override fun fixes(): Flow<Fix> = flow {
        var last: kotlin.time.Instant? = null
        feed.collect { f ->
            val prev = last
            // 10 % Spielraum: Ein Takt von 5 s heißt nicht, dass die Ortung mit 4,9 s verloren ist.
            if (prev == null || f.time < prev || f.time - prev >= plan.value.interval * 0.9) {
                last = f.time
                emit(f)
            }
        }
    }
}
