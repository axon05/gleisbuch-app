package io.github.axon05.gleisbuch.app.autopilot

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.HttpURLConnection
import java.net.URL
import kotlin.time.Instant

/** Was der Zug über sich selbst sagt: wo er ist und wie schnell. */
data class PortalStatus(val at: LatLon, val speedKmh: Double?, val time: Instant?, val trainType: String?)

/** Die Fahrt laut Bordportal: Zuggattung, Zugnummer und die Halte (EVA-Nummer, Name, Lage). */
data class PortalTrip(val trainType: String, val number: String, val stops: List<PortalStop>) {
    /** "ICE 1074": so, wie Fahrpläne die Linie nennen. */
    val line: String get() = "$trainType $number"
}

data class PortalStop(val eva: Long?, val name: String, val at: LatLon?)

/**
 * Das Bordportal im ICE-WLAN: Jeder Fahrgast kann es öffnen, ohne Internet und ohne Anmeldung. Der Zug sagt dort
 * selbst, welcher er ist und wo er fährt, und das zuverlässiger als jede Schätzung aus Fahrplan und GPS.
 *
 * Gefragt wird nur im WLAN der Bahn ([isTrainWifi]; iceportal.de steht auch im Internet und sähe sonst die Adresse von zu Hause) und nur mit einfachen GET-Anfragen
 * ohne Zugangsdaten: Gleisbuch- und Träwelling-Token gehen hier nie hin.
 */
class BoardPortal(private val context: Context) {
    /** Basisadresse; der Simulator setzt sein nachgebautes Portal (Debug). */
    @Volatile var base: String = DEFAULT_BASE

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun status(): PortalStatus? = get("/api1/rs/status")?.jsonObject?.let { o ->
        val lat = o.num("latitude") ?: return@let null
        val lon = o.num("longitude") ?: return@let null
        // Ohne gültiges GPS im Zug steht dort 0/0 oder ein alter Wert.
        if (o.str("gpsStatus")?.let { it != "VALID" } == true || (lat == 0.0 && lon == 0.0)) return@let null
        PortalStatus(LatLon(lat, lon), o.num("speed"), o.long("serverTime")?.let { Instant.fromEpochMilliseconds(it) }, o.str("trainType"))
    }

    suspend fun trip(): PortalTrip? = get("/api1/rs/tripInfo/trip")?.jsonObject?.get("trip")?.jsonObject?.let { t ->
        val type = t.str("trainType") ?: return@let null
        val number = t.str("vzn") ?: return@let null
        val stops = (t["stops"] as? JsonArray).orEmpty().mapNotNull { s ->
            val st = s.jsonObject["station"]?.jsonObject ?: return@mapNotNull null
            val geo = st["geocoordinates"]?.jsonObject
            PortalStop(
                eva = st.str("evaNr")?.substringBefore("_")?.toLongOrNull(),
                name = st.str("name") ?: return@mapNotNull null,
                at = geo?.let { g -> g.num("latitude")?.let { la -> g.num("longitude")?.let { lo -> LatLon(la, lo) } } },
            )
        }
        PortalTrip(type, number, stops)
    }

    private suspend fun get(path: String): JsonElement? = withContext(Dispatchers.IO) {
        val local = base != DEFAULT_BASE
        // Echtes Portal: nur über das WLAN der Bahn. Sonst gar nicht erst fragen, das spart Akku und Wartezeit.
        val wifi = if (local) null else trainWifi() ?: return@withContext null
        runCatching {
            val url = URL(base + path)
            val c = (wifi?.openConnection(url) ?: url.openConnection()) as HttpURLConnection
            c.connectTimeout = 2_500
            c.readTimeout = 2_500
            c.instanceFollowRedirects = false
            // Sonst schickt Android von sich aus Gerätemodell und Version mit.
            c.setRequestProperty("User-Agent", io.github.axon05.gleisbuch.app.data.USER_AGENT)
            try {
                if (c.responseCode != 200) null
                else json.parseToJsonElement(c.inputStream.bufferedReader().use { it.readText() })
            } finally {
                c.disconnect()
            }
        }.getOrNull()
    }

    private fun wifiNetwork(): Network? {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        @Suppress("DEPRECATION")
        return cm.allNetworks.firstOrNull { n -> cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
    }

    /** Das WLAN der Bahn, wenn das Handy darin ist. Den Namen verrät Android nur mit Standort-Erlaubnis. */
    private suspend fun trainWifi(): Network? {
        val wifi = wifiNetwork() ?: return null
        if (Build.VERSION.SDK_INT < 31) {
            @Suppress("DEPRECATION")
            val name = runCatching { context.applicationContext.getSystemService(WifiManager::class.java)?.connectionInfo?.ssid }.getOrNull()
            return wifi.takeIf { isTrainWifi(name) }
        }
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val found = CompletableDeferred<Network?>()
        val callback = object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                found.complete(network.takeIf { isTrainWifi((capabilities.transportInfo as? WifiInfo)?.ssid) })
            }
        }
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        if (runCatching { cm.registerNetworkCallback(request, callback) }.isFailure) return null
        return try {
            withTimeoutOrNull(1_500) { found.await() }
        } finally {
            runCatching { cm.unregisterNetworkCallback(callback) }
        }
    }

    private fun JsonObject.num(k: String) = (this[k] as? kotlinx.serialization.json.JsonPrimitive)?.doubleOrNull
    private fun JsonObject.long(k: String) = (this[k] as? kotlinx.serialization.json.JsonPrimitive)?.longOrNull
    private fun JsonObject.str(k: String) = (this[k] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content

    companion object {
        const val DEFAULT_BASE = "https://iceportal.de"

        private val TRAIN_WIFI = setOf("wifionice", "wifi@db")

        /** Heißt so das WLAN der Bahn? Android setzt den Namen in Anführungszeichen; ohne Erlaubnis steht dort "<unknown ssid>". */
        fun isTrainWifi(ssid: String?): Boolean = ssid?.trim('"')?.lowercase() in TRAIN_WIFI
    }
}
