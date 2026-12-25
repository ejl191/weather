package com.ejl191.weather

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.ejl191.weather.core.*
import com.ejl191.weather.ui.*
import com.ejl191.weather.widget.*
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    private val now = java.time.Instant.ofEpochSecond(1798166700)
    private val actions = HomeActions({}, { picked = it }, {}, {}, {}, {})

    private fun show(ui: UiState = UiState(Fixtures.report), s: Saved = saved, search: SearchState = SearchState()) =
        rule.setContent { DecoTheme { HomeScreen(ui, s, search, actions, { now }) {} } }

    private fun shot(name: String) = rule.onRoot().captureRoboImage("build/shots/$name.png")

    @Test fun today() {
        show()
        rule.onNodeWithText("New York").assertIsDisplayed()
        shot("today")
        rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(hasText("The Days Ahead"))
        shot("today-lower")
    }

    @Test fun `a day opens hour by hour`() {
        show()
        val list = rule.onAllNodes(hasScrollToIndexAction()).onFirst()
        list.performScrollToNode(hasText("The Days Ahead"))
        rule.onNodeWithText("Fri").performClick()
        rule.onNodeWithText("Friday").assertIsDisplayed()
        rule.onNodeWithText("0.47 in expected", substring = true).assertIsDisplayed()
        rule.onNodeWithText("0.47 in").assertIsDisplayed()
        shot("day")
        rule.onNodeWithContentDescription("Hourly precipitation chart", substring = true).performTouchInput { click(centerLeft + androidx.compose.ui.geometry.Offset(4f, 0f)) }
        rule.onNodeWithText("12 AM to 1 AM:", substring = true).assertIsDisplayed()
        rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(hasText("Hour by Hour"))
        shot("day-hours")
        rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(0)
        rule.onNodeWithText("Later").performClick()
        rule.onNodeWithText("Saturday").assertIsDisplayed()
        rule.onNodeWithText("Back").performClick()
        rule.onNodeWithText("The Days Ahead").assertIsDisplayed()
    }

    @Test fun `a day says how well models agree`() {
        show()
        rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(hasText("The Days Ahead"))
        rule.onNodeWithText("Mon").performClick()
        val day = rule.onAllNodes(hasScrollToIndexAction()).onFirst()
        day.performScrollToNode(hasText("How Sure Is This?"))
        rule.onNodeWithText("Models disagree").assertExists()
        rule.onNodeWithText("All 7 models expect rain, but the amounts are far apart.", substring = true).assertExists()
        day.performTouchInput { swipeUp(startY = bottom - 20f, endY = bottom - 900f, durationMillis = 1500) }
        shot("confidence")
        rule.onNodeWithText("See each model").performScrollTo().performClick()
        rule.onNodeWithContentDescription("ECMWF, Europe, high 53°", substring = true).assertExists()
        day.performTouchInput { swipeUp(startY = bottom - 20f, endY = bottom - 500f, durationMillis = 1500) }
        shot("confidence-models")
    }

    @Test fun `snow days and distant days are explained`() {
        val r = Fixtures.report
        val day = r.forecast.days[9]
        val snowy = List(5) { ModelDay(day.time, "Model $it", it - 2.0, it - 8.0, it * 3.0, it * 2.1) }
        val c = r.copy(models = snowy).confidence(day)!!
        assertEquals("4 of 5 models expect rain or snow.", c.explain(Units(UnitSystem.US)).substringBefore(" Temp"))
        rule.setContent { DecoTheme { androidx.compose.foundation.layout.Column { ConfidencePanel(c, day.copy(high = 1.0, low = -5.0, precipitation = 5.0, snowfallCm = 3.0), Units(UnitSystem.US)) } } }
        shot("confidence-snow")
        val two = r.copy(models = snowy.takeLast(2)).confidence(day)!!
        assertTrue(two.explain(Units(UnitSystem.METRIC)).let { it.startsWith("Both models expect rain or snow") && it.endsWith("rough guide.") })
    }

    @Test fun `snow is named and dry spells say so`() {
        val wet = Fixtures.report.forecast.hours.take(6).map { it.copy(precipitation = 2.0, snowfallCm = 1.4) }
        val zone = java.time.ZoneId.of("America/New_York")
        val us = Units(UnitSystem.US)
        assertEquals("0.47 in expected, including 3.3 in of snow. Heaviest", rainSummary(wet, us, zone).substringBefore(" 12"))
        assertEquals("No precipitation expected.", rainSummary(wet.map { it.copy(precipitation = 0.0, snowfallCm = 0.0) }, us, zone))
        assertEquals("No hourly amounts for this period.", rainSummary(wet.map { it.copy(precipitation = null) }, us, zone))
    }

    @Test fun `rain line and notice offer`() {
        val start = now.epochSecond / 900 * 900
        val quarters = List(40) { Quarter(start + it * 900L, if (it in 4..11) 0.6 else 0.0) }
        val r = Fixtures.report.run { copy(alerts = emptyList(), forecast = forecast.copy(quarters = quarters, current = forecast.current.copy(code = 3))) }
        var on: Boolean? = null
        rule.setContent { DecoTheme { HomeScreen(UiState(r), saved, SearchState(), actions, { now }, NoticeActions(turn = { on = it })) {} } }
        rule.onNodeWithText("Rain starting around 10:45\u00A0PM, ending by 12:45\u00A0AM").assertIsDisplayed()
        val spell = r.forecast.nextSpell(now)!!
        assertEquals("More rain from around 10:45\u00A0PM, ending by 12:45\u00A0AM", spell.sentence(r.forecast.zone(), alreadyWet = true))
        assertEquals("Snow likely past 2:00\u00A0AM", spell.copy(falling = Falling.SNOW, start = null, end = null, dataUntil = java.time.Instant.parse("2026-12-25T07:00:00Z").epochSecond).sentence(java.time.ZoneId.of("America/New_York")))
        shot("rain-line")
        rule.onNodeWithText("Turn on").performClick()
        assertEquals(true, on)
    }

    @Test fun `notice settings say when Android blocks them`() {
        val s = saved.copy(notices = true, noticesCheckedAt = now.epochSecond)
        rule.setContent { DecoTheme { HomeScreen(UiState(Fixtures.report), s, SearchState(), actions, { now }, noticesBlocked = true) {} } }
        rule.onNodeWithText("Places").performClick()
        rule.onNodeWithText("Android is blocking", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Watching New York, Miami.", substring = true).assertIsDisplayed()
        shot("notices")
    }

    @Test fun almanac() {
        show()
        rule.onNodeWithText("Almanac").performClick()
        rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(hasText("42, Good"))
        shot("almanac")
    }

    @Test fun `days are compared with average`() {
        val n = Normals(2011, 2025, List(366) { 5.0 }, List(366) { -2.0 })
        rule.setContent { DecoTheme { HomeScreen(UiState(Fixtures.report, normals = n), saved, SearchState(), actions, { now }) {} } }
        rule.onNodeWithText("26° warmer than average for December 24").assertIsDisplayed()
        rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(hasText("The Days Ahead"))
        rule.onNodeWithText("Fri").performClick()
        rule.onNodeWithText("41°").assertExists()
        shot("normals")
        assertEquals("About average for March 1", n.compare(Day(0, 6.0, -1.0), java.time.LocalDate.of(2027, 3, 1), Units(UnitSystem.US)))
        assertEquals("4° colder than average for March 1", n.compare(Day(0, 1.0, -6.0), java.time.LocalDate.of(2027, 3, 1), Units(UnitSystem.METRIC)))
    }

    @Test fun `live map with Hurricane Milton`() {
        org.junit.Assume.assumeTrue(System.getenv("LIVE_SHOTS") != null)
        val milton = kotlinx.serialization.json.Json.parseToJsonElement(java.io.File("../core/src/test/resources/milton.json").readText()) as kotlinx.serialization.json.JsonObject
        val server = okhttp3.mockwebserver.MockWebServer()
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest) = okhttp3.mockwebserver.MockResponse()
                .setBody(milton[Regex("MapServer/(\\d+)/").find(request.path!!)!!.groupValues[1]].toString())
        }
        server.start()
        val client = okhttp3.OkHttpClient()
        val repo = WeatherRepository(Http(client))
        val storms = Storms(Http(client), Endpoints(storms = server.url("/")))
        rule.setContent { DecoTheme(Palette.IVORY) { HomeScreen(UiState(Fixtures.report), saved, SearchState(), actions, { now }) { SkyScreen(it, repo.radar, repo.futureRadar, repo.satellites, client, repo.fires, storms, Units(UnitSystem.US)) } } }
        rule.onNodeWithText("Sky").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Hurricane Milton").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Hurricane Milton").performClick()
        repeat(6) {
            Thread.sleep(1500)
            rule.waitForIdle()
            shot("sky-storm")
        }
        rule.onNodeWithText("category 2, winds 104 mph", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Back to New York").performClick()
        rule.onNodeWithText("Back to New York").assertDoesNotExist()
        server.shutdown()
    }

    @Test fun `sun and moon panel, in each palette`() {
        var palette by androidx.compose.runtime.mutableStateOf(Palette.MIDNIGHT)
        rule.setContent { DecoTheme(palette) { HomeScreen(UiState(Fixtures.report), saved, SearchState(), actions, { now }) {} } }
        for (p in Palette.entries) {
            palette = p
            rule.onNodeWithText("Today").performClick()
            shot("today-${p.name.lowercase()}")
            rule.onNodeWithText("Almanac").performClick()
            shot("almanac-${p.name.lowercase()}")
        }
        rule.onNodeWithText("Waning gibbous").assertIsDisplayed()
        rule.onNodeWithText("7:17 AM").assertIsDisplayed()
        rule.onNodeWithText("January 22").assertIsDisplayed()
    }

    @Test fun `moon phases and southern skies`() {
        val new = Astronomy.nextMoon(0.0, now.epochSecond)
        var day by androidx.compose.runtime.mutableIntStateOf(3)
        rule.setContent {
            DecoTheme(if (day > 9) Palette.IVORY else Palette.COPPER) {
                androidx.compose.foundation.layout.Row {
                    listOf(40.0, -34.0).forEach { lat ->
                        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) {
                            SunMoonPanel(Place("X", latitude = lat, longitude = 0.0), java.time.ZoneId.of("UTC"), java.time.Instant.ofEpochSecond(new + day * 86_400L))
                        }
                    }
                }
            }
        }
        for (d in listOf(3, 11, 25)) {
            day = d
            rule.waitForIdle()
            shot("moon-$d")
        }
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
        rule.setContent { DecoTheme { HomeScreen(UiState(Fixtures.report), saved, SearchState(), actions, { now }) { SkyScreen(it, repo.radar, repo.futureRadar, repo.satellites, client, repo.fires, repo.storms, Units(UnitSystem.US)) } } }
        rule.onNodeWithText("Sky").performClick()
        // Tiles are requested while drawing, and nothing draws here until a capture is taken.
        repeat(8) {
            Thread.sleep(1500)
            rule.waitForIdle()
            shot("sky")
        }
        rule.onNodeWithText("Satellite ", substring = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("Time").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(16f) }
        rule.onNodeWithText("Forecast radar for", substring = true).assertIsDisplayed()
        repeat(6) {
            Thread.sleep(1500)
            rule.waitForIdle()
            shot("sky-future")
        }
        rule.onNodeWithText("Fires").performClick()
        repeat(5) {
            Thread.sleep(1500)
            rule.waitForIdle()
            shot("sky-fires")
        }
        rule.onNodeWithText("Some fire data unavailable", substring = true).assertDoesNotExist()
    }

    @Test fun customizer() {
        rule.setContent {
            DecoTheme { WidgetCustomizer(WidgetConfig(), saved.places, Units(UnitSystem.US), Fixtures.report, {}, {}) }
        }
        rule.onNodeWithText("Save widget").assertIsDisplayed()
        shot("customizer")
    }
}
