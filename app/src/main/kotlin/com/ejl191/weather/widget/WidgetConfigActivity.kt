package com.ejl191.weather.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.ejl191.weather.WeatherApp
import com.ejl191.weather.core.Place
import com.ejl191.weather.core.Units
import com.ejl191.weather.core.WeatherReport
import com.ejl191.weather.ui.matchBars
import java.time.Instant
import com.ejl191.weather.ui.DecoTheme
import com.ejl191.weather.ui.Panel

class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        setResult(Activity.RESULT_CANCELED, result) // Backing out cancels the placement.
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()
        enableEdgeToEdge()
        val store = (application as WeatherApp).store
        setContent {
            val saved by store.saved.collectAsState()
            // The same colors as the app, which shares them with this screen.
            val palette = remember(saved.look, saved.active) { saved.look.palette(saved.active, Instant.now()) }
            LaunchedEffect(palette) { window.matchBars(palette) }
            DecoTheme(palette) {
                var config by remember { mutableStateOf(store.widget(id)) }
                WidgetCustomizer(
                    config, saved.places, Units(saved.units), (config.place ?: saved.here)?.let(store::report),
                    onChange = { config = it },
                    onDone = {
                        store.putWidget(id, config)
                        WeatherWidget.redraw(this, AppWidgetManager.getInstance(this), id)
                        RefreshWorker.now(this)
                        setResult(Activity.RESULT_OK, result)
                        finish()
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WidgetCustomizer(
    config: WidgetConfig, places: List<Place>, units: Units, report: WeatherReport?,
    onChange: (WidgetConfig) -> Unit, onDone: () -> Unit,
) {
    val context = LocalContext.current
    val renderer = remember { WidgetRenderer(context) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
            val density = LocalDensity.current.density
            val width = maxWidth.value
            val art = remember(config, report, width) { renderer.render(report, config, units, width, 210f, density).asImageBitmap() }
            Image(art, "Widget preview", Modifier.fillMaxWidth().height(210.dp))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Panel("Location") {
                Chips(listOf<Place?>(null) + places, config.place, { it?.name ?: "Where I am" }) { onChange(config.copy(place = it)) }
                if (config.place == null) {
                    Text(
                        "Uses the last location found while the app was open.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Panel("Details") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Detail.entries.forEach { d ->
                        val on = d in config.details
                        FilterChip(on, { onChange(config.copy(details = if (on) config.details - d else config.details + d)) }, { Text(d.label) })
                    }
                }
                Text(
                    "Shown in the order you pick them. Larger widgets fit more.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Panel("Outlook") { Chips(Outlook.entries, config.outlook, { it.label }) { onChange(config.copy(outlook = it)) } }
            Panel("Style") {
                Chips(Metal.entries, config.metal, { it.label }) { onChange(config.copy(metal = it)) }
                Toggle("Sunburst", config.sunburst) { onChange(config.copy(sunburst = it)) }
                Toggle("Frame", config.frame) { onChange(config.copy(frame = it)) }
                Toggle("Weather alerts", config.alerts) { onChange(config.copy(alerts = it)) }
                Text("Background ${(config.opacity * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                Slider(config.opacity, { onChange(config.copy(opacity = it)) })
            }
        }
        Button(onDone, Modifier.fillMaxWidth().padding(vertical = 12.dp).height(52.dp), shape = MaterialTheme.shapes.extraSmall) { Text("Save widget") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Chips(options: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { FilterChip(it == selected, { onPick(it) }, { Text(label(it)) }) }
    }

@Composable
private fun Toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    Switch(on, null)
}
