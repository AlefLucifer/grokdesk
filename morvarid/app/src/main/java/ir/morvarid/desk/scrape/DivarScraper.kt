package ir.morvarid.desk.scrape

import ir.morvarid.desk.core.TextNorm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * Divar's public web search endpoint.
 *
 * POST https://api.divar.ir/v8/postlist/w/search
 * { "city_ids": ["1"], "search_data": { "form_data": { "data": { "category": ... } }, "query": "..." },
 *   "pagination_data": { "@type": "...PaginationData", "page": 1 } }
 *
 * Rows arrive on list_widgets[].data (title, token, Persian price lines, thumbnails).
 */
class DivarScraper(
    private val client: okhttp3.OkHttpClient = ScrapeHttp.client,
    private val cityId: String = "1"
) {

    private val jsonMedia = "application/json".toMediaType()

    suspend fun search(query: String, page: Int = 1): List<ScrapedListing> = withContext(Dispatchers.IO) {
        post("/v8/postlist/w/search", body(query, page), buyer = false)
    }

    /** Buyer requests live on a sibling endpoint; failures are non-fatal. */
    suspend fun searchRequests(query: String, page: Int = 1): List<ScrapedListing> = withContext(Dispatchers.IO) {
        runCatching { post("/v8/postlist/w/requests", body(query, page), buyer = true) }
            .getOrDefault(emptyList())
    }

    private fun body(query: String, page: Int): String {
        val data = JSONObject().apply {
            put("category", JSONObject().put("str", JSONObject().put("value", "real-estate")))
        }
        val searchData = JSONObject().apply {
            put("form_data", JSONObject().put("data", data))
            if (query.isNotBlank()) put("query", query)
        }
        val root = JSONObject().apply {
            put("city_ids", JSONArray().put(cityId))
            put("search_data", searchData)
            put(
                "pagination_data",
                JSONObject()
                    .put("@type", "type.googleapis.com/post_list.PaginationData")
                    .put("page", page)
            )
        }
        return root.toString()
    }

    private fun post(path: String, body: String, buyer: Boolean): List<ScrapedListing> {
        val request = Request.Builder()
            .url("https://api.divar.ir$path")
            .header("User-Agent", ScrapeHttp.UA)
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .header("Origin", "https://divar.ir")
            .header("Referer", "https://divar.ir/")
            .post(body.toRequestBody(jsonMedia))
            .build()

        client.newCall(request).execute().use { response: Response ->
            if (!response.isSuccessful) return emptyList()
            val text = response.body?.string().orEmpty()
            if (text.startsWith("<")) return emptyList()   // bot-check HTML
            return parse(text, buyer)
        }
    }

    private fun parse(text: String, buyer: Boolean): List<ScrapedListing> {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
        val widgets = root.optJSONArray("list_widgets") ?: return emptyList()
        val out = mutableListOf<ScrapedListing>()
        for (i in 0 until widgets.length()) {
            val widget = widgets.optJSONObject(i) ?: continue
            val type = widget.optString("widget_type")
            if (!type.contains("POST", ignoreCase = true)) continue
            val data = widget.optJSONObject("data") ?: continue
            val token = data.optString("token").ifBlank {
                data.optJSONObject("action")?.optJSONObject("payload")?.optString("token").orEmpty()
            }
            val title = data.optString("title").trim()
            if (token.isBlank() || title.isBlank()) continue

            val middle = data.optString("middle_description_text")
            val top = data.optString("top_description_text")
            val price = TextNorm.parseToman(middle) ?: TextNorm.parseToman(top)

            val district = data.optJSONObject("action")
                ?.optJSONObject("payload")
                ?.optJSONObject("web_info")
                ?.optString("district_persian")
                .orEmpty().ifBlank { null }

            out += ScrapedListing(
                source = "divar",
                sourceId = token,
                title = title,
                description = middle,
                priceTotal = price,
                meter = meterFrom(title),
                rooms = roomsFrom(title),
                isBuyerRequest = buyer,
                isPreSale = title.contains("پیش فروش") || title.contains("پیشفروش"),
                phone = TextNorm.extractPhone(data.optString("description_text")),
                url = "https://divar.ir/v/$token",
                imageUrl = data.optString("image_url").ifBlank { null },
                district = district,
                postedLabel = data.optString("bottom_description_text").ifBlank { null }
            )
        }
        return out
    }

    companion object {
        private val meterRegex = Regex("(\\d{1,4})\\s*(متر|متراژ)")
        private val roomRegex = Regex("(\\d{1,2})\\s*(خواب|اتاق)")

        fun meterFrom(text: String): Int? {
            val m = meterRegex.find(text) ?: return null
            val v = TextNorm.digits(m.groupValues[1]).toIntOrNull() ?: return null
            return if (v in 20..2000) v else null
        }

        fun roomsFrom(text: String): Int? {
            val m = roomRegex.find(text) ?: return null
            val v = TextNorm.digits(m.groupValues[1]).toIntOrNull() ?: return null
            return if (v in 0..10) v else null
        }
    }
}
