package com.ejl191.weather.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ejl191.weather.core.*
import java.time.Instant
import kotlin.math.roundToInt

/** One day of the forecast, hour by hour. */
@Composable
fun DayScreen(r: WeatherReport, index: Int, u: Units, now: Instant, normals: Normals?, onIndex: (Int) -> Unit, onClose: () -> Unit) {
    val f = r.forecast
    val day = f.days[index]
    val zone = f.zone()
    val hours = remember(r, index) { f.hoursOf(f.dateOf(day), now) }
    val condition = Condition.of(day.code)
    val confidence = remember(r, index) { r.confidence(day) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClose) { Text("Back") }
                Row {
                    TextButton({ onIndex(index - 1) }, enabled = index > 0) { Text("Earlier") }
                    TextButton({ onIndex(index + 1) }, enabled = index < f.days.lastIndex) { Text("Later") }
                }
            }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(day.time.format("EEEE", zone), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, color = Deco.Accent)
                Text("${day.time.format("MMMM d", zone)}, ${r.place.name}", style = MaterialTheme.typography.bodyMedium, color = Deco.Muted, textAlign = TextAlign.Center)
                SkyGlyph(day.code, true, Modifier.padding(vertical = 14.dp).size(64.dp))
                Text(condition.label, style = MaterialTheme.typography.titleMedium)
                Text("High ${u.temperature(day.high)}   Low ${u.temperature(day.low)}", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge)
                if (normals != null) Text(normals.compare(day, f.dateOf(day), u), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = Deco.Muted)
                if (index >= 7) Text(
                    if (confidence == null && r.models.any { it.time == day.time }) "Only one model looks this far ahead, so there is nothing to check it against."
                    else "Forecasts this far ahead often change, especially hourly rain.",
                    Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = Deco.Muted, textAlign = TextAlign.Center,
                )
            }
        }
        item { Panel(if (index == 0) "Precipitation Still to Come" else "Hourly Precipitation") { RainChart(hours, u, zone) } }
        item {
            Panel("The Day") {
                Facts(
                    "Chance of precipitation" to day.precipitationChance?.let { "${it.roundToInt()}%" },
                    "Total for the day" to day.precipitation?.let(u::amount),
                    "Snowfall" to day.snowfallCm?.takeIf { it > 0 }?.let(u::snow),
                    "Strongest wind" to day.windMax?.let(u::speed),
                    "Peak UV" to day.uvMax?.let { "${it.roundToInt()}" },
                    "Sunrise" to day.sunrise?.format("h:mm a", zone),
                    "Sunset" to day.sunset?.format("h:mm a", zone),
                    "Average high" to normals?.high(f.dateOf(day))?.let(u::temperature),
                    "Average low" to normals?.low(f.dateOf(day))?.let(u::temperature),
                )
                if (normals != null) Text(
                    "Averages cover ${normals.firstYear} to ${normals.lastYear}, from Open-Meteo's weather archive.",
                    Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall, color = Deco.Muted,
                )
            }
        }
        if (confidence != null) item { ConfidencePanel(confidence, day, u) }
        if (hours.isNotEmpty()) item {
            Panel("Hour by Hour") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { hours.forEach { HourRow(it, u, it.time.format("h a", zone)) } }
            }
        }
    }
}

@Composable
private fun HourRow(h: Hour, u: Units, time: String) {
    val chance = h.precipitationChance?.let { "${it.roundToInt()}%" } ?: "–"
    val amount = h.precipitation?.let(u::amount) ?: "–"
    val snow = h.snowfallCm?.takeIf { it > 0 }?.let { "${u.snow(it)} snow" }
    val spoken = listOfNotNull(
        time, Condition.of(h.code).label, u.temperature(h.temperature), "$chance chance", amount, snow, h.windSpeed?.let { "wind ${u.speed(it)}" },
    ).joinToString(", ")
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken }, verticalAlignment = Alignment.CenterVertically) {
        Text(time, Modifier.width(54.dp), style = MaterialTheme.typography.bodyMedium, color = Deco.Muted, maxLines = 1)
        SkyGlyph(h.code, h.isDay, Modifier.size(24.dp))
        Text(u.temperature(h.temperature), Modifier.width(46.dp), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.End)
        Text(chance, Modifier.width(52.dp), style = MaterialTheme.typography.bodyMedium, color = Deco.Accent, textAlign = TextAlign.End, maxLines = 1)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text(amount, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            if (snow != null) Text(snow, style = MaterialTheme.typography.bodySmall, color = Deco.Muted, maxLines = 1)
        }
        Text(h.windSpeed?.let(u::speed) ?: "–", Modifier.width(74.dp), style = MaterialTheme.typography.bodySmall, color = Deco.Muted, textAlign = TextAlign.End, maxLines = 1)
    }
}
