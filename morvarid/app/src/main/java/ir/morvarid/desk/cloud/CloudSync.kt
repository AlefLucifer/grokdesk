package ir.morvarid.desk.cloud

import android.content.Context
import android.util.Log
import ir.morvarid.desk.BuildConfig
import ir.morvarid.desk.MorvaridApp
import ir.morvarid.desk.data.repo.AreaRepository
import ir.morvarid.desk.data.repo.CrmRepository
import ir.morvarid.desk.data.repo.ListingRepository
import ir.morvarid.desk.data.repo.SyncStore
import ir.morvarid.desk.data.repo.SyncSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Push-only sync into the Supabase project. The publishable key is embedded at build
 * time, so only the tables with permissive anon policies are reachable — and those
 * carry no personal data beyond what the consultant typed.
 */
class CloudSync(
    private val context: Context,
    private val store: SyncStore,
    private val areaRepository: AreaRepository,
    private val listingRepository: ListingRepository,
    private val crmRepository: CrmRepository
) {
    private val url = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val key = BuildConfig.SUPABASE_KEY
    private val client = ir.morvarid.desk.scrape.ScrapeHttp.client
    private val jsonMedia = "application/json".toMediaType()

    val enabled: Boolean get() = url.isNotBlank() && key.isNotBlank()

    suspend fun syncNow(): SyncSummary = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext SyncSummary(error = "Supabase پیکربندی نشده است")
        var areas = 0
        var listings = 0
        var customers = 0
        try {
            areas = push("morvarid_areas", areaJson())
            listings = push("morvarid_listings", listingJson())
            customers = push("morvarid_customers", customerJson())
            store.markSynced(System.currentTimeMillis())
            SyncSummary(areas = areas, listings = listings, customers = customers)
        } catch (e: Exception) {
            Log.w(TAG, "sync failed: ${e.message}")
            SyncSummary(areas = areas, listings = listings, customers = customers, error = e.message)
        }
    }

    private suspend fun areaJson(): JSONArray {
        val arr = JSONArray()
        areaRepository.all().forEach { a ->
            arr.put(
                JSONObject()
                    .put("local_id", a.id)
                    .put("name", a.name)
                    .put("keywords", JSONArray(ir.morvarid.desk.core.TextNorm.keywordsFromJson(a.keywords)))
                    .put("is_active", a.isActive)
                    .put("sort_order", a.sortOrder)
            )
        }
        return arr
    }

    private suspend fun listingJson(): JSONArray {
        val arr = JSONArray()
        listingRepository.all().forEach { l ->
            arr.put(
                JSONObject()
                    .put("local_id", l.id)
                    .put("source", l.source)
                    .put("source_id", l.sourceId)
                    .put("title", l.title)
                    .put("area_name", l.areaName)
                    .put("price_total", l.priceTotal ?: JSONObject.NULL)
                    .put("price_per_meter", l.pricePerMeter ?: JSONObject.NULL)
                    .put("meter", l.meter ?: JSONObject.NULL)
                    .put("rooms", l.rooms ?: JSONObject.NULL)
                    .put("is_buyer_request", l.isBuyerRequest)
                    .put("is_pre_sale", l.isPreSale)
                    .put("url", l.url ?: JSONObject.NULL)
                    .put("image_url", l.imageUrl ?: JSONObject.NULL)
                    .put("first_seen", l.firstSeen)
                    .put("last_seen", l.lastSeen)
            )
        }
        return arr
    }

    private suspend fun customerJson(): JSONArray {
        val arr = JSONArray()
        crmRepository.customers().forEach { c ->
            arr.put(
                JSONObject()
                    .put("local_id", c.id)
                    .put("name", c.name)
                    .put("phone", c.phone)
                    .put("type", c.type)
                    .put("area_name", c.areaName)
                    .put("notes", c.notes)
                    .put("status", c.status)
                    .put("updated_at", c.updatedAt)
            )
        }
        return arr
    }

    private fun push(table: String, rows: JSONArray): Int {
        if (rows.length() == 0) return 0
        // Upsert in chunks; PostgREST needs a unique constraint on the conflict column.
        var sent = 0
        for (i in 0 until rows.length() step 200) {
            val end = minOf(i + 200, rows.length())
            val chunk = JSONArray()
            for (j in i until end) chunk.put(rows.getJSONObject(j))
            val body = chunk.toString().toRequestBody(jsonMedia)
            val request = Request.Builder()
                .url("$url/rest/v1/$table?on_conflict=local_id")
                .header("apikey", key)
                .header("Authorization", "Bearer $key")
                .header("Content-Type", "application/json")
                .header("Prefer", "resolution=merge-duplicates,return=minimal")
                .post(body)
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("$table: HTTP ${response.code}")
                }
            }
            sent += end - i
        }
        return sent
    }

    companion object {
        private const val TAG = "CloudSync"
    }
}
