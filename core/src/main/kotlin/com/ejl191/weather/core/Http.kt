package com.ejl191.weather.core

import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class HttpException(val code: Int, host: String) : IOException("$host returned HTTP $code")

class Http(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build(),
    /** Waits before each retry of a busy server, in milliseconds. */
    private val retryDelays: List<Long> = listOf(1_000, 3_000),
) {
    suspend fun text(url: HttpUrl): String = bytes(url).decodeToString()

    suspend fun bytes(url: HttpUrl): ByteArray {
        for (wait in retryDelays) {
            try {
                return fetch(url)
            } catch (e: HttpException) {
                if (e.code !in BUSY) throw e
            }
            delay(wait)
        }
        return fetch(url)
    }

    private suspend fun fetch(url: HttpUrl): ByteArray {
        // NWS rejects requests without a User-Agent. This one identifies the app, never the person.
        val request = Request.Builder().url(url)
            .header("User-Agent", "DecoWeather/1.0 (Android)")
            .header("Accept", "application/geo+json, application/json, */*;q=0.5")
            .build()
        return suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)
                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use {
                            if (!it.isSuccessful) throw HttpException(it.code, url.host)
                            it.body!!.bytes()
                        }
                    }
                    result.fold(cont::resume, cont::resumeWithException)
                }
            })
        }
    }

    suspend fun json(url: HttpUrl): JsonElement {
        val body = text(url)
        val parsed = try {
            Json.parseToJsonElement(body)
        } catch (e: IllegalArgumentException) {
            throw IOException("${url.host} returned unreadable data", e)
        }
        // The parser accepts bare words, so an HTML error page can come back as a "string".
        if (parsed is JsonPrimitive) throw IOException("${url.host} returned unreadable data")
        return parsed
    }

    private companion object {
        val BUSY = setOf(429, 502, 503, 504)
    }
}

// Lenient accessors: weather feeds routinely send null or omit fields.
internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
internal fun JsonElement?.list(): List<JsonElement> = (this as? JsonArray) ?: emptyList()
internal fun JsonElement?.num(): Double? = (this as? JsonPrimitive)?.doubleOrNull
internal fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.contentOrNull
internal fun JsonElement?.epoch(): Long? = text()?.let {
    runCatching { java.time.OffsetDateTime.parse(it).toEpochSecond() }.getOrNull()
}
