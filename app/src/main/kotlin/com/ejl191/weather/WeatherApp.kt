package com.ejl191.weather

import android.app.Application
import com.ejl191.weather.core.Http
import com.ejl191.weather.core.WeatherRepository
import com.ejl191.weather.widget.RefreshWorker
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class WeatherApp : Application() {
    /** Shared client. The disk cache keeps map tiles from being downloaded twice. */
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .cache(Cache(cacheDir.resolve("http"), 80L * 1024 * 1024))
            .build()
    }
    val repository by lazy { WeatherRepository(Http(client)) }
    val store by lazy { Store(this) }

    override fun onCreate() {
        super.onCreate()
        RefreshWorker.schedule(this)
    }
}
