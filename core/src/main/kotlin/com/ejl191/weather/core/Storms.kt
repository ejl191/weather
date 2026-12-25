package com.ejl191.weather.core

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import java.io.IOException

data class Spot(val latitude: Double, val longitude: Double)

/** Where a storm is, or is expected to be, [hour] hours after the advisory. */
data class StormPoint(val at: Spot, val hour: Int, val label: String, val windMs: Double, val category: Int, val kind: String) {
    /** The Hurricane Center's map letters, with the category in place of H. */
    val mark: String get() = if (category > 0) "$category" else if (windMs * KNOTS >= 33.5) "S" else "D"
}

data class Storm(val name: String, val points: List<StormPoint>) {
    val now: StormPoint get() = points.first()
}

enum class CoastAlert(val code: String, val label: String) {
    TROPICAL_WATCH("TWA", "tropical storm watch"), TROPICAL_WARNING("TWR", "tropical storm warning"),
    HURRICANE_WATCH("HWA", "hurricane watch"), HURRICANE_WARNING("HWR", "hurricane warning"),
}

/** An area where a storm may form within seven days. */
data class Brewing(val outline: List<Spot>, val chance: String)

data class StormMap(
    val storms: List<Storm>,
    val cones: List<List<Spot>>,
    val tracks: List<List<Spot>>,
    val past: List<List<Spot>>,
    val coast: List<Pair<CoastAlert, List<Spot>>>,
    val brewing: List<Brewing>,
)

private const val KNOTS = 1.943844

/** Official tracks from the US National Hurricane Center: the Atlantic, and the Pacific east of the date line. */
class Storms(private val http: Http, private val at: Endpoints) {
    /** Everything active now. Throws if any part fails, because half a hurricane map could mislead. */
    suspend fun load(): StormMap = coroutineScope {
        val (brewing, points, tracks, cones, coast, past) = listOf(3, 5, 6, 7, 8, 11).map { async { layer(it) } }.awaitAll()
        StormMap(
            storms = points.mapNotNull { f ->
                val p = f["properties"]
                val name = p["stormname"].text() ?: return@mapNotNull null
                val spot = lines(f).firstOrNull()?.firstOrNull() ?: return@mapNotNull null
                Triple(p["basin"].text() to p["stormnum"].num(), name, StormPoint(
                    spot, p["tau"].num()?.toInt() ?: 0, p["datelbl"].text().orEmpty(),
                    (p["maxwind"].num() ?: 0.0) / KNOTS, p["ssnum"].num()?.toInt() ?: 0, p["tcdvlp"].text().orEmpty(),
                ))
            }.groupBy { it.first }.values.map { all ->
                val sorted = all.sortedBy { it.third.hour }
                Storm(sorted.first().second, sorted.map { it.third })
            }.sortedByDescending { it.now.windMs },
            cones = cones.flatMap(::lines), tracks = tracks.flatMap(::lines), past = past.flatMap(::lines),
            coast = coast.flatMap { f ->
                val kind = CoastAlert.entries.firstOrNull { it.code == f["properties"]["tcww"].text() }
                if (kind == null) emptyList() else lines(f).map { kind to it }
            }.sortedBy { it.first.ordinal },
            brewing = brewing.flatMap { f -> lines(f).map { Brewing(it, f["properties"]["prob7day"].text().orEmpty()) } },
        )
    }

    private operator fun <T> List<T>.component6() = this[5]

    private suspend fun layer(id: Int): List<JsonElement> {
        val url = at.storms.newBuilder()
            .addPathSegments("tropical/rest/services/tropical/NHC_tropical_weather_summary/MapServer/$id/query")
            .addQueryParameter("where", "1=1").addQueryParameter("outFields", "*").addQueryParameter("outSR", "4326")
            .addQueryParameter("maxAllowableOffset", "0.02").addQueryParameter("geometryPrecision", "3")
            .addQueryParameter("f", "geojson").build()
        // This server reports errors with a success code, so a missing list must not read as "no storms".
        return http.json(url)["features"] as? JsonArray ?: throw IOException("No storm list")
    }

    /** Every line, ring or point of a GeoJSON feature. */
    private fun lines(feature: JsonElement): List<List<Spot>> {
        fun walk(e: JsonElement): List<List<Spot>> {
            val all = e.list()
            return when {
                all.isEmpty() -> emptyList()
                all[0] !is JsonArray -> listOf(listOfNotNull(spot(e)))
                all[0].list().firstOrNull() !is JsonArray -> listOf(all.mapNotNull(::spot))
                else -> all.flatMap(::walk)
            }
        }
        return feature["geometry"]["coordinates"]?.let(::walk).orEmpty().filter { it.isNotEmpty() }
    }

    private fun spot(e: JsonElement): Spot? {
        val c = e.list()
        return Spot(c.getOrNull(1).num() ?: return null, c.getOrNull(0).num() ?: return null)
    }
}
