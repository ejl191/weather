package com.ejl191.weather

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.widget.ImageView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import com.ejl191.weather.widget.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Runs the real application class, activities and widget receiver. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xhdpi")
class LaunchTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = RuntimeEnvironment.getApplication() as WeatherApp
    private val manager get() = AppWidgetManager.getInstance(app)

    private fun loaded() {
        app.store.update { it.copy(here = Fixtures.newYork) }
        app.store.putReport(Fixtures.report)
    }

    private fun placeWidget() = shadowOf(manager).createWidget(WeatherWidget::class.java, R.layout.widget)
    private fun spoken(id: Int) = shadowOf(manager).getViewFor(id).findViewById<ImageView>(R.id.art).contentDescription.toString()

    @Test fun `app opens with nothing saved`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.onNodeWithText("Choose a place").assertIsDisplayed()
        }
    }

    @Test fun `saved data survives a restart`() {
        loaded()
        val reopened = Store(app)
        assertEquals(Fixtures.newYork, reopened.saved.value.here)
        assertEquals(Fixtures.report, reopened.report(Fixtures.newYork))
    }

    @Test fun `placed widget shows the report`() {
        val id = placeWidget()
        assertEquals("Weather not loaded yet", spoken(id))
        loaded()
        WeatherWidget.redrawAll(app)
        assertTrue(spoken(id), spoken(id).startsWith("New York, 60°, "))
    }

    @Test fun `customizer saves choices`() {
        loaded()
        val id = placeWidget()
        val intent = Intent(app, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        ActivityScenario.launchActivityForResult<WidgetConfigActivity>(intent).use {
            rule.onNodeWithText("Copper").performScrollTo().performClick()
            rule.onNodeWithText("Humidity").performScrollTo().performClick()
            rule.onNodeWithText("Save widget").performClick()
            assertEquals(Activity.RESULT_OK, it.result.resultCode)
        }
        assertEquals(Metal.COPPER, app.store.widget(id).metal)
        assertEquals(Detail.HUMIDITY, app.store.widget(id).details.last())
    }

    @Test fun `averages serve nearby spots and go when their place does`() {
        val store = Store(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        fun at(lat: Double) = com.ejl191.weather.core.Place("X", latitude = lat, longitude = -74.006)
        val n = com.ejl191.weather.core.Normals(2011, 2025, List(366) { 1.0 }, List(366) { 0.0 })
        store.putNormals(at(40.713), n)
        org.junit.Assert.assertEquals(n, store.normals(at(40.75)))
        org.junit.Assert.assertNull(store.normals(at(40.90)))
        store.prune(listOf(at(40.75)))
        org.junit.Assert.assertEquals(n, store.normals(at(40.713)))
        store.prune(listOf(at(41.5)))
        org.junit.Assert.assertNull(store.normals(at(40.713)))
    }
}
