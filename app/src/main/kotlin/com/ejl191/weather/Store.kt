package com.ejl191.weather

import android.content.Context
import com.ejl191.weather.core.Place
import com.ejl191.weather.core.UnitSystem
import com.ejl191.weather.core.WeatherReport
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
) {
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

    /** Drops cached reports for places nothing refers to any more. */
    fun prune(keep: Collection<Place>) {
        val wanted = keep.map { "report:${key(it)}" }.toSet()
        prefs.edit().apply {
            prefs.all.keys.filter { it.startsWith("report:") && it !in wanted }.forEach(::remove)
        }.apply()
    }

    fun widget(id: Int): WidgetConfig = read("widget:$id") ?: WidgetConfig()
    fun putWidget(id: Int, config: WidgetConfig) = write("widget:$id", config)
    fun removeWidget(id: Int) = prefs.edit().remove("widget:$id").apply()

    private inline fun <reified T> read(key: String): T? =
        prefs.getString(key, null)?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() }

    private inline fun <reified T> write(key: String, value: T) =
        prefs.edit().putString(key, json.encodeToString(value)).apply()

    private fun key(p: Place) = "%.3f,%.3f".format(java.util.Locale.US, p.latitude, p.longitude)
}
