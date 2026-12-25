package com.ejl191.weather.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ejl191.weather.Saved
import com.ejl191.weather.SearchState
import com.ejl191.weather.UiState
import com.ejl191.weather.core.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

class HomeActions(
    val refresh: () -> Unit,
    val select: (Place?) -> Unit,
    val remove: (Place) -> Unit,
    val find: (String) -> Unit,
    val setUnits: (UnitSystem) -> Unit,
    val locate: () -> Unit,
    val setLook: (Look) -> Unit = {},
)

private enum class Tab(val label: String) { TODAY("Today"), SKY("Sky"), ALMANAC("Almanac"), PLACES("Places") }

internal fun Long.format(pattern: String, zone: ZoneId): String =
    DateTimeFormatter.ofPattern(pattern).format(Instant.ofEpochSecond(this).atZone(zone))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(ui: UiState, saved: Saved, search: SearchState, actions: HomeActions, clock: () -> Instant = Instant::now,
    notices: NoticeActions = NoticeActions(), noticesBlocked: Boolean = false, opened: Int = 0, sky: @Composable (Place) -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    BackHandler(tab != Tab.TODAY) { tab = Tab.TODAY }
    var openDay by rememberSaveable(ui.report?.place?.latitude, ui.report?.place?.longitude) { mutableStateOf<Int?>(null) }
    BackHandler(tab == Tab.TODAY && openDay != null) { openDay = null }
    val todayScroll = rememberLazyListState()
    LaunchedEffect(opened) {
        if (opened > 0) {
            tab = Tab.TODAY
            openDay = null
            todayScroll.scrollToItem(0)
        }
    }
    val units = remember(saved.units) { Units(saved.units) }
    Scaffold(
        containerColor = Deco.Ground,
        bottomBar = {
            TabRow(
                tab.ordinal, Modifier.navigationBarsPadding(), containerColor = Deco.Ground, contentColor = Deco.Accent,
            ) { Tab.entries.forEach { t -> Tab(tab == t, { if (tab == t) openDay = null; tab = t }, text = { Text(t.label, maxLines = 1) }) } }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            val report = ui.report
            when {
                tab == Tab.PLACES -> Places(saved, search, actions, notices, noticesBlocked) { tab = Tab.TODAY }
                tab == Tab.SKY && saved.active != null -> sky(saved.active!!)
                report != null -> PullToRefreshBox(ui.loading, actions.refresh, Modifier.fillMaxSize()) {
                    val day = openDay?.takeIf { it in report.forecast.days.indices }
                    if (tab == Tab.ALMANAC) Almanac(report, units, clock())
                    else if (day != null) key(day) { DayScreen(report, day, units, clock(), ui.normals, { openDay = it }) { openDay = null } }
                    else {
                        val offer = notices.takeIf { !saved.notices && !saved.noticesOffered && WeatherRepository.mayBeInNwsArea(report.place) }
                        Today(report, units, ui.error, clock(), todayScroll, offer, ui.normals) { openDay = it }
                    }
                }
                ui.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                else -> Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (ui.error != null) "No forecast" else "Choose a place", style = MaterialTheme.typography.headlineMedium, color = Deco.Accent)
                    Ornament(Modifier.padding(vertical = 12.dp))
                    Text(ui.error ?: "Search for a town, or let the app use your location.", textAlign = TextAlign.Center)
                    Spacer(Modifier.height(20.dp))
                    if (ui.error != null) Button(actions.refresh) { Text("Try again") }
                    else {
                        Button({ tab = Tab.PLACES }) { Text("Search places") }
                        TextButton(actions.locate) { Text("Use my location") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Today(r: WeatherReport, u: Units, error: String?, now: Instant, scroll: LazyListState, offer: NoticeActions?, normals: Normals?, onDay: (Int) -> Unit) {
    val zone = remember(r) { runCatching { ZoneId.of(r.forecast.timeZone) }.getOrDefault(ZoneId.systemDefault()) }
    val f = r.forecast
    val next = f.upcoming(now, 24)
    LazyColumn(Modifier.fillMaxSize(), scroll, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Hero(r, u, now, normals) }
        val age = (now.epochSecond - r.fetchedAt) / 60
        if (error != null) item { Text("$error Showing the report from $age minutes ago.", color = Deco.Warning, style = MaterialTheme.typography.bodyMedium) }
        if (Source.ALERTS in r.failures) item {
            Text("Weather alerts could not be checked. See weather.gov for active warnings.", color = Deco.Warning, style = MaterialTheme.typography.bodyMedium)
        }
        items(r.alerts.filter { (it.expires ?: Long.MAX_VALUE) > now.epochSecond }, key = { it.id }) { AlertPanel(it, zone) }
        if (offer != null) item { NoticeOffer(offer) }
        item {
            Panel("Next 24 Hours") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    items(next) { h ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(h.time.format("h a", zone), style = MaterialTheme.typography.labelMedium, color = Deco.Muted)
                            SkyGlyph(h.code, h.isDay, Modifier.padding(vertical = 8.dp).size(30.dp).semantics { })
                            Text(u.temperature(h.temperature), style = MaterialTheme.typography.bodyLarge)
                            Text("${h.precipitationChance?.roundToInt() ?: 0}%", style = MaterialTheme.typography.bodySmall, color = Deco.Accent)
                            Text(h.precipitation?.takeIf { it > 0 }?.let(u::amount) ?: "", style = MaterialTheme.typography.bodySmall, color = Deco.Muted)
                        }
                    }
                }
            }
        }
        item { Panel("Hourly Precipitation") { RainChart(next, u, zone) } }
        item {
            Panel("The Days Ahead") {
                val confidence = remember(r) { f.days.map { r.confidence(it)?.overall } }
                Text("Tap a day to see it hour by hour." + if (confidence.any { it != null }) " More filled diamonds mean weather models agree better." else "", Modifier.fillMaxWidth().padding(bottom = 6.dp), style = MaterialTheme.typography.bodySmall, color = Deco.Muted, textAlign = TextAlign.Center)
                DaysAhead(f.days, confidence, u, zone, onDay)
            }
        }
        item {
            val c = f.current
            val today = f.days.firstOrNull()
            Panel("Conditions") {
                Facts(
                    "Wind" to c.windSpeed?.let { s -> c.windDirection?.let { Units.compass(it) + " " }.orEmpty() + u.speed(s) },
                    "Gusts" to c.windGust?.let(u::speed),
                    "Humidity" to c.humidity?.let { "${it.roundToInt()}%" },
                    "Dew point" to c.dewPoint?.let(u::temperature),
                    "Pressure" to c.pressure?.let(u::pressure),
                    "Visibility" to c.visibility?.let(u::distance),
                    "Cloud cover" to c.cloudCover?.let { "${it.roundToInt()}%" },
                    "Peak UV today" to today?.uvMax?.let { "${it.roundToInt()}" },
                    "Sunrise" to today?.sunrise?.format("h:mm a", zone),
                    "Sunset" to today?.sunset?.format("h:mm a", zone),
                )
            }
        }
        item {
            Text(
                "Updated ${r.fetchedAt.format("h:mm a", ZoneId.systemDefault())}. Forecast by Open-Meteo.com",
                Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = Deco.Muted, textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Hero(r: WeatherReport, u: Units, now: Instant, normals: Normals?) = Box(Modifier.fillMaxWidth()) {
    Canvas(Modifier.matchParentSize()) {
        drawIntoCanvas {
            Glyphs.sunburst(it.nativeCanvas, center.x, size.height, 70.dp.toPx(), size.height * 1.05f, 36, Glyphs.stroke(Deco.Accent.toArgb(), 1.dp.toPx()).apply { alpha = 40 })
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val c = r.forecast.current
        Text(r.place.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, color = Deco.Accent, textAlign = TextAlign.Center)
        if (r.place.region.isNotEmpty()) Text(r.place.region, style = MaterialTheme.typography.bodyMedium, color = Deco.Muted)
        SkyGlyph(c.code, c.isDay, Modifier.padding(top = 20.dp).size(84.dp))
        Text(u.temperature(c.temperature), style = MaterialTheme.typography.displayLarge)
        Text(Condition.of(c.code).label, style = MaterialTheme.typography.titleMedium)
        val today = r.forecast.days.firstOrNull()
        Text(
            listOfNotNull(
                c.feelsLike?.let { "Feels like ${u.temperature(it)}" },
                today?.let { "High ${u.temperature(it.high)}" }, today?.let { "Low ${u.temperature(it.low)}" },
            ).joinToString("   "),
            Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = Deco.Muted,
        )
        if (today != null && normals != null) Text(
            normals.compare(today, r.forecast.dateOf(today), u), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = Deco.Muted,
        )
        r.forecast.nextSpell(now)?.let {
            Text(it.sentence(r.forecast.zone(), alreadyWet = c.code >= 51), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyLarge, color = Deco.Accent, textAlign = TextAlign.Center)
        }
    }
}

/** "12° warmer than average for December 25". Within about 3°F counts as average. */
internal fun Normals.compare(day: Day, date: java.time.LocalDate, u: Units): String {
    val gap = departure(day, date)
    val on = "for ${date.format(DateTimeFormatter.ofPattern("MMMM d"))}"
    return when {
        kotlin.math.abs(gap) < 1.6 -> "About average $on"
        gap > 0 -> "${u.degrees(gap)} warmer than average $on"
        else -> "${u.degrees(-gap)} colder than average $on"
    }
}

@Composable
private fun AlertPanel(a: Alert, zone: ZoneId) {
    var open by rememberSaveable(a.id) { mutableStateOf(false) }
    Panel(a.event, Modifier.clickable(onClickLabel = if (open) "Hide details" else "Show details") { open = !open }, accent = Deco.Warning) {
        Text(
            listOfNotNull(a.severity.takeIf { a.severity != "Unknown" }, a.expires?.let { "until ${it.format("EEE h:mm a", zone)}" }).joinToString(", "),
            style = MaterialTheme.typography.labelLarge, color = Deco.Warning,
        )
        Text(a.headline.ifEmpty { a.area }, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
        if (open) {
            // NWS wraps its text at a fixed width; rejoin lines but keep paragraphs.
            fun tidy(s: String) = s.replace(Regex("(?<!\n)\n(?!\n)"), " ")
            if (a.instruction.isNotEmpty()) Text(tidy(a.instruction), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.labelLarge)
            Text(tidy(a.description), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium)
            Text(a.sender, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = Deco.Muted)
        } else Text("Tap for details", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = Deco.Accent)
    }
}

@Composable
private fun DaysAhead(days: List<Day>, confidence: List<Agreement?>, u: Units, zone: ZoneId, onDay: (Int) -> Unit) {
    if (days.isEmpty()) return
    val min = days.minOf { it.low }
    val span = (days.maxOf { it.high } - min).coerceAtLeast(1.0)
    Column {
        days.forEachIndexed { i, d ->
            Row(Modifier.heightIn(min = 48.dp).clickable(onClickLabel = "Show hours", role = Role.Button) { onDay(i) }, verticalAlignment = Alignment.CenterVertically) {
                Text(when { i == 0 -> "Today"; i < 7 -> d.time.format("EEE", zone); else -> d.time.format("EEE d", zone) }, Modifier.width(56.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                SkyGlyph(d.code, true, Modifier.size(26.dp))
                Column(Modifier.width(60.dp), horizontalAlignment = Alignment.End) {
                    Text("${d.precipitationChance?.roundToInt() ?: 0}%", style = MaterialTheme.typography.bodySmall, color = Deco.Accent)
                    d.precipitation?.takeIf { it > 0 }?.let { Text(u.amount(it), style = MaterialTheme.typography.bodySmall, color = Deco.Muted, maxLines = 1) }
                }
                Text(u.temperature(d.low), Modifier.width(44.dp), style = MaterialTheme.typography.bodyMedium, color = Deco.Muted, textAlign = TextAlign.End)
                Canvas(Modifier.weight(1f).height(4.dp).padding(horizontal = 10.dp)) {
                    drawLine(Deco.Line.copy(alpha = 0.4f), Offset(0f, center.y), Offset(size.width, center.y), 1.dp.toPx())
                    val from = ((d.low - min) / span * size.width).toFloat()
                    val to = ((d.high - min) / span * size.width).toFloat()
                    drawRoundRect(Deco.Accent, Offset(from, 0f), Size((to - from).coerceAtLeast(size.height), size.height), CornerRadius(size.height / 2))
                }
                Text(u.temperature(d.high), Modifier.width(38.dp), style = MaterialTheme.typography.bodyMedium)
                if (confidence.any { it != null }) Box(Modifier.width(32.dp)) { confidence[i]?.let { AgreementMark(it) } }
            }
        }
    }
}

@Composable
internal fun Facts(vararg facts: Pair<String, String?>) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    facts.filter { it.second != null }.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pair.forEach { (label, value) ->
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.bodySmall, color = Deco.Muted)
                    Text(value!!, style = MaterialTheme.typography.bodyLarge)
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun Almanac(r: WeatherReport, u: Units, now: Instant) {
    val zone = remember(r) { runCatching { ZoneId.of(r.forecast.timeZone) }.getOrDefault(ZoneId.systemDefault()) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { SunMoonPanel(r.place, r.forecast.zone(), now) }
        r.air?.let { a ->
            item {
                Panel("Air Quality") {
                    a.usAqi?.let {
                        Text("${it.roundToInt()}, ${Units.aqiCategory(it)}", Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.titleMedium)
                    }
                    fun ug(v: Double?) = v?.let { "${it.roundToInt()} µg/m³" }
                    Facts(
                        "Fine particles" to ug(a.pm25), "Coarse particles" to ug(a.pm10), "Ozone" to ug(a.ozone),
                        "Nitrogen dioxide" to ug(a.nitrogenDioxide), "Sulphur dioxide" to ug(a.sulphurDioxide), "Carbon monoxide" to ug(a.carbonMonoxide),
                    )
                }
            }
        }
        r.nws?.let { n ->
            n.observation?.let { o ->
                item {
                    Panel("Nearest Station") {
                        Text("${o.stationName} (${o.stationId}), ${o.time.format("h:mm a", zone)}", Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodyMedium, color = Deco.Muted)
                        Facts(
                            "Measured" to o.temperature?.let(u::temperature), "Sky" to o.summary.ifEmpty { null },
                            "Wind" to o.windSpeed?.let(u::speed), "Dew point" to o.dewPoint?.let(u::temperature),
                            "Pressure" to o.pressure?.let(u::pressure), "Radar site" to n.radarStation,
                        )
                    }
                }
            }
            if (n.periods.isNotEmpty()) item {
                Panel("Forecaster's Notes") {
                    n.periods.take(6).forEach {
                        Text(it.name, style = MaterialTheme.typography.labelLarge, color = Deco.Accent)
                        Text(it.text, Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("National Weather Service, ${n.office}", style = MaterialTheme.typography.bodySmall, color = Deco.Muted)
                }
            }
        }
        r.marine?.let { m ->
            item {
                Panel("At Sea") {
                    Facts(
                        "Waves" to m.waveHeight?.let(u::height), "Period" to m.wavePeriod?.let { "${it.roundToInt()} s" },
                        "From" to m.waveDirection?.let(Units::compass), "Water" to m.seaTemperature?.let(u::temperature),
                    )
                }
            }
        }
        r.space?.let { s ->
            item {
                Panel("Space Weather") {
                    val storm = when {
                        s.kpIndex >= 9 -> "Extreme geomagnetic storm (G5)"
                        s.kpIndex >= 8 -> "Severe geomagnetic storm (G4)"
                        s.kpIndex >= 7 -> "Strong geomagnetic storm (G3)"
                        s.kpIndex >= 6 -> "Moderate geomagnetic storm (G2)"
                        s.kpIndex >= 5 -> "Minor geomagnetic storm (G1)"
                        else -> "No geomagnetic storm"
                    }
                    Facts("Planetary K index" to String.format(java.util.Locale.US, "%.1f", s.kpIndex), "Activity" to storm)
                }
            }
        }
        if (r.quakes.isNotEmpty()) item {
            Panel("Recent Earthquakes") {
                r.quakes.take(5).forEach {
                    Text("M ${it.magnitude}  ${it.place}", style = MaterialTheme.typography.bodyMedium)
                    Text(it.time.format("MMM d, h:mm a", zone), Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.bodySmall, color = Deco.Muted)
                }
            }
        }
        if (r.failures.isNotEmpty()) item {
            Text("Unavailable right now: ${r.failures.keys.joinToString { it.label }}. Pull down to retry.", style = MaterialTheme.typography.bodySmall, color = Deco.Warning)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Places(saved: Saved, search: SearchState, actions: HomeActions, notices: NoticeActions, blocked: Boolean, onPicked: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            OutlinedTextField(
                query, { query = it; actions.find(it) }, Modifier.fillMaxWidth().padding(bottom = 12.dp),
                label = { Text("Search for a city or postal code") }, singleLine = true, shape = MaterialTheme.shapes.extraSmall,
            )
        }
        if (search.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        search.message?.let { item { Text(it, color = Deco.Muted) } }
        items(search.results) { p -> PlaceRow(p.name, p.region, false) { actions.select(p); onPicked() } }
        if (query.isBlank()) {
            item { PlaceRow("Where I am", saved.here?.name ?: "Uses your approximate location", saved.selected == null) { actions.locate(); onPicked() } }
            items(saved.places) { p ->
                PlaceRow(p.name, p.region, saved.selected == p, onRemove = { actions.remove(p) }) { actions.select(p); onPicked() }
            }
            item { NoticePanel(saved, blocked, notices, Modifier.padding(top = 20.dp)) }
            item {
                Panel("Colors", Modifier.padding(top = 12.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Look.entries.forEach { FilterChip(saved.look == it, { actions.setLook(it) }, { Text(it.label) }) }
                    }
                    if (saved.look == Look.SKY) Text(
                        "Ivory by day, copper around sunrise and sunset, midnight after dark.",
                        style = MaterialTheme.typography.bodySmall, color = Deco.Muted,
                    )
                }
            }
            item {
                Panel("Units", Modifier.padding(top = 12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(saved.units == UnitSystem.US, { actions.setUnits(UnitSystem.US) }, { Text("°F, mph, in") })
                        FilterChip(saved.units == UnitSystem.METRIC, { actions.setUnits(UnitSystem.METRIC) }, { Text("°C, km/h, mm") })
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaceRow(name: String, detail: String, selected: Boolean, onRemove: (() -> Unit)? = null, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(name, style = MaterialTheme.typography.bodyLarge, color = if (selected) Deco.Accent else Deco.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = Deco.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (onRemove != null) TextButton(onRemove) { Text("Remove") }
}
