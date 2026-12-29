package io.github.axon05.gleisbuch.app.autopilot

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Bereich eines Bahnhofs. Bis die OSM-Bahnsteige da sind, ein Kreis um die Bahnhofsmitte:
 * 300 m decken die meisten Bahnhöfe samt Bahnsteigende ab, ohne bis in den nächsten Ort zu reichen.
 */
data class StationArea(val id: Long, val name: String, val center: LatLon, val radiusM: Double = 300.0, /** Ein Bahnhof der Eisenbahn, soweit bekannt. */ val rail: Boolean = false) {
    fun contains(p: LatLon) = Geo.distanceM(center, p) <= radiusM
}

/** Was am Bahnhof passiert ist. */
sealed interface StationEvent {
    val area: StationArea

    data class Entered(override val area: StationArea, val at: Instant) : StationEvent

    /** Lange genug im Bahnhof, um auf einen Zug zu warten. */
    data class Dwelling(override val area: StationArea, val since: Instant) : StationEvent

    /** Zu Fuß raus: kein Zug, keine Frage. */
    data class WalkedOut(override val area: StationArea, val at: Instant) : StationEvent

    /**
     * Mit einem Fahrzeug abgefahren. [at] ist der geschätzte Moment, in dem der Rand überquert wurde
     *, [bearingDeg] die Fahrtrichtung, [speedKmh] die Geschwindigkeit beim Verlassen.
     */
    data class Departed(override val area: StationArea, val at: Instant, val bearingDeg: Double, val speedKmh: Double) : StationEvent
}

/**
 * Beobachtet einen Bahnhof Ortung für Ortung: drin, wartet, raus zu Fuß oder raus mit dem Zug.
 *
 * Eine Abfahrt zählt erst, wenn [confirmFixes] Ortungen hintereinander außerhalb und schneller als [minDepartKmh]
 * sind. Wer aus dem Bahnhof joggt, ist noch kein ICE. Langsame Fahrzeuge (Fähre, Bus im Stau) zählen auch, wenn sie
 * mindestens [slowDepartKmh] schnell sind und das [slowConfirm] lang durchhalten: So schnell läuft niemand eine Minute.
 */
