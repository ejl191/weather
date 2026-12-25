package com.ejl191.weather

import android.app.NotificationManager
import androidx.test.core.app.ActivityScenario
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import com.ejl191.weather.alerts.AlertNotifier
import com.ejl191.weather.alerts.AlertWorker
import com.ejl191.weather.core.*
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Runs the real background check against a local server and looks at the notifications it leaves. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NoticesTest {
    private val app get() = RuntimeEnvironment.getApplication() as WeatherApp
    private val manager get() = app.getSystemService(NotificationManager::class.java)
    private val server = MockWebServer()
    private val alerts = mutableMapOf<String, String?>()
    private val miami = Place("Miami", "Florida", 25.77, -80.19)

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                alerts[request.requestUrl!!.queryParameter("point")]?.let { MockResponse().setBody("""{"features":[$it]}""") }
                    ?: MockResponse().setResponseCode(500)
        }
        server.start()
        app.endpoints = Endpoints(nws = server.url("/"))
        app.store.update { Saved(here = Fixtures.newYork, places = listOf(miami), notices = true) }
        set("", "")
    }

    @After fun stop() = server.shutdown()

    private fun set(newYork: String?, miami: String?) {
        alerts["40.7128,-74.006"] = newYork
        alerts["25.77,-80.19"] = miami
    }

    private fun flood(id: String, severity: String = "Severe") = """{"properties":{"id":"$id","status":"Actual","event":"Flood Watch","severity":"$severity",
        "headline":"Flood Watch until 7 AM","parameters":{"VTEC":["/O.NEW.KOKX.FA.A.0012.000000T0000Z-261225T1200Z/"]}}}"""

    private fun check(): ListenableWorker.Result = runBlocking { TestListenableWorkerBuilder<AlertWorker>(app).build().doWork() }
    private fun titles() = manager.activeNotifications.map { it.notification.extras.getString("android.title") }

    @Test fun `an alert appears once, survives a failed check and clears when over`() {
        set(flood("1"), "")
        assertEquals(ListenableWorker.Result.success(), check())
        assertEquals(listOf("Flood Watch: New York"), titles())
        assertEquals(AlertNotifier.SERIOUS, manager.activeNotifications[0].notification.channelId)
        assertNotNull(app.store.saved.value.noticesCheckedAt)

        set(null, "")
        assertEquals(ListenableWorker.Result.retry(), check())
        assertEquals(1, titles().size)

        set("", "")
        check()
        assertEquals(emptyList<String>(), titles())
    }

    @Test fun `a dismissed alert stays gone through updates but returns if it worsens`() {
        set(flood("1"), "")
        check()
        manager.cancelAll()
        set(flood("2"), "")
        check()
        assertEquals(emptyList<String>(), titles())
        set(flood("3", "Extreme"), "")
        check()
        assertEquals(listOf("Flood Watch: New York"), titles())
    }

    @Test fun `one alert for two places is one notification`() {
        set(flood("1"), flood("1"))
        check()
        assertEquals(listOf("Flood Watch: New York, Miami"), titles())
    }

    @Test fun `blocked notifications are not lost`() {
        shadowOf(manager).setNotificationsEnabled(false)
        set(flood("1"), "")
        check()
        assertTrue(app.store.noticed().isEmpty())
        shadowOf(manager).setNotificationsEnabled(true)
        check()
        assertEquals(1, titles().size)
    }

    @Test fun `nothing happens while turned off, and the schedule follows the setting`() {
        app.store.update { it.copy(notices = false) }
        set(flood("1"), "")
        check()
        assertEquals(0, server.requestCount)
        fun scheduled() = WorkManager.getInstance(app).getWorkInfosForUniqueWork("alerts").get().count { !it.state.isFinished }
        AlertWorker.sync(app, true)
        assertEquals(1, scheduled())
        AlertWorker.sync(app, false)
        assertEquals(0, scheduled())
    }

    @Test fun `tapping opens the place it is about`() {
        set("", flood("1"))
        check()
        val intent = shadowOf(manager.activeNotifications[0].notification.contentIntent).savedIntent
        ActivityScenario.launch<MainActivity>(intent).use {
            assertEquals(miami, app.store.saved.value.selected)
        }
    }
}
