package com.ejl191.weather.core

import kotlin.math.roundToInt

enum class UnitSystem { US, METRIC }

class Units(private val system: UnitSystem) {
    private val us get() = system == UnitSystem.US

    fun temperature(c: Double): String = "${(if (us) c * 9 / 5 + 32 else c).roundToInt()}°"
    /** A difference between two temperatures. */
    fun degrees(c: Double): String = "${(if (us) c * 9 / 5 else c).roundToInt()}°"
    fun speed(ms: Double): String =
        if (us) "${(ms * 2.236936).roundToInt()} mph" else "${(ms * 3.6).roundToInt()} km/h"
    fun pressure(hPa: Double): String =
        if (us) "${fixed(hPa * 0.0295300, 2)} inHg" else "${hPa.roundToInt()} hPa"
    fun precipitation(mm: Double): String =
        if (us) "${fixed(mm / 25.4, 2)} in" else "${fixed(mm, 1)} mm"
    /** Like [precipitation], but never rounds a trace down to nothing. */
    fun amount(mm: Double): String = when {
        mm <= 0 -> if (us) "0 in" else "0 mm"
        us && mm < 0.127 -> "<0.01 in"
        !us && mm < 0.05 -> "<0.1 mm"
        else -> precipitation(mm)
    }
    fun snow(cm: Double): String = if (us) "${fixed(cm / 2.54, 1)} in" else "${fixed(cm, 1)} cm"
    fun distance(m: Double): String =
        if (us) "${fixed(m / 1609.344, 1)} mi" else "${fixed(m / 1000, 1)} km"
    fun height(m: Double): String = if (us) "${fixed(m * 3.28084, 1)} ft" else "${fixed(m, 1)} m"

    /** "0.25 to 2.40 in", or one value when both read the same. */
    fun range(from: Double, to: Double, format: (Double) -> String): String =
        if (format(from) == format(to)) format(to) else "${format(from).substringBefore(' ').let { if (it == "0.0") "0" else it }} to ${format(to)}"

    private fun fixed(v: Double, digits: Int) = String.format(java.util.Locale.US, "%.${digits}f", v)

    companion object {
        private val POINTS = listOf(
            "N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE",
            "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW",
        )

        fun compass(degrees: Double): String = POINTS[(degrees / 22.5).roundToInt().mod(16)]

        fun aqiCategory(aqi: Double): String = when {
            aqi <= 50 -> "Good"
            aqi <= 100 -> "Moderate"
            aqi <= 150 -> "Unhealthy for sensitive groups"
            aqi <= 200 -> "Unhealthy"
            aqi <= 300 -> "Very unhealthy"
            else -> "Hazardous"
        }
    }
}

enum class Sky { CLEAR, PARTLY_CLOUDY, CLOUDY, FOG, DRIZZLE, RAIN, FREEZING, SNOW, THUNDER }

/** WMO weather interpretation codes. */
data class Condition(val label: String, val sky: Sky) {
    companion object {
        fun of(code: Int): Condition = when (code) {
            0 -> Condition("Clear", Sky.CLEAR)
            1 -> Condition("Mostly clear", Sky.CLEAR)
            2 -> Condition("Partly cloudy", Sky.PARTLY_CLOUDY)
            3 -> Condition("Overcast", Sky.CLOUDY)
            45, 48 -> Condition("Fog", Sky.FOG)
            51, 53, 55 -> Condition("Drizzle", Sky.DRIZZLE)
            56, 57 -> Condition("Freezing drizzle", Sky.FREEZING)
            61 -> Condition("Light rain", Sky.RAIN)
            63 -> Condition("Rain", Sky.RAIN)
            65 -> Condition("Heavy rain", Sky.RAIN)
            66, 67 -> Condition("Freezing rain", Sky.FREEZING)
            71 -> Condition("Light snow", Sky.SNOW)
            73 -> Condition("Snow", Sky.SNOW)
            75 -> Condition("Heavy snow", Sky.SNOW)
            77 -> Condition("Snow grains", Sky.SNOW)
            80, 81, 82 -> Condition("Rain showers", Sky.RAIN)
            85, 86 -> Condition("Snow showers", Sky.SNOW)
            95 -> Condition("Thunderstorm", Sky.THUNDER)
            96, 99 -> Condition("Thunderstorm with hail", Sky.THUNDER)
            else -> Condition("Unknown", Sky.CLOUDY)
        }
    }
}
