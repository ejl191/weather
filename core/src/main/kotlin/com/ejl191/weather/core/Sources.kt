package com.ejl191.weather.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException
import java.time.LocalDate
import java.util.Locale

/** Base addresses, replaceable in tests. */
data class Endpoints(
    val forecast: HttpUrl = "https://api.open-meteo.com/".toHttpUrl(),
    val geocoding: HttpUrl = "https://geocoding-api.open-meteo.com/".toHttpUrl(),
    val air: HttpUrl = "https://air-quality-api.open-meteo.com/".toHttpUrl(),
    val marine: HttpUrl = "https://marine-api.open-meteo.com/".toHttpUrl(),
    val nws: HttpUrl = "https://api.weather.gov/".toHttpUrl(),
    val space: HttpUrl = "https://services.swpc.noaa.gov/".toHttpUrl(),
    val quakes: HttpUrl = "https://earthquake.usgs.gov/".toHttpUrl(),
    val gibs: HttpUrl = "https://gibs.earthdata.nasa.gov/".toHttpUrl(),
    val mesonet: HttpUrl = "https://mesonet.agron.iastate.edu/".toHttpUrl(),
    val rainViewer: HttpUrl = "https://api.rainviewer.com/".toHttpUrl(),
    val storms: HttpUrl = "https://mapservices.weather.noaa.gov/".toHttpUrl(),
    val archive: HttpUrl = "https://archive-api.open-meteo.com/".toHttpUrl(),
)

private fun HttpUrl.at(path: String, vararg query: Pair<String, String>): HttpUrl =
    newBuilder().addPathSegments(path).apply { query.forEach { (k, v) -> addQueryParameter(k, v) } }.build()

