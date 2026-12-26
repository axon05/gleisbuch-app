package io.github.axon05.gleisbuch.app.data

import coil3.network.CacheStrategy
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.request.Options
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

/**
 * Profilbilder von Träwelling kommen mit "cache-control: max-age:900" (Doppelpunkt statt Gleichheitszeichen).
 * Das ist kein gültiger Header, also gälte das Bild als nicht cachebar und würde bei jedem Scrollen neu geladen.
 * Für diese Bilder entscheiden wir selbst: einen Tag aus dem Plattencache, danach frisch. Alles andere folgt
 * weiter den Regeln des Servers. Profilbilder ändern sich seltener als der Fahrplan.
 */
class AvatarCacheStrategy(private val maxAge: Duration = 1.days) : CacheStrategy {

    override suspend fun read(cacheResponse: NetworkResponse, networkRequest: NetworkRequest, options: Options): CacheStrategy.ReadResult {
        if (!isAvatar(networkRequest.url)) return CacheStrategy.DEFAULT.read(cacheResponse, networkRequest, options)
        val age = Clock.System.now().toEpochMilliseconds() - cacheResponse.responseMillis
        return if (cacheResponse.code in 200..299 && age in 0..maxAge.inWholeMilliseconds) {
            CacheStrategy.ReadResult(cacheResponse)
        } else {
            CacheStrategy.ReadResult(networkRequest)
        }
    }

    override suspend fun write(
        cacheResponse: NetworkResponse?,
        networkRequest: NetworkRequest,
        networkResponse: NetworkResponse,
        options: Options,
    ): CacheStrategy.WriteResult {
        if (!isAvatar(networkRequest.url)) return CacheStrategy.DEFAULT.write(cacheResponse, networkRequest, networkResponse, options)
        return if (networkResponse.code in 200..299) CacheStrategy.WriteResult(networkResponse) else CacheStrategy.WriteResult.DISABLED
    }

    companion object {
        /** https://traewelling.de/@name/picture und Bilder aus dem Träwelling-Speicher. */
        fun isAvatar(url: String): Boolean {
            val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return false
            return host.endsWith("traewelling.de") && (url.endsWith("/picture") || "/storage/" in url || "/uploads/" in url)
        }
    }
}
