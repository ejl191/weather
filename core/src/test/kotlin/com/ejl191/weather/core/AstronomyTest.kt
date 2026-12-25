package com.ejl191.weather.core

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.abs

/** Reference values come from PyEphem 4.2.1, for the 24 hours after local solar midnight. */
class AstronomyTest {
    private class Row(
        val name: String, val lat: Double, val lon: Double, val start: Long,
        val sunrise: Long?, val sunset: Long?, val moonrise: Long?, val moonset: Long?, val lit: Double, val angle: Double,
    )

    private val rows = listOf(
        Row("NewYork", 40.7128, -74.006, 1798174561L, 1798201099L, 1798234445L, 1798241779L, 1798207011L, 0.959, 203.4),
        Row("NewYork", 40.7128, -74.006, 1806382561L, 1806403390L, 1806448710L, 1806389997L, 1806422526L, 0.438, 277.2),
        Row("NewYork", 40.7128, -74.006, 1813294561L, 1813310671L, 1813364995L, 1813365700L, 1813307871L, 0.998, 176.4),
        Row("Tokyo", 35.69, 139.69, 1798123274L, 1798148924L, 1798184009L, 1798188566L, 1798153018L, 0.982, 195.0),
        Row("Tokyo", 35.69, 139.69, 1806331274L, 1806352300L, 1806397240L, 1806336078L, 1806370212L, 0.494, 270.8),
        Row("Tokyo", 35.69, 139.69, 1813243274L, 1813260308L, 1813312768L, 1813311431L, 1813255953L, 0.991, 169.7),
        Row("Sydney", -33.87, 151.21, 1798120510L, 1798137762L, 1798189635L, 1798194692L, 1798140344L, 0.983, 194.5),
        Row("Sydney", -33.87, 151.21, 1806328510L, 1806350721L, 1806393224L, 1806412672L, 1806377344L, 0.497, 270.5),
        Row("Sydney", -33.87, 151.21, 1813240510L, 1813265948L, 1813301593L, 1813298209L, 1813263264L, 0.990, 169.3),
        Row("Reykjavik", 64.15, -21.94, 1798162066L, 1798197801L, 1798212745L, 1798218927L, 1798204210L, 0.965, 201.4),
        Row("Reykjavik", 64.15, -21.94, 1806370066L, 1806389633L, 1806437547L, null, null, 0.452, 275.7),
        Row("Reykjavik", 64.15, -21.94, 1813282066L, 1813287339L, 1813363357L, null, null, 0.997, 174.7),
        Row("Nairobi", -1.29, 36.82, 1798147963L, 1798169203L, 1798213123L, 1798219139L, 1798173669L, 0.972, 199.1),
        Row("Nairobi", -1.29, 36.82, 1806355963L, 1806377660L, 1806421211L, 1806356141L, 1806401106L, 0.467, 273.9),
        Row("Nairobi", -1.29, 36.82, 1813267963L, 1813289543L, 1813332914L, 1813331480L, 1813286975L, 0.995, 172.9),
        Row("Anchorage", 61.2181, -149.9003, 1798192776L, 1798226130L, 1798245858L, 1798254822L, 1798232367L, 0.948, 206.4),
        Row("Anchorage", 61.2181, -149.9003, 1806400776L, 1806420539L, 1806468035L, 1806417495L, 1806432926L, 0.419, 279.5),
        Row("Anchorage", 61.2181, -149.9003, 1813312776L, 1813321209L, 1813390901L, 1813394785L, 1813316011L, 0.999, 178.7),
    )

    private fun near(label: String, expected: Long?, actual: Long?, seconds: Long) {
        if (expected == null || actual == null) assertEquals(label, expected, actual)
        else assertTrue("$label off by ${actual - expected} s", abs(actual - expected) <= seconds)
    }

    @Test fun `rise and set times match an established library`() {
        for (r in rows) {
            val place = Place(r.name, latitude = r.lat, longitude = r.lon)
            // An offset of whole seconds makes the local day start exactly where the reference does.
            val zone = ZoneOffset.ofTotalSeconds((-r.start).mod(86_400L).toInt().let { if (it > 43_200) it - 86_400 else it })
            val date = java.time.Instant.ofEpochSecond(r.start).atZone(zone).toLocalDate()
            val day = Astronomy.day(place, date, zone)
            assertEquals(r.start, day.start)
            // The sun crosses the horizon at a shallow angle in the far north, which stretches small differences.
            near("${r.name} sunrise", r.sunrise, day.sunrise, 90)
            near("${r.name} sunset", r.sunset, day.sunset, 90)
            near("${r.name} moonrise", r.moonrise, day.moonrise, 120)
            near("${r.name} moonset", r.moonset, day.moonset, 120)
            assertEquals(r.name, r.lit, Astronomy.moonLit(r.start + 43_200), 0.015)
        }
    }

    @Test fun `full and new moons fall at the right time`() {
        val from = 1_798_156_800L // 2026-12-25
        near("full", 1_800_620_238, Astronomy.nextMoon(180.0, from), 600)
        near("new", 1_799_353_459, Astronomy.nextMoon(0.0, from), 600)
        val full = Astronomy.nextMoon(180.0, from)
        assertEquals("Full moon", moonName(Astronomy.moonAngle(full)))
        assertTrue(Astronomy.nextMoon(180.0, full + 60) - full in 29 * 86_400L..30 * 86_400L)
        assertEquals(listOf("New moon", "Waxing crescent", "Full moon", "Waning crescent", "New moon"), listOf(0.0, 40.0, 180.0, 300.0, 359.0).map(::moonName))
    }

    @Test fun `polar days and nights have no sunrise`() {
        val tromso = Place("Troms\u00F8", latitude = 69.65, longitude = 18.96)
        val zone = ZoneId.of("Europe/Oslo")
        val winter = Astronomy.day(tromso, LocalDate.of(2026, 12, 25), zone)
        assertEquals(0L, winter.lightSeconds)
        assertNull(winter.sunrise)
        val summer = Astronomy.day(tromso, LocalDate.of(2027, 6, 21), zone)
        assertEquals(86_400L, summer.lightSeconds)
        assertNull(summer.sunset)
    }

    @Test fun `golden hour brackets sunset, and clock changes keep the day whole`() {
        val nyc = Place("New York", latitude = 40.7128, longitude = -74.006)
        val zone = ZoneId.of("America/New_York")
        val day = Astronomy.day(nyc, LocalDate.of(2026, 12, 25), zone)
        assertEquals(2, day.golden.size)
        assertTrue(day.sunset!! in day.golden[1].start..day.golden[1].end)
        assertTrue(day.golden[1].end - day.golden[1].start in 3000..4500)
        val spring = Astronomy.day(nyc, LocalDate.of(2027, 3, 14), zone)
        assertEquals(23 * 3600L, spring.end - spring.start)
    }
}
