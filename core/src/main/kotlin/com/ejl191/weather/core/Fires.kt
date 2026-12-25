package com.ejl191.weather.core

import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.math.floor

/** Heat seen from orbit. Mostly fires, but also volcanoes, gas flares and some industry. */
data class Fire(val latitude: Double, val longitude: Double, val time: Long, val megawatts: Double)

/** A square of NASA's latitude and longitude grid. */
data class FireTile(val level: Int, val row: Int, val column: Int)

/** VIIRS detections from two satellites, which between them see everywhere about four times a day. */
class Fires(private val http: Http, private val at: Endpoints) {
    /** The past 24 hours in one tile, low-confidence detections left out. Throws only if nothing at all could be read. */
    suspend fun load(tile: FireTile, now: Instant): List<Fire> = coroutineScope {
        val today = now.atOffset(ZoneOffset.UTC).toLocalDate()
        val replies = LAYERS.flatMap { layer -> listOf(today.minusDays(1), today).map { layer to it } }.map { (layer, date) ->
            async {
                try {
                    decode(http.bytes(url(layer, date, tile)))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: HttpException) {
                    if (e.code == 404) emptyList() else null // Today's file does not exist until the first pass.
                } catch (_: Exception) {
                    null
                }
            }
        }.awaitAll()
        if (replies.all { it == null }) throw IOException("No fire data")
        replies.flatMap { it.orEmpty() }.filter { it.time > now.epochSecond - 86_400 }
    }

    private fun url(layer: String, date: LocalDate, t: FireTile) = at.gibs.newBuilder()
        .addPathSegments("wmts/epsg4326/best/$layer/default/$date/500m/${t.level}/${t.row}/${t.column}.mvt").build()

    companion object {
        private val LAYERS = listOf("VIIRS_NOAA20_Thermal_Anomalies_375m_All", "VIIRS_NOAA21_Thermal_Anomalies_375m_All")

        /** Tiles covering a view. [west] may be below -180 or [east] above 180 when the view crosses the date line. */
        fun tiles(west: Double, east: Double, south: Double, north: Double, level: Int): List<FireTile> {
            val size = 288.0 / (1 shl level)
            fun rows() = floor((90 - north.coerceAtMost(89.9)) / size).toInt()..floor((90 - south.coerceAtLeast(-89.9)) / size).toInt()
            val spans = when {
                east - west >= 360 -> listOf(-180.0 to 179.99)
                west < -180 -> listOf(west + 360 to 179.99, -180.0 to east)
                east > 180 -> listOf(west to 179.99, -180.0 to east - 360)
                else -> listOf(west to east.coerceAtMost(179.99))
            }
            return spans.flatMap { (w, e) ->
                (floor((w + 180) / size).toInt()..floor((e + 180) / size).toInt()).flatMap { c -> rows().map { FireTile(level, it, c) } }
            }.distinct()
        }

        /** Reads a Mapbox vector tile. NASA repeats each point's place and time as plain values, so geometry is skipped. */
        internal fun decode(body: ByteArray): List<Fire> {
            val zipped = body.size > 2 && body[0] == 0x1f.toByte() && body[1] == 0x8b.toByte()
            val tile = if (zipped) GZIPInputStream(ByteArrayInputStream(body)).readBytes() else body
            return Proto(tile).fields().filter { it.first == 3 }.flatMap { (_, layer) -> points(layer as Proto) }.toList()
        }

        private fun points(layer: Proto): List<Fire> {
            val keys = mutableListOf<String>()
            val values = mutableListOf<Any?>()
            val features = mutableListOf<Proto>()
            for ((field, v) in layer.fields()) when (field) {
                2 -> features += v as Proto
                3 -> keys += (v as Proto).text()
                4 -> values += (v as Proto).fields().firstOrNull()?.let { (kind, x) -> if (kind == 1) (x as Proto).text() else x }
            }
            return features.mapNotNull { f ->
                val tags = (f.fields().firstOrNull { it.first == 2 }?.second as? Proto)?.numbers() ?: return@mapNotNull null
                val p = tags.chunked(2).associate { (k, v) -> keys.getOrNull(k) to values.getOrNull(v) }
                if ((p["CONFIDENCE"] as? String).orEmpty().startsWith("l")) return@mapNotNull null
                val time = runCatching {
                    LocalDate.parse(p["ACQ_DATE"] as String).atTime(LocalTime.parse(p["ACQ_TIME"] as String)).toEpochSecond(ZoneOffset.UTC)
                }.getOrNull() ?: return@mapNotNull null
                Fire(
                    (p["LATITUDE"] as? Number)?.toDouble() ?: return@mapNotNull null,
                    (p["LONGITUDE"] as? Number)?.toDouble() ?: return@mapNotNull null,
                    time, (p["FRP"] as? Number)?.toDouble() ?: 0.0,
                )
            }
        }
    }
}

/** Just enough of the protocol buffer format to read a vector tile. */
private class Proto(private val b: ByteArray, private var at: Int = 0, private val end: Int = b.size) {
    fun text() = b.decodeToString(at, end)

    fun numbers(): List<Int> {
        val p = Proto(b, at, end)
        return buildList { while (p.at < end) add(p.varint().toInt()) }
    }

    /** Field numbers with a Long, Float, Double or nested [Proto]. */
    fun fields(): Sequence<Pair<Int, Any>> = sequence {
        val p = Proto(b, at, end)
        while (p.at < end) {
            val key = p.varint().toInt()
            val value: Any = when (key and 7) {
                0 -> p.varint()
                1 -> ByteBuffer.wrap(b, p.skip(8), 8).order(ByteOrder.LITTLE_ENDIAN).double
                2 -> p.varint().toInt().let { size -> p.skip(size).let { Proto(b, it, it + size) } }
                5 -> ByteBuffer.wrap(b, p.skip(4), 4).order(ByteOrder.LITTLE_ENDIAN).float
                else -> throw IOException("Unreadable fire tile")
            }
            yield((key ushr 3) to value)
        }
    }

    private fun skip(size: Int): Int {
        if (size < 0 || size > end - at) throw IOException("Fire tile cut short")
        return at.also { at += size }
    }

    private fun varint(): Long {
        var value = 0L
        for (shift in 0..63 step 7) {
            val byte = b[skip(1)].toLong()
            value = value or ((byte and 127) shl shift)
            if (byte >= 0) return value
        }
        throw IOException("Unreadable fire tile")
    }
}
