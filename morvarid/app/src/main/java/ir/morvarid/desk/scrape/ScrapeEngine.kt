package ir.morvarid.desk.scrape

import android.content.Context
import android.util.Log
import ir.morvarid.desk.data.db.AreaEntity
import ir.morvarid.desk.data.prefs.SettingsStore
import ir.morvarid.desk.data.repo.AreaRepository
import ir.morvarid.desk.data.repo.ListingRepository
import ir.morvarid.desk.data.repo.UpsertResult
import ir.morvarid.desk.notify.Notifier
import kotlinx.coroutines.delay

/**
 * Runs one scan: every active area, a couple of distinctive queries, both sites,
 * then de-duplicates, prices and stores whatever is new.
 */
class ScrapeEngine(
    private val context: Context,
    private val settings: SettingsStore,
    private val areaRepository: AreaRepository,
    private val listingRepository: ListingRepository,
    private val notifier: Notifier
) {
    private val divar = DivarScraper()
    private val sheypoor = SheypoorScraper()

    suspend fun runOnce(): ScrapeReport {
        val started = System.currentTimeMillis()
        val report = ScrapeReport()
        val areas = areaRepository.active()
        if (areas.isEmpty()) return report

        val city = "tehran"
        val queries = buildQueries(areas)
        val seen = HashSet<String>()
        val fetched = mutableListOf<ScrapedListing>()
        var errors = 0
        var requestCount = 0

        for (query in queries) {
            if (requestCount >= MAX_REQUESTS) break
            try {
                val divarRows = divar.search(query)
                requestCount++
                fetched += divarRows
                delay(PACE_MS)
            } catch (e: Exception) {
                errors++
                Log.w(TAG, "divar search failed for '$query': ${e.message}")
            }
            if (requestCount >= MAX_REQUESTS) break
            try {
                val sheypoorRows = sheypoor.search(city, query)
                requestCount++
                fetched += sheypoorRows
                delay(PACE_MS)
            } catch (e: Exception) {
                errors++
                Log.w(TAG, "sheypoor search failed for '$query': ${e.message}")
            }
        }

        // Buyer requests are a separate Divar endpoint; one pass, non-fatal.
        for (query in queries.take(MAX_BUYER_QUERIES)) {
            try {
                val rows = divar.searchRequests(query)
                requestCount++
                fetched += rows
                delay(PACE_MS)
            } catch (e: Exception) {
                errors++
                Log.w(TAG, "divar requests failed for '$query': ${e.message}")
            }
        }

        // De-duplicate by source + id, then store.
        val newListings = mutableListOf<ScrapedListing>()
        for (row in fetched) {
            val key = row.source + ":" + row.sourceId
            if (!seen.add(key)) continue
            try {
                val result = listingRepository.upsertScraped(row)
                if (result == UpsertResult.NEW) newListings += row
            } catch (e: Exception) {
                errors++
                Log.w(TAG, "store failed for $key: ${e.message}")
            }
        }

        val headlineArea = newListings.firstOrNull()
            ?.let { areaRepository.matchArea(it.title + " " + (it.district ?: ""))?.name }
        notifier.notifyNewListings(newListings, headlineArea)
        settings.setLastScrapeAt(System.currentTimeMillis())

        return report.copy(
            areasScanned = areas.size,
            queries = queries.size,
            fetched = seen.size,
            added = newListings.size,
            errors = errors,
            durationMs = System.currentTimeMillis() - started,
            newListings = newListings
        )
    }

    /** Area name first (best precision), then the most distinctive keywords. */
    private fun buildQueries(areas: List<AreaEntity>): List<String> {
        val out = LinkedHashSet<String>()
        for (area in areas) {
            val kws = ir.morvarid.desk.core.TextNorm.keywordsFromJson(area.keywords)
            val distinctive = kws.filter { it.length in 4..22 }
                .sortedByDescending { it.length }
                .take(2)
            val candidates = listOf(area.name) + distinctive
            for (c in candidates) {
                val q = c.trim()
                if (q.length >= 3) out += q
                if (out.size >= MAX_QUERIES) return out.toList()
            }
        }
        return out.toList()
    }

    companion object {
        private const val TAG = "ScrapeEngine"
        private const val PACE_MS = 650L
        private const val MAX_QUERIES = 18
        private const val MAX_REQUESTS = 42
        private const val MAX_BUYER_QUERIES = 8
    }
}
