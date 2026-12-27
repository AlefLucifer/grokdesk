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
        // Devices that installed the first release have the preset areas but no match rules;
        // push the precise project rules in without touching the user's own areas.
        applyPresetRules(container)

        if (current.sampleData) {
            val byName = container.areaRepository.all().associateBy { it.name }
            SeedData.sampleListings().forEach { sample ->
                val area = byName[sample.areaName]
                container.listingRepository.upsert(sample.copy(areaId = area?.id))
            }
        }
    }

    /**
     * Writes the strict match rules onto preset areas that were created by an earlier
     * release (they only had keywords back then). Matched by name first, then by sort
     * order, so a renamed preset still gets its rule.
     */
    suspend fun applyPresetRules(container: AppContainer) {
        val rows = container.areaRepository.all()
        SeedData.areas().forEach { preset ->
            val row = rows.firstOrNull { it.name == preset.name }
                ?: rows.firstOrNull { it.isPreset && it.sortOrder == preset.sortOrder }
                ?: return@forEach
            if (row.project == preset.project && row.locality == preset.locality &&
                row.onlyReady == preset.onlyReady
            ) return@forEach
            container.areaRepository.update(
                row.copy(
                    project = preset.project,
                    locality = preset.locality,
                    onlyReady = preset.onlyReady,
                    keywords = preset.keywords
                )
            )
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
