package com.ejl191.weather

import android.graphics.Bitmap
import com.ejl191.weather.core.*
import com.ejl191.weather.widget.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class WidgetTest {
    private val now = Instant.ofEpochSecond(1798166700)
    private val us = Units(UnitSystem.US)
    private val renderer by lazy { WidgetRenderer(RuntimeEnvironment.getApplication()) }

    private fun draw(name: String, config: WidgetConfig, w: Float, h: Float, report: WeatherReport? = Fixtures.report): Bitmap =
        renderer.render(report, config, us, w, h, 2f, now).also { b ->
            File("build/shots").mkdirs()
            File("build/shots/widget-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }

    @Test fun `renders at every size`() {
        assertEquals(640, draw("4x2", WidgetConfig(), 320f, 210f).width)
        draw("4x1", WidgetConfig(), 320f, 70f)
        draw("2x2", WidgetConfig(metal = Metal.COPPER), 155f, 170f)
        draw("4x3-days", WidgetConfig(metal = Metal.JADE, outlook = Outlook.DAYS, details = Detail.entries), 340f, 300f)
        draw("empty", WidgetConfig(), 320f, 110f, null)
        draw("2x1", WidgetConfig(), 110f, 60f)
        val cold = Fixtures.report.run { copy(forecast = forecast.copy(current = forecast.current.copy(temperature = -40.0))) }
        draw("2x2-cold", WidgetConfig(metal = Metal.SILVER), 155f, 170f, cold)
        draw("2x1-cold", WidgetConfig(metal = Metal.SILVER), 110f, 60f, cold)
    }

    @Test fun `hourly rain fits every size`() {
        val rain = WidgetConfig(outlook = Outlook.RAIN)
        draw("rain-4x2", rain, 320f, 210f)
        draw("rain-4x3", rain.copy(metal = Metal.SILVER, details = Detail.entries), 340f, 300f)
        draw("rain-2x3", rain.copy(metal = Metal.JADE), 155f, 260f)
        val f = Fixtures.report.forecast
        draw("rain-dry", rain, 320f, 210f, Fixtures.report.copy(forecast = f.copy(hours = f.hours.map { it.copy(precipitation = 0.0) })))
        draw("rain-old", rain, 320f, 210f, Fixtures.report.copy(forecast = f.copy(hours = f.hours.map { it.copy(precipitation = null) })))
    }

    @Test fun `opacity reaches the background`() {
        fun alpha(o: Float) = draw("opacity", WidgetConfig(opacity = o, frame = false, sunburst = false), 320f, 210f).getPixel(320, 24) ushr 24
        assertEquals(255, alpha(1f))
        assertEquals(0, alpha(0f))
    }

    @Test fun `description speaks the alert`() {
        val r = Fixtures.report.copy(alerts = listOf(Alert("1", "Flood Watch")))
        assertTrue(WidgetRenderer.describe(r, us).endsWith("Alert: Flood Watch"))
    }
}
