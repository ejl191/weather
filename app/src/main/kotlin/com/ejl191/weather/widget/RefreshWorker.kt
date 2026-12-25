package com.ejl191.weather.widget

import android.content.Context
import androidx.work.*
import com.ejl191.weather.WeatherApp
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/** Keeps widgets fresh while the app is closed. Does nothing when no widget is placed. */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as WeatherApp
        val ids = WeatherWidget.ids(app)
        if (ids.isEmpty()) return Result.success()
        val saved = app.store.saved.value
        val places = ids.toList().mapNotNull { app.store.widget(it).place ?: saved.here }.distinct()
        var failed = false
        for (place in places) {
            try {
                app.store.putReport(app.repository.report(place))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true // The widget keeps its last report and its "Updated" time.
            }
        }
        app.store.prune(places + saved.places + listOfNotNull(saved.here, saved.selected))
        WeatherWidget.redrawAll(app)
        return if (failed && runAttemptCount < 3) Result.retry() else Result.success()
    }

    companion object {
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "refresh", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<RefreshWorker>(30, TimeUnit.MINUTES).setConstraints(online).build(),
            )
        }

        fun now(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "refresh-now", ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<RefreshWorker>().setConstraints(online).build(),
            )
        }
    }
}
