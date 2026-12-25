package com.ejl191.weather.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ejl191.weather.core.*

private fun DrawScope.diamond(x: Float, y: Float, r: Float, color: Color, filled: Boolean) {
    val path = Path().apply { moveTo(x, y - r); lineTo(x + r, y); lineTo(x, y + r); lineTo(x - r, y); close() }
    if (filled) drawPath(path, color) else drawPath(path, color, style = Stroke(1.dp.toPx()))
}

/** One to three filled diamonds. */
@Composable
fun AgreementMark(a: Agreement, modifier: Modifier = Modifier) = Canvas(
    modifier.size(32.dp, 10.dp).clearAndSetSemantics { contentDescription = a.label },
) {
    repeat(3) { i ->
        val on = i <= a.ordinal
        diamond(size.width * (i + 0.5f) / 3, center.y, 4.dp.toPx(), if (on) Deco.Brass else Deco.BrassDim, on)
    }
}

/** What the models agree and disagree about, in words. */
fun Confidence.explain(u: Units): String {
    val n = models.size
    val rain = if (snowCm.endInclusive >= 0.1) "rain or snow" else "rain"
    val everyone = if (n == 2) "Both models" else "All $n models"
    val wetness = when (wet) {
        0 -> "$everyone stay dry."
        n -> "$everyone expect $rain" + when (onPrecipitation) {
            Agreement.HIGH -> "."
            Agreement.SOME -> ", though the amounts vary."
            Agreement.LOW -> ", but the amounts are far apart."
        }
        else -> "$wet of $n models ${if (wet == 1) "expects" else "expect"} $rain."
    }
    val temperature = if (onTemperature == Agreement.HIGH) null else "Temperatures differ by up to ${u.degrees(temperatureGap)}."
    val few = if (this.few) "Few models look this far ahead, so treat this as a rough guide." else null
    return listOfNotNull(wetness, temperature, few).joinToString(" ")
}

@Composable
fun ConfidencePanel(c: Confidence, day: Day, u: Units) = Panel("How Sure Is This?") {
    var table by rememberSaveable { mutableStateOf(false) }
    val showSnow = c.snowCm.endInclusive >= 0.5
    Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
        AgreementMark(c.overall, Modifier.clearAndSetSemantics { })
        Text(c.overall.label, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyLarge)
    }
    Text(c.explain(u), Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp), style = MaterialTheme.typography.bodyMedium, color = Deco.Muted, textAlign = TextAlign.Center)

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Every strip has a minimum width, so a small difference never looks like a big one.
        Strip("High", c.models.map { it.high }, day.high, c.high, centered(c.high, 12.0), u::temperature, u)
        Strip("Low", c.models.map { it.low }, day.low, c.low, centered(c.low, 12.0), u::temperature, u)
        Strip("Precipitation", c.models.map { it.precipitation }, day.precipitation, c.precipitation, 0.0..maxOf(12.7, c.precipitation.endInclusive), u::amount, u)
        if (showSnow) Strip("Snow", c.models.map { it.snowfallCm }, day.snowfallCm, c.snowCm, 0.0..maxOf(5.0, c.snowCm.endInclusive), u::snow, u)
    }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp).clearAndSetSemantics { }, Arrangement.Center, Alignment.CenterVertically) {
        Canvas(Modifier.size(8.dp)) { drawCircle(Deco.Muted) }
        Text("One model", Modifier.padding(start = 6.dp, end = 18.dp), style = MaterialTheme.typography.bodySmall, color = Deco.Muted)
        Canvas(Modifier.size(10.dp)) { diamond(center.x, center.y, size.width / 2, Deco.Brass, true) }
        Text("Forecast shown", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodySmall, color = Deco.Muted)
    }
    TextButton({ table = !table }, Modifier.align(Alignment.CenterHorizontally)) { Text(if (table) "Hide each model" else "See each model") }
    if (table) Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        c.models.forEach { m ->
            val wet = u.amount(m.precipitation)
            val snow = m.snowfallCm.takeIf { showSnow && it > 0 }?.let { "${u.snow(it)} snow" }
            Row(
                Modifier.fillMaxWidth().clearAndSetSemantics {
                    contentDescription = listOfNotNull(m.model, "high ${u.temperature(m.high)}", "low ${u.temperature(m.low)}", wet, snow).joinToString(", ")
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(m.model, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(u.temperature(m.high), Modifier.width(42.dp), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End)
                Text(u.temperature(m.low), Modifier.width(42.dp), style = MaterialTheme.typography.bodyMedium, color = Deco.Muted, textAlign = TextAlign.End)
                Column(Modifier.width(78.dp), horizontalAlignment = Alignment.End) {
                    Text(wet, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    if (snow != null) Text(snow, style = MaterialTheme.typography.bodySmall, color = Deco.Muted, maxLines = 1)
                }
            }
        }
    }
    Text("Models can agree and still be wrong.", Modifier.fillMaxWidth().padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = Deco.Muted, textAlign = TextAlign.Center)
}

private fun centered(r: ClosedFloatingPointRange<Double>, least: Double): ClosedFloatingPointRange<Double> {
    val half = maxOf(least, r.endInclusive - r.start) / 2
    val middle = (r.start + r.endInclusive) / 2
    return (middle - half)..(middle + half)
}

/** Each model is a dot, stacked where they coincide. The forecast shown is the diamond under the line. */
@Composable
private fun Strip(
    label: String, models: List<Double>, shown: Double?, range: ClosedFloatingPointRange<Double>,
    scale: ClosedFloatingPointRange<Double>, format: (Double) -> String, u: Units,
) = Column(
    Modifier.fillMaxWidth().clearAndSetSemantics {
        contentDescription = "$label: ${u.range(range.start, range.endInclusive, format)}" + (shown?.let { ". Forecast shown: ${format(it)}" } ?: "")
    },
) {
    Row {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Deco.Muted)
        Text(u.range(range.start, range.endInclusive, format), style = MaterialTheme.typography.bodyLarge)
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        val inset = 6f
        val usable = maxWidth.value - inset * 2
        fun at(v: Double) = inset + ((v - scale.start) / (scale.endInclusive - scale.start)).toFloat() * usable
        val ends = mutableListOf<Float>() // Where the last dot of each level sits, in dp.
        val dots = models.map(::at).sorted().map { x ->
            val level = ends.indexOfFirst { x - it >= 10f }.let { if (it < 0) ends.size.also { ends += x } else it.also { ends[it] = x } }
            x to level
        }
        val rise = ends.size * 9f + 3f
        Canvas(Modifier.fillMaxWidth().height((rise + 13f).dp)) {
            val line = rise.dp.toPx()
            drawLine(Deco.BrassDim, Offset(0f, line), Offset(size.width, line), 1.dp.toPx())
            dots.forEach { (x, level) -> drawCircle(Deco.Muted, 4.dp.toPx(), Offset(x.dp.toPx(), line - (6f + level * 9f).dp.toPx())) }
            shown?.let { diamond(at(it).dp.toPx(), line + 7.dp.toPx(), 5.dp.toPx(), Deco.Brass, true) }
        }
    }
}
