package com.ejl191.weather.ui

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.ejl191.weather.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.*

/** Downloads map tiles off the main thread. [version] changes whenever a tile arrives. */
class TileLoader(private val client: OkHttpClient, private val scope: CoroutineScope) {
    private val memory = object : LruCache<String, ImageBitmap>(128 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 / 1024
    }
    private val pending = mutableSetOf<String>()
    private val missing = mutableMapOf<String, Long>()
    private val slots = Semaphore(8)
    var version by mutableIntStateOf(0)
        private set

    /** Main thread only. Returns the tile if ready, otherwise starts fetching it. */
    fun get(url: String): ImageBitmap? {
        memory[url]?.let { return it }
        if (System.currentTimeMillis() - (missing[url] ?: 0) < 30_000 || !pending.add(url)) return null
        missing -= url
        scope.launch {
            var image: ImageBitmap? = null
            // NASA's servers can disagree for a while about recent frames, so one refusal means little.
            for (attempt in 0..2) {
                if (attempt > 0) delay(600L * attempt)
                image = slots.withPermit { withContext(Dispatchers.IO) { fetch(url) } }
                if (image != null) break
            }
            pending -= url
            if (image == null) missing[url] = System.currentTimeMillis() else memory.put(url, image)
            version++
        }
        return null
    }

    private fun fetch(url: String): ImageBitmap? = runCatching {
        client.newCall(Request.Builder().url(url).header("User-Agent", "DecoWeather/1.0 (Android)").build()).execute().use { r ->
            if (!r.isSuccessful) null else r.body!!.bytes().let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap()
        }
    }.getOrNull()
}

private fun reference(layer: String, level: Int) = TileFrame(
    null, "https://gibs.earthdata.nasa.gov/wmts/epsg3857/best/$layer/default/GoogleMapsCompatible_Level$level/{z}/{y}/{x}.png", level,
)

// Reference_Features_15m is sharper but currently serves empty tiles, so borders come from the older layer.
private val Outlines = listOf(reference("Reference_Features", 9), reference("Coastlines_15m", 13))
private val Labels = reference("Reference_Labels", 9)

/** World position as fractions of the Web Mercator square. */
internal fun project(lat: Double, lon: Double): Pair<Double, Double> {
    val s = sin(Math.toRadians(lat.coerceIn(-85.0, 85.0)))
    return (lon + 180) / 360 to 0.5 - ln((1 + s) / (1 - s)) / (4 * PI)
}

