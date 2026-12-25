package com.ejl191.weather.widget

import com.ejl191.weather.core.Place
import kotlinx.serialization.Serializable

@Serializable
enum class Metal(val label: String, val color: Int) {
    BRASS("Brass", 0xFFD4AF61.toInt()),
    SILVER("Silver", 0xFFC9D1DB.toInt()),
    COPPER("Copper", 0xFFE0936A.toInt()),
    JADE("Jade", 0xFF7FC4A5.toInt()),
}

@Serializable
enum class Detail(val label: String) {
    FEELS_LIKE("Feels like"), HIGH_LOW("High and low"), RAIN("Chance of rain"), WIND("Wind"),
    HUMIDITY("Humidity"), UV("UV index"), AIR("Air quality"), SUN("Sunrise and sunset"),
}

@Serializable
enum class Outlook(val label: String) { NONE("None"), HOURS("Hours"), DAYS("Days"), RAIN("Hourly rain") }

@Serializable
data class WidgetConfig(
    /** Null follows the phone. */
    val place: Place? = null,
    val metal: Metal = Metal.BRASS,
    val opacity: Float = 1f,
    val details: List<Detail> = listOf(Detail.HIGH_LOW, Detail.RAIN, Detail.WIND),
    val outlook: Outlook = Outlook.HOURS,
    val sunburst: Boolean = true,
    val frame: Boolean = true,
    val alerts: Boolean = true,
)
