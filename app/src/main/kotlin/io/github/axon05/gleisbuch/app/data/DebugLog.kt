package io.github.axon05.gleisbuch.app.data

import android.content.Context
import android.util.Log
import io.github.axon05.gleisbuch.app.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

/**
 * Das Logbuch der App: alles, was man zum Fehlersuchen braucht, an einer Stelle.
 *
 * - Jede Zeile geht nach Logcat, immer unter dem Tag "Gleisbuch": `adb logcat -s Gleisbuch`.
 * - Die letzten [MAX_ENTRIES] Zeilen liegen im Speicher, für den Bildschirm "Debug-Log" in den Einstellungen.
 * - Zusätzlich in eine Datei (debug-log.txt, rotiert bei 1 MB), damit das Log einen Absturz oder Neustart überlebt.
 *
 * Nie ins Log: Tokens, Passwörter, Authorization-Header. Netzwerkzeilen enthalten nur Methode, Host, Pfad,
 * Query, Status und Dauer. Gründlicher protokolliert als jede Verspätungsbegründung der Bahn.
 */
object DebugLog {

    enum class Level { D, I, W, E }

    data class Entry(val at: Long, val level: Level, val area: String, val message: String) {
        override fun toString(): String = "${TIME.format(Instant.ofEpochMilli(at))} $level/$area: $message"
    }

    private const val TAG = "Gleisbuch"
    private const val MAX_ENTRIES = 3_000
    private const val MAX_FILE_BYTES = 1_000_000L

    private val buffer = ArrayDeque<Entry>()
    private val lock = Any()
    private val _version = MutableStateFlow(0)

    /** Zählt bei jeder neuen Zeile hoch; der Log-Bildschirm holt sich dann [entries]. */
    val version: StateFlow<Int> = _version.asStateFlow()

    // Datei schreiben im Hintergrund, eine Zeile nach der anderen. Der UI-Thread wartet auf niemanden.
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "debug-log").apply { isDaemon = true } }
    @Volatile private var file: File? = null

    private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss.SSS").withZone(ZoneId.systemDefault())

    /** Einmal beim App-Start. Davor geloggte Zeilen landen nur im Speicher und in Logcat. */
    fun init(context: Context) {
        file = File(context.filesDir, "debug-log.txt")
        i("app", "start ${BuildConfig.APPLICATION_ID} ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) " +
            "${BuildConfig.BUILD_TYPE} · Android ${android.os.Build.VERSION.RELEASE} (SDK ${android.os.Build.VERSION.SDK_INT}) · " +
            "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
    }

    fun d(area: String, message: String) = add(Level.D, area, message)
    fun i(area: String, message: String) = add(Level.I, area, message)
    fun w(area: String, message: String, error: Throwable? = null) = add(Level.W, area, message.withError(error))
    fun e(area: String, message: String, error: Throwable? = null) = add(Level.E, area, message.withError(error))

    fun entries(): List<Entry> = synchronized(lock) { buffer.toList() }

    fun clear() {
        synchronized(lock) { buffer.clear() }
        writer.execute { runCatching { file?.writeText("") } }
        _version.value++
    }

    /** Alles als Text zum Teilen: erst die Datei (überlebt Neustarts), sonst der Speicher. */
    fun export(): String {
        val fromFile = runCatching { file?.takeIf { it.exists() }?.readText() }.getOrNull()
        return fromFile?.takeIf { it.isNotBlank() } ?: entries().joinToString("\n")
    }

    private fun add(level: Level, area: String, message: String) {
        val entry = Entry(System.currentTimeMillis(), level, area, message)
        val line = "[$area] $message"
        // In Unit-Tests gibt es kein Logcat (android.util.Log ist dort nur ein Stummel): dann eben nur der Puffer.
        runCatching {
            when (level) {
                Level.D -> Log.d(TAG, line)
                Level.I -> Log.i(TAG, line)
                Level.W -> Log.w(TAG, line)
                Level.E -> Log.e(TAG, line)
            }
        }
        synchronized(lock) {
            buffer.addLast(entry)
            while (buffer.size > MAX_ENTRIES) buffer.removeFirst()
        }
        _version.value++
        val target = file ?: return
        writer.execute {
            runCatching {
                if (target.length() > MAX_FILE_BYTES) {
                    // Die ältere Hälfte fliegt raus, die neuere bleibt. Wie beim Gepäck im vollen Regionalexpress.
                    val keep = target.readText().takeLast((MAX_FILE_BYTES / 2).toInt())
                    target.writeText(keep.substringAfter('\n'))
                }
                target.appendText(entry.toString() + "\n")
            }
        }
    }

    /** Synchron in die Datei, für den Absturz: Danach ist der Prozess weg, der Hintergrund-Schreiber auch. */
    fun crash(error: Throwable) {
        val entry = Entry(System.currentTimeMillis(), Level.E, "crash", error.stackTraceToString().take(8_000))
        Log.e(TAG, "[crash] uncaught", error)
        runCatching { file?.appendText(entry.toString() + "\n") }
    }

    private fun String.withError(error: Throwable?): String =
        if (error == null) this else "$this · ${error::class.simpleName}: ${error.message}"
}