@Composable
fun SkyScreen(place: Place, radar: Radar, future: FutureRadar, catalog: SatelliteCatalog, client: OkHttpClient, fires: Fires, storms: Storms, units: Units) {
    val scope = rememberCoroutineScope()
    val tiles = remember { TileLoader(client, scope) }
    val satellites = remember(place) { Satellite.forLongitude(place.longitude) }
    var satellite by remember(place) { mutableStateOf<Satellite?>(satellites.first()) }
    var showRadar by remember { mutableStateOf(true) }
    var showStorms by rememberSaveable { mutableStateOf(true) }
    var stormMap by remember { mutableStateOf<StormMap?>(null) }
    var stormsFailed by remember { mutableStateOf(false) }
    var focus by remember(place) { mutableStateOf<MapFocus?>(null) }
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(showStorms) {
        if (showStorms) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) {
            stormsFailed = try {
                stormMap = storms.load()
                false
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                true
            }
            delay(if (stormsFailed) 60_000 else 30 * 60_000)
        } }
    }
    val activeStorms = stormMap?.takeIf { showStorms }
    var showFires by rememberSaveable { mutableStateOf(false) }
    val fireLoader = remember { FireLoader(fires, scope) }
    var radarFrames by remember { mutableStateOf(emptyList<TileFrame>()) }
    var radarFailed by remember { mutableStateOf(false) }
    var futureFrames by remember { mutableStateOf(emptyList<TileFrame>()) }
    var futureFailed by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(Instant.now()) }

    LaunchedEffect(place) {
        while (true) {
            now = Instant.now()
            radarFailed = false
            radarFrames = if (Radar.nexradCovers(place)) Radar.nexrad(now) else try {
                radar.global()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                radarFailed = true
                emptyList()
            }
            delay(5 * 60_000)
        }
    }

    LaunchedEffect(place, now) {
        futureFailed = false
        if (!Radar.nexradCovers(place)) futureFrames = emptyList()
        else try {
            futureFrames = future.frames(now)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            futureFrames = futureFrames.filter { (it.time ?: 0) > now.epochSecond }
            futureFailed = futureFrames.isEmpty()
        }
    }

    var skyFrames by remember { mutableStateOf(emptyList<TileFrame>()) }
    var skyFailed by remember { mutableStateOf(false) }
    LaunchedEffect(satellite) { skyFrames = emptyList() }
    LaunchedEffect(satellite, now) {
        val s = satellite
        skyFailed = false
        if (s != null) try {
            skyFrames = catalog.frames(s, now, if (s.cadence == Cadence.DAILY) 7 else 12)
            skyFailed = skyFrames.isEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            skyFailed = true
        }
    }
    val radarOn = showRadar && radarFrames.isNotEmpty()
    val observed = if (radarOn) radarFrames else skyFrames
    val timeline = if (radarOn) observed + futureFrames else observed
    // Stay on the chosen moment when newer frames arrive; start at the latest observation.
    var chosen by remember(place, radarOn, satellite.takeIf { !radarOn }) { mutableStateOf<Long?>(null) }
    val latest = (observed.size - 1).coerceAtLeast(0)
    val index = chosen?.let { t -> timeline.indices.minByOrNull { abs((timeline[it].time ?: 0) - t) } } ?: latest
    fun show(i: Int) { chosen = if (i == latest) null else timeline.getOrNull(i)?.time }
    var playing by remember { mutableStateOf(false) }
    val at = timeline.getOrNull(index)?.time
    val ahead = timeline.getOrNull(index)?.forecast == true
    // There is no satellite picture of the future, so forecast radar stands alone.
    val skyFrame = if (ahead) null else if (radarOn) skyFrames.minByOrNull { abs((it.time ?: 0) - (at ?: 0)) } else skyFrames.getOrNull(index)
    val radarFrame = if (radarOn) timeline.getOrNull(index) else null

    val step by rememberUpdatedState { show((index + 1) % timeline.size) }
    val pause by rememberUpdatedState(if (index == timeline.lastIndex || index == latest) 1200L else 450L)
    LaunchedEffect(playing, timeline.size > 1) {
        while (playing && timeline.size > 1) {
            delay(pause)
            step()
        }
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().background(MapColors.ground)) {
            TileMap(place, listOfNotNull(skyFrame?.let { it to 1f }, radarFrame?.let { it to 0.75f }), tiles, Modifier.fillMaxSize(),
                // Fetch a little ahead so playback doesn't flash empty frames.
                upcoming = if (!playing) emptyList() else (1..3).mapNotNull { timeline.getOrNull((index + it) % timeline.size) },
                fires = fireLoader.takeIf { showFires }, storms = activeStorms, focus = focus)
            if (activeStorms != null && activeStorms.storms.isNotEmpty()) Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val colors = AssistChipDefaults.assistChipColors(containerColor = MapColors.panel, labelColor = MapColors.accent)
                activeStorms.storms.forEach { s -> AssistChip({ focus = MapFocus(s.now.at) }, { Text(s.name) }, colors = colors, border = BorderStroke(1.dp, MapColors.line)) }
                if (focus?.at != null) AssistChip({ focus = MapFocus(null) }, { Text("Back to ${place.name}") }, colors = colors, border = BorderStroke(1.dp, MapColors.line))
            }
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            val status = listOfNotNull(
                skyFrame?.time?.let { "Satellite ${stamp(it, satellite?.cadence == Cadence.DAILY)}" },
                radarFrame?.time?.let { if (ahead) "Forecast radar for ${stamp(it, false, day = true)}" else "Radar ${stamp(it, false)}" },
                if (satellite != null && skyFailed) "Satellite unavailable" else null,
                if (showRadar && radarFailed) "Radar unavailable" else null,
                if (radarOn && futureFailed) "Forecast radar unavailable" else null,
                if (showStorms && stormsFailed) "Storm tracks unavailable" else null,
                if (showFires && fireLoader.failed) "Some fire data unavailable" else null,
            ).joinToString("  ·  ")
            Text(status.ifEmpty { "Choose a layer" }, style = MaterialTheme.typography.labelMedium, color = Deco.Accent)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ playing = !playing }, enabled = timeline.size > 1) { Text(if (playing) "Pause" else "Play") }
                Slider(
                    index.toFloat(), { playing = false; show(it.roundToInt()) }, Modifier.weight(1f).semantics { contentDescription = "Time" },
                    enabled = timeline.size > 1, valueRange = 0f..max(1, timeline.lastIndex).toFloat(), steps = (timeline.size - 2).coerceAtLeast(0),
                )
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(showRadar, { showRadar = !showRadar }, { Text("Radar") })
                FilterChip(showStorms, { showStorms = !showStorms }, { Text("Storms") })
                FilterChip(showFires, { showFires = !showFires }, { Text("Fires") })
                satellites.forEach { s -> FilterChip(satellite == s, { satellite = if (satellite == s) null else s }, { Text(s.label) }) }
            }
            if (activeStorms != null) Text(
                if (activeStorms.storms.isEmpty()) "No tropical storms now in the Atlantic or the Pacific east of the date line."
                else activeStorms.storms.joinToString("; ") { it.summary(units) } +
                    ". The cone is where the center may go; danger reaches beyond it." +
                    activeStorms.coast.map { it.first }.distinct().sortedByDescending { it.ordinal }.let { kinds ->
                        if (kinds.isEmpty()) "" else kinds.joinToString(", ", " Coast: ", ".") { "${it.colorName} ${it.label}" }
                    },
                Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.bodySmall, color = Deco.Ink,
            )
            if (showFires) Text(
                "Dots are heat seen by satellites in the past 24 hours. Most are fires; some are volcanoes or industry. For evacuation news, follow local officials.",
                Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.bodySmall, color = Deco.Ink,
            )
            Text(
                "Imagery: NASA GIBS, NOAA, National Hurricane Center, " + if (Radar.nexradCovers(place)) "Iowa Environmental Mesonet. Slide right for forecast radar from NOAA's HRRR model" else "RainViewer",
                style = MaterialTheme.typography.bodySmall, color = Deco.Muted,
            )
        }
    }
}

