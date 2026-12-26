package io.github.axon05.gleisbuch.app.autopilot

/**
 * Volles Protokoll des Autopiloten: jede Ortung, jedes Bahnhofsereignis, jede Regel mit Grund, jeder Zustand,
 * jede Wirkung. Der Kern kennt nur diese Schnittstelle; wohin es geht (Logcat, Datei, Simulator am PC), entscheidet
 * die App. In Tests geht es nirgendwohin, und das ist auch gut so.
 */
object Trace {
    /** Ziel des Protokolls. Standard: nichts. */
    @Volatile var sink: (String) -> Unit = {}

    /** Eine Zeile JSON: {"ev":"…", Felder…}. Billig genug für jede Ortung. */
    fun event(type: String, vararg fields: Pair<String, Any?>) {
        val s = sink
        val b = StringBuilder(96).append("{\"ev\":\"").append(type).append('"')
        for ((k, v) in fields) {
            b.append(",\"").append(k).append("\":")
            json(b, v)
        }
        s(b.append('}').toString())
        // Im Simulationsmodus liest das Overlay mit.
        SimDebugFeed.onEvent(type, fields)
        AutopilotHistory.onEvent(type, fields)
    }

    private fun json(b: StringBuilder, v: Any?) {
        when (v) {
            null -> b.append("null")
            is Boolean, is Int, is Long -> b.append(v)
            is Double -> b.append(if (v.isFinite()) v else "null")
            is Float -> b.append(if (v.isFinite()) v else "null")
            is Number -> b.append(v)
            is Map<*, *> -> {
                b.append('{')
                v.entries.forEachIndexed { i, (k, x) ->
                    if (i > 0) b.append(',')
                    b.append('"').append(k).append("\":")
                    json(b, x)
                }
                b.append('}')
            }
            is Iterable<*> -> {
                b.append('[')
                v.forEachIndexed { i, x ->
                    if (i > 0) b.append(',')
                    json(b, x)
                }
                b.append(']')
            }
            else -> {
                b.append('"')
                for (c in v.toString()) when (c) {
                    '"' -> b.append("\\\"")
                    '\\' -> b.append("\\\\")
                    '\n' -> b.append("\\n")
                    else -> if (c < ' ') b.append(' ') else b.append(c)
                }
                b.append('"')
            }
        }
    }
}

/** Kurzform eines Halts fürs Protokoll. */
internal fun TripStop.trace(): Map<String, Any?> = mapOf(
    "id" to stationId, "name" to name,
    "arr" to arrival?.toString(), "dep" to departure?.toString(),
    "lat" to at?.lat, "lon" to at?.lon,
)

/** Kurzform eines Kandidaten fürs Protokoll. */
internal fun Followed.trace(): Map<String, Any?> = mapOf(
    "id" to trip.departure.id, "line" to trip.departure.line, "product" to trip.departure.product,
    "to" to trip.last.name, "dep" to trip.departure.time.toString(),
    "weight" to weight, "confidence" to confidence, "out" to ruledOut,
)

/** Zustand fürs Protokoll: alles, was der Simulator anzeigen und prüfen will. */
internal fun JourneyState.trace(): Map<String, Any?> {
    val base = mutableMapOf<String, Any?>("state" to this::class.simpleName, "legs" to legs.map { it.trace() })
    when (this) {
        is JourneyState.Waiting -> base["station"] = station?.name
        is JourneyState.WhichTrain -> {
            base["station"] = station.name
            base["underground"] = underground
            base["options"] = options.map { it.trace() }
        }
        is JourneyState.OnTrain -> {
            base["leg"] = leg.trace()
            base["tunnel"] = inTunnel
            base["askWhereTo"] = askWhereTo
        }
        is JourneyState.WhichExit -> {
            base["leg"] = leg.trace()
            base["options"] = options.map { it.trace() }
        }
        is JourneyState.Changing -> base["station"] = station.name
        is JourneyState.Finished -> base["reason"] = reason.name
    }
    return base
}

internal fun Leg.trace(): Map<String, Any?> = mapOf(
    "line" to trip.departure.line, "id" to trip.departure.id, "product" to trip.departure.product,
    "board" to trip.stops[trip.boardIndex].name, "status" to statusId,
    "plannedExit" to plannedExit?.name, "exit" to exit?.name,
)

/** Wirkung fürs Protokoll, mit dem Punktefenster von Träwelling (100 % bis Ankunft + 10 min). */
internal fun AutopilotEffect.trace(): Map<String, Any?> = when (this) {
    is AutopilotEffect.CheckIn -> mapOf(
        "effect" to "checkIn", "line" to trip.departure.line, "id" to trip.departure.id,
        "from" to trip.stops[trip.boardIndex].name, "to" to destination.name,
        "fullPointsUntil" to destination.arrival?.let { (it + kotlin.time.Duration.parse("10m")).toString() },
    )
    is AutopilotEffect.SetDestination -> mapOf(
        "effect" to "setDestination", "status" to statusId, "to" to stop.name,
        "fullPointsUntil" to stop.arrival?.let { (it + kotlin.time.Duration.parse("10m")).toString() },
    )
    is AutopilotEffect.OpenBoard -> mapOf("effect" to "openBoard", "station" to station.name)
    is AutopilotEffect.Remind -> mapOf("effect" to "remind", "final" to final)
    is AutopilotEffect.DeleteStatus -> mapOf("effect" to "deleteStatus", "status" to statusId)
    AutopilotEffect.DeleteTrack -> mapOf("effect" to "deleteTrack")
    is AutopilotEffect.RefreshTrip -> mapOf("effect" to "refreshTrip", "line" to trip.departure.line)
    is AutopilotEffect.Prefetch -> mapOf("effect" to "prefetch", "station" to station.name)
}
