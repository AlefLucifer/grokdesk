package com.marvarid.advisors.feed

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.marvarid.advisors.domain.RawListing
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A source the monitor can poll. Implementations must not bypass the source's own access controls. */
interface ListingFeed {
    val label: String
    suspend fun fetch(): List<RawListing>
}

/**
 * Polls an HTTPS endpoint that returns a JSON array of
 * `{externalId, title, text, url, businessAccount}`. This is the generic, documented
 * integration point: an advisor's own export, a webhook relay, or a sanctioned API.
 */
class JsonFeedSource(private val endpoint: String, private val gson: Gson = Gson()) : ListingFeed {

    override val label: String get() = endpoint

    override suspend fun fetch(): List<RawListing> = withContext(Dispatchers.IO) {
        val url = URL(endpoint)
        require(url.protocol == "https" || url.protocol == "http") { "پروتکل پشتیبانی نمی‌شود" }
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/json")
            instanceFollowRedirects = false
        }
        try {
            check(conn.responseCode == 200) { "پاسخ نامعتبر از منبع: ${conn.responseCode}" }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val type = object : TypeToken<List<RawListing>>() {}.type
            gson.fromJson<List<RawListing>>(body, type).orEmpty()
                .filter { it.externalId.isNotBlank() && it.text.isNotBlank() }
                .take(500)
        } finally {
            conn.disconnect()
        }
    }
}
