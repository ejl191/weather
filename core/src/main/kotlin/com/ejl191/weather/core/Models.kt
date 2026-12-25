package com.ejl191.weather.core

import kotlinx.serialization.Serializable
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** All values are metric (°C, m/s, hPa, mm, m) and all times are epoch seconds. Convert only for display. */
@Serializable
data class Place(
    val name: String,
    val region: String = "",
    val latitude: Double,
    val longitude: Double,
) {
    /** Stable name for storage, good to about 100 meters. */
    val key: String get() = String.format(java.util.Locale.US, "%.3f,%.3f", latitude, longitude)

    fun distanceKm(other: Place): Double {
        val a = Math.toRadians(latitude)
        val b = Math.toRadians(other.latitude)
        val h = sin((b - a) / 2).pow(2) + cos(a) * cos(b) * sin(Math.toRadians(other.longitude - longitude) / 2).pow(2)
        return 12742 * asin(sqrt(h.coerceAtMost(1.0)))
    }
}

@Serializable
data class Current(
    val time: Long,
    val temperature: Double,
    val feelsLike: Double? = null,
    val humidity: Double? = null,
    val dewPoint: Double? = null,
    val code: Int = 0,
    val isDay: Boolean = true,
    val cloudCover: Double? = null,
    val pressure: Double? = null,
    val visibility: Double? = null,
    val windSpeed: Double? = null,
    val windGust: Double? = null,
    val windDirection: Double? = null,
    val precipitation: Double? = null,
)

@Serializable
data class Hour(
    val time: Long,
    val temperature: Double,
    val feelsLike: Double? = null,
    /** Chance and amounts cover the hour that starts at [time]. Amount is liquid, with snow melted. */
    val precipitationChance: Double? = null,
    val precipitation: Double? = null,
    val snowfallCm: Double? = null,
    val code: Int = 0,
    val isDay: Boolean = true,
    val windSpeed: Double? = null,
    val uvIndex: Double? = null,
)

@Serializable
data class Day(
    val time: Long,
    val high: Double,
    val low: Double,
    val code: Int = 0,
    val sunrise: Long? = null,
    val sunset: Long? = null,
    val precipitationChance: Double? = null,
    val precipitation: Double? = null,
    val snowfallCm: Double? = null,
    val windMax: Double? = null,
    val uvMax: Double? = null,
)

/** One weather model's own forecast for the day starting at [time]. Precipitation includes melted snow. */
@Serializable
data class ModelDay(
    val time: Long,
    val model: String,
    val high: Double,
    val low: Double,
    val precipitation: Double,
    val snowfallCm: Double = 0.0,
)

/** Fifteen minutes beginning at [time]. */
@Serializable
data class Quarter(
    val time: Long,
    val precipitation: Double,
    val snowfallCm: Double = 0.0,
    val code: Int = -1,
)

@Serializable
data class Forecast(
    val timeZone: String,
    val elevation: Double? = null,
    val current: Current,
    val hours: List<Hour>,
    val days: List<Day>,
    val quarters: List<Quarter> = emptyList(),
)

@Serializable
data class AirQuality(
    val usAqi: Double? = null,
    val pm25: Double? = null,
    val pm10: Double? = null,
    val ozone: Double? = null,
    val nitrogenDioxide: Double? = null,
    val sulphurDioxide: Double? = null,
    val carbonMonoxide: Double? = null,
)

@Serializable
data class Marine(
    val waveHeight: Double? = null,
    val wavePeriod: Double? = null,
    val waveDirection: Double? = null,
    val seaTemperature: Double? = null,
)

@Serializable
data class Alert(
    val id: String,
    val event: String,
    val headline: String = "",
    val severity: String = "Unknown",
    val urgency: String = "Unknown",
    val area: String = "",
    val description: String = "",
    val instruction: String = "",
    val sender: String = "",
    val expires: Long? = null,
    /** The same storm keeps this through every update, so it can be recognized. */
    val stormKey: String = id,
    /** Ids of earlier messages this one updates. */
    val replaces: List<String> = emptyList(),
)

@Serializable
data class StationObservation(
    val stationId: String,
    val stationName: String,
    val time: Long,
    val summary: String = "",
    val temperature: Double? = null,
    val dewPoint: Double? = null,
    val windSpeed: Double? = null,
    val pressure: Double? = null,
)

/** A narrative forecast period written by a local NWS office. */
@Serializable
data class NarrativePeriod(val name: String, val text: String)

@Serializable
data class NwsReport(
    val office: String,
    val radarStation: String? = null,
    val periods: List<NarrativePeriod> = emptyList(),
    val observation: StationObservation? = null,
)

@Serializable
data class SpaceWeather(val kpIndex: Double, val time: String)

@Serializable
data class Earthquake(
    val id: String,
    val magnitude: Double,
    val place: String,
    val time: Long,
    val depthKm: Double? = null,
)

enum class Source(val label: String) {
    FORECAST("Open-Meteo forecast"),
    MODELS("weather model comparison"),
    ALERTS("NWS alerts"),
    NWS("NWS local office"),
    AIR("Open-Meteo air quality"),
    MARINE("Open-Meteo marine"),
    SPACE("NOAA space weather"),
    QUAKES("USGS earthquakes"),
}

/** One refresh. Sources in [failures] could not be reached; the rest of the report still stands. */
@Serializable
data class WeatherReport(
    val place: Place,
    val fetchedAt: Long,
    val forecast: Forecast,
    val alerts: List<Alert> = emptyList(),
    val nws: NwsReport? = null,
    val air: AirQuality? = null,
    val marine: Marine? = null,
    val space: SpaceWeather? = null,
    val quakes: List<Earthquake> = emptyList(),
    val failures: Map<Source, String> = emptyMap(),
    val models: List<ModelDay> = emptyList(),
)
