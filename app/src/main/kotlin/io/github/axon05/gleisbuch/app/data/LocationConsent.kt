package io.github.axon05.gleisbuch.app.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import io.github.axon05.gleisbuch.app.R

/** Wofür die App den Standort nutzt. Jeder Zweck hat seinen eigenen Hinweis und sein eigenes Ja. */
enum class LocationPurpose(val text: Int) {
    Autopilot(R.string.location_notice_autopilot),
    Nearby(R.string.location_notice_nearby),
    Speed(R.string.location_notice_speed),
}

/**
 * Merkt sich je Zweck die Zustimmung. Androids Erlaubnis gilt für die ganze App; wer sie dem Autopiloten gibt, hat
 * damit noch nicht erlaubt, dass die Startseite nach Haltestellen sucht. Eine Fahrkarte ist auch kein Netzticket.
 */
object LocationConsent {
    private fun prefs(context: Context) = context.getSharedPreferences("location_consent", Context.MODE_PRIVATE)

    fun permitted(context: Context): Boolean =
        listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            .any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    /** Erlaubnis von Android und Ja zu genau diesem Zweck. */
    fun has(context: Context, purpose: LocationPurpose): Boolean =
        permitted(context) && prefs(context).getBoolean(purpose.name, false)

    /** Ohne Androids Erlaubnis (nie erteilt oder entzogen) fangen alle Zwecke von vorne an. */
    fun agree(context: Context, purpose: LocationPurpose) {
        val edit = prefs(context).edit()
        if (!permitted(context)) edit.clear()
        edit.putBoolean(purpose.name, true).apply()
    }
}
