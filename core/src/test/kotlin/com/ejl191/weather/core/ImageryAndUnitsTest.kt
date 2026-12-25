package com.ejl191.weather.core

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class ImageryAndUnitsTest {
    private val now = Instant.parse("2026-12-25T02:37:12Z")

    @Test fun `satellites are chosen by longitude, live color first`() {
        assertEquals(Satellite.GOES_EAST_COLOR, Satellite.forLongitude(-74.0).first())
        assertEquals(Satellite.GOES_WEST_COLOR, Satellite.forLongitude(-157.8).first())
        assertEquals(Satellite.HIMAWARI_IR, Satellite.forLongitude(139.7).first())
        assertEquals(listOf(Satellite.VIIRS, Satellite.MODIS), Satellite.forLongitude(10.0))
    }

    @Test fun `frame address`() = assertEquals(
        "https://gibs.earthdata.nasa.gov/wmts/epsg3857/best/GOES-East_ABI_GeoColor/default/" +
            "2026-12-25T01:50:00Z/GoogleMapsCompatible_Level7/4/6/5.png",
        Satellite.GOES_EAST_COLOR.frame(Instant.parse("2026-12-25T01:50:00Z")).url(4, 5, 6),
    )

    @Test fun `available times honor gaps, days and empty feeds`() {
        val c = SatelliteCatalog(Http(), Endpoints())
        fun times(d: String) = c.times("<Domains><Domain>$d</Domain></Domains>").map { it.toString() }
        assertEquals(
            listOf("2026-12-25T01:00:00Z", "2026-12-25T01:10:00Z", "2026-12-25T01:30:00Z"),
            times("2026-12-25T01:00:00Z/2026-12-25T01:10:00Z/PT10M,2026-12-25T01:30:00Z/2026-12-25T01:30:00Z/PT10M"),
        )
        assertEquals(listOf("2026-12-23T00:00:00Z", "2026-12-24T00:00:00Z"), times("2026-12-23/2026-12-24/P1D"))
        assertEquals(emptyList<String>(), times(""))
        assertThrows(java.io.IOException::class.java) { c.times("<html/>") }
    }

    @Test fun `nexrad loop ends at the live layer`() {
        val f = Radar.nexrad(now)
        assertEquals(11, f.size)
        assertTrue(f.first().template.contains("-m50m/"))
        assertTrue(f.last().template.contains("nexrad-n0q-900913/"))
        assertNotEquals(f.last().template, Radar.nexrad(now.plusSeconds(300)).last().template)
    }

    @Test fun distance() {
        val nyc = Place("", latitude = 40.7128, longitude = -74.006)
        assertEquals(1758.0, nyc.distanceKm(Place("", latitude = 25.7617, longitude = -80.1918)), 5.0)
        assertEquals(0.0, nyc.distanceKm(nyc), 0.0)
    }

    @Test fun `trace amounts never read as zero`() {
        val us = Units(UnitSystem.US)
        assertEquals(listOf("0 in", "<0.01 in", "0.72 in"), listOf(0.0, 0.1, 18.4).map(us::amount))
        assertEquals("<0.1 mm", Units(UnitSystem.METRIC).amount(0.02))
        assertEquals("1.0 in", us.snow(2.54))
    }

    @Test fun `a day holds its own local hours`() {
        val start = Instant.parse("2026-12-25T05:00:00Z").epochSecond // Midnight in New York
        val f = Forecast("America/New_York", current = Current(start, 0.0), days = listOf(Day(start, 1.0, 0.0)),
            hours = (-3L..30L).map { Hour(start + it * 3600, 0.0, precipitation = if (it == 4L) 3.0 else 0.5) })
        val date = f.dateOf(f.days[0])
        assertEquals("2026-12-25", date.toString())
        assertEquals(24, f.hoursOf(date, Instant.ofEpochSecond(start - 9000)).size)
        assertEquals(14, f.hoursOf(date, Instant.ofEpochSecond(start + 10 * 3600 + 1800)).size)
        val p = Precipitation.over(f.hoursOf(date, Instant.EPOCH))
        assertEquals(14.5, p.total, 1e-9)
        assertEquals(start + 4 * 3600, p.peak!!.time)
        assertNull(Precipitation.over(emptyList()).peak)
    }

    @Test fun units() {
        val us = Units(UnitSystem.US)
        assertEquals("32°", us.temperature(0.0))
        assertEquals("0°", Units(UnitSystem.METRIC).temperature(-0.4))
        assertEquals("22 mph", us.speed(10.0))
        assertEquals("29.92 inHg", us.pressure(1013.25))
        assertEquals("N", Units.compass(359.0))
        assertEquals("SW", Units.compass(225.0))
    }
}
