package com.ejl191.weather.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import com.ejl191.weather.R
import com.ejl191.weather.core.Condition
import com.ejl191.weather.core.Precipitation
import com.ejl191.weather.core.Units
import com.ejl191.weather.core.WeatherReport
import com.ejl191.weather.core.upcoming
import com.ejl191.weather.ui.Glyphs
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.min
import kotlin.math.roundToInt

/** Paints the widget. The home screen and the customizer preview both use this. */
class WidgetRenderer(context: Context) {
    private val marquee = font(context, R.font.limelight)
    private val numerals = font(context, R.font.poiret_one)
    private val body = font(context, R.font.josefin_sans_600)

    private fun font(c: Context, id: Int) = ResourcesCompat.getFont(c, id) ?: Typeface.DEFAULT

    /** Sizes are in dp; [scale] is pixels per dp. */
    fun render(report: WeatherReport?, config: WidgetConfig, units: Units, w: Float, h: Float, scale: Float, now: Instant = Instant.now()): Bitmap {
        val bitmap = Bitmap.createBitmap((w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        c.scale(scale, scale)
        val metal = config.metal.color
        val bounds = RectF(1f, 1f, w - 1f, h - 1f)
        val outline = Glyphs.steppedFrame(bounds, 5f)
        c.drawPath(outline, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = MIDNIGHT; alpha = (config.opacity * 255).roundToInt() })

        if (config.sunburst) {
            c.save()
            c.clipPath(outline)
            Glyphs.sunburst(c, w - 52f, min(h, 120f) * 0.98f, 44f, w + h, 28, Glyphs.stroke(metal, 0.7f).apply { alpha = 46 })
            c.restore()
        }
        if (config.frame) {
            c.drawPath(outline, Glyphs.stroke(metal, 1.2f))
            c.drawPath(Glyphs.steppedFrame(RectF(5f, 5f, w - 5f, h - 5f), 5f), Glyphs.stroke(metal, 0.6f).apply { alpha = 130 })
        }

        val left = 16f
        val right = w - 16f
        if (report == null) {
            text(c, "Open the app to load weather", w / 2, h / 2 + 5f, paint(body, 14f, IVORY, Paint.Align.CENTER), w - 32f)
            return bitmap
        }

        val zone = runCatching { ZoneId.of(report.forecast.timeZone) }.getOrDefault(ZoneId.systemDefault())
        val current = report.forecast.current
        val condition = Condition.of(current.code)
        val alert = report.alerts.firstOrNull { config.alerts && (it.expires ?: Long.MAX_VALUE) > now.epochSecond }

        if (h < 90f) { // One row
            val mid = h / 2
            val room = right - left - 84f - 44f
            number(c, units.temperature(current.temperature), left, mid + 13f, paint(numerals, 38f, IVORY), if (room < 50f) right - left - 40f else 78f)
            Glyphs.draw(c, condition.sky, current.isDay, right - 18f, mid, 17f, metal)
            if (room < 50f) return bitmap // Too narrow for words.
            text(c, report.place.name, left + 84f, mid - 3f, paint(marquee, 14f, metal), room)
            text(c, alert?.event ?: condition.label, left + 84f, mid + 14f, paint(body, 12f, if (alert != null) WARNING else IVORY), room)
            return bitmap
        }

        val compact = w < 200f
        val glyph = if (compact) 18f else 30f
        text(c, report.place.name, left, 29f, paint(marquee, 15f, metal), right - left - 2 * glyph - 8f)
        number(c, units.temperature(current.temperature), left, 77f, paint(numerals, 52f, IVORY), right - left - 2 * glyph - 4f)
        Glyphs.draw(c, condition.sky, current.isDay, right - glyph, if (compact) 36f else 48f, glyph, metal)
        text(c, alert?.event ?: condition.label, left, 96f, paint(body, 13f, if (alert != null) WARNING else IVORY), right - left)

        // Everything below appears only when there is height for it.
        val bottom = h - 14f
        val stamp = "Updated ${CLOCK.format(Instant.ofEpochSecond(report.fetchedAt).atZone(ZoneId.systemDefault()))}"
        val showStamp = h >= 130f
        val floor = if (showStamp) bottom - 13f else bottom
        if (showStamp) text(c, stamp, w / 2, bottom, paint(body, 10f, MUTED, Paint.Align.CENTER), right - left)

        val showOutlook = config.outlook != Outlook.NONE && floor - 104f >= 58f
        val columns = if (compact) 1 else 2
        // The rain chart grows into whatever the details leave free.
        val detailHeight = (config.details.size + columns - 1) / columns * 17f
        val region = if (config.outlook == Outlook.RAIN) (floor - 110f - detailHeight).coerceIn(52f, 120f) else 52f
        val detailFloor = if (showOutlook) floor - region - 10f else floor
        val rows = ((detailFloor - 100f) / 17f).toInt().coerceAtLeast(0)
        val lines = config.details.mapNotNull { detail(it, report, units, zone) }.take(rows * columns)
        val columnWidth = (right - left) / columns
        lines.forEachIndexed { i, line ->
            text(c, line, left + (i % columns) * columnWidth, 115f + (i / columns) * 17f, paint(body, 12f, MUTED), columnWidth - 6f)
        }
        if (showOutlook && config.outlook == Outlook.RAIN) rain(c, report, config, units, zone, now, left, right, floor, region)
        else if (showOutlook) outlook(c, report, config, units, zone, now, left, right, floor)
        return bitmap
    }

    private fun rain(c: Canvas, r: WeatherReport, config: WidgetConfig, units: Units, zone: ZoneId, now: Instant, left: Float, right: Float, floor: Float, region: Float) {
        val metal = config.metal.color
        val top = floor - region
        c.drawLine(left, top - 6f, right, top - 6f, Glyphs.stroke(metal, 0.6f).apply { alpha = 130 })
        val hours = r.forecast.upcoming(now, ((right - left) / 9f).toInt().coerceIn(12, 24))
        val p = Precipitation.over(hours)
        val title = when {
            !p.hasData -> "Hourly rain not loaded yet"
            p.peak == null -> "Dry for the next ${hours.size} hours"
            else -> "${units.amount(p.total)} over the next ${hours.size} hours" + if (p.snowCm >= 0.1) ", ${units.snow(p.snowCm)} snow" else ""
        }
        number(c, title, left, top + 8f, paint(body, 11f, IVORY), right - left)
        if (p.peak == null) return
        val base = floor - 16f
        val height = base - top - 14f
        val most = maxOf(p.peak!!.precipitation!!, 2.54) // Keeps a drizzle looking like one.
        val slot = (right - left) / hours.size
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = metal }
        c.drawLine(left, base, right, base, Glyphs.stroke(metal, 0.6f).apply { alpha = 130 })
        var labelEnd = -1f
        hours.forEachIndexed { i, h ->
            val x = left + slot * i
            val amount = h.precipitation ?: 0.0
            if (amount > 0) {
                val y = base - (amount / most * height).toFloat().coerceAtLeast(1.5f)
                val round = minOf(2f, (base - y) / 2)
                c.drawPath(
                    android.graphics.Path().apply {
                        addRoundRect(RectF(x + 1f, y, x + slot - 1f, base), floatArrayOf(round, round, round, round, 0f, 0f, 0f, 0f), android.graphics.Path.Direction.CW)
                    },
                    fill,
                )
            }
            val local = Instant.ofEpochSecond(h.time).atZone(zone)
            val ink = paint(body, 10f, MUTED)
            val label = HOUR.format(local)
            if (local.hour % 6 == 0 && x > labelEnd && x + ink.measureText(label) <= right) {
                c.drawText(label, x, floor - 4f, ink)
                labelEnd = x + ink.measureText(label) + 6f
            }
        }
    }

