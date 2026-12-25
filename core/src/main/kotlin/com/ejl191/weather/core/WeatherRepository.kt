package com.ejl191.weather.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

class WeatherRepository(http: Http = Http(), endpoints: Endpoints = Endpoints()) {
    private val meteo = OpenMeteo(http, endpoints)
    private val nws = Nws(http, endpoints)
    private val hazards = Hazards(http, endpoints)
    val radar = Radar(http, endpoints)
    val futureRadar = FutureRadar(http, endpoints)
    val satellites = SatelliteCatalog(http, endpoints)
    val fires = Fires(http, endpoints)
    val storms = Storms(http, endpoints)

    suspend fun search(query: String): List<Place> = meteo.search(query)

    suspend fun normals(place: Place, today: LocalDate): Normals = meteo.normals(place, today)

    /** Just the alerts, for background checks. Empty where the US Weather Service has no coverage. */
    suspend fun alerts(place: Place): List<Alert> = if (mayBeInNwsArea(place)) nws.alerts(place) else emptyList()

    /** Throws only if the main forecast fails. Every other source degrades on its own. */
    suspend fun report(place: Place, now: Instant = Instant.now()): WeatherReport = coroutineScope {
        val failures = ConcurrentHashMap<Source, String>()
        suspend fun <T> attempt(source: Source, block: suspend () -> T): T? = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failures[source] = e.message ?: e.javaClass.simpleName
            null
        }

        val forecast = async { meteo.forecast(place) }
        val models = async { attempt(Source.MODELS) { meteo.models(place) } }
        val inUs = mayBeInNwsArea(place)
        val alerts = async { if (inUs) attempt(Source.ALERTS) { nws.alerts(place) } else null }
        val office = async { if (inUs) attempt(Source.NWS) { nws.report(place) } else null }
        val air = async { attempt(Source.AIR) { meteo.air(place) } }
        val marine = async { attempt(Source.MARINE) { meteo.marine(place) } }
        val space = async { attempt(Source.SPACE) { hazards.spaceWeather() } }
        val quakes = async { attempt(Source.QUAKES) { hazards.quakes(place) } }

        WeatherReport(
            place, now.epochSecond, forecast.await(), alerts.await().orEmpty(), office.await(), air.await(),
            marine.await(), space.await(), quakes.await().orEmpty(),
            // Awaited first: arguments are evaluated in order, and failures must be read last.
            models = models.await().orEmpty(), failures = failures.toMap(),
        )
    }

    companion object {
        /** Loose boxes for the US and its territories. NWS itself decides the edges. */
        fun mayBeInNwsArea(p: Place): Boolean {
            val lat = p.latitude
            val lon = p.longitude
            return (lat in 24.0..50.0 && lon in -125.5..-66.0) || // contiguous US
                (lat in 50.0..72.0 && (lon <= -129.0 || lon >= 172.0)) || // Alaska
                (lat in 18.0..23.0 && lon in -161.0..-154.0) || // Hawaii
                (lat in 17.0..19.0 && lon in -68.0..-64.0) || // Puerto Rico, USVI
                (lat in 13.0..21.0 && lon in 144.0..147.0) || // Guam, Northern Marianas
                (lat in -15.0..-11.0 && lon in -172.0..-168.0) // American Samoa
        }
    }
}
