package io.github.axon05.gleisbuch.app.ui.components

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView

/**
 * Fein abgestufte Haptik aus den Vibrations-Primitiven des Linearmotors (Click, Tick, Low-Tick, Thud, Spin, Rise, Fall).
 * Jedes Muster ist eine kleine Komposition mit eigener Stärke und eigenem Abstand: ein Tab klickt, das Herz pocht
 * doppelt, "nach oben" rattert wie eine Weiche.
 *
 * Läuft als Berührungs-Feedback (USAGE_TOUCH): Die Systemeinstellung für Vibration bei Berührung gilt also auch hier.
 * Kann das Gerät keine Primitive, gibt es das normale System-Feedback der View.
 */
@android.annotation.SuppressLint("NewApi") // Alle Muster laufen nur, wenn [rich] gilt, also ab Android 11.
class Haptics(private val vibrator: Vibrator?, private val view: View) {
    // Primitive gibt es ab Android 11; davor das System-Feedback.
    private val rich = Build.VERSION.SDK_INT >= 30 && vibrator != null && vibrator.hasVibrator() && vibrator.areAllPrimitivesSupported(*ALL)

    /** Tab gewechselt: ein knackiger, nicht zu lauter Klick. */
    fun tab() = play(HapticFeedbackConstants.CLOCK_TICK) {
        addPrimitive(Composition.PRIMITIVE_CLICK, 0.55f)
    }

    /** Plus-Knopf: kurzes Anschwellen, dann ein satter Klick. Als würde man einen Schalter umlegen. */
    fun press() = play(HapticFeedbackConstants.VIRTUAL_KEY) {
        addPrimitive(Composition.PRIMITIVE_QUICK_RISE, 0.25f)
        addPrimitive(Composition.PRIMITIVE_CLICK, 1f, 10)
    }

    /** Auswahl in einer Liste oder einem Blatt: leichter Tick. */
    fun select() = play(HapticFeedbackConstants.KEYBOARD_TAP) {
        addPrimitive(Composition.PRIMITIVE_TICK, 0.7f)
    }

    /** Herz an: doppeltes Pochen, das zweite leiser. */
    fun likeOn() = play(HapticFeedbackConstants.CONFIRM) {
        addPrimitive(Composition.PRIMITIVE_CLICK, 0.9f)
        addPrimitive(Composition.PRIMITIVE_TICK, 0.55f, 70)
    }

    /** Herz aus: nur ein dumpfer kleiner Tick. */
    fun likeOff() = play(HapticFeedbackConstants.CLOCK_TICK) {
        addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.6f)
    }

    /** Nach oben: ein weiches Anschwellen und Abklingen, wie ein Zug, der vorbeizieht. [arrive] folgt oben. */
    fun swoosh() = play(HapticFeedbackConstants.CLOCK_TICK) {
        addPrimitive(Composition.PRIMITIVE_SLOW_RISE, 0.3f)
        addPrimitive(Composition.PRIMITIVE_QUICK_FALL, 0.2f, 0)
    }

    /** Zieh-Schwelle zum Aktualisieren erreicht: ein kleiner, tiefer Tick. */
    fun threshold() = play(HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE) {
        addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.8f)
    }

    /** Angekommen (oben, am Ziel): ein ruhiger Klick mit kurzem Ausklingen. */
    fun arrive() = play(HapticFeedbackConstants.CONFIRM) {
        addPrimitive(Composition.PRIMITIVE_CLICK, 0.8f)
        addPrimitive(Composition.PRIMITIVE_QUICK_FALL, 0.3f, 10)
    }

    /** Aktualisieren ausgelöst (Ziehen über die Schwelle): ein kleiner Dreh. */
    fun spin() = play(HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE) {
        addPrimitive(Composition.PRIMITIVE_SPIN, 0.35f)
    }

    /** Etwas Wichtiges hat geklappt (eingecheckt, Autopilot an): anschwellen, Klick, Nachtick. */
    fun confirm() = play(HapticFeedbackConstants.CONFIRM) {
        addPrimitive(Composition.PRIMITIVE_SLOW_RISE, 0.35f)
        addPrimitive(Composition.PRIMITIVE_CLICK, 1f, 0)
        addPrimitive(Composition.PRIMITIVE_TICK, 0.5f, 90)
    }

    /** Fehlgeschlagen: zweimal dumpf, das zweite schwächer. Kein Zug, kein Klick. */
    fun reject() = play(HapticFeedbackConstants.REJECT) {
        addPrimitive(Composition.PRIMITIVE_THUD, 0.6f)
        addPrimitive(Composition.PRIMITIVE_THUD, 0.35f, 90)
    }

    private inline fun play(fallback: Int, build: Composition.() -> Unit) {
        if (!rich) {
            view.performHapticFeedback(fallback)
            return
        }
        val effect = VibrationEffect.startComposition().apply(build).compose()
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator!!.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        } else {
            @Suppress("DEPRECATION")
            vibrator!!.vibrate(effect)
        }
    }

    private companion object {
        val ALL = intArrayOf(
            Composition.PRIMITIVE_CLICK, Composition.PRIMITIVE_TICK, Composition.PRIMITIVE_LOW_TICK,
            Composition.PRIMITIVE_THUD, Composition.PRIMITIVE_SPIN, Composition.PRIMITIVE_QUICK_RISE,
            Composition.PRIMITIVE_SLOW_RISE, Composition.PRIMITIVE_QUICK_FALL,
        )
    }
}

@Composable
fun rememberHaptics(): Haptics {
    val context = LocalContext.current
    val view = LocalView.current
    return remember(context, view) { Haptics(context.vibrator(), view) }
}

private fun Context.vibrator(): Vibrator? =
    if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java)?.defaultVibrator
    else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
