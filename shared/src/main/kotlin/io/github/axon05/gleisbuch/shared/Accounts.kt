package io.github.axon05.gleisbuch.shared

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/** Damit spricht die App mit Träwelling ([apiBase] + /api/v1/…), bis es abläuft. */
@Serializable
data class TraewellingAccessToken(val accessToken: String, val expiresAt: Instant, val apiBase: String)

/** Das eigene Konto, so wie Träwelling es nennt. */
@Serializable
data class User(
    val id: String,
    val handle: String,
    val displayName: String,
    val createdAt: Instant,
    /** Fahrten sehen nur angenommene Follower. */
    val privateProfile: Boolean = false,
    /** Profilbild von Träwelling. Ohne eigenes Bild liefert Träwelling hier einen Platzhalter. */
    val avatarUrl: String? = null,
    /** Hat das Konto ein eigenes Bild? null, solange die Einstellungen von Träwelling noch nicht geladen sind. */
    val ownPicture: Boolean? = null,
) {
    /** Nur das eigene Bild, nie der Platzhalter: für die Stellen, an denen es dich auf einer Linie zeigt. */
    val face: String? get() = avatarUrl.takeIf { ownPicture == true }
}

/** Kurzform eines Kontos, z. B. in Listen. */
@Serializable
data class UserSummary(
    val id: String,
    val handle: String,
    val displayName: String,
    val avatarUrl: String? = null,
)

/** Ein öffentliches Profil mit Zahlen. */
@Serializable
data class UserProfile(
    val user: UserSummary,
    val followerCount: Int = 0,
    val followingCount: Int = 0,
    /** Der Aufrufer folgt diesem Konto. */
    val followedByMe: Boolean = false,
    /** Der Aufrufer hat dieses Konto blockiert. */
    val blockedByMe: Boolean = false,
    /** Der Aufrufer hat angefragt, die Antwort steht aus. */
    val followRequested: Boolean = false,
    /** Der Aufrufer hat dieses Konto stummgeschaltet: Seine Posts fehlen im eigenen Feed. */
    val mutedByMe: Boolean = false,
    val privateProfile: Boolean = false,
    val traewelling: TraewellingStats? = null,
)

/** Fahrten-Zahlen eines Träwelling-Kontos fürs Profil. */
@Serializable
data class TraewellingStats(
    val distanceMeters: Long,
    val durationMinutes: Long,
    val points: Long,
    val bio: String? = null,
    /** Aus den Check-ins gezählt, die die App lesen darf. null = noch nicht gezählt. */
    val rides: Int? = null,
    /** Likes auf diesen Check-ins. */
    val rideLikes: Int = 0,
    /** Das Konto sammelt keine Punkte. */
    val pointsOff: Boolean = false,
)
