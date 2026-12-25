package com.ejl191.weather.core

import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** One Web Mercator tile set at one moment. [template] uses {z}, {x} and {y}. */
data class TileFrame(val time: Long?, val template: String, val maxZoom: Int, val forecast: Boolean = false) {
    fun url(z: Int, x: Int, y: Int): String =
        template.replace("{z}", "$z").replace("{x}", "$x").replace("{y}", "$y")
}

enum class Cadence { TEN_MINUTES, DAILY }

/** Satellite layers from NASA GIBS. [west]..[east] is useful coverage and may cross the antimeridian. */
enum class Satellite(
    val label: String,
    val layer: String,
    val cadence: Cadence,
    val maxZoom: Int,
    val extension: String,
    val west: Double,
    val east: Double,
) {
    GOES_EAST_COLOR("GOES East GeoColor", "GOES-East_ABI_GeoColor", Cadence.TEN_MINUTES, 7, "png", -135.0, -15.0),
    GOES_EAST_IR("GOES East infrared", "GOES-East_ABI_Band13_Clean_Infrared", Cadence.TEN_MINUTES, 6, "png", -135.0, -15.0),
    GOES_WEST_COLOR("GOES West GeoColor", "GOES-West_ABI_GeoColor", Cadence.TEN_MINUTES, 7, "png", 163.0, -105.0),
    GOES_WEST_IR("GOES West infrared", "GOES-West_ABI_Band13_Clean_Infrared", Cadence.TEN_MINUTES, 6, "png", 163.0, -105.0),
    HIMAWARI_IR("Himawari infrared", "Himawari_AHI_Band13_Clean_Infrared", Cadence.TEN_MINUTES, 6, "png", 80.0, -160.0),
    VIIRS("VIIRS true color, daily", "VIIRS_NOAA20_CorrectedReflectance_TrueColor", Cadence.DAILY, 9, "jpg", -180.0, 180.0),
    MODIS("MODIS Aqua true color, daily", "MODIS_Aqua_CorrectedReflectance_TrueColor", Cadence.DAILY, 9, "jpg", -180.0, 180.0);

    fun covers(longitude: Double): Boolean =
        if (west <= east) longitude in west..east else longitude >= west || longitude <= east

    internal val tileMatrix get() = "GoogleMapsCompatible_Level$maxZoom"

    internal fun stamp(time: Instant): String =
        if (cadence == Cadence.DAILY) DateTimeFormatter.ISO_LOCAL_DATE.format(time.atOffset(ZoneOffset.UTC))
        else DateTimeFormatter.ISO_INSTANT.format(time)

    internal fun frame(time: Instant) = TileFrame(
        time.epochSecond,
        "https://gibs.earthdata.nasa.gov/wmts/epsg3857/best/$layer/default/${stamp(time)}/$tileMatrix/{z}/{y}/{x}.$extension",
        maxZoom,
    )

    companion object {
        /** Best first: live color, then infrared, then daily polar-orbiter imagery. */
        fun forLongitude(longitude: Double): List<Satellite> = entries.filter { it.covers(longitude) }
            .sortedBy { if (it.cadence == Cadence.DAILY) 2 else if (it.name.endsWith("COLOR")) 0 else 1 }
    }
}

/** Asks NASA which images exist, because feeds run late, skip frames and sometimes stop altogether. */
class SatelliteCatalog(private val http: Http, private val at: Endpoints) {
    /** The newest [count] images, oldest first. Empty if the feed has nothing recent. */
    suspend fun frames(satellite: Satellite, now: Instant, count: Int): List<TileFrame> {
        val daily = satellite.cadence == Cadence.DAILY
        // NASA lists live frames up to about 45 minutes old before every server has their tiles.
        // Today's polar-orbiter mosaic is still being filled in, so end with yesterday.
        val until = if (daily) now.truncatedTo(ChronoUnit.DAYS).minus(1, ChronoUnit.DAYS) else now.truncatedTo(ChronoUnit.SECONDS).minus(50, ChronoUnit.MINUTES)
        val from = if (daily) until.minus(14, ChronoUnit.DAYS) else until.minus(6, ChronoUnit.HOURS)
        val url = at.gibs.newBuilder().addPathSegments(
            "wmts/epsg3857/best/1.0.0/${satellite.layer}/default/${satellite.tileMatrix}/all/" +
                "${satellite.stamp(from)}--${satellite.stamp(until)}.xml",
        ).build()
        return times(http.text(url)).filter { it in from..until }.takeLast(count).map(satellite::frame)
    }

