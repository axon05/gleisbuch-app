package io.github.axon05.gleisbuch.app.autopilot

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlin.math.sqrt
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Eine Sekunde Bewegung, wie der Beschleunigungssensor sie spürt: [vibration] ist das Rütteln (Effektivwert der
 * Beschleunigung ohne Schwerkraft, m/s²). Im fahrenden Zug rüttelt es, im stehenden kaum, beim Gehen sehr.
 */
data class MotionSample(val time: Instant, val vibration: Double)

/**
 * Zählt Halte ohne GPS: fahren, stehen, wieder fahren. Ein Halt zählt, wenn das Fahrzeug vorher
 * mindestens [minRide] gefahren ist, dann [minStand] bis [maxStand] stand und danach wieder fährt. Wer aufsteht und
 * geht (starkes Rütteln), ist kein Halt: Dann fängt das Zählen von vorne an.
 */
class StopCounter(
    private val standBelow: Double = 0.12,
    private val rideAbove: Double = 0.18,
    private val walkAbove: Double = 1.0,
    private val minRide: Duration = 20.seconds,
    private val minStand: Duration = 8.seconds,
    private val maxStand: Duration = 150.seconds,
) {
    private enum class Phase { Unknown, Riding, Standing }

    private var phase = Phase.Unknown
    private var since: Instant? = null
    private var rodeFor: Duration = Duration.ZERO
    private var standFrom: Instant? = null
    private var walkRun = 0
    private val walkConfirm = 3

    /** Nimmt eine Sekunde Bewegung; meldet einen Halt (von, bis), sobald das Fahrzeug danach wieder fährt. */
    fun onSample(sample: MotionSample): Pair<Instant, Instant>? {
        // Ein einzelner Schlag (Anfahrruck, Weiche, Tasche gegen die Tür) ist noch kein Spaziergang: Erst einige Sekunden
        // am Stück starkes Rütteln heißen Gehen. Bis dahin zählt der Schlag beim Fahren als Fahren; im Stand wartet er ab,
        // ob jemand aussteigt: Wer losläuft, beendet keinen Halt, er verlässt ihn.
        walkRun = if (sample.vibration >= walkAbove) walkRun + 1 else 0
        if (sample.vibration >= walkAbove && walkRun < walkConfirm && phase == Phase.Standing) return null
        val s = if (sample.vibration >= walkAbove && walkRun < walkConfirm) sample.copy(vibration = rideAbove + 0.01) else sample
        if (s.vibration >= walkAbove) {
            // Gehen oder in der Hand geschüttelt: kein Fahrzeug, kein Halt. Neu anfangen.
            phase = Phase.Unknown
            since = null
            rodeFor = Duration.ZERO
            standFrom = null
            return null
        }
        return when (phase) {
            Phase.Unknown, Phase.Riding -> {
                if (s.vibration > rideAbove) {
                    if (phase != Phase.Riding) { phase = Phase.Riding; since = s.time }
                    null
                } else if (s.vibration < standBelow) {
                    rodeFor = if (phase == Phase.Riding) s.time - (since ?: s.time) else Duration.ZERO
                    phase = Phase.Standing
                    standFrom = s.time
                    null
                } else null
            }
            Phase.Standing -> {
                if (s.vibration <= rideAbove) return null
                val from = standFrom ?: s.time
                val stood = s.time - from
                phase = Phase.Riding
                since = s.time
                standFrom = null
                if (rodeFor >= minRide && stood >= minStand && stood <= maxStand) from to s.time else null
            }
        }
    }
}

/** Schritte aus demselben Rütteln: fünf der letzten acht Sekunden stark, dann höchstens alle fünf Sekunden eine Meldung. */
class StepSense(private val walkAbove: Double = 1.0) {
    private val recent = ArrayDeque<Boolean>()
    private var said: Instant? = null

    fun onSample(sample: MotionSample): Boolean {
        recent.addLast(sample.vibration >= walkAbove)
        while (recent.size > 8) recent.removeFirst()
        if (recent.count { it } < 5 || said?.let { sample.time - it < 5.seconds } == true) return false
        said = sample.time
        return true
    }
}

/**
 * Echte Sensordaten: lineare Beschleunigung (ohne Schwerkraft), zu einem Wert pro Sekunde verdichtet. Läuft nur,
 * solange jemand zuhört, also nur während einer Fahrt. Ohne Sensor kommt nichts; dann zählt eben nur das GPS.
 */
class SensorMotionSource(private val context: Context, private val clock: () -> Instant = { Clock.System.now() }) {
    fun samples(): Flow<MotionSample> = callbackFlow {
        val manager = context.getSystemService(SensorManager::class.java)
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        if (manager == null || sensor == null) {
            close()
            return@callbackFlow
        }
        var sum = 0.0
        var n = 0
        var windowStart = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val (x, y, z) = Triple(e.values[0], e.values[1], e.values[2])
                sum += (x * x + y * y + z * z).toDouble()
                n++
                if (windowStart == 0L) windowStart = e.timestamp
                if (e.timestamp - windowStart >= 1_000_000_000L) {
                    // Gebündelt geliefert: die Zeit des Messwerts, nicht die der Zustellung.
                    val ago = (android.os.SystemClock.elapsedRealtimeNanos() - e.timestamp).coerceAtLeast(0L)
                    trySend(MotionSample(clock() - (ago / 1_000_000L).milliseconds, sqrt(sum / n)))
                    sum = 0.0
                    n = 0
                    windowStart = e.timestamp
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        // 20 Hz reicht zum Spüren von Bremsen und Anfahren; gebündelt alle 5 s, damit der Prozessor schlafen darf.
        manager.registerListener(listener, sensor, 50_000, 5_000_000)
        awaitClose { manager.unregisterListener(listener) }
    }
}
