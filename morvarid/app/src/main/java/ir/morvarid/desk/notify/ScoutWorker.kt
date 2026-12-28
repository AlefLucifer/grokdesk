package ir.morvarid.desk.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import ir.morvarid.desk.MorvaridApp
import ir.morvarid.desk.scrape.ScrapeEngine
import kotlinx.coroutines.flow.first

/** WorkManager safety net for devices that kill the foreground service. */
class ScoutWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as? MorvaridApp)?.container ?: return Result.success()
        val settings = container.settings.flow.first()
        if (!settings.scoutEnabled) return Result.success()
        return try {
            val engine = ScrapeEngine(
                context = applicationContext,
                settings = container.settings,
                areaRepository = container.areaRepository,
                listingRepository = container.listingRepository,
                notifier = container.notifier
            )
            engine.runOnce()
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
