package com.ejl191.weather

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ejl191.weather.ui.DecoTheme
import com.ejl191.weather.ui.HomeActions
import com.ejl191.weather.ui.HomeScreen
import com.ejl191.weather.ui.SkyScreen

class MainActivity : ComponentActivity() {
    private val model: WeatherViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as WeatherApp
        setContent {
            DecoTheme {
                val ui by model.ui.collectAsStateWithLifecycle()
                val saved by model.saved.collectAsStateWithLifecycle()
                val search by model.search.collectAsStateWithLifecycle()
                val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { model.select(null) }
                LaunchedEffect(Unit) {
                    if (savedInstanceState == null && saved.active == null && !model.hasLocationPermission()) {
                        ask.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    }
                }
                LifecycleResumeEffect(Unit) {
                    val age = System.currentTimeMillis() / 1000 - (model.ui.value.report?.fetchedAt ?: 0)
                    if (age > 600 && !model.ui.value.loading) model.refresh()
                    onPauseOrDispose { }
                }
                HomeScreen(
                    ui, saved, search,
                    HomeActions(
                        refresh = model::refresh, select = model::select, remove = model::remove,
                        find = model::find, setUnits = model::setUnits,
                        locate = {
                            if (model.hasLocationPermission()) model.select(null)
                            else ask.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        },
                    ),
                    sky = { SkyScreen(it, app.repository.radar, app.repository.futureRadar, app.repository.satellites, app.client) },
                )
            }
        }
    }
}
