package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.data.DebugLog
import io.github.axon05.gleisbuch.app.ui.theme.FixedMotionScale
import io.github.axon05.gleisbuch.app.data.AvatarCacheStrategy
import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.crossfade
import dagger.hilt.android.HiltAndroidApp
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Der App-Prozess. @HiltAndroidApp startet die Dependency Injection für die ganze App.
 * Außerdem der Bildlader: Coil holt Bilder über unseren Ktor-Client.
 */
@HiltAndroidApp
class GleisbuchApp : Application(), SingletonImageLoader.Factory, Configuration.Provider {

    @Inject lateinit var httpClient: HttpClient
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var widgets: io.github.axon05.gleisbuch.app.widget.WidgetCenter
    @Inject lateinit var liveRide: io.github.axon05.gleisbuch.app.live.LiveRideTracker

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        // Vor allem anderen: Hilt baut in super.onCreate() die Sitzung, und die ist im Demomodus eine andere.
        io.github.axon05.gleisbuch.app.data.DemoMode.init(this)
        super.onCreate()
        // Logbuch zuerst, damit auch der Rest des Starts darin steht.
        DebugLog.init(this)
        // Protokoll des Autopiloten: im Debug-Build voll (für den Simulator am PC), sonst nur Entscheidungen.
        io.github.axon05.gleisbuch.app.autopilot.TraceSink.install(this)
        io.github.axon05.gleisbuch.app.autopilot.AutopilotHistory.init(filesDir)
        logCrashes()
        // Animationen immer in 1x, auch wenn das Handy in den Entwickleroptionen schneller gestellt ist.
        FixedMotionScale.install()
        // Laufende Fahrt als Pille in der Statusleiste (Check-ins von Hand).
        liveRide.start()
        widgets.start()
    }

    /** Abstürze landen im Logbuch auf dem Gerät. Verschickt wird nichts, außer jemand hängt es selbst an ein Feedback. */
    private fun logCrashes() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            DebugLog.crash(error)
            previous?.uncaughtException(thread, error)
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(
                    KtorNetworkFetcherFactory(
                        httpClient = { httpClient },
                        cacheStrategy = { AvatarCacheStrategy() },
                    ),
                )
            }
            .crossfade(true)
            .build()
}
