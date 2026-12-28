package ir.morvarid.desk.scrape

import ir.morvarid.desk.core.TextNorm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import okhttp3.Request
import okhttp3.Response

/**
 * Sheypoor's public web-app API (the same JSON the site's own search page calls).
 *
 * GET https://www.sheypoor.com/api/v10.0.0/search/{city}/real-estate?q=...&p=1
 * Accept: application/vnd.api+json
 */
class SheypoorScraper(
    private val client: okhttp3.OkHttpClient = ScrapeHttp.client
) {

    private val categories = listOf("real-estate", "real-estate-services")

    suspend fun search(city: String, query: String, page: Int = 1): List<ScrapedListing> =
        withContext(Dispatchers.IO) {
            val out = mutableListOf<ScrapedListing>()
            for (category in categories) {
                out += runCatching { get(city, category, query, page) }.getOrDefault(emptyList())
            }
            out
        }

    private fun get(city: String, category: String, query: String, page: Int): List<ScrapedListing> {
        val url = "https://www.sheypoor.com/api/v10.0.0/search/$city/$category" +
            "?q=" + android.net.Uri.encode(query) +
            "&p=$page"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", ScrapeHttp.UA)
            .header("Accept", "application/vnd.api+json")
            .header("Accept-Language", "fa-IR,fa;q=0.9,en;q=0.8")
            .header("sec-fetch-dest", "empty")
            .header("sec-fetch-mode", "cors")
            .get()
            .build()

        client.newCall(request).execute().use { response: Response ->
            if (!response.isSuccessful) return emptyList()
            val text = response.body?.string().orEmpty()
            if (text.startsWith("<")) return emptyList()
            return parse(text, category)
        }
    }

    private fun parse(text: String, category: String): List<ScrapedListing> {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
        val data = root.optJSONArray("data") ?: return emptyList()
        val out = mutableListOf<ScrapedListing>()
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            // Showcase blocks wrap their cards in an items[] array.
            val nested = item.optJSONArray("items")
            if (nested != null) {
                for (j in 0 until nested.length()) {
                    val inner = nested.optJSONObject(j) ?: continue
                    parseCard(inner, category)?.let { out += it }
                }
            }
            parseCard(item, category)?.let { out += it }
        }
        return out
    }

    private fun parseCard(item: JSONObject, category: String): ScrapedListing? {
        val id = item.optString("id").trim()
        val attrs = item.optJSONObject("attributes") ?: return null
        if (id.isBlank()) return null
        val title = attrs.optString("title").trim()
        if (title.isBlank()) return null

        var price: Long? = null
        val priceList = attrs.optJSONArray("price")
        if (priceList != null) {
            for (i in 0 until priceList.length()) {
                val p = priceList.optJSONObject(i) ?: continue
                val amount = p.optString("amount")
                val label = p.optString("label")
                val parsed = TextNorm.parseToman(amount)
                if (parsed != null) {
                    price = parsed
                    break
                }
                if (label.isNotBlank() && price == null) {
                    price = TextNorm.parseToman(label)
                }
            }
        }

        var meter: Int? = null
        var rooms: Int? = null
        var year: Int? = null
        var floor: String? = null
        val full = attrs.optJSONArray("fullAttributes")
        if (full != null) {
            for (i in 0 until full.length()) {
                val f = full.optJSONObject(i) ?: continue
                val key = TextNorm.fold(f.optString("key"))
                val value = f.optString("value")
                when {
                    key.contains("متر") || key.contains("متراژ") -> {
                        TextNorm.digits(value).toIntOrNull()?.let { v ->
                            if (v in 20..2000) meter = v
                        }
                    }
                    key.contains("اتاق") || key.contains("خواب") -> {
                        TextNorm.digits(value).toIntOrNull()?.let { v ->
                            if (v in 0..10) rooms = v
                        }
                    }
                    key.contains("سال") -> {
                        TextNorm.digits(value).toIntOrNull()?.let { v ->
                            if (v in 1300..1500 || v in 1900..2100) year = v
                        }
                    }
                    key.contains("طبقه") -> floor = value.ifBlank { null }
                }
            }
        }
        if (meter == null) meter = DivarScraper.meterFrom(title)
        if (rooms == null) rooms = DivarScraper.roomsFrom(title)

        val cats = attrs.optJSONArray("categories")
        val categoryNames = StringBuilder()
        if (cats != null) {
            for (i in 0 until cats.length()) {
                cats.optJSONObject(i)?.optString("name")?.let { categoryNames.append(it).append(' ') }
            }
        }

        val phoneRaw = attrs.optString("telephone")
        val phone = if (phoneRaw.isBlank() || phoneRaw.contains('X') || phoneRaw.contains('x')) null
        else TextNorm.extractPhone(phoneRaw)

        val thumbs = attrs.optJSONObject("images")?.optJSONObject("thumbnails")
        val image = thumbs?.optString("landscape")?.ifBlank { null }
            ?: thumbs?.optString("round")?.ifBlank { null }

        val isPreSale = category == "real-estate-services" ||
            title.contains("پیش فروش") || title.contains("پیشفروش") ||
            categoryNames.contains("پیش فروش")

        return ScrapedListing(
            source = "sheypoor",
            sourceId = id,
            title = title,
            description = title,
            priceTotal = price,
            meter = meter,
            rooms = rooms,
            yearBuilt = year,
            floor = floor,
            isBuyerRequest = title.contains("درخواست خرید") || title.contains("خریدار می‌خوام") ||
                title.contains("خریدار میخوام") || title.contains("درخواست خریدن"),
            isPreSale = isPreSale,
            phone = phone,
            url = attrs.optString("url").ifBlank { "https://www.sheypoor.com/v/$id" },
            imageUrl = image,
            district = attrs.optString("location").ifBlank { null },
            postedLabel = attrs.optString("timePassedLabel").ifBlank { null }
        )
    }
}
