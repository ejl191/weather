package com.ejl191.weather.core

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.time.Instant
import java.util.zip.GZIPInputStream

/** Uses a real NASA tile over Argentina from 2026-12-24. */
class FiresTest {
    private val body = javaClass.classLoader!!.getResourceAsStream("fires.mvt.gz")!!.readBytes()

    @Test fun `a real tile decodes to places, times and strength`() {
        val fires = Fires.decode(body)
        assertEquals(COUNT, fires.size)
        assertTrue(fires.all { it.latitude in -36.5..-26.5 && it.longitude in -63.5..-53.5 })
        assertTrue(fires.all { it.time in 1798070400L..1798156799L && it.megawatts > 0 })
    }

    @Test fun `damaged tiles fail cleanly`() {
        val plain = GZIPInputStream(body.inputStream()).readBytes()
        assertThrows(IOException::class.java) { Fires.decode(plain.copyOf(plain.size / 2)) }
        assertEquals(emptyList<Fire>(), Fires.decode(ByteArray(0)))
    }

    @Test fun `only the past day is kept, and a missing date is not a failure`() = runBlocking {
        val server = MockWebServer()
        var down = false
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when {
                down -> MockResponse().setResponseCode(500)
                "NOAA20" in request.path!! && "/2026-12-24/500m/5/13/13.mvt" in request.path!! ->
                    MockResponse().setBody(Buffer().write(body)).setHeader("Content-Encoding", "gzip")
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
        val fires = Fires(Http(retryDelays = emptyList()), Endpoints(gibs = server.url("/")))
        val tile = FireTile(5, 13, 13)
        val all = fires.load(tile, Instant.parse("2026-12-25T00:00:00Z"))
        assertEquals(COUNT, all.size)
        val later = fires.load(tile, Instant.parse("2026-12-25T12:00:00Z"))
        assertEquals(all.count { it.time > Instant.parse("2026-12-24T12:00:00Z").epochSecond }, later.size)
        assertTrue(later.size < all.size)
        down = true
        assertThrows(IOException::class.java) { runBlocking { fires.load(tile, Instant.parse("2026-12-25T12:00:00Z")) } }
        server.shutdown()
    }

    @Test fun `views map to grid squares, across the date line too`() {
        assertEquals(listOf(FireTile(5, 6, 9)), Fires.tiles(-98.0, -91.0, 28.0, 35.0, 5))
        assertEquals(setOf(9, 0), Fires.tiles(170.0, 190.0, 0.0, 10.0, 3).map { it.column }.toSet())
        assertEquals(setOf(9, 0), Fires.tiles(-190.0, -170.0, 0.0, 10.0, 3).map { it.column }.toSet())
        assertEquals(15, Fires.tiles(-200.0, 200.0, -90.0, 90.0, 2).size)
    }

    private companion object {
        const val COUNT = 45 // Of 65. The other 20 are low confidence.
    }
}
