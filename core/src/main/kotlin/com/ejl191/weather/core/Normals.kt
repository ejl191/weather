package com.ejl191.weather.core

import kotlinx.serialization.Serializable
import java.io.IOException
import java.time.LocalDate
import kotlin.math.round

/**
 * Average high and low for each date of the year at one place, in °C, over [firstYear] to [lastYear].
 * Each date averages the week either side, so one odd day in one year does not show.
 */
@Serializable
data class Normals(val firstYear: Int, val lastYear: Int, val highs: List<Double>, val lows: List<Double>) {
    fun high(date: LocalDate) = highs[index(date)]
    fun low(date: LocalDate) = lows[index(date)]

    /** How far a day departs from average, using its high and low together as climatologists do. */
    fun departure(day: Day, date: LocalDate): Double = (day.high + day.low - high(date) - low(date)) / 2

    companion object {
        const val YEARS = 15

        /** Position in a leap year, so a date keeps its place every year. */
        private fun index(date: LocalDate) = date.withYear(2000).dayOfYear - 1

        /** Throws if any date has too little data to average. */
        internal fun of(days: List<Triple<LocalDate, Double?, Double?>>): Normals {
            val high = Array(366) { mutableListOf<Double>() }
            val low = Array(366) { mutableListOf<Double>() }
            for ((date, h, l) in days) if (h != null && l != null) {
                high[index(date)] += h
                low[index(date)] += l
            }
            fun smooth(all: Array<MutableList<Double>>) = List(366) { i ->
                val near = (-7..7).flatMap { all[(i + it).mod(366)] }
                if (near.size < 60) throw IOException("Not enough past weather to average")
                round(near.average() * 100) / 100
            }
            return Normals(days.minOf { it.first.year }, days.maxOf { it.first.year }, smooth(high), smooth(low))
        }
    }
}
