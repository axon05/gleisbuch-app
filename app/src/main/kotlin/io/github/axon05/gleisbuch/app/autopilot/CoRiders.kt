package io.github.axon05.gleisbuch.app.autopilot

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Eine empfangene Bluetooth-Meldung: zufällige Kennung des Handys, Kennung seiner Fahrt, wie sicher es ist. */
data class PeerAdvert(val peerId: Int, val tripTag: Int, val confidence: Double, val at: Instant)

/**
 * Wer fährt wirklich mit? (docs/DEVELOPERS.md) Ein Handy zählt erst, wenn es [together] lang ohne
 * Lücke über [maxGap] in Reichweite war, und zwar während wir selbst fuhren. Wer an der Haltestelle auf einen anderen
 * Bus wartet, ist nur kurz da oder steht mit uns still; der zählt nicht. Danach geht jede neue Meldung dieses Handys
 * als [AutopilotInput.PeerSays] ans Modell, höchstens eine pro [every].
 *
 * Reines Kotlin, ohne Bluetooth: Das macht [BleCoRiders]. So lässt es sich im Test prüfen.
 */
class CoRiders(
    private val together: Duration = 5.minutes,
    private val maxGap: Duration = 90.seconds,
    private val every: Duration = 1.minutes,
    /** Unter dieser Sicherheit sagt ein Mitfahrer nichts, was uns hilft. */
    private val minConfidence: Double = 0.8,
) {
    private class Seen(var since: Instant, var last: Instant, var said: Instant? = null)

    private val peers = HashMap<Int, Seen>()

    /** [riding]: Wir fahren gerade (laut Modell oder Bewegung). Im Stand beginnt keine gemeinsame Fahrt. */
    fun onAdvert(ad: PeerAdvert, riding: Boolean): AutopilotInput.PeerSays? {
        peers.entries.removeAll { ad.at - it.value.last > 10.minutes }
        val seen = peers[ad.peerId]
        if (!riding) {
            // Im Stand zählt die Zeit nicht. Wer schon mitfuhr, bleibt Mitfahrer (Halt an einer Haltestelle).
            if (seen != null && seen.said == null) seen.since = ad.at
            seen?.last = ad.at
            return null
        }
        if (seen == null || ad.at - seen.last > maxGap) {
            peers[ad.peerId] = Seen(ad.at, ad.at)
            return null
        }
        seen.last = ad.at
        if (ad.at - seen.since < together || ad.confidence < minConfidence) return null
        if (seen.said?.let { ad.at - it < every } == true) return null
        seen.said = ad.at
        return AutopilotInput.PeerSays(ad.at, ad.tripTag, ad.confidence)
    }
}
