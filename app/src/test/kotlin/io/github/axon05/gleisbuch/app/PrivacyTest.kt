package io.github.axon05.gleisbuch.app

import io.github.axon05.gleisbuch.app.autopilot.BoardPortal
import io.github.axon05.gleisbuch.app.autopilot.TraceSink
import io.github.axon05.gleisbuch.app.data.DirectTraewelling
import io.github.axon05.gleisbuch.app.data.coarse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Was die Datenschutzerklärung verspricht, muss der Code auch halten. */
class PrivacyTest {
    @Test
    fun `asks the portal only in the train's wifi`() {
        assertTrue(BoardPortal.isTrainWifi("\"WIFIonICE\""))
        assertTrue(BoardPortal.isTrainWifi("WIFI@DB"))
        listOf(null, "", "<unknown ssid>", "\"Zuhause\"", "\"WIFIonICE-Gast\"").forEach { assertFalse(BoardPortal.isTrainWifi(it)) }
    }

    @Test
    fun `rounds the own location to an area`() {
        assertEquals(50.945, coarse(50.94253), 1e-9)
        assertEquals(coarse(50.9431), coarse(50.9469), 1e-9)
    }

    @Test
    fun `keeps coordinates out of the log`() {
        val line = """{"ev":"input","lat":50.9425,"lon":-6.95,"text":"Stop(at=LatLon(lat=50.9425, lon=6.9582), platform=7)"}"""
        assertEquals("""{"ev":"input","lat":null,"lon":null,"text":"Stop(at=LatLon(lat=null, lon=null), platform=7)"}""", TraceSink.withoutCoordinates(line))
    }

    @Test
    fun `asks Träwelling only for rights it uses`() {
        assertFalse(DirectTraewelling.SCOPES.any { "export" in it })
    }
}
