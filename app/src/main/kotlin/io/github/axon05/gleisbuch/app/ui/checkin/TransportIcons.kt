package io.github.axon05.gleisbuch.app.ui.checkin

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsBoat
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.DirectionsRailway
import androidx.compose.material.icons.filled.DirectionsTransit
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.LocalTaxi
import androidx.compose.material.icons.filled.Subway
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Tram
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Symbol für eine Beförderungsart. Nimmt beides: Träwellings Produkte (nationalExpress, regionalExp, suburban …)
 * und die Filter-Namen der Abfahrtstafel (express, regional …). Unbekanntes wird ein Zug; im Zweifel
 * ist es bei uns ohnehin der Schienenersatzverkehr.
 */
fun transportIcon(type: String?): ImageVector = when (type?.lowercase()) {
    "nationalexpress", "national", "express", "longdistance" -> Icons.Filled.Train
    "regionalexp", "regional" -> Icons.Filled.DirectionsRailway
    "suburban" -> Icons.Filled.DirectionsTransit
    "subway" -> Icons.Filled.Subway
    "tram" -> Icons.Filled.Tram
    "bus" -> Icons.Filled.DirectionsBus
    "ferry" -> Icons.Filled.DirectionsBoat
    "plane" -> Icons.Filled.Flight
    "taxi" -> Icons.Filled.LocalTaxi
    else -> Icons.Filled.Train
}
