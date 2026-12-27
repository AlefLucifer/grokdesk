package ir.morvarid.desk.scrape

import android.content.Context
import android.util.Log
import ir.morvarid.desk.core.AreaRule
import ir.morvarid.desk.core.TextNorm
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

    /**
     * Query plan, most specific first, so a project never gets crawled as its district:
     * 1. «project + locality» for every preset rule («رونیکا پالاس نگین پیروزی»)
     * 2. the project name alone — one cheap call that catches all branches of a brand
     * 3. locality + «آماده» for zones watched only for ready units
     * 4. the area name and its best keyword, for hand-added rules
     */
    private fun buildQueries(areas: List<AreaEntity>): List<String> {
        val out = LinkedHashSet<String>()

        fun push(text: String): Boolean {
            val q = text.trim().replace(Regex("\\s+"), " ")
            if (q.length < 4) return true
            out += q
            return out.size < MAX_QUERIES
        }

        areas.forEach { area ->
            val project = AreaRule.headline(area.project)
            val locality = AreaRule.headline(area.locality)
            val combo = listOf(project, locality).filter { it.isNotBlank() }.joinToString(" ")
            if (combo.isNotBlank() && !push(combo)) return out.toList()
        }
        areas.map { AreaRule.headline(it.project) }.distinct().forEach { if (!push(it)) return out.toList() }
        areas.filter { it.onlyReady }.map { AreaRule.headline(it.locality) }
            .filter { it.isNotBlank() }.distinct()
            .forEach { if (!push("$it آماده")) return out.toList() }
        areas.forEach { area ->
            if (!push(area.name)) return out.toList()
            val best = TextNorm.keywordsFromJson(area.keywords).maxByOrNull { it.length }
            if (best != null && !push(best)) return out.toList()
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
