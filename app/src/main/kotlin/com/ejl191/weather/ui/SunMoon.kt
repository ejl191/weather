package com.ejl191.weather.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ejl191.weather.core.*
import java.time.Instant
import java.time.ZoneId
import kotlin.math.*

@Composable
fun SunMoonPanel(place: Place, zone: ZoneId, now: Instant) = Panel("Sun and Moon") {
    val time = now.epochSecond
    val date = now.atZone(zone).toLocalDate()
    val day = remember(place, zone, date) { Astronomy.day(place, date, zone) }
    val angle = Astronomy.moonAngle(time)
    val lit = (Astronomy.moonLit(time) * 100).roundToInt()
    val full = remember(place, date) { Astronomy.nextMoon(180.0, time) }
    val new = remember(place, date) { Astronomy.nextMoon(0.0, time) }
    fun clock(t: Long?) = t?.format("h:mm a", zone)
    // A span cut off by midnight has no real start or end to name.
    fun hours(s: Span?) = s?.let {
        when {
            it.start == day.start && it.end == day.end -> "All day"
            it.start == day.start -> "Until ${clock(it.end)}"
            it.end == day.end -> "From ${clock(it.start)}"
            else -> "${clock(it.start)} to ${clock(it.end)}"
        }
    }

    Dial(
        day, time, angle, southern = place.latitude < 0,
        Modifier.align(Alignment.CenterHorizontally).semantics {
            contentDescription = "24-hour dial with noon at the top. ${moonName(angle)}, $lit% lit."
        },
    )
    Text(moonName(angle), Modifier.fillMaxWidth().padding(top = 10.dp), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    Text("$lit% lit", Modifier.fillMaxWidth().padding(bottom = 6.dp), style = MaterialTheme.typography.bodyMedium, color = Deco.Muted, textAlign = TextAlign.Center)
    Text(
        "Noon is at the top. The outer ring is daylight, with golden hour at its ends. The inner ring is when the moon is up.",
        Modifier.fillMaxWidth().padding(bottom = 14.dp), style = MaterialTheme.typography.bodySmall, color = Deco.Muted, textAlign = TextAlign.Center,
    )
    // Words for a day without that event: always up, always down, or it simply falls on the next day.
    fun missing(up: List<Span>) = when {
        up.isEmpty() -> "Down all day"
        up.size == 1 && up[0].start == day.start && up[0].end == day.end -> "Up all day"
        else -> "None today"
    }
    val morning = day.golden.firstOrNull()
    val evening = day.golden.getOrNull(1)
    Facts(
        "Sunrise" to (clock(day.sunrise) ?: missing(day.daylight)), "Sunset" to (clock(day.sunset) ?: missing(day.daylight)),
        (if (evening == null) "Golden light" else "Golden hour, morning") to hours(morning), "Golden hour, evening" to hours(evening),
        "Moonrise" to (clock(day.moonrise) ?: missing(day.moonUp)), "Moonset" to (clock(day.moonset) ?: missing(day.moonUp)),
        "Next full moon" to full.format("MMMM d", zone), "Next new moon" to new.format("MMMM d", zone),
        "Daylight" to (day.lightSeconds / 60).let { "${it / 60} hr ${it % 60} min" },
    )
}

/** Midnight at the bottom, noon at the top, the day running clockwise. */
@Composable
private fun Dial(day: SkyDay, now: Long, moonAngle: Double, southern: Boolean, modifier: Modifier) = Canvas(modifier.size(248.dp)) {
    fun degrees(t: Long) = 90f + ((t - day.start).toFloat() / (day.end - day.start)) * 360f
    fun at(t: Long, r: Float) = (degrees(t) * PI / 180).let { Offset(center.x + r * cos(it).toFloat(), center.y + r * sin(it).toFloat()) }
    fun ring(s: Span, r: Float, color: Color, width: Float) = drawArc(
        color, degrees(s.start), degrees(s.end) - degrees(s.start), false,
        Offset(center.x - r, center.y - r), Size(r * 2, r * 2), style = Stroke(width, cap = StrokeCap.Butt),
    )

    val sunRing = 98.dp.toPx()
    val moonRing = 78.dp.toPx()
    // Hour marks, longer at the quarters.
    for (h in 0 until 24) {
        val a = (90 + h * 15) * PI / 180
        val quarter = h % 6 == 0
        val from = 108.dp.toPx()
        val to = if (quarter) 121.dp.toPx() else if (h % 3 == 0) 116.dp.toPx() else 113.dp.toPx()
        drawLine(
            if (quarter) Deco.Accent else Deco.Line, Offset(center.x + from * cos(a).toFloat(), center.y + from * sin(a).toFloat()),
            Offset(center.x + to * cos(a).toFloat(), center.y + to * sin(a).toFloat()), (if (quarter) 2 else 1).dp.toPx(),
        )
    }
    drawCircle(Deco.Line, sunRing, style = Stroke(1.dp.toPx()))
    drawCircle(Deco.Line, moonRing, style = Stroke(1.dp.toPx()))
    day.daylight.forEach { ring(it, sunRing, Deco.Accent, 9.dp.toPx()) }
    day.golden.forEach { ring(it, sunRing, Deco.Glow, 9.dp.toPx()) }
    day.moonUp.forEach { ring(it, moonRing, Deco.Muted, 4.dp.toPx()) }

    // The hand crosses both rings at the present moment.
    if (now in day.start..day.end) {
        drawLine(Deco.Ink, at(now, 68.dp.toPx()), at(now, 104.dp.toPx()), 2.dp.toPx())
        val sun = at(now, sunRing)
        drawCircle(Deco.Panel, 10.dp.toPx(), sun)
        drawCircle(Deco.Ink, 8.dp.toPx(), sun, style = Stroke(2.dp.toPx()))
        drawCircle(Deco.Ink, 3.5f.dp.toPx(), sun)
    }
    moonFace(moonAngle, southern, 50.dp.toPx())
}

private fun DrawScope.moonFace(angle: Double, southern: Boolean, r: Float) {
    // The dark side, with the lit part on top. Bright on the right while waxing, mirrored south of the equator.
    drawCircle(if (Deco.palette.light) Deco.Ink.copy(alpha = 0.75f) else Deco.Line.copy(alpha = 0.35f), r)
    val waxing = angle < 180
    val right = waxing != southern
    val box = Rect(center.x - r, center.y - r, center.x + r, center.y + r)
    val bulge = cos(angle * PI / 180).toFloat() // 1 at new, -1 at full
    val lit = Path().apply {
        // Outer edge from top to bottom, then back up along the shadow's edge.
        arcTo(box, -90f, if (right) 180f else -180f, true)
        val half = abs(bulge) * r
        val inner = Rect(center.x - half, center.y - r, center.x + half, center.y + r)
        arcTo(inner, 90f, if ((bulge > 0) == right) -180f else 180f, false)
        close()
    }
    drawPath(lit, if (Deco.palette.light) Color.White else Deco.Ink)
    drawCircle(Deco.Accent, r + 4.dp.toPx(), style = Stroke(1.dp.toPx()))
}
