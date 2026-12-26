package io.github.axon05.gleisbuch.app.autopilot

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.time.Clock

/**
 * Verlauf des Autopiloten: was er wann entschieden hat (eingecheckt, korrigiert, ausgestiegen, Ziel gesetzt).
 * Er darf früh entscheiden, weil er später noch korrigieren kann; hier steht beides, damit man es nachvollziehen kann.
 * Liest mit, was ohnehin protokolliert wird, und hebt die letzten 200 Einträge auf. Keine Koordinaten.
 */
object AutopilotHistory {
    @Serializable
    data class Entry(
        val at: Long,
        val kind: Kind,
        val line: String? = null,
        val station: String? = null,
        val points: Int? = null,
        val percent: Int? = null,
        val other: String? = null,
        val simulated: Boolean = false,
    )

    enum class Kind { CheckIn, Corrected, Exit, Destination, Deleted, Doubt }

    private const val MAX = 200
    private val json = Json { ignoreUnknownKeys = true }
    private var file: File? = null
    private val flow = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = flow.asStateFlow()

    /** Simulierte Uhr, solange der Simulator fährt; sonst die echte. */
    @Volatile var clock: () -> kotlin.time.Instant = { Clock.System.now() }

    fun init(dir: File) {
        val f = File(dir, "autopilot-history.jsonl").also { file = it }
        flow.value = runCatching {
            f.takeIf { it.exists() }?.readLines()?.mapNotNull { l -> runCatching { json.decodeFromString<Entry>(l) }.getOrNull() }
        }.getOrNull().orEmpty().takeLast(MAX)
    }

    fun clear() {
        flow.value = emptyList()
        file?.delete()
    }

    fun onEvent(type: String, fields: Array<out Pair<String, Any?>>) {
        val f = fields.toMap()
        val sim = SimDebugFeed.active
        fun s(k: String) = f[k]?.toString()
        fun i(k: String) = (f[k] as? Number)?.toInt()
        val e = when (type) {
            "net.checkIn" -> if (f["ok"] == true) Entry(0, Kind.CheckIn, s("line"), s("to"), i("points"), pending?.takeIf { it.first == s("line") }?.second) else null
            "net.setDestination" -> if (f["ok"] == true) Entry(0, Kind.Destination, station = s("to"), points = i("points")) else null
            "net.deleteStatus" -> if (f["ok"] == true) Entry(0, Kind.Deleted, other = s("status")) else null
            "corrected" -> Entry(0, Kind.Corrected, s("to"), other = s("from"))
            "exit.auto" -> Entry(0, Kind.Exit, station = s("station"), other = s("reason"))
            "exit.corrected" -> if (f["changed"] == true) Entry(0, Kind.Exit, station = s("to")) else null
            "wrongTrain" -> if (lastDoubt != s("id")) Entry(0, Kind.Doubt, s("line")).also { lastDoubt = s("id") } else null
            "certain" -> {
                pending = s("line").orEmpty() to (((f["confidence"] as? Number)?.toDouble() ?: 1.0) * 100).toInt()
                null
            }
            else -> null
        } ?: return
        add(e.copy(at = clock().toEpochMilliseconds(), simulated = sim))
    }

    private var pending: Pair<String, Int>? = null
    private var lastDoubt: String? = null

    @Synchronized
    private fun add(e: Entry) {
        val list = (flow.value + e).takeLast(MAX)
        flow.value = list
        val f = file ?: return
        runCatching {
            if (list.size == MAX) f.writeText(list.joinToString("\n", postfix = "\n") { json.encodeToString(Entry.serializer(), it) })
            else f.appendText(json.encodeToString(Entry.serializer(), e) + "\n")
        }
    }
}
