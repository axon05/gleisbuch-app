package io.github.axon05.gleisbuch.app.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer

/**
 * Gleisbuchs Animationen laufen immer in ihrer entworfenen Geschwindigkeit (1x), egal was in den
 * Entwickleroptionen eingestellt ist. Nur "Animationen aus" (0) respektieren wir, das ist eine Bedienungshilfe.
 */
class FixedMotionScale(private val context: Context) : MotionDurationScale {
    override val scaleFactor: Float
        get() = if (Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) 0f else 1f

    companion object {
        /** Einmal beim App-Start: Jedes Compose-Fenster (auch Popups und Dialoge) bekommt diese Skala. */
        @OptIn(InternalComposeUiApi::class)
        fun install() {
            WindowRecomposerPolicy.setFactory { view ->
                view.createLifecycleAwareWindowRecomposer(FixedMotionScale(view.context.applicationContext))
            }
        }
    }
}