private fun stamp(time: Long, daily: Boolean, day: Boolean = false): String {
    val t = Instant.ofEpochSecond(time)
    return if (daily) DateTimeFormatter.ofPattern("MMM d").format(t.atZone(ZoneId.of("UTC")))
    else DateTimeFormatter.ofPattern(if (day) "EEE h a" else "h:mm a").format(t.atZone(ZoneId.systemDefault()))
}

/** Imagery is dark, so the map keeps its night colors in every palette. */
private val MapColors = Palette.MIDNIGHT

/** A request to center the map on a spot, or on the place itself. Not a data class: asking twice must move it twice. */
private class MapFocus(val at: Spot?)

/** Fetches fire detections a square at a time, for as long as the map is open. */
class FireLoader(private val source: Fires, private val scope: CoroutineScope) {
    /** World positions as in [project], split by strength. */
    class Dots(val weak: List<Pair<Double, Double>>, val strong: List<Pair<Double, Double>>)

    private val loaded = mutableStateMapOf<FireTile, Dots>()
    private val tried = mutableMapOf<FireTile, Long>()
    var failed by mutableStateOf(false)
        private set

    /** Main thread only. Refreshes a square after half an hour, and retries a failure after half a minute. */
    fun get(tile: FireTile): Dots? {
        val dots = loaded[tile]
        val now = System.currentTimeMillis()
        if (now - (tried[tile] ?: 0) > if (dots == null) 30_000 else 1_800_000) {
            tried[tile] = now
            scope.launch {
                try {
                    loaded[tile] = withContext(Dispatchers.Default) {
                        val (strong, weak) = source.load(tile, Instant.now()).partition { it.megawatts >= STRONG }
                        Dots(weak.map { project(it.latitude, it.longitude) }, strong.map { project(it.latitude, it.longitude) })
                    }
                    failed = false
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failed = true
                }
            }
        }
        return dots
    }

    private companion object { const val STRONG = 30.0 } // Megawatts: roughly the strongest one in twenty.
}

private fun DrawScope.drawFires(fires: FireLoader, x: Double, y: Double, zoom: Float, world: Double) {
    val halfWide = size.width / 2 / world
    val halfTall = size.height / 2 / world
    fun latitude(v: Double) = Math.toDegrees(atan(sinh(PI * (1 - 2 * v))))
    val tiles = Fires.tiles((x - halfWide) * 360 - 180, (x + halfWide) * 360 - 180, latitude((y + halfTall).coerceAtMost(1.0)), latitude((y - halfTall).coerceAtLeast(0.0)), if (zoom < 4) 2 else 3)
    val dots = tiles.mapNotNull(fires::get)
    fun plot(points: List<Pair<Double, Double>>) = points.mapNotNull { (px, py) ->
        var dx = px - x
        if (dx > 0.5) dx -= 1.0 else if (dx < -0.5) dx += 1.0
        if (abs(dx) > halfWide || abs(py - y) > halfTall) null
        else Offset(center.x + (dx * world).toFloat(), center.y + ((py - y) * world).toFloat())
    }
    val grow = ((zoom - 3) * 0.6f).coerceIn(0f, 3f)
    dots.forEach { drawPoints(plot(it.weak), PointMode.Points, Color(0xFFFF7A3D), (2.5f + grow).dp.toPx(), StrokeCap.Round) }
    dots.forEach {
        val strong = plot(it.strong)
        drawPoints(strong, PointMode.Points, Color(0xFFFF7A3D), (6f + grow).dp.toPx(), StrokeCap.Round)
        drawPoints(strong, PointMode.Points, Color(0xFFFFE9A8), (2.5f + grow / 2).dp.toPx(), StrokeCap.Round)
    }
}

