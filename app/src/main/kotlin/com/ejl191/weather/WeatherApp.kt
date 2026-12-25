package com.ejl191.weather

import android.app.Application
import androidx.work.Configuration
import com.ejl191.weather.alerts.AlertWorker
import com.ejl191.weather.core.Endpoints
import com.ejl191.weather.core.Http
import com.ejl191.weather.core.WeatherRepository
import com.ejl191.weather.widget.RefreshWorker
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class WeatherApp : Application(), Configuration.Provider {
    override val workManagerConfiguration = Configuration.Builder().build()

    /** Shared client. The disk cache keeps map tiles from being downloaded twice. */
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .cache(Cache(cacheDir.resolve("http"), 80L * 1024 * 1024))
            .addNetworkInterceptor { chain ->
                val response = chain.proceed(chain.request())
                // NASA marks its imagery "no-store", but an image for a given time never changes.
                val keep = response.isSuccessful && chain.request().url.host == "gibs.earthdata.nasa.gov" &&
                    response.header("Content-Type").orEmpty().startsWith("image/")
                if (!keep) response
                else response.newBuilder().removeHeader("Pragma").removeHeader("Expires").header("Cache-Control", "max-age=21600").build()
            }
            .build()
    }
    internal var endpoints = Endpoints() // Tests point this at a local server.
    val repository by lazy { WeatherRepository(Http(client), endpoints) }
    val store by lazy { Store(this) }

    override fun onCreate() {
        super.onCreate()
        RefreshWorker.schedule(this)
        AlertWorker.sync(this, store.saved.value.notices)
    }
}