    private fun outlook(c: Canvas, r: WeatherReport, config: WidgetConfig, units: Units, zone: ZoneId, now: Instant, left: Float, right: Float, floor: Float) {
        class Cell(val label: String, val code: Int, val day: Boolean, val value: String)
        val count = ((right - left) / 46f).toInt().coerceIn(2, 8)
        val cells = if (config.outlook == Outlook.HOURS) {
            r.forecast.hours.filter { it.time > now.epochSecond }.take(count).map {
                Cell(HOUR.format(Instant.ofEpochSecond(it.time).atZone(zone)), it.code, it.isDay, units.temperature(it.temperature))
            }
        } else {
            val today = now.atZone(zone).toLocalDate()
            r.forecast.days.filter { Instant.ofEpochSecond(it.time).atZone(zone).toLocalDate() > today }.take(count).map {
                Cell(WEEKDAY.format(Instant.ofEpochSecond(it.time).atZone(zone)), it.code, true, "${units.temperature(it.high)} ${units.temperature(it.low)}")
            }
        }
        if (cells.isEmpty()) return
        val top = floor - 52f
        c.drawLine(left, top - 6f, right, top - 6f, Glyphs.stroke(config.metal.color, 0.6f).apply { alpha = 130 })
        val width = (right - left) / cells.size
        cells.forEachIndexed { i, cell ->
            val x = left + width * (i + 0.5f)
            text(c, cell.label, x, top + 8f, paint(body, 11f, MUTED, Paint.Align.CENTER), width)
            Glyphs.draw(c, Condition.of(cell.code).sky, cell.day, x, top + 23f, 10f, config.metal.color)
            number(c, cell.value, x, top + 47f, paint(body, 12f, IVORY, Paint.Align.CENTER), width - 4f)
        }
    }

