package com.ejl191.weather.core

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.*

private const val RAD = PI / 180
private const val DAY = 86_400.0
private const val J2000 = 946_728_000L // 2000-01-01 12:00 UTC

/** Sun and moon positions worked out on the phone. Good to about a minute for rise and set times. */
object Astronomy {
    /** Ecliptic longitude and latitude in degrees, and horizontal parallax in degrees. */
    private class Spot(val longitude: Double, val latitude: Double, val parallax: Double)

    private fun sun(time: Long): Spot {
        val n = (time - J2000) / DAY
        val g = (357.528 + 0.9856003 * n) * RAD
        return Spot(280.460 + 0.9856474 * n + 1.915 * sin(g) + 0.020 * sin(2 * g), 0.0, 0.0024)
    }

    /** The largest terms of Meeus, Astronomical Algorithms, chapter 47. */
    private fun moon(time: Long): Spot {
        val t = (time - J2000) / DAY / 36_525
        val d = (297.8501921 + 445267.1114034 * t) * RAD
        val m = (357.5291092 + 35999.0502909 * t) * RAD
        val p = (134.9633964 + 477198.8675055 * t) * RAD
        val f = (93.2720950 + 483202.0175233 * t) * RAD
        val longitude = 218.3164477 + 481267.88123421 * t +
            6.288774 * sin(p) + 1.274027 * sin(2 * d - p) + 0.658314 * sin(2 * d) + 0.213618 * sin(2 * p) -
            0.185116 * sin(m) - 0.114332 * sin(2 * f) + 0.058793 * sin(2 * d - 2 * p) + 0.057066 * sin(2 * d - m - p) +
            0.053322 * sin(2 * d + p) + 0.045758 * sin(2 * d - m) - 0.040923 * sin(m - p) - 0.034720 * sin(d) -
            0.030383 * sin(m + p) + 0.015327 * sin(2 * d - 2 * f) - 0.012528 * sin(p + 2 * f) + 0.010980 * sin(p - 2 * f) +
            0.010675 * sin(4 * d - p) + 0.010034 * sin(3 * p) + 0.008548 * sin(4 * d - 2 * p)
        val latitude = 5.128122 * sin(f) + 0.280602 * sin(p + f) + 0.277693 * sin(p - f) + 0.173237 * sin(2 * d - f) +
            0.055413 * sin(2 * d - p + f) + 0.046271 * sin(2 * d - p - f) + 0.032573 * sin(2 * d + f) +
            0.017198 * sin(2 * p + f) + 0.009266 * sin(2 * d + p - f) + 0.008822 * sin(2 * p - f)
        val km = 385000.56 - 20905.355 * cos(p) - 3699.111 * cos(2 * d - p) - 2955.968 * cos(2 * d) - 569.925 * cos(2 * p)
        return Spot(longitude, latitude, asin(6378.14 / km) / RAD)
    }

    /** Degrees above the horizon, seen from the center of the Earth. */
    private fun altitude(s: Spot, place: Place, time: Long): Double {
        val n = (time - J2000) / DAY
        val tilt = (23.439 - 0.0000004 * n) * RAD
        val l = s.longitude * RAD
        val b = s.latitude * RAD
        val declination = asin(sin(b) * cos(tilt) + cos(b) * sin(tilt) * sin(l))
        val ascension = atan2(sin(l) * cos(tilt) - tan(b) * sin(tilt), cos(l))
        val hour = (280.46061837 + 360.98564736629 * n + place.longitude) * RAD - ascension
        val phi = place.latitude * RAD
        return asin(sin(phi) * sin(declination) + cos(phi) * cos(declination) * cos(hour)) / RAD
    }

    fun sunAltitude(place: Place, time: Long): Double = altitude(sun(time), place, time)

    /** Above zero while any of the moon shows. Allows for refraction, its size and its nearness. */
    private fun moonClearance(place: Place, time: Long): Double = moon(time).let { altitude(it, place, time) - (0.7275 * it.parallax - 0.5667) }

    /** Degrees the moon is ahead of the sun: 0 new, 90 first quarter, 180 full, 270 last quarter. */
    fun moonAngle(time: Long): Double = (moon(time).longitude - sun(time).longitude).mod(360.0)

    /** Lit share of the moon's face, 0 to 1. */
    fun moonLit(time: Long): Double = moon(time).let { (1 - cos(it.latitude * RAD) * cos((it.longitude - sun(time).longitude) * RAD)) / 2 }

    /** When the moon next reaches [angle], as in [moonAngle]. */
    fun nextMoon(angle: Double, after: Long): Long {
        val perDay = 360 / 29.530588
        var t = after + ((angle - moonAngle(after)).mod(360.0) / perDay * DAY).toLong()
        repeat(6) { t += ((angle - moonAngle(t) + 180).mod(360.0) - 180).let { it / perDay * DAY }.toLong() }
        return if (t > after) t else nextMoon(angle, after + (3 * DAY).toLong())
    }

    fun day(place: Place, date: LocalDate, zone: ZoneId): SkyDay {
        val start = date.atStartOfDay(zone).toEpochSecond()
        val end = date.plusDays(1).atStartOfDay(zone).toEpochSecond()
        return SkyDay(
            start, end,
            daylight = spans(start, end) { sunAltitude(place, it) + 0.833 },
            golden = spans(start, end) { sunAltitude(place, it).let { a -> min(a + 4, 6 - a) } },
            moonUp = spans(start, end) { moonClearance(place, it) },
        )
    }

    /** Stretches of [start]..[end] where [f] is above zero, to the second. */
    private fun spans(start: Long, end: Long, f: (Long) -> Double): List<Span> {
        val out = mutableListOf<Span>()
        var open: Long? = if (f(start) > 0) start else null
        var t = start
        while (t < end) {
            val next = min(t + 300, end)
            val above = f(next) > 0
            if (above != (open != null)) {
                var a = t
                var b = next
                while (b - a > 1) ((a + b) / 2).let { if ((f(it) > 0) == above) b = it else a = it }
                if (above) open = b else { out += Span(open!!, b); open = null }
            }
            t = next
        }
        open?.let { out += Span(it, end) }
        return out
    }
}

data class Span(val start: Long, val end: Long)

/** One local day of sun and moon. Spans are cut off at the day's edges. */
class SkyDay(val start: Long, val end: Long, val daylight: List<Span>, val golden: List<Span>, val moonUp: List<Span>) {
    val sunrise get() = rise(daylight)
    val sunset get() = set(daylight)
    val moonrise get() = rise(moonUp)
    val moonset get() = set(moonUp)
    val lightSeconds get() = daylight.sumOf { it.end - it.start }

    private fun rise(all: List<Span>) = all.firstOrNull { it.start > start }?.start
    private fun set(all: List<Span>) = all.lastOrNull { it.end < end }?.end
}

/** Name for a [Astronomy.moonAngle]. The four turning points last about a day. */
fun moonName(angle: Double): String = when {
    angle < 6.1 || angle > 353.9 -> "New moon"
    angle < 83.9 -> "Waxing crescent"
    angle <= 96.1 -> "First quarter"
    angle < 173.9 -> "Waxing gibbous"
    angle <= 186.1 -> "Full moon"
    angle < 263.9 -> "Waning gibbous"
    angle <= 276.1 -> "Last quarter"
    else -> "Waning crescent"
}
