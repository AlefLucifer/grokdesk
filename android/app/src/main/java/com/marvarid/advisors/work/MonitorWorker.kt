package com.marvarid.advisors.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.marvarid.advisors.MarvaridApp
import com.marvarid.advisors.data.Ingest
import com.marvarid.advisors.feed.JsonFeedSource
import com.marvarid.advisors.notify.Notifications
import java.util.concurrent.TimeUnit

/**
 * Polls every configured feed, stores new ads without duplicates and raises
 * an alert for each new personal ad.
 *
 * WorkManager's periodic floor is 15 minutes; a 5-minute cadence is achieved by
 * the in-app foreground poll (while the app is open) plus exact reminders via AlarmManager.
 * WorkManager reschedules itself after reboot, so no BOOT_COMPLETED handler is needed.
 */
class MonitorWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as MarvaridApp
        val repo = app.repository
        val feeds = repo.current.feedUrls
        if (feeds.isEmpty()) return Result.success()

        var anyFailure = false
        for (url in feeds) {
            val items = try {
                JsonFeedSource(url).fetch()
            } catch (e: Exception) {
                anyFailure = true
                continue
            }
            val outcome = Ingest.ingest(repo.current, items, System.currentTimeMillis(), repo::newId)
            repo.update { outcome.state }
            outcome.newPersonal.forEach { Notifications.notifyPersonalListing(applicationContext, it) }
        }
        return if (anyFailure) Result.retry() else Result.success()
    }

    companion object {
        private const val PERIODIC_NAME = "marvarid-monitor-periodic"
        private const val ONCE_NAME = "marvarid-monitor-initial"

        private fun constraints() = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        /** Full sweep right after the first launch, then the recurring 24/7 schedule. */
        fun schedule(context: Context) {
            val wm = WorkManager.getInstance(context)
            wm.enqueueUniquePeriodicWork(
                PERIODIC_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<MonitorWorker>(15, TimeUnit.MINUTES)
                    .setConstraints(constraints())
                    .build(),
            )
        }

        fun runNow(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                ONCE_NAME,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<MonitorWorker>()
                    .setConstraints(constraints())
                    .build(),
            )
        }
    }
}