class StationWatch(
    private val area: StationArea,
    /** Wer zum Bus rennt, wartet keine 30 Sekunden. 10 s langsam im Bereich reichen als "war zu Fuß hier". */
    private val minDwell: Duration = 10.seconds,
    private val minDepartKmh: Int = 20,
    /** Wer schneller ist, wartet nicht: so zählt ein durchrollender Zug nicht als Warten am Bahnsteig. */
    private val maxDwellKmh: Int = 15,
    private val confirmFixes: Int = 2,
    private val slowDepartKmh: Int = 11,
    private val slowConfirm: Duration = 60.seconds,
    /** Schnitt seit der letzten Ortung im Bahnhof, ab dem es eine Fahrt war: schneller, als jemand eine Minute rennt. */
    private val throughKmh: Int = 13,
) {
    private var lastInside: Fix? = null
    private var enteredAt: Instant? = null
    private var slowSince: Instant? = null
    private var dwelling = false
    private val speeds = SpeedWindow()
    private val outside = mutableListOf<Fix>()
    /** Erste Ortung draußen nach dem Verlassen: ab hier läuft die Schonfrist. */
    private var leftAt: Fix? = null

    /** Erste Ortung draußen, ab der es ohne Unterbrechung schneller als [slowDepartKmh] ging. */
    private var steadyFrom: Fix? = null

    /** Nimmt eine gute Ortung (siehe [FixFilter]) und meldet, was sich dadurch geändert hat. */
    fun onFix(fix: Fix): List<StationEvent> {
        val events = mutableListOf<StationEvent>()
        val speed = speeds.add(fix)

        if (area.contains(fix.at)) {
            if (enteredAt == null) {
                enteredAt = fix.time
                events += StationEvent.Entered(area, fix.time)
            }
            lastInside = fix
            outside.clear()
            leftAt = null
            steadyFrom = null
            // Die Wartezeit läuft nur, solange man langsam ist; wer durchfährt, fängt immer wieder bei null an.
            if (speed >= maxDwellKmh.kmh) {
                slowSince = null
                return events
            }
            val since = slowSince ?: fix.time.also { slowSince = it }
            if (!dwelling && fix.time - since >= minDwell) {
                dwelling = true
                events += StationEvent.Dwelling(area, since)
            }
            return events
        }

        val inside = lastInside ?: return events // Nie drin gewesen: dieser Bahnhof geht uns nichts an.
        val left = leftAt ?: fix.also { leftAt = it }
        // Seit wann draußen ununterbrochen schneller als ein Fußgänger? Ein Schritttempo-Fix setzt die Uhr zurück.
        if (speed >= slowDepartKmh.kmh) steadyFrom = steadyFrom ?: fix else steadyFrom = null
        // Fähren legen mit 14 km/h ab, nicht mit 20. Pünktlich sind sie trotzdem öfter als so mancher ICE.
        val steady = steadyFrom?.takeIf { fix.time - it.time >= slowConfirm }
        if (speed < minDepartKmh.kmh && steady == null) {
            // Langsam draußen: erst nach einer Schonfrist "zu Fuß raus". Ein Zug, der noch beschleunigt, ist am Rand
            // des Bahnhofs oft langsamer als 20 km/h; wird er kurz danach schnell, war es doch eine Abfahrt.
            if (outside.isEmpty() && steadyFrom == null && (fix.time - left.time >= 90.seconds || Geo.distanceM(area.center, fix.at) > area.radiusM + 300)) {
                // Langsam ist nur der Moment: Steht der Bus gerade an der nächsten Ampel, zählt der Weg seit dem Bahnhof.
                ridden(inside, fix)?.let { events += it; reset(); return events }
                events += StationEvent.WalkedOut(area, fix.time)
                reset()
            }
            return events
        }
        if (steady != null && outside.isEmpty()) outside += steady
        outside += fix
        if (outside.size >= confirmFixes) {
            if (!dwelling) {
                // Schnell rein, schnell raus: Durchfahrt im Zug, kein Einstieg hier.
                reset()
                return events
            }
            val first = leftAt ?: outside.first()
            events += StationEvent.Departed(
                area = area,
                at = crossing(inside, first),
                bearingDeg = Geo.bearingDeg(inside.at, outside.last().at),
                speedKmh = speed * 3.6,
            )
            reset()
        }
        return events
    }

    /**
     * Die Wache wird gleich durch die eines anderen Halts ersetzt. Wer hier gewartet hat, den Bereich verlassen hat und
     * jetzt mit Fahrzeugtempo weit draußen ist, ist abgefahren, auch wenn die zweite Bestätigung nie mehr kommt:
     * Im Zug kommt eine Ortung oft nur alle 20 bis 30 Sekunden, und bis dahin ist der nächste Halt schon da.
     */
    fun leaving(fix: Fix): StationEvent.Departed? {
        val inside = lastInside ?: return null
        if (!dwelling || area.contains(fix.at)) return null
        ridden(inside, fix)?.let { reset(); return it }
        val speed = fix.speedMs?.toDouble() ?: return null
        if (speed < slowDepartKmh.kmh || Geo.distanceM(area.center, fix.at) <= area.radiusM + 300) return null
        return StationEvent.Departed(
            area = area,
            at = crossing(inside, leftAt ?: fix),
            bearingDeg = Geo.bearingDeg(inside.at, fix.at),
            speedKmh = speed * 3.6,
        ).also { reset() }
    }

    /**
     * Abgefahren, gemessen am Weg seit der letzten Ortung im Bahnhof statt am Tempo gerade jetzt: Ein Bus steht an der
     * nächsten Haltestelle still, und trotzdem war es keiner zu Fuß. 700 m in einer Minute schafft nur, wer gefahren
     * ist, oder wer den Anschluss noch kriegen will. Die Ortung muss sicher draußen liegen, sonst ist der "Sprint" nur
     * ein springendes WLAN.
     */
    /**
     * Die Wache zieht gleich an einen anderen Halt um. Liegt der nur 300 m weiter (Hbf und Aalto-Theater), reichen
     * die Abstände von [leaving] nie: Der Bus ist schon am nächsten Halt, bevor er weit genug vom ersten weg ist.
     * Dann zählt der Umzug selbst als Beweis, dass man woanders ist. Offen ist nur, ob gefahren oder gelaufen:
     * [inVehicle]: laut Bewegung eben noch im Fahrzeug, oder schneller als [throughKmh] seit der letzten Ortung im Halt.
     * Zu Fuß 300 m zum nächsten Halt bleibt ein Umzug, auch wenn man sich beeilt. Der Bus wartet ja eh nicht.
     */
    fun leavingFor(fix: Fix, inVehicle: Boolean): StationEvent.Departed? {
        leaving(fix)?.let { return it }
        val inside = lastInside ?: return null
        if (!dwelling || area.contains(fix.at)) return null
        val secs = (fix.time - inside.time).inWholeMilliseconds / 1000.0
        val through = Geo.distanceM(inside.at, fix.at) / maxOf(1.0, secs)
        if (!inVehicle && through < throughKmh.kmh) return null
        return StationEvent.Departed(area, crossing(inside, leftAt ?: fix), Geo.bearingDeg(inside.at, fix.at),
            maxOf(fix.speedMs?.toDouble() ?: 0.0, through) * 3.6).also { reset() }
    }

    private fun ridden(inside: Fix, fix: Fix): StationEvent.Departed? {
        if (!dwelling) return null
        val secs = (fix.time - inside.time).inWholeMilliseconds / 1000.0
        val through = Geo.distanceM(inside.at, fix.at) / maxOf(1.0, secs)
        val away = Geo.distanceM(area.center, fix.at)
        if (through < throughKmh.kmh || away <= area.radiusM + maxOf(150.0, fix.accuracyM.toDouble())) return null
        return StationEvent.Departed(
            area = area,
            at = crossing(inside, leftAt ?: fix),
            bearingDeg = Geo.bearingDeg(inside.at, fix.at),
            speedKmh = maxOf(fix.speedMs?.toDouble() ?: 0.0, through) * 3.6,
        )
    }

    /** Wann der Rand überquert wurde: zwischen letzter Ortung drinnen und erster draußen, nach Entfernung geteilt. */
    private fun crossing(inside: Fix, out: Fix): Instant {
        val dIn = Geo.distanceM(area.center, inside.at)
        val dOut = Geo.distanceM(area.center, out.at)
        val f = if (dOut <= dIn) 0.0 else ((area.radiusM - dIn) / (dOut - dIn)).coerceIn(0.0, 1.0)
        return inside.time + (out.time - inside.time) * f
    }

    private fun reset() {
        lastInside = null
        enteredAt = null
        slowSince = null
        dwelling = false
        outside.clear()
        leftAt = null
        steadyFrom = null
    }
}
