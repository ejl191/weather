package com.ejl191.weather.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.ejl191.weather.core.Sky
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Art deco line art on a plain Canvas, so the app and the widget draw exactly the same shapes. */
object Glyphs {
    fun stroke(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = width
    }

    private fun fill(p: Paint) = Paint(p).apply { style = Paint.Style.FILL }

    /** Draws [sky] centered at ([cx], [cy]) within radius [r]. */
    fun draw(c: Canvas, sky: Sky, day: Boolean, cx: Float, cy: Float, r: Float, color: Int) {
        val p = stroke(color, r * 0.07f)
        when (sky) {
            Sky.CLEAR -> if (day) sun(c, cx, cy, r, p) else moon(c, cx, cy, r * 0.75f, p)
            Sky.PARTLY_CLOUDY -> {
                if (day) sun(c, cx + r * 0.3f, cy - r * 0.3f, r * 0.65f, p) else moon(c, cx + r * 0.35f, cy - r * 0.35f, r * 0.45f, p)
                cloud(c, cx - r * 0.1f, cy + r * 0.3f, r * 0.75f, p, erase = true)
            }
            Sky.CLOUDY -> cloud(c, cx, cy, r, p)
            Sky.FOG -> for (i in -2..2) {
                val half = r * (0.9f - 0.14f * kotlin.math.abs(i))
                c.drawLine(cx - half, cy + i * r * 0.28f, cx + half, cy + i * r * 0.28f, p)
            }
            Sky.DRIZZLE, Sky.RAIN, Sky.FREEZING, Sky.SNOW, Sky.THUNDER -> {
                cloud(c, cx, cy - r * 0.3f, r * 0.85f, p)
                val y = cy + r * 0.3f
                when (sky) {
                    Sky.SNOW -> for (i in -1..1) diamond(c, cx + i * r * 0.42f, y + r * (if (i == 0) 0.42f else 0.22f), r * 0.13f, fill(p))
                    Sky.THUNDER -> c.drawPath(Path().apply {
                        moveTo(cx + r * 0.12f, y - r * 0.1f); lineTo(cx - r * 0.2f, y + r * 0.32f)
                        lineTo(cx + r * 0.12f, y + r * 0.26f); lineTo(cx - r * 0.12f, y + r * 0.7f)
                    }, p)
                    else -> for (i in -1..1) {
                        val x = cx + i * r * 0.4f
                        val len = r * (if (sky == Sky.DRIZZLE) 0.25f else 0.5f)
                        c.drawLine(x, y, x - len * 0.35f, y + len, p)
                        if (sky == Sky.FREEZING) diamond(c, x - len * 0.5f, y + len * 1.25f, r * 0.08f, fill(p))
                    }
                }
            }
        }
    }

    private fun sun(c: Canvas, cx: Float, cy: Float, r: Float, p: Paint) {
        c.drawCircle(cx, cy, r * 0.36f, p)
        c.drawCircle(cx, cy, r * 0.2f, fill(p))
        for (i in 0 until 16) {
            val a = i * PI / 8
            val end = r * if (i % 2 == 0) 0.98f else 0.72f
            c.drawLine(
                cx + (cos(a) * r * 0.5f).toFloat(), cy + (sin(a) * r * 0.5f).toFloat(),
                cx + (cos(a) * end).toFloat(), cy + (sin(a) * end).toFloat(), p,
            )
        }
    }

    private fun moon(c: Canvas, cx: Float, cy: Float, r: Float, p: Paint) {
        val disc = Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }
        val bite = Path().apply { addCircle(cx + r * 0.5f, cy - r * 0.25f, r * 0.85f, Path.Direction.CW) }
        c.drawPath(Path().apply { op(disc, bite, Path.Op.DIFFERENCE) }, p)
        diamond(c, cx + r * 0.55f, cy - r * 0.3f, r * 0.16f, fill(p))
    }

    private fun cloud(c: Canvas, cx: Float, cy: Float, r: Float, p: Paint, erase: Boolean = false) {
        val base = cy + r * 0.4f
        val shape = Path().apply { addRect(cx - r * 0.6f, cy, cx + r * 0.6f, base, Path.Direction.CW) }
        fun lobe(x: Float, y: Float, radius: Float) =
            shape.op(Path().apply { addCircle(x, y, radius, Path.Direction.CW) }, Path.Op.UNION)
        lobe(cx - r * 0.6f, base - r * 0.3f, r * 0.3f)
        lobe(cx + r * 0.6f, base - r * 0.3f, r * 0.3f)
        lobe(cx - r * 0.05f, cy - r * 0.05f, r * 0.45f)
        if (erase) c.drawPath(shape, fill(p).apply { color = 0xFF0A0F1C.toInt() })
        c.drawPath(shape, p)
        c.drawLine(cx - r * 0.45f, base - r * 0.17f, cx + r * 0.45f, base - r * 0.17f, p)
    }

    fun diamond(c: Canvas, cx: Float, cy: Float, r: Float, p: Paint) = c.drawPath(Path().apply {
        moveTo(cx, cy - r); lineTo(cx + r, cy); lineTo(cx, cy + r); lineTo(cx - r, cy); close()
    }, p)

    /** A fan of rays rising from ([cx], [cy]). */
    fun sunburst(c: Canvas, cx: Float, cy: Float, inner: Float, outer: Float, rays: Int, p: Paint) {
        for (i in 0..rays) {
            val a = PI + PI * i / rays
            c.drawLine(
                cx + (cos(a) * inner).toFloat(), cy + (sin(a) * inner).toFloat(),
                cx + (cos(a) * outer).toFloat(), cy + (sin(a) * outer).toFloat(), p,
            )
        }
    }

    /** Rectangle with ziggurat-stepped corners. */
    fun steppedFrame(b: RectF, step: Float): Path = Path().apply {
        moveTo(b.left + 2 * step, b.top)
        lineTo(b.right - 2 * step, b.top); lineTo(b.right - 2 * step, b.top + step)
        lineTo(b.right - step, b.top + step); lineTo(b.right - step, b.top + 2 * step); lineTo(b.right, b.top + 2 * step)
        lineTo(b.right, b.bottom - 2 * step); lineTo(b.right - step, b.bottom - 2 * step)
        lineTo(b.right - step, b.bottom - step); lineTo(b.right - 2 * step, b.bottom - step); lineTo(b.right - 2 * step, b.bottom)
        lineTo(b.left + 2 * step, b.bottom); lineTo(b.left + 2 * step, b.bottom - step)
        lineTo(b.left + step, b.bottom - step); lineTo(b.left + step, b.bottom - 2 * step); lineTo(b.left, b.bottom - 2 * step)
        lineTo(b.left, b.top + 2 * step); lineTo(b.left + step, b.top + 2 * step)
        lineTo(b.left + step, b.top + step); lineTo(b.left + 2 * step, b.top + step)
        close()
    }
}
