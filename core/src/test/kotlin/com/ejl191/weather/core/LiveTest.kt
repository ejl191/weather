package com.ejl191.weather.core

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant

/** Talks to the real services. Skipped unless LIVE_SHOTS is set. */
class LiveTest {
    private val http = Http()
    private val repo = WeatherRepository(http)
    private val denver = Place("Denver", latitude = 39.7392, longitude = -104.9903)
    private val anchorage = Place("Anchorage", latitude = 61.2181, longitude = -149.9003)
    private val honolulu = Place("Honolulu", latitude = 21.3069, longitude = -157.8583)
    @Before fun gate() = assumeTrue(System.getenv("LIVE_SHOTS") != null)

    @Test fun `weather service covers the states`() = runBlocking {
        val nws = Nws(http, Endpoints())
        for (p in listOf(denver, anchorage, honolulu)) {
            val r = nws.report(p)!!
            println("${p.name}: ${r.office} radar=${r.radarStation} periods=${r.periods.size} ${r.observation} alerts=${nws.alerts(p).map { it.event }}")
            assertTrue(r.periods.isNotEmpty())
        }
    }

    @Test fun `hazards answer`() = runBlocking {
        val hazards = Hazards(http, Endpoints())
        println("${hazards.spaceWeather()} ${hazards.quakes(anchorage).firstOrNull()}")
        assertTrue(hazards.spaceWeather() != null)
    }

    /** Open-Meteo limits by address, so a shared machine can be refused through no fault of the code. */
    @Test fun `open-meteo answers`() = runBlocking {
        val meteo = OpenMeteo(http, Endpoints())
        try {
            val tokyo = meteo.search("Tokyo").first()
            val f = meteo.forecast(tokyo)
            println("$tokyo ${f.current} hours=${f.hours.size} days=${f.days.size} ${meteo.air(tokyo)} sea=${meteo.marine(tokyo)} inland=${meteo.marine(denver)}")
            assertEquals(16, f.days.size)
            assertTrue(f.hours.count { it.precipitation != null } > 360)
            assertEquals(null, meteo.marine(denver))
            println("${f.quarters.size} quarters, next: ${f.nextSpell(Instant.now(), 12)}")
            assertTrue(f.quarters.size >= 48)
            val models = meteo.models(tokyo)
            println(models.groupBy { it.model }.mapValues { it.value.size })
            assertEquals(7, models.map { it.model }.distinct().size)
            assertTrue(models.any { it.time == f.days[1].time })
            assertTrue(f.quarters.first().time <= Instant.now().epochSecond)
        } catch (e: HttpException) {
            assumeTrue("Rate limited", e.code != 429)
            throw e
        }
    }

    @Test fun `active alerts plan cleanly`() = runBlocking {
        val places = listOf(denver, anchorage, Place("Tallahassee", latitude = 30.44, longitude = -84.28),
            Place("New York", latitude = 40.7128, longitude = -74.006), Place("Eureka", latitude = 40.8, longitude = -124.16))
        val found = places.associateWith { repo.alerts(it) }
        val now = Instant.now().epochSecond
        val first = AlertPlanner.plan(found, emptyList(), AlertLevel.ALL, now)
        first.post.forEach { println("${it.key} ${it.alert.severity} ${it.alert.event}: ${it.places.map { p -> p.name }}") }
        assertEquals(first.post.size, first.post.map { it.key }.distinct().size)
        val second = AlertPlanner.plan(found, first.noticed, AlertLevel.ALL, now)
        assertTrue(second.post.isEmpty() && second.clear.isEmpty())
    }

    @Test fun `storm and fire services answer`() = runBlocking {
        val map = repo.storms.load()
        println("${map.storms.map { it.name }} brewing=${map.brewing.map { it.chance }}")
        val fires = repo.fires.load(FireTile(2, 1, 1), Instant.now())
        println("${fires.size} fires over South America")
        assertTrue(fires.size > 50)
    }

    @Test fun `past weather answers`() = runBlocking {
        try {
            val n = repo.normals(Place("New York", latitude = 40.7128, longitude = -74.006), java.time.LocalDate.of(2026, 12, 25))
            println("New York normals: Dec 25 ${n.high(java.time.LocalDate.of(2026, 12, 25))}/${n.low(java.time.LocalDate.of(2026, 12, 25))}, Jul 15 ${n.high(java.time.LocalDate.of(2026, 7, 15))}")
            // The National Weather Service's Central Park normals are about 6 and 30 degrees C.
            assertEquals(6.0, n.high(java.time.LocalDate.of(2026, 12, 25)), 3.0)
            assertEquals(30.0, n.high(java.time.LocalDate.of(2026, 7, 15)), 3.0)
        } catch (e: HttpException) {
            assumeTrue("Rate limited", e.code != 429)
            throw e
        }
    }

    @Test fun `future radar answers`() = runBlocking {
        val frames = FutureRadar(http, Endpoints()).frames(Instant.now())
        println("future radar: ${frames.size} hours from ${Instant.ofEpochSecond(frames.first().time!!)}")
        assertTrue(frames.size >= 12)
    }

    @Test fun `imagery exists`() = runBlocking {
        val now = Instant.now()
        val client = OkHttpClient()
        fun check(label: String, f: TileFrame?, z: Int, x: Int, y: Int): Boolean {
            if (f == null) return false.also { println("$label: no frames") }
            fun once() = client.newCall(Request.Builder().url(f.url(z, x, y)).build()).execute().use {
                val size = it.body!!.bytes().size
                println("$label ${f.time?.let(Instant::ofEpochSecond)}: ${it.code} ${it.header("Content-Type")} $size bytes, ${it.header("Cache-Control")}")
                it.isSuccessful && it.header("Content-Type").orEmpty().startsWith("image/") && size > 0
            }
            return (1..3).any { once() || false.also { Thread.sleep(600) } }
        }
        val spots = mapOf(Satellite.GOES_WEST_COLOR to (2 to 6), Satellite.GOES_WEST_IR to (2 to 6), Satellite.HIMAWARI_IR to (14 to 6))
        val ok = Satellite.entries.map { s ->
            val (x, y) = spots[s] ?: (4 to 6)
            check(s.name, repo.satellites.frames(s, now, 3).lastOrNull(), 4, x, y)
        } + Radar.nexrad(now).let { listOf(check("NEXRAD old", it.first(), 5, 9, 12), check("NEXRAD new", it.last(), 5, 9, 12)) } +
            check("RainViewer", repo.radar.global().lastOrNull(), 5, 9, 12)
        assertTrue(ok.all { it })
    }
}
