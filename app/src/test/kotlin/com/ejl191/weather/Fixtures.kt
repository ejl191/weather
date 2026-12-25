package com.ejl191.weather

import com.ejl191.weather.core.*
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.time.Instant

/** Real New York responses captured 2026-12-25, plus sample values for sources not captured. */
object Fixtures {
    val newYork = Place("New York", "New York, United States", 40.7128, -74.006)

    fun resource(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()

    val report: WeatherReport by lazy {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.requestUrl!!.encodedPath) {
                "/v1/forecast" -> MockResponse().setBody(resource(if (request.requestUrl!!.queryParameter("models") != null) "models.json" else "forecast.json"))
                "/alerts/active" -> MockResponse().setBody(resource("alerts.json"))
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
        val u = server.url("/")
        val r = runBlocking {
            WeatherRepository(Http(), Endpoints(u, u, u, u, u, u, u, u, u, u)).report(newYork, Instant.ofEpochSecond(1798166700))
        }
        server.shutdown()
        r.copy(
            failures = emptyMap(),
            air = AirQuality(42.0, 8.1, 14.0, 61.0, 22.0, 3.0, 240.0),
            marine = Marine(1.2, 7.0, 140.0, 8.0),
            space = SpaceWeather(4.3, "2026-12-25T00:00:00"),
            nws = NwsReport(
                "OKX", "KDIX", listOf(NarrativePeriod("Tonight", "Rain, mainly before 3am. Low around 48.")),
                StationObservation("KNYC", "New York City, Central Park", 1798164660, "Light Rain", 15.0, 14.4, 4.1, 1009.0),
            ),
        )
    }
}
