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
data class MotionSample(
    val time: Instant,
    val vibration: Double,
    /** Wie gleichmäßig das Rütteln im Takt von Schritten kommt, 0 bis 1 (siehe [StepRhythm]). Null: nicht gemessen. */
    val rhythm: Double? = null,
) {
    /** Geht da jemand? Stark rüttelt auch ein Handy in der Hand oder ein ruckelnder Zug, aber nur Schritte haben Takt. */
    fun strides(walkAbove: Double): Boolean = vibration >= walkAbove && (rhythm == null || rhythm >= StepRhythm.STEADY)
}

/**
 * Sucht den Takt im Rütteln: Schritte kommen alle 0,35 bis 0,75 s wieder, ein Schlag in der Weiche oder ein Daumen auf
 * dem Bildschirm nicht. Gerechnet wird, wie ähnlich sich die letzten [WINDOW] Messwerte um einen Schritt verschoben sind.
 */
class StepRhythm {
    private val recent = ArrayDeque<Pair<Double, Double>>()

    /** Nimmt einen Messwert: Zeit in Sekunden und Betrag der Beschleunigung ohne Schwerkraft. */
    fun add(seconds: Double, strength: Double) {
        recent.addLast(seconds to strength)
        while (recent.last().first - recent.first().first > WINDOW) recent.removeFirst()
    }

    /** 0 bis 1, null solange das Fenster nicht voll ist. */
    fun score(): Double? {
        val span = if (recent.isEmpty()) 0.0 else recent.last().first - recent.first().first
        if (recent.size < MIN_SAMPLES || span < WINDOW * 0.8) return null
        val step = span / (recent.size - 1)
        val mean = recent.sumOf { it.second } / recent.size
        val x = DoubleArray(recent.size) { recent[it].second - mean }
        val power = x.sumOf { it * it } / x.size
        if (power < 1e-6) return 0.0
        fun alike(lag: Int): Double {
            if (lag < 1 || lag >= x.size) return 0.0
            var sum = 0.0
            for (i in lag until x.size) sum += x[i] * x[i - lag]
            return sum / (x.size - lag) / power
        }
        val from = (FASTEST / step).toInt().coerceAtLeast(2)
        val to = (SLOWEST / step).toInt()
        // Nur ein echter Gipfel zählt: Langsames Schaukeln ist sich bei jeder kleinen Verschiebung ähnlich.
        return (from..to).filter { alike(it) >= alike(it - 1) && alike(it) >= alike(it + 1) }.maxOfOrNull { alike(it) }?.coerceIn(0.0, 1.0) ?: 0.0
    }

    companion object {
        /** So lang ist das Fenster in Sekunden: gut sechs Schritte. */
        const val WINDOW = 4.0
        const val STEADY = 0.35
        private const val MIN_SAMPLES = 40
        private const val FASTEST = 0.35
        private const val SLOWEST = 0.75
    }
}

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
        walkRun = if (sample.strides(walkAbove)) walkRun + 1 else 0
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
        recent.addLast(sample.strides(walkAbove))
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
        val rhythm = StepRhythm()
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val (x, y, z) = Triple(e.values[0], e.values[1], e.values[2])
                sum += (x * x + y * y + z * z).toDouble()
                n++
                rhythm.add(e.timestamp / 1e9, sqrt((x * x + y * y + z * z).toDouble()))
                if (windowStart == 0L) windowStart = e.timestamp
                if (e.timestamp - windowStart >= 1_000_000_000L) {
                    // Gebündelt geliefert: die Zeit des Messwerts, nicht die der Zustellung.
                    val ago = (android.os.SystemClock.elapsedRealtimeNanos() - e.timestamp).coerceAtLeast(0L)
                    trySend(MotionSample(clock() - (ago / 1_000_000L).milliseconds, sqrt(sum / n), rhythm.score()))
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
