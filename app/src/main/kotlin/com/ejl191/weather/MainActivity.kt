package com.ejl191.weather

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.ejl191.weather.alerts.AlertNotifier
import com.ejl191.weather.alerts.AlertWorker
import com.ejl191.weather.core.Units
import com.ejl191.weather.ui.DecoTheme
import com.ejl191.weather.ui.HomeActions
import com.ejl191.weather.ui.HomeScreen
import com.ejl191.weather.ui.NoticeActions
import com.ejl191.weather.ui.SkyScreen
import com.ejl191.weather.ui.matchBars
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant

class MainActivity : ComponentActivity() {
    private val model: WeatherViewModel by viewModels()

    /** Counts notifications tapped, so each one brings the Today screen forward. */
    private var opened by mutableIntStateOf(0)

    private fun openFrom(intent: Intent) {
        val place = intent.getStringExtra(EXTRA_PLACE) ?: return
        model.open(place)
        opened++
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openFrom(intent)
        val notifier = AlertNotifier(this)
        val app = application as WeatherApp
        setContent {
            val saved by model.saved.collectAsStateWithLifecycle()
            var minute by remember { mutableStateOf(Instant.now()) }
            LifecycleResumeEffect(Unit) {
                val ticking = lifecycleScope.launch {
                    while (true) {
                        minute = Instant.now()
                        delay(60_000)
                    }
                }
                onPauseOrDispose { ticking.cancel() }
            }
            val palette = saved.look.palette(saved.active, minute)
            LaunchedEffect(palette) { window.matchBars(palette) }
            DecoTheme(palette) {
                val ui by model.ui.collectAsStateWithLifecycle()
                val search by model.search.collectAsStateWithLifecycle()
                val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { model.select(null) }
                LaunchedEffect(Unit) {
                    if (savedInstanceState == null && saved.active == null && !model.hasLocationPermission()) {
                        ask.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    }
                }
                var blocked by remember { mutableStateOf(!notifier.allowed()) }
                val askNotices = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                    blocked = !notifier.allowed()
                    if (!blocked) AlertWorker.now(this@MainActivity)
                }
                LifecycleResumeEffect(Unit) {
                    val wasBlocked = blocked
                    blocked = !notifier.allowed()
                    if (wasBlocked && !blocked && model.saved.value.notices) AlertWorker.now(this@MainActivity)
                    val age = System.currentTimeMillis() / 1000 - (model.ui.value.report?.fetchedAt ?: 0)
                    if (age > 600 && !model.ui.value.loading) model.refresh()
                    onPauseOrDispose { }
                }
                HomeScreen(
                    ui, saved, search,
                    HomeActions(
                        refresh = model::refresh, select = model::select, remove = model::remove,
                        find = model::find, setUnits = model::setUnits, setLook = model::setLook,
                        locate = {
                            if (model.hasLocationPermission()) model.select(null)
                            else ask.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        },
                    ),
                    notices = NoticeActions(
                        turn = { on ->
                            model.setNotices(on)
                            if (on && blocked && Build.VERSION.SDK_INT >= 33) askNotices.launch(Manifest.permission.POST_NOTIFICATIONS)
                        },
                        level = model::setNoticeLevel, dismissOffer = model::dismissOffer,
                        openSettings = {
                            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                        },
                    ),
                    noticesBlocked = blocked, opened = opened,
                    sky = { SkyScreen(it, app.repository.radar, app.repository.futureRadar, app.repository.satellites, app.client, app.repository.fires, app.repository.storms, Units(saved.units)) },
                )
            }
        }
    }

    companion object {
        const val EXTRA_PLACE = "place"
    }
}
