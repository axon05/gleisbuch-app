package io.github.axon05.gleisbuch.shared

import kotlinx.serialization.Serializable

/*
 * Konto-Einstellungen bei Träwelling: GET und PUT /api/v1/settings/profile. E-Mail und Passwort stehen dort auch,
 * aber Gleisbuch liest sie nicht einmal: Was man nicht hat, kann man nicht verlieren.
 */

/** Wer einen Check-in sieht. Zahlen von Träwelling. */
object TrwlVisibility {
    const val PUBLIC = 0
    const val UNLISTED = 1
    const val FOLLOWERS = 2
    const val PRIVATE = 3
    const val SIGNED_IN = 4
    const val TRUSTED = 5
}

@Serializable
data class TrwlSettings(
    val username: String = "",
    val displayName: String = "",
    val profilePicture: String? = null,
    val profilePictureSet: Boolean = false,
    val bio: String? = null,
    val privateProfile: Boolean = false,
    /** Suchmaschinen sollen das Profil nicht zeigen. */
    val preventIndex: Boolean = false,
    /** Sichtbarkeit neuer Check-ins. Ohne Vorgabe: Fehlt sie, gilt sie als unbekannt und nicht als öffentlich. */
    val defaultStatusVisibility: Int? = null,
    /** Fahrten nach so vielen Tagen vor anderen verbergen; null: nie. */
    val privacyHideDays: Int? = null,
    /** Adresse des verbundenen Mastodon-Kontos, null ohne. */
    val mastodon: String? = null,
    val mastodonVisibility: Int? = null,
    /** Wer mich mit einchecken darf: forbidden, friends oder list. */
    val friendCheckin: String? = null,
    val likesEnabled: Boolean = true,
    val pointsEnabled: Boolean = true,
)

/** Ein Vorschlag aus GET /api/v1/tags/suggestions: zuletzt benutzt oder gerade häufig. */
@Serializable
data class TrwlTagSuggestion(val key: String, val value: String, val source: String? = null)
