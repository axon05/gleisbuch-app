package io.github.axon05.gleisbuch.app.autopilot

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import io.github.axon05.gleisbuch.app.BuildConfig
import io.github.axon05.gleisbuch.app.data.DebugLog
import java.io.File
import java.util.concurrent.Executors

/**
 * Wohin das Protokoll des Autopiloten ([Trace]) geht.
 *
 * - Debug-Build: alles, auch jede Ortung, auf Logcat (Kanal [TAG], das liest der Simulator am PC mit) und in eine
 *   Datei pro Fahrt unter files/autopilot-trace/. Die zehn neuesten bleiben.
 * - Jeder Build: Entscheidungen, Zustände und Träwelling-Antworten ohne Koordinaten ins [DebugLog], damit man auch
 *   im Release sieht, warum der Autopilot getan hat, was er getan hat.
 */
object TraceSink {
    const val TAG = "GleisbuchTrace"

    /** Ereignisse, die auch ohne Debug-Build ins Logbuch dürfen: keine Ortungen, keine Koordinaten. */
    private val SUMMARY = setOf("journey.start", "state", "effect", "certain", "exit.auto", "exit.ask", "candidates", "follow.out", "net.checkIn", "net.setDestination", "input",
        "station.coarse", "underground", "underground.none", "journey.crash", "portal.train")

    private val writer = Executors.newSingleThreadExecutor { Thread(it, "trace").apply { isDaemon = true } }
    @Volatile private var file: File? = null

    fun install(context: Context) {
        val debug = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        val dir = File(context.filesDir, "autopilot-trace")
        Trace.sink = { line ->
            val type = line.substringAfter("{\"ev\":\"").substringBefore('"')
            if (debug) {
                Log.d(TAG, line)
                if (type == "journey.start") file = newFile(dir)
                file?.let { f -> writer.execute { runCatching { f.appendText(line + "\n") } } }
            }
            if (type in SUMMARY) DebugLog.d("autopilot", withoutCoordinates(line))
        }
    }

    private fun newFile(dir: File): File {
        dir.mkdirs()
        dir.listFiles()?.sortedByDescending { it.name }?.drop(if (BuildConfig.TRIAL) 300 else 9)?.forEach { it.delete() }
        return File(dir, "trace-${System.currentTimeMillis()}.jsonl")
    }

    /** Koordinaten raus, bevor etwas ins allgemeine Logbuch geht: Wo jemand umsteigt, geht niemanden etwas an. */
    internal fun withoutCoordinates(line: String) = line.replace(COORDINATE, "$1null")

    /** "lat":50.94 und das lat=50.94 aus dem Text eines [LatLon], etwa in einem Halt. */
    private val COORDINATE = Regex("(\\b(?:lat|lon)\"?[:=])-?[0-9][0-9.E-]*")
}
