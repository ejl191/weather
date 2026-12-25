package com.ejl191.weather.alerts

import android.content.Context
import androidx.work.*
import com.ejl191.weather.WeatherApp
import com.ejl191.weather.core.AlertPlanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

/** Looks for new weather alerts while the app is closed. Scheduled only while the user has notices turned on. */
class AlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = oneAtATime.withLock {
        val app = applicationContext as WeatherApp
        val saved = app.store.saved.value
        if (!saved.notices) return@withLock Result.success()
        val found = saved.watched.associateWith { place ->
            try {
                app.repository.alerts(place)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        val now = System.currentTimeMillis() / 1000
        val notifier = AlertNotifier(app)
        // While Android blocks notifications, remember nothing, so alerts still appear once it is allowed.
        if (!notifier.allowed()) return@withLock Result.success()
        val plan = AlertPlanner.plan(found, app.store.noticed(), saved.noticeLevel, now)
        notifier.show(plan, now)
        app.store.putNoticed(plan.noticed)
        if (found.values.none { it == null }) {
            app.store.update { it.copy(noticesCheckedAt = now) }
            Result.success()
        } else if (runAttemptCount < 3) Result.retry() else Result.success()
    }

    companion object {
        private val oneAtATime = Mutex()
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Starts or stops the checks to match the setting. */
        fun sync(context: Context, on: Boolean) {
            val work = WorkManager.getInstance(context)
            if (!on) {
                work.cancelUniqueWork("alerts")
                return
            }
            // Fifteen minutes is the shortest interval Android allows.
            work.enqueueUniquePeriodicWork(
                "alerts", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<AlertWorker>(15, TimeUnit.MINUTES).setConstraints(online).build(),
            )
        }

        fun now(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "alerts-now", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<AlertWorker>().setConstraints(online).build(),
            )
        }
    }
}
