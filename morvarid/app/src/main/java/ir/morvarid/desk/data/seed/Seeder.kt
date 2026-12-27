package ir.morvarid.desk.data.seed

import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import ir.morvarid.desk.AppContainer
import ir.morvarid.desk.notify.ScoutWorker
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/** One-time bootstrap: preset areas, sample data, and the background worker. */
object Seeder {

    suspend fun seedIfNeeded(container: AppContainer) {
        val settings = container.settings
        val current = settings.flow.first()

        if (!current.seeded) {
            SeedData.areas().forEach { area -> container.areaRepository.addEntity(area) }
            settings.setSeeded(true)
        }

        if (current.sampleData) {
            val byName = container.areaRepository.all().associateBy { it.name }
            SeedData.sampleListings().forEach { sample ->
                val area = byName[sample.areaName]
                container.listingRepository.upsert(sample.copy(areaId = area?.id))
            }
        }
    }

    /** Re-inserts the sample set after the user wiped it. */
    suspend fun reloadSamples(container: AppContainer) {
        val byName = container.areaRepository.all().associateBy { it.name }
        SeedData.sampleListings().forEach { sample ->
            val area = byName[sample.areaName]
            container.listingRepository.upsert(sample.copy(areaId = area?.id))
        }
    }

    suspend fun clearSamples(container: AppContainer) {
        container.listingRepository.deleteSamples()
    }

    /**
     * WorkManager safety net. 15 minutes is the platform floor for periodic work;
     * the foreground service carries the 5-minute cycle the consultant asked for.
     */
    fun scheduleBackupWorker(container: AppContainer, intervalMin: Int) {
        val request = PeriodicWorkRequestBuilder<ScoutWorker>(
            intervalMin.coerceAtLeast(15).toLong(), TimeUnit.MINUTES
        ).build()
        WorkManager.getInstance(container.context).enqueueUniquePeriodicWork(
            "morvarid-scout-backup",
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun cancelBackupWorker(container: AppContainer) {
        WorkManager.getInstance(container.context).cancelUniqueWork("morvarid-scout-backup")
    }
}
