package io.github.axon05.gleisbuch.app.data

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import io.github.axon05.gleisbuch.shared.TraewellingAccessToken
import io.github.axon05.gleisbuch.shared.User
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/**
 * Entwickleroption: die App mit erfundenen Personen und Fahrten, für Screenshots und für die Prüfung bei Google Play,
 * wo niemand ein Träwelling-Konto hat. Alle Anfragen an Träwelling beantwortet [DemoData], es geht keine hinaus.
 *
 * Der Demomodus hat seine eigene Sitzung und seine eigene laufende Fahrt. Die echte Anmeldung bleibt liegen, wo sie ist,
 * und gilt nach dem Ausschalten wieder. Umgeschaltet wird mit einem Neustart der App, damit nichts Echtes im Speicher bleibt.
 */
object DemoMode {
    /** Nur Debug: ein neues Konto ohne Fahrten im Feed. */
    var empty = false
    /** Nur zum Testen: "slow" antwortet erst nach 6 Sekunden, "off" gar nicht. */
    @Volatile var net: String? = null
    /** Nur zum Testen: "many" füllt die Benachrichtigungen, "none" leert sie. */
    var notes: String? = null

    @Volatile var on: Boolean = false
        private set

    private var german = true
    private var assets: android.content.res.AssetManager? = null
    private val data by lazy { DemoData(german) }

    fun init(context: Context) {
        on = prefs(context).getBoolean("on", false)
        assets = context.assets
        german = context.resources.configuration.locales[0].language == "de"
    }

    /** Dateiname, der im Demomodus ein anderer ist, damit sich Demo und echte Daten nie mischen. */
    fun file(name: String) = if (on) "demo-$name" else name

    fun switch(context: Context, enabled: Boolean) {
        val app = context.applicationContext
        // commit statt apply: Der Prozess endet gleich, da darf nichts mehr in der Warteschlange stehen.
        prefs(app).edit().putBoolean("on", enabled).commit()
        app.getSystemService(NotificationManager::class.java).cancelAll()
        val start = app.packageManager.getLaunchIntentForPackage(app.packageName)?.component ?: return
        app.startActivity(Intent.makeRestartActivityTask(start))
        Runtime.getRuntime().exit(0)
    }

    val session: Session by lazy { Session(DirectTraewelling.TOKEN, User("trwl-1", DemoData.ME, DemoData.ME_NAME, Clock.System.now(), avatarUrl = "https://demo.invalid/avatars/1.webp", ownPicture = true)) }
    val token: TraewellingAccessToken get() = TraewellingAccessToken("demo", Clock.System.now() + 30.days, "https://demo.invalid")

    /** Beantwortet im Demomodus jede Anfrage selbst. Die Adresse demo.invalid gibt es nicht: Rutschte je eine durch, käme sie nirgends an. */
    val interceptor = Interceptor { chain ->
        val request = chain.request()
        if (!on) return@Interceptor chain.proceed(request)
        when (net) { "slow" -> Thread.sleep(6_000); "off" -> throw java.io.IOException("demo: offline") }
        if (request.url.pathSegments.first() == "avatars") {
            val picture = runCatching { assets!!.open("demo/${request.url.pathSegments.last()}").use { it.readBytes() } }.getOrDefault(ByteArray(0))
            return@Interceptor Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .header("Content-Type", "image/webp").body(picture.toResponseBody("image/webp".toMediaType())).build()
        }
        val body = when {
            request.method == "GET" -> data.answer(request.url)
            request.url.encodedPath.endsWith("/settings/profile") -> data.change(okio.Buffer().also { request.body?.writeTo(it) }.readUtf8())
            request.url.encodedPath.endsWith("/trains/checkin") -> data.checkin(okio.Buffer().also { request.body?.writeTo(it) }.readUtf8())
            else -> """{"data":{}}"""
        }
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .header("Content-Type", "application/json").body(body.toResponseBody("application/json".toMediaType())).build()
    }

    private fun prefs(context: Context) = context.getSharedPreferences("demo", Context.MODE_PRIVATE)
}
