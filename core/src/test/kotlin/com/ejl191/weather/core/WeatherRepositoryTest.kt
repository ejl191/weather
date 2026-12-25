package com.ejl191.weather.core

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue

class WeatherRepositoryTest {
    private val server = MockWebServer()
    private val routes = mutableMapOf<String, MockResponse>()
    private val seen = ConcurrentLinkedQueue<RecordedRequest>()
    private lateinit var repo: WeatherRepository
    private val nyc = Place("New York", latitude = 40.712776, longitude = -74.005974)
    private val paris = Place("Paris", latitude = 48.8566, longitude = 2.3522)

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                seen += request
                val models = request.requestUrl!!.queryParameter("models") != null
                return routes[(if (models) "models:" else "") + request.requestUrl!!.encodedPath] ?: MockResponse().setResponseCode(404)
            }
        }
        server.start()
        val u = server.url("/")
        repo = WeatherRepository(Http(retryDelays = listOf(1, 1)), Endpoints(u, u, u, u, u, u, u, u, u, u))
        ok("/v1/forecast", FORECAST)
        ok("models:/v1/forecast", MODELS)
        ok("/v1/air-quality", """{"current":{"us_aqi":42,"pm2_5":8.1}}""")
        ok("/v1/marine", """{"current":{"wave_height":null}}""")
        ok("/products/noaa-planetary-k-index.json", """[["time_tag","Kp"],["2026-12-25 00:00:00","4.33"]]""")
        ok("/fdsnws/event/1/query", """{"features":[{"id":"q1","properties":{"mag":3.1,"place":"NJ","time":1766620800000},"geometry":{"coordinates":[-74,40,5.5]}}]}""")
        ok("/alerts/active", """{"features":[
            {"properties":{"id":"a","event":"Wind Advisory","severity":"Minor","expires":"2026-12-25T10:00:00-05:00"}},
            {"properties":{"id":"b","event":"Blizzard Warning","severity":"Extreme","ends":null,"expires":"2026-12-25T10:00:00-05:00"}}]}""")
        ok("/points/40.7128,-74.006", """{"properties":{"gridId":"OKX","gridX":33,"gridY":35,"radarStation":"KDIX"}}""")
        ok("/gridpoints/OKX/33,35/forecast", """{"properties":{"periods":[{"name":"Tonight","detailedForecast":"Snow."}]}}""")
        ok("/gridpoints/OKX/33,35/stations", """{"features":[{"properties":{"stationIdentifier":"BLANK","name":"Blank"}},{"properties":{"stationIdentifier":"KNYC","name":"Central Park"}}]}""")
        ok("/stations/BLANK/observations/latest", """{"properties":{"timestamp":"2026-12-25T00:51:00+00:00","temperature":{"value":null}}}""")
        ok("/stations/KNYC/observations/latest", """{"properties":{"timestamp":"2026-12-25T00:51:00+00:00","temperature":{"value":-1.1},"windSpeed":{"value":36},"barometricPressure":{"value":101300}}}""")
    }

    @After fun stop() = server.shutdown()
    private fun ok(path: String, body: String) { routes[path] = MockResponse().setBody(body) }

    @Test fun `combines every source`() = runBlocking {
        val r = repo.report(nyc)
        assertEquals(emptyMap<Source, String>(), r.failures)
        assertEquals(-0.5, r.forecast.current.temperature, 0.0)
        assertEquals(2, r.forecast.hours.size)
        assertEquals(listOf("Blizzard Warning", "Wind Advisory"), r.alerts.map { it.event })
        assertEquals(1798210800L, r.alerts[0].expires)
        assertEquals("KDIX", r.nws!!.radarStation)
        assertEquals("KNYC", r.nws!!.observation!!.stationId)
        assertEquals(10.0, r.nws!!.observation!!.windSpeed!!, 0.001)
        assertEquals(1013.0, r.nws!!.observation!!.pressure!!, 0.001)
        assertNull(r.marine)
        assertEquals(4.33, r.space!!.kpIndex, 0.0)
        assertEquals(5.5, r.quakes.single().depthKm!!, 0.0)
    }

    @Test fun `null hours are dropped and polar sun times are absent`() = runBlocking {
        val f = repo.report(nyc).forecast
        assertEquals(listOf(100L, 300L), f.hours.map { it.time })
        assertNull(f.days.single().sunrise)
    }

    @Test fun `one failed source does not sink the report`() = runBlocking {
        routes["/alerts/active"] = MockResponse().setResponseCode(503)
        routes["/v1/air-quality"] = MockResponse().setBody("<html>")
        val r = repo.report(nyc)
        assertEquals(setOf(Source.ALERTS, Source.AIR), r.failures.keys)
        assertNotNull(r.nws)
    }

    @Test fun `a busy server is retried, a missing page is not`() = runBlocking {
        val body = routes.getValue("/v1/forecast")
        var calls = 0
        val normal = server.dispatcher
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.requestUrl!!.encodedPath == "/v1/forecast" && request.requestUrl!!.queryParameter("models") == null) {
                    if (++calls < 3) MockResponse().setResponseCode(429) else body
                } else normal.dispatch(request)
        }
        repo.report(paris)
        assertEquals(3, calls)
        routes -= "/v1/air-quality"
        seen.clear()
        assertEquals(setOf(Source.AIR), repo.report(paris).failures.keys)
        assertEquals(1, seen.count { it.path!!.startsWith("/v1/air-quality") })
    }

    @Test fun `tests and finished alerts are dropped, updates keep one key`() = runBlocking {
        fun f(id: String, extra: String) = """{"properties":{"id":"$id","event":"Flood Watch","severity":"Severe",$extra}}"""
        val vtec = """"parameters":{"VTEC":["/O.CON.KOKX.FA.A.0012.000000T0000Z-261225T1200Z/"]}"""
        ok("/alerts/active", """{"features":[
            ${f("t", """"status":"Test"""")}, ${f("p", """"status":"Actual","urgency":"Past"""")}, ${f("c", """"messageType":"Cancel"""")},
            ${f("a", """"status":"Actual","references":[{"identifier":"z"}],$vtec""")}, ${f("b", """"status":"Actual"""")}]}""")
        val alerts = repo.alerts(nyc)
        assertEquals(listOf("a", "b"), alerts.map { it.id })
        assertEquals(listOf("KOKX.FA.A.0012", "b"), alerts.map { it.stormKey })
        assertEquals(listOf("z"), alerts[0].replaces)
        assertEquals(emptyList<Alert>(), repo.alerts(paris))
    }

    @Test fun `quarter hours start fifteen minutes before their stamp`() = runBlocking {
        ok("/v1/forecast", """{"timezone":"UTC","current":{"time":0,"temperature_2m":1},
            "minutely_15":{"time":[900,1800],"precipitation":[0.4,null],"snowfall":[0.1,0],"weather_code":[61,61]}}""")
        assertEquals(listOf(Quarter(0, 0.4, 0.1, 61)), repo.report(paris).forecast.quarters)
    }

    @Test fun `models are kept apart, and half-covered days dropped`() = runBlocking {
        val r = repo.report(paris)
        assertEquals(
            listOf(ModelDay(0, "GFS, United States", 5.0, 1.0, 2.0, 0.5), ModelDay(86400, "GFS, United States", 6.0, 2.0, 0.0), ModelDay(0, "ECMWF, Europe", 7.0, 3.0, 4.0)),
            r.models,
        )
        ok("models:/v1/forecast", "{}")
        val without = repo.report(paris)
        assertEquals(setOf(Source.MODELS), without.failures.keys)
        assertTrue(without.models.isEmpty())
    }

    @Test fun `malformed alerts are a failure, not an all clear`() = runBlocking {
        ok("/alerts/active", """{"title":"Unexpected Problem"}""")
        assertEquals(setOf(Source.ALERTS), repo.report(nyc).failures.keys)
    }

    @Test fun `main forecast failure is an error`() {
        routes["/v1/forecast"] = MockResponse().setResponseCode(500)
        assertThrows(IOException::class.java) { runBlocking { repo.report(nyc) } }
    }

    @Test fun `NWS is not called abroad`() = runBlocking {
        val r = repo.report(paris)
        assertNull(r.nws)
        assertTrue(seen.none { it.path!!.startsWith("/points") || it.path!!.startsWith("/alerts") })
    }

    @Test fun `space weather accepts object rows`() = runBlocking {
        ok("/products/noaa-planetary-k-index.json", """[{"time_tag":"2026-12-25T00:00:00","Kp":5.0}]""")
        assertEquals(5.0, repo.report(paris).space!!.kpIndex, 0.0)
    }

    @Test fun `search builds a readable region`() = runBlocking {
        ok("/v1/search", """{"results":[{"name":"Paris","admin1":"Texas","country":"United States","latitude":33.66,"longitude":-95.55}]}""")
        assertEquals("Texas, United States", repo.search(" Paris ").single().region)
        assertEquals("Paris", seen.last().requestUrl!!.queryParameter("name"))
    }

    @Test fun `amounts belong to the hour that follows`() = runBlocking {
        ok("/v1/forecast", """{"timezone":"UTC","current":{"time":0,"temperature_2m":1},
            "hourly":{"time":[0,3600,7200],"temperature_2m":[1,1,1],"precipitation":[9,2,0.5],"snowfall":[0,1.4,0],"precipitation_probability":[10,80,40]}}""")
        val h = repo.report(paris).forecast.hours
        assertEquals(listOf(2.0, 0.5, null), h.map { it.precipitation })
        assertEquals(1.4, h[0].snowfallCm!!, 0.0)
        assertEquals(80.0, h[0].precipitationChance!!, 0.0)
    }

    @Test fun `future radar uses one run and only future hours`() = runBlocking {
        ok("/data/gis/images/4326/hrrr/refd_1080.json", """{"model_init_utc":"2026-12-25T01:00:00Z"}""")
        val f = repo.futureRadar.frames(java.time.Instant.parse("2026-12-25T03:21:00Z"))
        assertEquals(16, f.size)
        assertEquals(java.time.Instant.parse("2026-12-25T04:00:00Z").epochSecond, f.first().time)
        assertTrue(f.first().template.contains("hrrr::REFD-F0180-202612250100/"))
        assertTrue(f.all { it.forecast && "-202612250100/" in it.template })
    }

    @Test fun `global radar frames`() = runBlocking {
        ok("/public/weather-maps.json", """{"host":"https://t.example","radar":{"past":[{"time":10,"path":"/v2/radar/10"}]}}""")
        assertEquals("https://t.example/v2/radar/10/256/3/1/2/2/1_1.png", repo.radar.global().single().url(3, 1, 2))
    }

    private companion object {
        const val FORECAST = """{"timezone":"America/New_York","elevation":10,
            "current":{"time":100,"temperature_2m":-0.5,"weather_code":73,"is_day":0},
            "hourly":{"time":[100,200,300],"temperature_2m":[-0.5,null,1],"weather_code":[73,73,3]},
            "daily":{"time":[0],"temperature_2m_max":[2],"temperature_2m_min":[-4],"weather_code":[73],"sunrise":[0],"sunset":[0]}}"""
    }
}

private const val MODELS = """{"daily":{"time":[0,86400],
    "temperature_2m_max_gfs_seamless":[5,6],"temperature_2m_min_gfs_seamless":[1,2],"precipitation_sum_gfs_seamless":[2,0],"snowfall_sum_gfs_seamless":[0.5,0],
    "temperature_2m_max_ecmwf_ifs025":[7,null],"temperature_2m_min_ecmwf_ifs025":[3,null],"precipitation_sum_ecmwf_ifs025":[4,6.6],"snowfall_sum_ecmwf_ifs025":[null,null]}}"""