    private fun detail(d: Detail, r: WeatherReport, u: Units, zone: ZoneId): String? {
        val now = r.forecast.current
        val today = r.forecast.days.firstOrNull()
        fun clock(t: Long) = CLOCK.format(Instant.ofEpochSecond(t).atZone(zone))
        return when (d) {
            Detail.FEELS_LIKE -> now.feelsLike?.let { "Feels like ${u.temperature(it)}" }
            Detail.HIGH_LOW -> today?.let { "High ${u.temperature(it.high)}  Low ${u.temperature(it.low)}" }
            Detail.RAIN -> today?.precipitationChance?.let { "Rain ${it.roundToInt()}%" }
            Detail.WIND -> now.windSpeed?.let { s -> "Wind ${now.windDirection?.let { Units.compass(it) + " " }.orEmpty()}${u.speed(s)}" }
            Detail.HUMIDITY -> now.humidity?.let { "Humidity ${it.roundToInt()}%" }
            Detail.UV -> today?.uvMax?.let { "UV up to ${it.roundToInt()}" }
            Detail.AIR -> r.air?.usAqi?.let { "Air quality ${it.roundToInt()}" }
            Detail.SUN -> if (today?.sunrise != null && today.sunset != null) "${clock(today.sunrise!!)} to ${clock(today.sunset!!)}" else null
        }
    }

    private fun paint(face: Typeface, size: Float, ink: Int, alignment: Paint.Align = Paint.Align.LEFT) =
        TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = face; textSize = size; color = ink; textAlign = alignment
        }

    /** Shrinks to fit. A cut-off temperature would read as a different temperature. */
    private fun number(c: Canvas, s: String, x: Float, y: Float, p: TextPaint, max: Float) {
        val width = p.measureText(s)
        if (width > max && max > 0) p.textSize *= max / width
        c.drawText(s, x, y, p)
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, p: TextPaint, max: Float) {
        val fitted = TextUtils.ellipsize(s, p, max.coerceAtLeast(0f), TextUtils.TruncateAt.END)
        c.drawText(fitted, 0, fitted.length, x, y, p)
    }

    companion object {
        private const val MIDNIGHT = 0xFF0A0F1C.toInt()
        private const val IVORY = 0xFFF3EAD3.toInt()
        private const val MUTED = 0xFFB3AD9C.toInt()
        private const val WARNING = 0xFFFF8F70.toInt()
        private val CLOCK = DateTimeFormatter.ofPattern("h:mm a")
        private val HOUR = DateTimeFormatter.ofPattern("h a")
        private val WEEKDAY = DateTimeFormatter.ofPattern("EEE")

        /** Spoken by screen readers in place of the picture. */
        fun describe(r: WeatherReport?, u: Units): String = if (r == null) "Weather not loaded yet" else buildString {
            append("${r.place.name}, ${u.temperature(r.forecast.current.temperature)}, ${Condition.of(r.forecast.current.code).label}")
            r.alerts.firstOrNull()?.let { append(". Alert: ${it.event}") }
        }
    }
}
