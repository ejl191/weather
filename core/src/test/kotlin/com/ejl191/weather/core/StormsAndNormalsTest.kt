package com.ejl191.weather.core

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

/** Storms use Hurricane Center advisory 20 for Hurricane Milton, 2024-10-09, in the live service's layout. */
class StormsAndNormalsTest {
    private val server = MockWebServer()
    private val milton = Json.parseToJsonElement(javaClass.classLoader!!.getResource("milton.json")!!.readText())
    private var reply: (RecordedRequest) -> String = { r -> milton[Regex("MapServer/(\\d+)/").find(r.path!!)!!.groupValues[1]].toString() }

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse().setBody(reply(request))
        }
        server.start()
    }

    @After fun stop() = server.shutdown()

    @Test fun `a real hurricane reads correctly`() = runBlocking {
        val map = Storms(Http(), Endpoints(storms = server.url("/"))).load()
        val storm = map.storms.single()
        assertEquals("Hurricane Milton", storm.name)
        assertEquals(Spot(27.6, -82.0), storm.now.at)
        assertEquals("104 mph", Units(UnitSystem.US).speed(storm.now.windMs))
        assertEquals(listOf("2", "1", "1", "S", "S", "S", "S", "D"), storm.points.map { it.mark })
        assertEquals(listOf(0, 12, 24, 36, 48, 60, 72, 96), storm.points.map { it.hour })
        assertEquals(1, map.cones.size)
        assertEquals(8, map.tracks.single().size)
        assertEquals(13, map.past.size)
        assertEquals(setOf(CoastAlert.HURRICANE_WARNING, CoastAlert.HURRICANE_WATCH, CoastAlert.TROPICAL_WARNING), map.coast.map { it.first }.toSet())
    }

    @Test fun `no storms is empty, but an error is an error`() {
        val storms = Storms(Http(), Endpoints(storms = server.url("/")))
        reply = { """{"type":"FeatureCollection","features":[]}""" }
        assertTrue(runBlocking { storms.load() }.storms.isEmpty())
        reply = { r -> if ("/7/" in r.path!!) """{"error":{"code":400,"message":"Failed to execute query."}}""" else """{"features":[]}""" }
        assertThrows(IOException::class.java) { runBlocking { storms.load() } }
    }

    private fun years(value: (LocalDate) -> Pair<Double, Double>): String {
        val days = generateSequence(LocalDate.of(2011, 1, 1)) { it.plusDays(1) }.takeWhile { it.year < 2026 }.toList()
        return """{"daily":{"time":[${days.joinToString { "\"$it\"" }}],"temperature_2m_max":[${days.joinToString { "${value(it).first}" }}],
            "temperature_2m_min":[${days.joinToString { if (it == days[5]) "null" else "${value(it).second}" }}]}}"""
    }

    @Test fun `normals average each date over the years and wrap at new year`() = runBlocking {
        val meteo = OpenMeteo(Http(), Endpoints(archive = server.url("/")))
        reply = { r ->
            assertEquals("2011-01-01", r.requestUrl!!.queryParameter("start_date"))
            assertEquals("2025-12-31", r.requestUrl!!.queryParameter("end_date"))
            // Even years 2 degrees warmer, and a step between December and January.
            years { d -> (if (d.monthValue == 12) 10.0 else 0.0).let { it + (d.year % 2) * 2 to it - 5.0 } }
        }
        val n = meteo.normals(Place("X", latitude = 1.0, longitude = 1.0), LocalDate.of(2026, 12, 25))
        assertEquals(2011 to 2025, n.firstYear to n.lastYear)
        assertEquals(1 + 1 / 15.0, n.high(LocalDate.of(2026, 7, 4)), 0.02)
        assertEquals(-5.0, n.low(LocalDate.of(2027, 2, 28)), 0.001)
        assertEquals(n.low(LocalDate.of(2028, 2, 29)), -5.0, 0.001)
        assertTrue(n.low(LocalDate.of(2026, 12, 31)) in -0.5..0.8) // About half December, half January.
        val warm = Day(0, high = 11.07, low = 5.0)
        assertEquals(10.0, n.departure(warm, LocalDate.of(2026, 7, 4)), 0.02)
    }

    @Test fun `an empty archive is an error, not a normal of zero`() {
        reply = { """{"daily":{"time":["2011-01-01"],"temperature_2m_max":[1],"temperature_2m_min":[0]}}""" }
        assertThrows(IOException::class.java) {
            runBlocking { OpenMeteo(Http(), Endpoints(archive = server.url("/"))).normals(Place("X", latitude = 1.0, longitude = 1.0), LocalDate.of(2026, 1, 1)) }
        }
    }
}
