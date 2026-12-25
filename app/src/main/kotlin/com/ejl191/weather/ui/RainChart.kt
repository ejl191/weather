package com.ejl191.weather.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.ejl191.weather.core.Hour
import com.ejl191.weather.core.Precipitation
import com.ejl191.weather.core.Units
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val HourLabel = DateTimeFormatter.ofPattern("h a")

private fun Hour.span(zone: ZoneId): String {
    val start = Instant.ofEpochSecond(time).atZone(zone)
    return "${HourLabel.format(start)} to ${HourLabel.format(start.plusHours(1))}"
}

/** One sentence: how much, and when it is heaviest. */
fun rainSummary(hours: List<Hour>, units: Units, zone: ZoneId): String {
    val p = Precipitation.over(hours)
    val peak = p.peak
    return when {
        !p.hasData -> "No hourly amounts for this period."
        peak == null -> "No precipitation expected."
        else -> "${units.amount(p.total)} expected" +
            (if (p.snowCm >= 0.1) ", including ${units.snow(p.snowCm)} of snow" else "") +
            ". Heaviest ${peak.span(zone)}."
    }
}

/** Precipitation per hour. Tap or slide across to read an hour. */
@Composable
fun RainChart(hours: List<Hour>, units: Units, zone: ZoneId) {
    val summary = remember(hours, units) { rainSummary(hours, units, zone) }
    var picked by remember(hours) { mutableStateOf<Int?>(null) }
    val hour = picked?.let(hours::getOrNull)
    Text(
        if (hour == null) summary else "${hour.span(zone)}: " + listOfNotNull(
            hour.precipitation?.let(units::amount) ?: "no amount given",
            hour.snowfallCm?.takeIf { it > 0 }?.let { "${units.snow(it)} snow" },
            hour.precipitationChance?.let { "${it.roundToInt()}% chance" },
        ).joinToString(", "),
        Modifier.heightIn(min = 44.dp), style = MaterialTheme.typography.bodyMedium, minLines = 2,
    )
    if (hours.none { (it.precipitation ?: 0.0) > 0 }) return

    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.bodySmall.copy(color = Deco.Muted)
    // A floor on the scale keeps a drizzle from looking like a downpour.
    val top = maxOf(hours.maxOf { it.precipitation ?: 0.0 }, 2.54)
    Canvas(
        Modifier.fillMaxWidth().height(150.dp).padding(top = 8.dp)
            .semantics { contentDescription = "Hourly precipitation chart. $summary" }
            .pointerInput(hours) { detectTapGestures { o -> at(o.x, size.width, hours.size).let { picked = if (picked == it) null else it } } }
            .pointerInput(hours) { detectHorizontalDragGestures { change, _ -> change.consume(); picked = at(change.position.x, size.width, hours.size) } },
    ) {
        val scale = measurer.measure(units.amount(top), label)
        val head = scale.size.height + 4.dp.toPx()
        val base = size.height - scale.size.height - 6.dp.toPx()
        val slot = size.width / hours.size
        drawText(scale, topLeft = Offset(0f, 0f))
        drawLine(Deco.BrassDim.copy(alpha = 0.35f), Offset(0f, head), Offset(size.width, head), 1.dp.toPx())
        drawLine(Deco.BrassDim, Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
        val width = (slot - 2.dp.toPx()).coerceIn(2f, 24.dp.toPx())
        val corner = CornerRadius(minOf(4.dp.toPx(), width / 2))
        var labelEnd = -1f
        hours.forEachIndexed { i, h ->
            val center = slot * (i + 0.5f)
            if (i == picked) drawRect(Deco.BrassDim.copy(alpha = 0.3f), Offset(slot * i, head), androidx.compose.ui.geometry.Size(slot, base - head))
            val amount = h.precipitation ?: 0.0
            if (amount > 0) {
                val height = (amount / top * (base - head)).toFloat().coerceAtLeast(2.dp.toPx())
                val bar = RoundRect(Rect(center - width / 2, base - height, center + width / 2, base), topLeft = corner, topRight = corner)
                drawPath(Path().apply { addRoundRect(bar) }, if (picked == null || i == picked) Deco.Brass else Deco.Brass.copy(alpha = 0.55f))
            }
            val local = Instant.ofEpochSecond(h.time).atZone(zone)
            if (local.hour % 6 == 0) {
                val text = measurer.measure(HourLabel.format(local), label)
                val x = (center - text.size.width / 2f).coerceIn(0f, size.width - text.size.width)
                if (x > labelEnd) {
                    drawText(text, topLeft = Offset(x, base + 6.dp.toPx()))
                    labelEnd = x + text.size.width + 6.dp.toPx()
                }
            }
        }
    }
}

private fun at(x: Float, width: Int, count: Int) = (x / width * count).toInt().coerceIn(0, count - 1)