/** NWS redirects coordinates with more than four decimals, and wants a dot in every locale. */
private fun coord(v: Double) = String.format(Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')

/** Global models with keyless data, and how to name them. */
private val MODELS = linkedMapOf(
    "gfs_seamless" to "GFS, United States",
    "ecmwf_ifs025" to "ECMWF, Europe",
    "icon_seamless" to "ICON, Germany",
    "gem_seamless" to "GEM, Canada",
    "ukmo_seamless" to "UK Met Office",
    "meteofrance_seamless" to "M\u00E9t\u00E9o-France",
    "jma_seamless" to "JMA, Japan",
)

class OpenMeteo(private val http: Http, private val at: Endpoints) {
    suspend fun search(query: String): List<Place> {
        if (query.isBlank()) return emptyList()
        val url = at.geocoding.at("v1/search", "name" to query.trim(), "count" to "10", "format" to "json")
        return http.json(url)["results"].list().mapNotNull { r ->
            Place(
                name = r["name"].text() ?: return@mapNotNull null,
                region = listOfNotNull(r["admin1"].text(), r["country"].text()).distinct().joinToString(", "),
                latitude = r["latitude"].num() ?: return@mapNotNull null,
                longitude = r["longitude"].num() ?: return@mapNotNull null,
            )
        }
    }

    suspend fun forecast(place: Place): Forecast = parseForecast(
        http.json(
            at.forecast.at(
                "v1/forecast",
                "latitude" to coord(place.latitude),
                "longitude" to coord(place.longitude),
                "current" to "temperature_2m,relative_humidity_2m,dew_point_2m,apparent_temperature,is_day," +
                    "precipitation,weather_code,cloud_cover,pressure_msl,visibility,wind_speed_10m," +
                    "wind_direction_10m,wind_gusts_10m",
                "hourly" to "temperature_2m,apparent_temperature,precipitation_probability,precipitation,snowfall," +
                    "weather_code,is_day,wind_speed_10m,uv_index",
                "minutely_15" to "precipitation,snowfall,weather_code",
                "forecast_minutely_15" to "49",
                "daily" to "weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max," +
                    "precipitation_sum,precipitation_probability_max,snowfall_sum,wind_speed_10m_max",
                "timezone" to "auto",
                "timeformat" to "unixtime",
                "wind_speed_unit" to "ms",
                "forecast_days" to "16",
            ),
        ),
    )

    /** What each weather model says on its own. Days a model covers only partly are left out. */
    suspend fun models(place: Place): List<ModelDay> {
        val daily = http.json(
            at.forecast.at(
                "v1/forecast",
                "latitude" to coord(place.latitude),
                "longitude" to coord(place.longitude),
                "daily" to "temperature_2m_max,temperature_2m_min,precipitation_sum,snowfall_sum",
                "models" to MODELS.keys.joinToString(","),
                "timezone" to "auto",
                "timeformat" to "unixtime",
                "forecast_days" to "16",
            ),
        )["daily"]
        val times = daily["time"].list().map { it.num()?.toLong() }
        return MODELS.flatMap { (id, name) ->
            val high = daily["temperature_2m_max_$id"].list()
            val low = daily["temperature_2m_min_$id"].list()
            val rain = daily["precipitation_sum_$id"].list()
            val snow = daily["snowfall_sum_$id"].list()
            times.mapIndexedNotNull { i, time ->
                ModelDay(
                    time ?: return@mapIndexedNotNull null, name,
                    high.getOrNull(i).num() ?: return@mapIndexedNotNull null,
                    low.getOrNull(i).num() ?: return@mapIndexedNotNull null,
                    rain.getOrNull(i).num() ?: return@mapIndexedNotNull null,
                    snow.getOrNull(i).num() ?: 0.0,
                )
            }
        }.ifEmpty { throw IOException("No weather models to compare") }
    }

    /** Averages of past weather. One large request, so callers should keep the answer. */
    suspend fun normals(place: Place, today: LocalDate): Normals {
        val daily = http.json(
            at.archive.at(
                "v1/archive",
                "latitude" to coord(place.latitude),
                "longitude" to coord(place.longitude),
                "start_date" to "${today.year - Normals.YEARS}-01-01",
                "end_date" to "${today.year - 1}-12-31",
                "daily" to "temperature_2m_max,temperature_2m_min",
                "timezone" to "auto",
            ),
        )["daily"]
        val high = daily["temperature_2m_max"].list()
        val low = daily["temperature_2m_min"].list()
        val days = daily["time"].list().mapIndexedNotNull { i, t ->
            Triple(LocalDate.parse(t.text() ?: return@mapIndexedNotNull null), high.getOrNull(i).num(), low.getOrNull(i).num())
        }
        if (days.isEmpty()) throw IOException("No past weather")
        return Normals.of(days)
    }

    suspend fun air(place: Place): AirQuality {
        val c = http.json(
            at.air.at(
                "v1/air-quality",
                "latitude" to coord(place.latitude),
                "longitude" to coord(place.longitude),
                "current" to "us_aqi,pm2_5,pm10,ozone,nitrogen_dioxide,sulphur_dioxide,carbon_monoxide",
            ),
        )["current"]
        return AirQuality(
            c["us_aqi"].num(), c["pm2_5"].num(), c["pm10"].num(), c["ozone"].num(),
            c["nitrogen_dioxide"].num(), c["sulphur_dioxide"].num(), c["carbon_monoxide"].num(),
        )
    }

    /** Null when the place is inland. */
    suspend fun marine(place: Place): Marine? {
        val c = try {
            http.json(
                at.marine.at(
                    "v1/marine",
                    "latitude" to coord(place.latitude),
                    "longitude" to coord(place.longitude),
                    "current" to "wave_height,wave_direction,wave_period,sea_surface_temperature",
                ),
            )["current"]
        } catch (e: HttpException) {
            if (e.code == 400) return null else throw e
        }
        val height = c["wave_height"].num() ?: return null
        return Marine(
            height, c["wave_period"].num(), c["wave_direction"].num(), c["sea_surface_temperature"].num(),
        )
    }

    internal fun parseForecast(j: JsonElement): Forecast {
        val c = j["current"]
        val h = j["hourly"]
        val d = j["daily"]
        fun column(block: JsonElement?, key: String) = block[key].list().let { l -> { i: Int -> l.getOrNull(i).num() } }

        val hTemp = column(h, "temperature_2m")
        val hFeels = column(h, "apparent_temperature")
        val hChance = column(h, "precipitation_probability")
        val hRain = column(h, "precipitation")
        val hSnow = column(h, "snowfall")
        val hCode = column(h, "weather_code")
        val hDay = column(h, "is_day")
        val hWind = column(h, "wind_speed_10m")
        val hUv = column(h, "uv_index")
        val dHigh = column(d, "temperature_2m_max")
        val dLow = column(d, "temperature_2m_min")
        val dCode = column(d, "weather_code")
        val dRise = column(d, "sunrise")
        val dSet = column(d, "sunset")
        val dChance = column(d, "precipitation_probability_max")
        val dRain = column(d, "precipitation_sum")
        val dSnow = column(d, "snowfall_sum")
        val dWind = column(d, "wind_speed_10m_max")
        val dUv = column(d, "uv_index_max")

        val hours = h["time"].list().mapIndexedNotNull { i, t ->
            Hour(
                t.num()?.toLong() ?: return@mapIndexedNotNull null,
                hTemp(i) ?: return@mapIndexedNotNull null,
                hFeels(i),
                // Open-Meteo totals the hour before each time. Read one ahead, so 5 PM means 5 to 6 PM.
                hChance(i + 1), hRain(i + 1), hSnow(i + 1), hCode(i)?.toInt() ?: -1, hDay(i) != 0.0, hWind(i), hUv(i),
            )
        }
        val days = d["time"].list().mapIndexedNotNull { i, t ->
            Day(
                t.num()?.toLong() ?: return@mapIndexedNotNull null,
                dHigh(i) ?: return@mapIndexedNotNull null,
                dLow(i) ?: return@mapIndexedNotNull null,
                dCode(i)?.toInt() ?: -1,
                // Polar day and night report 0 rather than a time.
                dRise(i)?.toLong()?.takeIf { it > 0 }, dSet(i)?.toLong()?.takeIf { it > 0 },
                dChance(i), dRain(i), dSnow(i), dWind(i), dUv(i),
            )
        }

        return Forecast(
            timeZone = j["timezone"].text() ?: "UTC",
            elevation = j["elevation"].num(),
            current = Current(
                time = c["time"].num()?.toLong() ?: throw IOException("Forecast had no current conditions"),
                temperature = c["temperature_2m"].num() ?: throw IOException("Forecast had no temperature"),
                feelsLike = c["apparent_temperature"].num(),
                humidity = c["relative_humidity_2m"].num(),
                dewPoint = c["dew_point_2m"].num(),
                code = c["weather_code"].num()?.toInt() ?: -1,
                isDay = c["is_day"].num() != 0.0,
                cloudCover = c["cloud_cover"].num(),
                pressure = c["pressure_msl"].num(),
                visibility = c["visibility"].num(),
                windSpeed = c["wind_speed_10m"].num(),
                windGust = c["wind_gusts_10m"].num(),
                windDirection = c["wind_direction_10m"].num(),
                precipitation = c["precipitation"].num(),
            ),
            hours = hours,
            days = days.map { it.totalled(hours) },
            quarters = j["minutely_15"].let { q ->
                val rain = column(q, "precipitation")
                val snow = column(q, "snowfall")
                val code = column(q, "weather_code")
                q["time"].list().mapIndexedNotNull { i, t ->
                    // Stamped at the end of each quarter hour, like the hourly totals.
                    val start = (t.num()?.toLong() ?: return@mapIndexedNotNull null) - 900
                    Quarter(start, rain(i) ?: return@mapIndexedNotNull null, snow(i) ?: 0.0, code(i)?.toInt() ?: -1)
                }
            },
        )
    }

    /** Adds the day up from the hours shown, so a day never disagrees with its own chart. */
    private fun Day.totalled(hours: List<Hour>): Day {
        val own = hours.filter { it.time >= time && it.time < time + 86_400 }
        if (own.size < 24 || own.any { it.precipitation == null }) return this
        return copy(precipitation = own.sumOf { it.precipitation!! }, snowfallCm = if (own.all { it.snowfallCm != null }) own.sumOf { it.snowfallCm!! } else snowfallCm)
    }
}

class Nws(private val http: Http, private val at: Endpoints) {
    suspend fun alerts(place: Place): List<Alert> {
        val point = "${coord(place.latitude)},${coord(place.longitude)}"
        // A malformed reply must never be mistaken for "no active alerts".
        val features = http.json(at.nws.at("alerts/active", "point" to point))["features"] as? JsonArray
            ?: throw IOException("NWS returned no alert list")
        return features.mapNotNull { f ->
            val p = f["properties"]
            // Tests, and notices that an alert was cancelled or replaced, stay in this list for a while.
            if ((p["status"].text() ?: "Actual") != "Actual" || p["messageType"].text() == "Cancel" || p["urgency"].text() == "Past") {
                return@mapNotNull null
            }
            Alert(
                id = p["id"].text() ?: return@mapNotNull null,
                event = p["event"].text() ?: return@mapNotNull null,
                headline = p["headline"].text().orEmpty(),
                severity = p["severity"].text() ?: "Unknown",
                urgency = p["urgency"].text() ?: "Unknown",
                area = p["areaDesc"].text().orEmpty(),
                description = p["description"].text().orEmpty(),
                instruction = p["instruction"].text().orEmpty(),
                sender = p["senderName"].text().orEmpty(),
                expires = p["ends"].epoch() ?: p["expires"].epoch(),
                stormKey = p["parameters"]["VTEC"].list().firstOrNull().text()?.let(::stormKey) ?: p["id"].text()!!,
                replaces = p["references"].list().mapNotNull { it["identifier"].text() },
            )
        }.sortedBy { SEVERITY.indexOf(it.severity).let { i -> if (i < 0) SEVERITY.size else i } }
    }

    /** "/O.CON.KOKX.FA.A.0012.../" becomes "KOKX.FA.A.0012": office, hazard, level and event number. */
    private fun stormKey(vtec: String): String? =
        vtec.split('.').takeIf { it.size >= 7 }?.subList(2, 6)?.joinToString(".")

    /** Null outside NWS coverage, which the API signals with a 404. */
    suspend fun report(place: Place): NwsReport? {
        val point = try {
            http.json(at.nws.at("points/${coord(place.latitude)},${coord(place.longitude)}"))["properties"]
        } catch (e: HttpException) {
            if (e.code == 404) return null else throw e
        }
        val office = point["gridId"].text() ?: return null
        val grid = "gridpoints/$office/${point["gridX"].text()},${point["gridY"].text()}"
        val periods = optional { http.json(at.nws.at("$grid/forecast")) }["properties"]["periods"].list()
            .mapNotNull { NarrativePeriod(it["name"].text() ?: return@mapNotNull null, it["detailedForecast"].text().orEmpty()) }
        // The nearest station often reports blanks, so try a few.
        val observation = optional { http.json(at.nws.at("$grid/stations")) }["features"].list().take(4)
            .firstNotNullOfOrNull { observation(it["properties"]) }
        return NwsReport(office, point["radarStation"].text(), periods, observation)
    }

    private suspend fun observation(station: JsonElement?): StationObservation? {
        val id = station["stationIdentifier"].text() ?: return null
        val o = optional { http.json(at.nws.at("stations/$id/observations/latest")) }["properties"]
        return StationObservation(
            stationId = id,
            stationName = station["name"].text() ?: id,
            time = o["timestamp"].epoch() ?: return null,
            summary = o["textDescription"].text().orEmpty(),
            temperature = o["temperature"]["value"].num() ?: return null,
            dewPoint = o["dewpoint"]["value"].num(),
            windSpeed = o["windSpeed"]["value"].num()?.div(3.6), // km/h
            pressure = o["barometricPressure"]["value"].num()?.div(100), // Pa
        )
    }

    private suspend fun optional(block: suspend () -> JsonElement): JsonElement? =
        try { block() } catch (_: IOException) { null }

    private companion object {
        val SEVERITY = listOf("Extreme", "Severe", "Moderate", "Minor")
    }
}

class Hazards(private val http: Http, private val at: Endpoints) {
    /** SWPC has served this feed both as rows with a header and as objects, so accept either. */
    suspend fun spaceWeather(): SpaceWeather? {
        val last = http.json(at.space.at("products/noaa-planetary-k-index.json")).list().lastOrNull() ?: return null
        val row = last.list()
        val time = (row.getOrNull(0) ?: last["time_tag"]).text() ?: return null
        val kp = (row.getOrNull(1) ?: last["Kp"]).num() ?: return null
        return SpaceWeather(kp, time)
    }

    suspend fun quakes(place: Place): List<Earthquake> = http.json(
        at.quakes.at(
            "fdsnws/event/1/query",
            "format" to "geojson",
            "latitude" to coord(place.latitude),
            "longitude" to coord(place.longitude),
            "maxradiuskm" to "300",
            "minmagnitude" to "2.5",
            "limit" to "10",
            "orderby" to "time",
        ),
    )["features"].list().mapNotNull { f ->
        val p = f["properties"]
        Earthquake(
            id = f["id"].text() ?: return@mapNotNull null,
            magnitude = p["mag"].num() ?: return@mapNotNull null,
            place = p["place"].text().orEmpty(),
            time = (p["time"].num() ?: return@mapNotNull null).toLong() / 1000,
            depthKm = f["geometry"]["coordinates"].list().getOrNull(2).num(),
        )
    }
}
