package com.ejl191.weather

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.ejl191.weather.core.*
import com.ejl191.weather.ui.*
import com.ejl191.weather.widget.*
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xhdpi", application = android.app.Application::class)
class ScreensTest {
    @get:Rule val rule = createComposeRule()
    private val saved = Saved(here = Fixtures.newYork, places = listOf(Place("Miami", "Florida, United States", 25.77, -80.19)))
    private var picked: Place? = null
    private val actions = HomeActions({}, { picked = it }, {}, {}, {}, {})

    private fun show(ui: UiState = UiState(Fixtures.report), s: Saved = saved, search: SearchState = SearchState()) =
        rule.setContent { DecoTheme { HomeScreen(ui, s, search, actions) {} } }

    private fun shot(name: String) = rule.onRoot().captureRoboImage("build/shots/$name.png")

    @Test fun today() {
        show()
        rule.onNodeWithText("New York").assertIsDisplayed()
        shot("today")
        rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(hasText("Conditions"))
        shot("today-lower")
    }

    @Test fun almanac() {
        show()
        rule.onNodeWithText("Almanac").performClick()
        rule.onNodeWithText("42, Good").assertIsDisplayed()
        shot("almanac")
    }

    @Test fun places() {
        show()
        rule.onNodeWithText("Places").performClick()
        shot("places")
        rule.onNodeWithText("Miami").performClick()
        assertEquals("Miami", picked?.name)
    }

    @Test fun `failed alert check is stated`() {
        show(UiState(Fixtures.report.copy(alerts = emptyList(), failures = mapOf(Source.ALERTS to "HTTP 503"))))
        rule.onNodeWithText("Weather alerts could not be checked", substring = true).assertIsDisplayed()
    }

    @Test fun `first run asks for a place`() {
        show(UiState(needsPlace = true), Saved())
        rule.onNodeWithText("Search places").assertIsDisplayed()
        shot("first-run")
    }

    /** Real network. Run with LIVE_SHOTS=1 to look at the map itself. */
    @Test fun `live sky`() {
        org.junit.Assume.assumeTrue(System.getenv("LIVE_SHOTS") != null)
        val client = okhttp3.OkHttpClient()
        val repo = WeatherRepository(Http(client))
        rule.setContent { DecoTheme { HomeScreen(UiState(Fixtures.report), saved, SearchState(), actions) { SkyScreen(it, repo.radar, repo.satellites, client) } } }
        rule.onNodeWithText("Sky").performClick()
        // Tiles are requested while drawing, and nothing draws here until a capture is taken.
        repeat(8) {
            Thread.sleep(1500)
            rule.waitForIdle()
            shot("sky")
        }
        rule.onNodeWithText("Satellite ", substring = true).assertIsDisplayed()
        shot("sky")
    }

    @Test fun customizer() {
        rule.setContent {
            DecoTheme { WidgetCustomizer(WidgetConfig(), saved.places, Units(UnitSystem.US), Fixtures.report, {}, {}) }
        }
        rule.onNodeWithText("Save widget").assertIsDisplayed()
        shot("customizer")
    }
}
