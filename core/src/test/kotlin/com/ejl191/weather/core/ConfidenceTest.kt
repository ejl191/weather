package com.ejl191.weather.core

import org.junit.Assert.*
import org.junit.Test

class ConfidenceTest {
    private fun of(rain: List<Double>, highs: List<Double> = rain.map { 10.0 }, shown: Double = rain[0]) =
        Confidence(Day(0, 10.0, 5.0, precipitation = shown), rain.mapIndexed { i, r -> ModelDay(0, "m$i", highs[i], 5.0, r) })

    @Test fun `dry everywhere and similar rain both count as agreement`() {
        assertEquals(Agreement.HIGH, of(List(7) { 0.0 }).overall)
        assertEquals(Agreement.HIGH, of(listOf(8.3, 12.0, 10.0, 11.0, 11.7, 13.0, 48.7)).overall) // One stray model.
        assertEquals(Agreement.SOME, of(listOf(8.3, 15.9, 7.7, 10.0, 11.7, 14.3, 48.7)).overall)
        assertEquals(Agreement.HIGH, of(listOf(0.0, 0.4, 0.0, 0.0, 0.0, 0.0, 0.0)).overall)
    }

    @Test fun `all expecting rain but not how much is disagreement`() { // New York, 2026-12-28.
        val c = of(listOf(6.3, 49.8, 11.9, 34.7, 18.8, 61.0, 10.2))
        assertEquals(7, c.wet)
        assertEquals(Agreement.LOW, c.onPrecipitation)
        assertEquals(Agreement.HIGH, c.onTemperature)
        assertEquals(Agreement.LOW, c.overall)
        assertEquals(6.3..61.0, c.precipitation)
    }

    @Test fun `a split over whether it rains is disagreement, a lone dissenter is partial`() {
        assertEquals(Agreement.LOW, of(listOf(23.1, 0.0, 10.0, 0.5, 8.2, 2.9, 0.0)).overall)
        assertEquals(Agreement.SOME, of(listOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 20.0)).overall)
    }

    @Test fun `temperature spread counts, but not one outlier`() {
        val dry = List(7) { 0.0 }
        assertEquals(Agreement.HIGH, of(dry, listOf(12.0, 12.5, 13.0, 13.5, 14.0, 14.0, 4.0)).overall)
        assertEquals(Agreement.SOME, of(dry, listOf(10.0, 11.0, 12.0, 13.0, 14.0, 15.0, 16.0).map { it * 1.3 }).overall)
        assertEquals(Agreement.LOW, of(dry, listOf(0.0, 2.0, 4.0, 8.0, 10.0, 12.0, 14.0)).overall)
    }

    @Test fun `few models never count as high`() {
        assertEquals(Agreement.SOME, of(listOf(0.0, 0.0)).overall)
        assertEquals(Agreement.LOW, of(listOf(0.0, 7.1)).overall)
        val day = Day(0, 1.0, 0.0)
        val report = WeatherReport(Place("X", latitude = 0.0, longitude = 0.0), 0, Forecast("UTC", current = Current(0, 0.0), hours = emptyList(), days = listOf(day)))
        assertNull(report.confidence(day))
        assertNull(report.copy(models = listOf(ModelDay(0, "a", 1.0, 0.0, 0.0), ModelDay(86400, "b", 1.0, 0.0, 0.0))).confidence(day))
    }

    @Test fun `ranges include the forecast shown and read cleanly`() {
        assertEquals(1.0..9.0, of(listOf(2.0, 9.0), shown = 1.0).precipitation)
        val u = Units(UnitSystem.US)
        assertEquals("0.25 to 2.40 in", u.range(6.3, 61.0, u::amount))
        assertEquals("0 to 0.50 in", u.range(0.0, 12.7, u::amount))
        assertEquals("0 to 1.0 in", u.range(0.0, 2.54, u::snow))
        assertEquals("0 in", u.range(0.0, 0.0, u::amount))
        assertEquals("50° to 59°", u.range(10.0, 15.0, u::temperature))
        assertEquals("9°", u.degrees(5.0))
    }
}