@Composable
private fun TileMap(place: Place, layers: List<Pair<TileFrame, Float>>, tiles: TileLoader, modifier: Modifier, upcoming: List<TileFrame>, fires: FireLoader?, storms: StormMap?, focus: MapFocus?) {
    val home = remember(place) { project(place.latitude, place.longitude) }
    var x by remember(place) { mutableDoubleStateOf(home.first) }
    var y by remember(place) { mutableDoubleStateOf(home.second) }
    var zoom by remember(place) { mutableFloatStateOf(5f) }
    val text = rememberTextMeasurer()
    LaunchedEffect(focus) {
        if (focus == null) return@LaunchedEffect
        val (toX, toY) = focus.at?.let { project(it.latitude, it.longitude) } ?: home
        x = toX
        y = toY
        zoom = if (focus.at == null) 5f else 4f
    }
    Canvas(
        modifier.clipToBounds()
            .semantics { contentDescription = "Satellite and radar map centered on ${place.name}" }
            .pointerInput(place) {
                val tile = 256.dp.toPx()
                detectTransformGestures { centroid, pan, pinch, _ ->
                    val before = tile * 2.0.pow(zoom.toDouble())
                    val next = (zoom + log2(pinch)).coerceIn(2f, 10f)
                    val after = tile * 2.0.pow(next.toDouble())
                    // Keep the point under the fingers fixed while zooming.
                    val dx = centroid.x - size.width / 2.0
                    val dy = centroid.y - size.height / 2.0
                    x = (x + dx / before - (dx + pan.x) / after).mod(1.0)
                    y = (y + dy / before - (dy + pan.y) / after).coerceIn(0.0, 1.0)
                    zoom = next
                }
            },
    ) {
        tiles.version // Redraw as tiles arrive.
        val world = 256.dp.toPx() * 2.0.pow(zoom.toDouble())
        val sharp = zoom + 0.6f // Phone screens are dense, so use the next level of detail sooner.
        layers.forEach { (frame, alpha) -> drawTiles(frame, tiles, x, y, sharp, world, alpha, null) }
        upcoming.forEach { drawTiles(it, tiles, x, y, sharp, world, 0f, null) }
        Outlines.forEach { drawTiles(it, tiles, x, y, sharp, world, 0.7f, ColorFilter.tint(MapColors.accent)) }
        fires?.let { drawFires(it, x, y, zoom, world) }
        drawTiles(Labels, tiles, x, y, zoom, world, 1f, null)
        storms?.let { drawStorms(it, x, y, zoom, world, text) }
        var offset = home.first - x
        if (offset > 0.5) offset -= 1.0 else if (offset < -0.5) offset += 1.0
        drawIntoCanvas {
            val p = Glyphs.stroke(MapColors.ink.toArgb(), 2.dp.toPx())
            Glyphs.diamond(it.nativeCanvas, center.x + (offset * world).toFloat(), center.y + ((home.second - y) * world).toFloat(), 8.dp.toPx(), p)
        }
    }
}

private fun DrawScope.drawTiles(frame: TileFrame, tiles: TileLoader, x: Double, y: Double, zoom: Float, world: Double, alpha: Float, filter: ColorFilter?) {
    val z = zoom.roundToInt().coerceIn(0, frame.maxZoom)
    val count = 1 shl z
    val side = world / count
    val originX = center.x - x * world
    val originY = center.y - y * world
    for (ty in floor(-originY / side).toInt()..floor((size.height - originY) / side).toInt()) {
        if (ty !in 0 until count) continue
        for (tx in floor(-originX / side).toInt()..floor((size.width - originX) / side).toInt()) {
            val image = tiles.get(frame.url(z, tx.mod(count), ty)) ?: continue
            if (alpha == 0f) continue
            val left = (originX + tx * side).roundToInt()
            val top = (originY + ty * side).roundToInt()
            drawImage(
                image, dstOffset = IntOffset(left, top),
                dstSize = IntSize((originX + (tx + 1) * side).roundToInt() - left, (originY + (ty + 1) * side).roundToInt() - top),
                alpha = alpha, colorFilter = filter,
            )
        }
    }
}
