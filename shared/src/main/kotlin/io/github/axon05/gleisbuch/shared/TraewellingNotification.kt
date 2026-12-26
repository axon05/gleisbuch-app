package io.github.axon05.gleisbuch.shared

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** Eine Benachrichtigung von Träwelling (GET /api/v2/notifications). [data] hängt von [type] ab. */
@Serializable
data class TrwlNotification(
    val id: String,
    /** StatusLiked, UserFollowed, FollowRequestIssued, FollowRequestApproved, UserJoinedConnection, UserMentioned … */
    val type: String = "",
    /** Fertiger Satz von Träwelling, für Arten, die wir nicht kennen. */
    val lead: String? = null,
    val notice: String? = null,
    val link: String? = null,
    /** Objekt; leer schickt PHP eine Liste. */
    val data: JsonElement = JsonNull,
    val readAt: String? = null,
    val createdAt: String,
) {
    private fun part(name: String): JsonObject? = (data as? JsonObject)?.get(name) as? JsonObject
    private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

    private val person: JsonObject? get() = part("liker") ?: part("follower") ?: part("creator") ?: part("user")

    /** Wer dahinter steckt: Benutzername und Anzeigename. */
    val username: String? get() = person?.text("username")
    val displayName: String? get() = person?.text("name") ?: username

    /** Die Fahrt, um die es geht. */
    val statusId: Long? get() = (part("status")?.get("id") as? JsonPrimitive)?.longOrNull
    val line: String? get() = part("trip")?.text("lineName") ?: part("checkin")?.let { it.text("linename") ?: it.text("line") }
    val origin: String? get() = part("checkin")?.text("origin") ?: (part("trip")?.get("origin") as? JsonObject)?.text("name")
    val destination: String? get() = part("checkin")?.text("destination") ?: (part("trip")?.get("destination") as? JsonObject)?.text("name")
}
