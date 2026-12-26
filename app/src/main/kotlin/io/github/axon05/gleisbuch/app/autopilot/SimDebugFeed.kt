package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Was das Debug-Overlay im Simulationsmodus zeigt: Zustand, Kandidaten mit Prozent, letzte Entscheidungen,
 * Halte bis zum Ziel. Liest mit, was der Autopilot ohnehin protokolliert; außerhalb der Simulation schweigt es.
 */
object SimDebugFeed {
    data class Snapshot(
        val state: String = "-",
        val where: String? = null,
        val candidates: List<String> = emptyList(),
        val note: String? = null,
        val fix: String? = null,
        val lines: List<String> = emptyList(),
    )

    @Volatile var active: Boolean = false
        set(value) {
            field = value
            if (!value) flow.value = Snapshot()
        }

    /** Simulierte Uhr und Tempo, vom Controller gesetzt. */
    @Volatile var clock: () -> Instant = { Clock.System.now() }
    @Volatile var speed: () -> Double = { 1.0 }

    private val flow = MutableStateFlow(Snapshot())
    val snapshot: StateFlow<Snapshot> = flow.asStateFlow()

    private const val MAX_LINES = 6

    fun onEvent(type: String, fields: Array<out Pair<String, Any?>>) {
        if (!active) return
        val f = fields.toMap()
        val s = flow.value
        flow.value = when (type) {
            "state" -> state(s, f["value"] as? Map<*, *> ?: return)
            "fix" -> s.copy(fix = "±${(f["acc"] as? Number)?.toInt() ?: "?"} m · ${kmh(f["v"])} · ${f["motion"]} · ${f["verdict"]}")
            "sim.note" -> s.copy(note = f["text"]?.toString())
            else -> line(type, f)?.let { s.copy(lines = (listOf(it) + s.lines).take(MAX_LINES)) } ?: return
        }
    }

    private fun kmh(v: Any?) = (v as? Number)?.let { "${(it.toDouble() * 3.6).roundToInt()} km/h" } ?: "? km/h"

    private fun state(s: Snapshot, v: Map<*, *>): Snapshot {
        val leg = v["leg"] as? Map<*, *>
        val where = v["station"]?.toString()
            ?: leg?.let { "${it["line"]} from ${it["board"]}" + ((it["exit"] ?: it["plannedExit"])?.let { e -> " → $e" } ?: "") }
        val options = (v["options"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
        val candidates = options
            .sortedWith(compareBy<Map<*, *>> { it["out"] != null }.thenByDescending { (it["confidence"] as? Number)?.toDouble() ?: 0.0 })
            .map { o ->
                val name = "${o["line"]} → ${o["to"]}"
                o["out"]?.let { "✕ $name ($it)" } ?: "${(((o["confidence"] as? Number)?.toDouble() ?: 0.0) * 100).roundToInt()} % $name"
            }
        return s.copy(state = v["state"]?.toString() ?: "-", where = where, candidates = candidates)
    }

    private fun line(type: String, f: Map<String, Any?>): String? {
        val t = clock().toString().substring(11, 16)
        val text = when (type) {
            "certain" -> if (f["correction"] == true) "100 % ${f["line"]} (correction)" else "100 % ${f["line"]} after ${f["evidence"]} checks"
            "net.checkIn" -> if (f["ok"] == true) "check-in ${f["line"]} → ${f["to"]}, ${f["points"]} pts" else "check-in failed"
            "net.setDestination" -> if (f["ok"] == true) "destination ${f["to"]}, ${f["points"]} pts" else "destination failed"
            "net.deleteStatus" -> "deleted status ${f["status"]}"
            "exit.ask" -> "ask exit ${f["station"]}"
            "exit.auto" -> "exit ${f["station"]} (${f["reason"]})"
            "wrongTrain" -> "wrong train? ${f["line"]} ${f["distance"]} m off (≤ ${f["allowed"]})"
            "corrected" -> "corrected ${f["from"]} → ${f["to"]}"
            else -> return null
        }
        return "$t $text"
    }
}
