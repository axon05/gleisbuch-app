package io.github.axon05.gleisbuch.app.data

import io.github.axon05.gleisbuch.shared.TrwlTag
import kotlinx.serialization.Serializable

/** Verkehrsmittel, für die ein Standard-Tag gelten kann. Grober als Träwellings Kategorien: so, wie man Tickets kauft. */
enum class Transport {
    EXPRESS, REGIONAL, SUBURBAN, SUBWAY, TRAM, BUS, FERRY, PLANE, TAXI;

    companion object {
        /** Aus Träwellings Kategorie oder der des Autopilot-Fahrplans; null, wenn sie nichts sagt. */
        fun of(category: String?): Transport? = when (category?.lowercase()) {
            "nationalexpress", "national", "express", "longdistance" -> EXPRESS
            "regionalexp", "regional" -> REGIONAL
            "suburban" -> SUBURBAN
            "subway" -> SUBWAY
            "tram" -> TRAM
            "bus" -> BUS
            "ferry" -> FERRY
            "plane" -> PLANE
            "taxi" -> TAXI
            else -> null
        }
    }
}

/**
 * Ein Tag, den neue Check-ins von selbst bekommen, z. B. Ticket = Deutschlandticket in Regio, S-Bahn und Bus.
 * [transports] leer heißt: überall.
 */
@Serializable
data class DefaultTag(val key: String, val value: String, val transports: Set<Transport> = emptySet(), val on: Boolean = true)

/** Schlüssel von Träwellings eigenen Tags. */
object TagKeys {
    const val TICKET = "trwl:ticket"
    const val TRAVEL_CLASS = "trwl:travel_class"
    const val SEAT = "trwl:seat"
    const val WAGON = "trwl:wagon"
    const val LOCOMOTIVE_CLASS = "trwl:locomotive_class"
    const val VEHICLE_NUMBER = "trwl:vehicle_number"
    const val WAGON_CLASS = "trwl:wagon_class"
    const val ROLE = "trwl:role"
    const val PASSENGER_RIGHTS = "trwl:passenger_rights"
    const val PRICE = "trwl:price"
    const val JOURNEY_NUMBER = "trwl:journey_number"
    const val SOCIAL_STATUS = "trwl:social_status"

    /** In der Reihenfolge, in der man sie braucht. */
    val ALL = listOf(TICKET, TRAVEL_CLASS, WAGON, SEAT, SOCIAL_STATUS, LOCOMOTIVE_CLASS, VEHICLE_NUMBER, WAGON_CLASS, PRICE, ROLE, PASSENGER_RIGHTS, JOURNEY_NUMBER)

    /** Setzt nur Gleisbuch selbst: Von Hand anlegen geht nicht, entfernen schon. */
    val OWN = setOf(GleisbuchTags.AUTOPILOT, GleisbuchTags.EVENT)

    private val VALID = Regex("""^\w[^/\n\r%?\\<>]*$""")

    /** Nimmt Träwelling diesen Schlüssel an? */
    fun valid(key: String): Boolean = VALID.matches(key) && key.length <= 255 && key !in OWN
}

/**
 * Welche Tags ein Check-in in einem Verkehrsmittel bekommt. Jeder Schlüssel kommt höchstens einmal vor, mehr nimmt
 * Träwelling nicht: Eine Regel für genau dieses Verkehrsmittel schlägt eine für alle, sonst gewinnt die obere.
 * Ist das Verkehrsmittel unbekannt, gelten nur Regeln für alle. Lieber kein Ticket als das falsche.
 */
fun tagsFor(rules: List<DefaultTag>, category: String?): Map<String, String> {
    val transport = Transport.of(category)
    val active = rules.filter { it.on && it.value.isNotBlank() }
    val exact = active.filter { transport != null && transport in it.transports }
    val general = active.filter { it.transports.isEmpty() }
    return buildMap { (exact + general).forEach { putIfAbsent(it.key, it.value.trim()) } }
}

/** Die Tags eines Check-ins, die im Formular stehen. Das freie Event hat dort seinen eigenen Platz. */
fun List<TrwlTag>.editable(): Map<String, String> = filter { it.key != GleisbuchTags.EVENT }.associate { it.key to it.value }