    /** Expands "start/end/period" ranges separated by commas. */
    internal fun times(xml: String): List<Instant> {
        val domain = Regex("<Domain>(.*?)</Domain>", RegexOption.DOT_MATCHES_ALL).find(xml)
            ?: throw IOException("GIBS returned no time list")
        return domain.groupValues[1].split(',').map(String::trim).filter(String::isNotEmpty).flatMap { range ->
            val parts = range.split('/')
            val start = instant(parts[0])
            if (parts.size < 3) return@flatMap listOf(start)
            val end = instant(parts[1])
            val step = if (parts[2].startsWith("PT")) Duration.parse(parts[2]) else Duration.ofDays(Period.parse(parts[2]).days.toLong())
            if (step.isZero || step.isNegative) listOf(start, end)
            else generateSequence(start) { it.plus(step) }.takeWhile { it <= end }.take(2000).toList()
        }.distinct().sorted()
    }

    private fun instant(s: String): Instant =
        if ('T' in s) Instant.parse(s) else LocalDate.parse(s).atStartOfDay(ZoneOffset.UTC).toInstant()
}

class Radar(private val http: Http, private val at: Endpoints) {
    /** Global composite covering roughly the past two hours. */
    suspend fun global(): List<TileFrame> {
        val url: HttpUrl = at.rainViewer.newBuilder().addPathSegments("public/weather-maps.json").build()
        val j = http.json(url)
        val host = j["host"].text() ?: return emptyList()
        return j["radar"]["past"].list().mapNotNull { f ->
            val path = f["path"].text() ?: return@mapNotNull null
            TileFrame(f["time"].num()?.toLong(), "$host$path/256/{z}/{x}/{y}/2/1_1.png", 7)
        }
    }

    companion object {
        /** NEXRAD base reflectivity mosaic for the contiguous US, from 50 minutes ago to now. */
        fun nexrad(now: Instant): List<TileFrame> = (50 downTo 0 step 5).map { ago ->
            val layer = if (ago == 0) "nexrad-n0q-900913" else "nexrad-n0q-900913-m%02dm".format(ago)
            val time = now.epochSecond / 300 * 300 - ago * 60
            TileFrame(
                time,
                // These addresses are relative ("5 minutes ago"), so the same one shows new weather later.
                // The fragment is never sent, but keeps cached tiles from different times apart.
                "https://mesonet.agron.iastate.edu/cache/tile.py/1.0.0/$layer/{z}/{x}/{y}.png#$time",
                12,
            )
        }

        fun nexradCovers(place: Place): Boolean =
            place.latitude in 23.0..50.0 && place.longitude in -126.0..-65.0
    }
}

/** What radar should look like over the next 18 hours, from NOAA's HRRR model. Contiguous US only. */
class FutureRadar(private val http: Http, private val at: Endpoints) {
    /** Hourly from the next full hour, all from one model run. */
    suspend fun frames(now: Instant): List<TileFrame> {
        // The last step of a run is published last, so it names the newest complete run.
        val url = at.mesonet.newBuilder().addPathSegments("data/gis/images/4326/hrrr/refd_1080.json").build()
        val run = Instant.parse(latest(url)["model_init_utc"].text() ?: throw IOException("No model run time"))
        val stamp = DateTimeFormatter.ofPattern("yyyyMMddHHmm").format(run.atOffset(ZoneOffset.UTC))
        return (60..1080 step 60).map { minute -> minute to run.plusSeconds(minute * 60L) }
            .filter { (_, time) -> time > now }
            .map { (minute, time) ->
                val layer = "hrrr::REFD-F%04d-%s".format(Locale.US, minute, stamp)
                TileFrame(
                    time.epochSecond,
                    "https://mesonet.agron.iastate.edu/cache/tile.py/1.0.0/$layer/{z}/{x}/{y}.png",
                    8, // The model's 3 km grid shows nothing finer.
                    forecast = true,
                )
            }
    }

    /** This server drops connections when it is busy. */
    private suspend fun latest(url: HttpUrl): JsonElement {
        repeat(2) {
            try {
                return http.json(url)
            } catch (_: IOException) {
                delay(1_000)
            }
        }
        return http.json(url)
    }
}
