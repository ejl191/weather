package com.ejl191.weather

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.ejl191.weather.core.Place
import com.ejl191.weather.ui.Look
import com.ejl191.weather.ui.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class PaletteTest {
    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    @Test fun `text is readable in every palette`() {
        for (p in Palette.entries) {
            for (under in listOf(p.ground, p.panel)) for ((name, text) in listOf("accent" to p.accent, "ink" to p.ink, "muted" to p.muted, "warning" to p.warning)) {
                val c = contrast(text, under)
                assertTrue("${p.name} $name is only $c", c >= 4.5f)
            }
            assertTrue("${p.name} chosen chip ${contrast(p.ink, p.line)}", contrast(p.ink, p.line) >= 4.5f)
            assertTrue("${p.name} button ${contrast(p.ground, p.accent)}", contrast(p.ground, p.accent) >= 4.5f)
            assertTrue("${p.name} dial ${contrast(p.glow, p.panel)}", contrast(p.glow, p.panel) >= 3f)
        }
    }

    @Test fun `colors follow the sun at the place, unless one is chosen`() {
        val nyc = Place("New York", latitude = 40.7128, longitude = -74.006)
        fun at(t: String, place: Place? = nyc, look: Look = Look.SKY) = look.palette(place, Instant.parse(t))
        assertEquals(Palette.IVORY, at("2026-12-25T17:00:00Z"))
        assertEquals(Palette.COPPER, at("2026-12-25T21:34:00Z")) // Sunset
        assertEquals(Palette.MIDNIGHT, at("2026-12-25T23:30:00Z"))
        assertEquals(Palette.COPPER, at("2026-12-25T12:18:00Z")) // Sunrise
        assertEquals(Palette.MIDNIGHT, at("2026-12-25T17:00:00Z", Place("Tokyo", latitude = 35.69, longitude = 139.69)))
        assertEquals(Palette.MIDNIGHT, at("2026-12-25T17:00:00Z", null))
        assertEquals(Palette.COPPER, at("2026-12-25T17:00:00Z", look = Look.COPPER))
    }
}
