package io.github.axon05.gleisbuch.app.data

import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.Url

/**
 * Schreibt jede Anfrage ins [DebugLog]: Methode, Host, Pfad, Query, Status, Dauer. Für beide Clients
 * (Gleisbuch-Server und Träwelling). Header und Inhalte bleiben draußen, Tokens sowieso.
 * Query-Werte, die nach Geheimnis klingen (token, code, secret, password), werden geschwärzt.
 */
val NetworkLog = createClientPlugin("NetworkLog") {
    on(Send) { request ->
        val method = request.method.value
        val target = redact(request.url.build())
        val started = System.nanoTime()
        try {
            val call = proceed(request)
            val ms = (System.nanoTime() - started) / 1_000_000
            val status = call.response.status.value
            val line = "$method $target → $status · $ms ms"
            when {
                status >= 500 -> DebugLog.e("net", line)
                status >= 400 -> DebugLog.w("net", line)
                else -> DebugLog.d("net", line)
            }
            call
        } catch (e: Throwable) {
            val ms = (System.nanoTime() - started) / 1_000_000
            if (e is kotlinx.coroutines.CancellationException) {
                DebugLog.d("net", "$method $target → cancelled · $ms ms")
            } else {
                DebugLog.e("net", "$method $target → failed · $ms ms", e)
            }
            throw e
        }
    }
}

private val SECRET = Regex("token|code|secret|password|verifier", RegexOption.IGNORE_CASE)

/** Koordinaten nur grob (2 Nachkommastellen, etwa 1 km): Ein geteiltes Log verrät nicht, wo man wohnt. */
private val COORDINATE = Regex("lat|lon|lng", RegexOption.IGNORE_CASE)

private fun redact(url: Url): String {
    val query = url.parameters.entries().joinToString("&") { (key, values) ->
        values.joinToString("&") { value ->
            "$key=" + when {
                SECRET.containsMatchIn(key) -> "***"
                COORDINATE.containsMatchIn(key) -> value.toDoubleOrNull()?.let { "%.2f".format(java.util.Locale.ROOT, it) } ?: value
                else -> value
            }
        }
    }
    return url.host + url.encodedPath + if (query.isNotEmpty()) "?$query" else ""
}
