package io.github.axon05.gleisbuch.app.autopilot

import androidx.annotation.StringRes
import io.github.axon05.gleisbuch.app.R

/**
 * Wie der Autopilot das Fahrzeug nennt. Es geht um den ganzen Nahverkehr: Ein Bus heißt Bus, ein Zug Zug, und wenn
 * unklar ist, womit man fährt, heißt es neutral "Abfahrt". Niemand sitzt gern im "Zug", der in Wahrheit ein SEV ist.
 */
enum class Vehicle(@StringRes val which: Int, @StringRes val stillAboard: Int) {
    Bus(R.string.autopilot_which_bus, R.string.autopilot_still_aboard_bus),
    Tram(R.string.autopilot_which_tram, R.string.autopilot_still_aboard_tram),
    Subway(R.string.autopilot_which_subway, R.string.autopilot_still_aboard_subway),
    Ferry(R.string.autopilot_which_ferry, R.string.autopilot_still_aboard_ferry),
    Train(R.string.autopilot_which_train, R.string.autopilot_still_aboard),
    Any(R.string.autopilot_which_departure, R.string.autopilot_still_aboard_any);

    companion object {
        /** Aus dem Träwelling-Produkt; unbekannt heißt hier ehrlich "weiß nicht", nicht "Zug". */
        fun of(product: String?): Vehicle = when (product) {
            "bus", "taxi" -> Bus
            "tram" -> Tram
            "subway" -> Subway
            "ferry" -> Ferry
            "suburban", "regional", "regionalExp", "national", "nationalExpress" -> Train
            else -> Any
        }

        /** Alle gleich: deren Name. Gemischt (Bus und S-Bahn am selben Bahnhof): "Abfahrt". */
        fun of(products: Collection<String?>): Vehicle = products.map(::of).distinct().singleOrNull() ?: Any
    }
}

val JourneyState.WhichTrain.vehicle: Vehicle
    get() = Vehicle.of(options.filter { it.ruledOut == null }.ifEmpty { options }.map { it.trip.departure.product })

val JourneyState.WhichExit.vehicle: Vehicle get() = Vehicle.of(leg.trip.departure.product)
