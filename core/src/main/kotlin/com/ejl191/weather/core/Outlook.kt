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

enum class Falling(val label: String) { RAIN("Rain"), SNOW("Snow"), MIX("Rain and snow"), ICE("Freezing rain") }

/** A stretch of rain or snow. A null [start] means it is falling now; a null [end] means it outlasts the data. */
data class Spell(val falling: Falling, val start: Long?, val end: Long?, val dataUntil: Long)

/** What is falling now, or starts within [hoursAhead]. Null if it stays dry or the data is too old. */
fun Forecast.nextSpell(now: Instant, hoursAhead: Int = 6): Spell? {
    val ahead = quarters.filter { it.time + 900 > now.epochSecond }
    val first = ahead.indexOfFirst { it.precipitation >= WET }
    if (first < 0 || ahead[first].time > now.epochSecond + hoursAhead * 3600) return null
    // Breaks shorter than an hour are part of the same rain.
    var last = first
    for (i in first until ahead.size) {
        if (ahead[i].precipitation >= WET) last = i else if (i - last >= 4) break
    }
    val spell = ahead.subList(first, last + 1)
    val snowShare = spell.sumOf { it.snowfallCm } / 0.7 / spell.sumOf { it.precipitation } // 7 mm of snow melts to 1 mm.
    return Spell(
        falling = when {
            spell.any { it.code in setOf(56, 57, 66, 67) } -> Falling.ICE
            snowShare > 0.8 -> Falling.SNOW
            snowShare > 0.2 -> Falling.MIX
            else -> Falling.RAIN
        },
        start = ahead[first].time.takeIf { it > now.epochSecond },
        end = (ahead[last].time + 900).takeIf { last < ahead.lastIndex },
        dataUntil = ahead.last().time + 900,
    )
}

/** Millimeters in 15 minutes. Less than this is barely noticeable. */
private const val WET = 0.1
