package com.ejl191.weather.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Precipitation over a run of hours. */
data class Precipitation(
    val total: Double,
    val snowCm: Double,
    /** The wettest hour, or null if it stays dry. */
    val peak: Hour?,
    val hasData: Boolean,
) {
    companion object {
        fun over(hours: List<Hour>): Precipitation = Precipitation(
            total = hours.sumOf { it.precipitation ?: 0.0 },
            snowCm = hours.sumOf { it.snowfallCm ?: 0.0 },
            peak = hours.filter { (it.precipitation ?: 0.0) > 0 }.maxByOrNull { it.precipitation!! },
            hasData = hours.any { it.precipitation != null },
        )
    }
}

fun Forecast.zone(): ZoneId = runCatching { ZoneId.of(timeZone) }.getOrDefault(ZoneId.of("UTC"))

/** From the hour in progress onward. */
fun Forecast.upcoming(now: Instant, count: Int): List<Hour> = hours.filter { it.time > now.epochSecond - 3600 }.take(count)

/** That day's hours in the place's own time. Hours already over are left out. */
fun Forecast.hoursOf(date: LocalDate, now: Instant): List<Hour> =
    hours.filter { it.time > now.epochSecond - 3600 && Instant.ofEpochSecond(it.time).atZone(zone()).toLocalDate() == date }

fun Forecast.dateOf(day: Day): LocalDate = Instant.ofEpochSecond(day.time).atZone(zone()).toLocalDate()
