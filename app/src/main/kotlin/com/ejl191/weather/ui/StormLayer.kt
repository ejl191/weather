package com.ejl191.weather.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ejl191.weather.core.*

private val DARK = Palette.MIDNIGHT.ground

/** Always drawn with its letter or number, so color is never the only cue. */
private fun color(p: StormPoint) = when {
    p.category >= 3 -> Color(0xFFFF6B5E)
    p.category > 0 -> Color(0xFFFFA24F)
    p.mark == "S" -> Color(0xFFF2D98B)
    else -> Color(0xFF9CC3D4)
}

/** The Hurricane Center's own coast colors. */
private fun color(a: CoastAlert) = when (a) {
    CoastAlert.HURRICANE_WARNING -> Color(0xFFFF4040)
    CoastAlert.HURRICANE_WATCH -> Color(0xFFFF9EC4)
    CoastAlert.TROPICAL_WARNING -> Color(0xFF5B9BFF)
    CoastAlert.TROPICAL_WATCH -> Color(0xFFFFE75E)
}

internal val CoastAlert.colorName get() = when (this) {
    CoastAlert.HURRICANE_WARNING -> "red"
    CoastAlert.HURRICANE_WATCH -> "pink"
    CoastAlert.TROPICAL_WARNING -> "blue"
    CoastAlert.TROPICAL_WATCH -> "yellow"
}

/** "Hurricane Milton: category 2, winds 104 mph" */
internal fun Storm.summary(u: Units): String =
    "$name: " + (if (now.category > 0) "category ${now.category}, " else "") + "winds ${u.speed(now.windMs)}"

internal fun DrawScope.drawStorms(map: StormMap, x: Double, y: Double, zoom: Float, world: Double, text: TextMeasurer) {
    /** Screen positions, following a line across the date line rather than around the world. */
    fun place(line: List<Spot>): List<Offset> {
        var last = 0.0
        return line.mapIndexed { i, s ->
            val (px, py) = project(s.latitude, s.longitude)
            var dx = px - x
            val near = if (i == 0) 0.0 else last
            while (dx - near > 0.5) dx -= 1.0
            while (dx - near < -0.5) dx += 1.0
            last = dx
            Offset(center.x + (dx * world).toFloat(), center.y + ((py - y) * world).toFloat())
        }
    }
    fun path(line: List<Spot>, close: Boolean = false) = Path().apply {
        place(line).forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }
        if (close) close()
    }
    fun stroke(width: Float, dash: Boolean = false) = Stroke(
        width.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round,
        pathEffect = if (dash) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())) else null,
    )
    // Space already used, so labels never cover each other or a storm's position.
    val taken = mutableListOf<Rect>()
    /** Tries each spot around [at], which has a dot of radius [r], and gives up if none is free. */
    fun label(words: String, at: Offset, r: Float, size: Int, weight: FontWeight = FontWeight.Normal) {
        val laid = text.measure(words, TextStyle(fontFamily = Deco.Body, fontSize = size.sp, fontWeight = weight, color = Color.White))
        val w = laid.size.width + 6.dp.toPx()
        val h = laid.size.height.toFloat()
        val gap = r + 4.dp.toPx()
        val box = listOf(
            Offset(-w / 2, gap), Offset(-w / 2, -gap - h), Offset(-gap - w, -h / 2), Offset(gap, -h / 2),
        ).map { Rect(at + it, Size(w, h)) }.firstOrNull { b ->
            // Labels must fit on screen: drawText fails beyond the edge.
            b.left >= 0 && b.top >= 0 && b.right <= this.size.width && b.bottom <= this.size.height && taken.none(b::overlaps)
        } ?: return
        taken += box
        drawRoundRect(DARK.copy(alpha = 0.7f), box.topLeft, box.size, CornerRadius(3.dp.toPx()))
        drawText(laid, topLeft = box.topLeft + Offset(3.dp.toPx(), 0f))
    }

    map.brewing.forEach { b ->
        val shape = path(b.outline, close = true)
        drawPath(shape, Color(0xFFF2D98B).copy(alpha = 0.12f))
        drawPath(shape, Color(0xFFF2D98B), style = stroke(1.5f, dash = true))
    }
    map.cones.forEach {
        val shape = path(it, close = true)
        drawPath(shape, Color.White.copy(alpha = 0.2f))
        drawPath(shape, Color.White.copy(alpha = 0.7f), style = stroke(1f))
    }
    map.coast.forEach { (kind, line) ->
        drawPath(path(line), DARK, style = stroke(6f))
        drawPath(path(line), color(kind), style = stroke(4f))
    }
    map.past.forEach { drawPath(path(it), Color.White.copy(alpha = 0.8f), style = stroke(1.5f, dash = true)) }
    map.tracks.forEach { drawPath(path(it), Color.White, style = stroke(2f)) }
    val spots = map.storms.map { s -> place(s.points.map { it.at }) }
    spots.forEach { all -> all.forEachIndexed { i, o -> taken += Rect(o, (if (i == 0) 12 else 9).dp.toPx()) } }
    map.storms.forEachIndexed { n, storm ->
        val at = spots[n]
        storm.points.indices.reversed().forEach { i ->
            val p = storm.points[i]
            val r = (if (i == 0) 11 else 8).dp.toPx()
            drawCircle(DARK, r + 1.5f.dp.toPx(), at[i])
            drawCircle(color(p), r, at[i])
            val mark = text.measure(p.mark, TextStyle(fontFamily = Deco.Body, fontSize = (if (i == 0) 14 else 11).sp, fontWeight = FontWeight.SemiBold, color = DARK))
            val corner = at[i] - Offset(mark.size.width / 2f, mark.size.height / 2f)
            if (corner.x in 0f..size.width - mark.size.width && corner.y in 0f..size.height - mark.size.height) drawText(mark, topLeft = corner)
        }
    }
    map.storms.forEachIndexed { n, storm -> label(storm.name, spots[n][0], 12.dp.toPx(), 14, FontWeight.SemiBold) }
    if (zoom >= 3.5f) map.storms.forEachIndexed { n, storm ->
        for (i in 1..storm.points.lastIndex) label(storm.points[i].label, spots[n][i], 9.dp.toPx(), 11)
    }
    map.brewing.forEach { b ->
        val all = place(b.outline)
        label("${b.chance} in 7 days", Offset(all.map { it.x }.average().toFloat(), all.map { it.y }.average().toFloat()), 0f, 12)
    }
}
