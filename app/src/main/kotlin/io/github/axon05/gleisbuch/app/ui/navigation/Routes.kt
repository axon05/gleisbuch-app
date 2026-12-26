package io.github.axon05.gleisbuch.app.ui.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

// Die Ziele der App. Navigation 3 merkt sie sich als Liste (Back Stack), oben liegt der sichtbare Bildschirm.

/** Ein Haupt-Tab: Unter diesen Zielen schwebt die Navigations-Pille. */
sealed interface TopLevelRoute : NavKey

@Serializable
data object FeedRoute : TopLevelRoute

/** Der Autopilot: erkennt den Zug und checkt selbst ein. */
@Serializable
data object AutopilotRoute : TopLevelRoute

/** Das eigene Profil. */
@Serializable
data object ProfileRoute : TopLevelRoute

/** Einchecken, Schritt 1: Bahnhof wählen. */
@Serializable
data object CheckinRoute : NavKey

/** Einchecken, Schritt 2: Abfahrten einer Träwelling-Station. */
@Serializable
data class DeparturesRoute(val stationId: Long, val name: String) : NavKey

/** Einchecken, Schritt 3: Fahrt, Ausstieg, Formular. [stationId] und [plannedDeparture] bestimmen den Einstieg. */
@Serializable
data class TripRoute(
    val tripId: String,
    val lineName: String,
    val stationId: Long,
    val plannedDeparture: String?,
    /** Ausstieg vorwählen, z. B. beim Mitfahren in einem fremden Check-in. */
    val exitStationId: Long? = null,
) : NavKey

/** Ein Träwelling-Check-in, nativ in der App. */
@Serializable
data class RideRoute(val id: Long, /** Gleich das Formular zum Bearbeiten öffnen. */ val edit: Boolean = false) : NavKey

/**
 * Die laufende Fahrt in groß. Ohne [statusId] ist sie (noch) kein Träwelling-Check-in: Simulation, Autopilot.
 * [preview]: nur Debug, zeigt eine alte Fahrt, als wäre man mittendrin.
 */
@Serializable
data class LiveRideRoute(val statusId: Long? = null, val preview: Boolean = false) : NavKey

/** Profil eines anderen Kontos. */
@Serializable
data class UserRoute(val handle: String) : NavKey

@Serializable
data object SettingsRoute : NavKey

/** Die Seiten hinter den Einstellungen. */
@Serializable
enum class SettingsPage { CHECKIN, PRIVACY, PROFILE, AUTOPILOT, DESIGN, APP, WIDGETS, FEEDBACK, LEGAL, LICENSES }

@Serializable
data class SettingsPageRoute(val page: SettingsPage) : NavKey

/** Das Logbuch der App, aus den Einstellungen. */
@Serializable
data object DebugLogRoute : NavKey

@Serializable
data object NotificationsRoute : NavKey

@Serializable
data object PeopleSearchRoute : NavKey
