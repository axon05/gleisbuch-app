package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlin.time.Duration

/**
 * Woher der Autopilot seine Positionen bekommt. Alles im Autopiloten liest nur hier, nie direkt bei Android:
 * So kann eine aufgezeichnete oder künstliche Fahrt dieselbe Erkennung durchlaufen wie eine echte.
 */
interface LocationSource {
    /** Ortungen in zeitlicher Reihenfolge, solange jemand zuhört. */
    fun fixes(): Flow<Fix>
}

/**
 * Spielt eine fertige Spur ab, [speed]-fach schneller als echt (1 = Echtzeit).
 * [pause] ist austauschbar, damit Tests nicht wirklich warten müssen.
 */
class SimulatedLocationSource(
    private val track: List<Fix>,
    private val speed: Double = 1.0,
    private val pause: suspend (Duration) -> Unit = { delay(it) },
) : LocationSource {
    init {
        require(speed > 0) { "speed must be positive" }
    }

    override fun fixes(): Flow<Fix> = flow {
        var previous: Fix? = null
        for (fix in track) {
            previous?.let { pause((fix.time - it.time) / speed) }
            emit(fix)
            previous = fix
        }
    }
}
