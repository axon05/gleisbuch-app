package io.github.axon05.gleisbuch.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import io.github.axon05.gleisbuch.app.BuildConfig

/** Seiten der Website, auf Deutsch oder Englisch. */
enum class SitePage(private val de: String, private val en: String) {
    PRIVACY("datenschutz", "privacy"),
    IMPRINT("impressum", "legal-notice"),
    TERMS("nutzungsregeln", "terms"),
    DELETE("daten-loeschen", "delete-data");

    fun url(german: Boolean) = BuildConfig.WEBSITE_URL + if (german) "/$de/" else "/en/$en/"
}

fun Context.isGerman(): Boolean = resources.configuration.locales[0].language == "de"

fun Context.openSite(page: SitePage) = openWeb(page.url(isGerman()))

/** Öffnet eine Adresse im Browser-Tab. Hat das Handy keinen Browser, passiert nichts. */
fun Context.openWeb(url: String) {
    try {
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(this, Uri.parse(url))
    } catch (_: ActivityNotFoundException) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }
}
