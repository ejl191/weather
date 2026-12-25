package com.ejl191.weather.core

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class AlertPlannerTest {
    private val nyc = Place("New York", latitude = 40.7, longitude = -74.0)
    private val miami = Place("Miami", latitude = 25.8, longitude = -80.2)
    private fun alert(id: String, key: String = id, severity: String = "Severe", event: String = "Flood Watch", replaces: List<String> = emptyList(), expires: Long? = null) =
        Alert(id, event, severity = severity, stormKey = key, replaces = replaces, expires = expires)
    private fun plan(found: Map<Place, List<Alert>?>, before: List<Noticed> = emptyList(), level: AlertLevel = AlertLevel.SEVERE) =
        AlertPlanner.plan(found, before, level, 1000)

    @Test fun `first sighting is news, a repeat check is silent, an update is quiet`() {
        val one = plan(mapOf(nyc to listOf(alert("1", "K"))))
        assertTrue(one.post.single().news)
        assertTrue(plan(mapOf(nyc to listOf(alert("1", "K"))), one.noticed).run { post.isEmpty() && clear.isEmpty() })
        val update = plan(mapOf(nyc to listOf(alert("2", "K"))), one.noticed)
        assertFalse(update.post.single().news)
    }

    @Test fun `getting worse or reaching another place is news`() {
        val one = plan(mapOf(nyc to listOf(alert("1", "K")), miami to emptyList()))
        assertTrue(plan(mapOf(nyc to listOf(alert("2", "K", "Extreme"))), one.noticed).post.single().news)
        val spread = plan(mapOf(nyc to listOf(alert("1", "K")), miami to listOf(alert("1", "K"))), one.noticed).post.single()
        assertTrue(spread.news)
        assertEquals(listOf(nyc, miami), spread.places)
    }

    @Test fun `updates without an event number are followed by reference`() {
        val one = plan(mapOf(nyc to listOf(alert("1"))))
        val two = plan(mapOf(nyc to listOf(alert("2", replaces = listOf("1")))), one.noticed)
        assertFalse(two.post.single().news)
        assertEquals("1", two.post.single().key)
        val three = plan(mapOf(nyc to listOf(alert("3", replaces = listOf("1", "2")))), two.noticed)
        assertFalse(three.post.single().news)
        assertTrue(three.clear.isEmpty())
    }

    @Test fun `ended alerts clear, but a failed check neither clears nor repeats`() {
        val one = plan(mapOf(nyc to listOf(alert("1", "K"))))
        assertEquals(listOf("K"), plan(mapOf(nyc to emptyList()), one.noticed).clear)
        assertEquals(listOf("K"), plan(emptyMap(), one.noticed).clear) // Place removed.
        val failed = plan(mapOf(nyc to null), one.noticed)
        assertTrue(failed.clear.isEmpty() && failed.post.isEmpty())
        assertTrue(plan(mapOf(nyc to listOf(alert("1", "K"))), failed.noticed).post.isEmpty())
    }

    @Test fun `one failed place does not cause a repeat when it comes back`() {
        val both = plan(mapOf(nyc to listOf(alert("1", "K")), miami to listOf(alert("1", "K"))))
        val half = plan(mapOf(nyc to listOf(alert("1", "K")), miami to null), both.noticed)
        assertTrue(plan(mapOf(nyc to listOf(alert("1", "K")), miami to listOf(alert("1", "K"))), half.noticed).post.isEmpty())
    }

    @Test fun `level filters, and unrated emergencies still get through`() {
        val alerts = listOf(alert("1", severity = "Minor"), alert("2", severity = "Moderate"), alert("3"), alert("4", severity = "Extreme"),
            alert("5", severity = "Unknown", event = "Civil Emergency Message"), alert("6", severity = "Unknown", event = "Air Quality Alert"))
        fun ids(l: AlertLevel) = plan(mapOf(nyc to alerts), level = l).post.map { it.alert.id }.toSet()
        assertEquals(setOf("4"), ids(AlertLevel.EXTREME))
        assertEquals(setOf("3", "4", "5"), ids(AlertLevel.SEVERE))
        assertEquals(setOf("2", "3", "4", "5", "6"), ids(AlertLevel.MODERATE))
        assertEquals(6, ids(AlertLevel.ALL).size)
        assertTrue(plan(mapOf(nyc to listOf(alert("1", expires = 999)))).post.isEmpty())
    }

    private val start = 1_800_000_000L
    private fun spell(vararg mm: Double, snow: Double = 0.0, code: Int = 61, at: Long = start) = Forecast(
        "UTC", current = Current(start, 0.0), hours = emptyList(), days = emptyList(),
        quarters = mm.mapIndexed { i, p -> Quarter(start + i * 900, p, if (p > 0) snow else 0.0, code) },
    ).nextSpell(Instant.ofEpochSecond(at))

    @Test fun `rain ahead has a start and an end`() {
        val s = spell(0.0, 0.0, 0.5, 0.4, 0.0, 0.3, 0.0, 0.0, 0.0, 0.0, 0.0, 0.6)!!
        assertEquals(start + 1800, s.start)
        assertEquals(start + 6 * 900, s.end) // The short break is ignored, the later shower is separate.
        assertEquals(Falling.RAIN, s.falling)
    }

    @Test fun `rain now has no start, and may outlast the data`() {
        assertEquals(Spell(Falling.RAIN, null, start + 900, start + 1800), spell(0.5, 0.0, at = start + 60))
        assertNull(spell(0.5, 0.5, 0.5, at = start + 60)!!.end)
    }

    @Test fun `dry, trace, distant and stale mean nothing to say`() {
        assertNull(spell(0.0, 0.0))
        assertNull(spell(0.05, 0.05))
        assertNull(spell(*DoubleArray(30), 1.0))
        assertNull(spell(1.0, 1.0, at = start + 7200))
    }

    @Test fun `snow, mix and ice are named`() {
        assertEquals(Falling.SNOW, spell(1.0, 1.0, snow = 0.7)!!.falling)
        assertEquals(Falling.MIX, spell(1.0, 1.0, snow = 0.3)!!.falling)
        assertEquals(Falling.ICE, spell(1.0, 1.0, code = 66)!!.falling)
    }
}
