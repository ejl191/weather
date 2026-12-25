package com.ejl191.weather

import android.content.Context
import com.ejl191.weather.core.AlertLevel
import com.ejl191.weather.core.Normals
import com.ejl191.weather.core.Noticed
import com.ejl191.weather.core.Place
import com.ejl191.weather.core.UnitSystem
import com.ejl191.weather.core.WeatherReport
import com.ejl191.weather.core.WeatherRepository
import com.ejl191.weather.ui.Look
import com.ejl191.weather.widget.WidgetConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class Saved(
    val units: UnitSystem = UnitSystem.US,
    /** Where the phone was when the app last looked. */
    val here: Place? = null,
    val places: List<Place> = emptyList(),
    /** Null follows the phone. */
    val selected: Place? = null,
    /** Notify about weather alerts. */
    val notices: Boolean = false,
    val noticeLevel: AlertLevel = AlertLevel.SEVERE,
    /** The offer to turn notices on has been answered. */
    val noticesOffered: Boolean = false,
    /** When every watched place was last checked successfully. */
    val noticesCheckedAt: Long? = null,
    val look: Look = Look.SKY,
) {
    /** Places that weather alerts exist for. */
    val watched: List<Place>
        get() = (listOfNotNull(here) + places).distinctBy { it.key }.filter(WeatherRepository::mayBeInNwsArea)
    val active: Place? get() = selected ?: here
}

/** Settings, saved places, widget choices and the last good report for each place. Stays on the phone. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("weather", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val state = MutableStateFlow(read<Saved>("saved") ?: Saved())
    val saved: StateFlow<Saved> = state

    @Synchronized
    fun update(change: (Saved) -> Saved) {
        val next = change(state.value)
        prefs.edit().putString("saved", json.encodeToString(next)).apply()
        state.value = next
    }

    fun report(place: Place): WeatherReport? = read("report:${key(place)}")
    fun putReport(report: WeatherReport) = write("report:${key(report.place)}", report)

    /** Averages change little over a few miles and are slow to fetch, so nearby ones will do. */
    fun normals(place: Place): Normals? = prefs.all.keys.filter { near(it, place) }
        .mapNotNull { read<Normals>(it) }.maxByOrNull { it.lastYear }
    fun putNormals(place: Place, normals: Normals) = write("normals:${key(place)}", normals)

    /** Drops cached reports for places nothing refers to any more. */
    fun prune(keep: Collection<Place>) {
        val wanted = keep.map { "report:${key(it)}" }.toSet()
        prefs.edit().apply {
            prefs.all.keys.filter { k ->
                k.startsWith("report:") && k !in wanted || k.startsWith("normals:") && keep.none { near(k, it) }
            }.forEach(::remove)
        }.apply()
    }

    fun noticed(): List<Noticed> = read("noticed") ?: emptyList()
    fun putNoticed(all: List<Noticed>) = write("noticed", all)

    fun widget(id: Int): WidgetConfig = read("widget:$id") ?: WidgetConfig()
    fun putWidget(id: Int, config: WidgetConfig) = write("widget:$id", config)
    fun removeWidget(id: Int) = prefs.edit().remove("widget:$id").apply()

    private inline fun <reified T> read(key: String): T? =
        prefs.getString(key, null)?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() }

    private inline fun <reified T> write(key: String, value: T) =
        prefs.edit().putString(key, json.encodeToString(value)).apply()

    private fun key(p: Place) = p.key

    /** Whether [key] holds averages for within 8 km of [place]. */
    private fun near(key: String, place: Place): Boolean {
        val (lat, lon) = key.removePrefix("normals:").takeIf { it != key }?.split(",")?.map { it.toDoubleOrNull() ?: return false } ?: return false
        return Place("", latitude = lat, longitude = lon).distanceKm(place) < 8
    }
}
