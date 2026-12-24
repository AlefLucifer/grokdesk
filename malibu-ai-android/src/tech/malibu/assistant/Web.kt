package tech.malibu.assistant

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.regex.Pattern

/** Raw HTTP + web search + HTML→text (no external libraries). */
object Web {

    val UA =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    class Resp(val code: Int, val body: ByteArray, val headers: Map<String, String>) {
        fun text(): String = String(body, Charsets.UTF_8)
    }

    fun request(
        method: String,
        url: String,
        key: String? = null,
        body: ByteArray? = null,
        contentType: String? = null,
        extra: Map<String, String>? = null,
        connectTimeout: Int = 20_000,
        readTimeout: Int = 60_000
    ): Resp {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = connectTimeout
        c.readTimeout = readTimeout
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept", "*/*")
        if (key != null) c.setRequestProperty("Authorization", "Bearer $key")
        if (contentType != null) c.setRequestProperty("Content-Type", contentType)
        extra?.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (body != null) {
            c.doOutput = true
            c.outputStream.use { it.write(body) }
        }
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else (c.errorStream ?: c.inputStream)
        val out = ByteArrayOutputStream()
        try {
            stream?.use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                }
            }
        } catch (_: Exception) {
        }
        val headers = HashMap<String, String>()
        try {
            c.headerFields?.forEach { (k, vs) ->
                if (k != null && vs != null && vs.isNotEmpty()) headers[k.lowercase()] = vs[0]
            }
        } catch (_: Exception) {
        }
        try {
            c.disconnect()
        } catch (_: Exception) {
        }
        return Resp(code, out.toByteArray(), headers)
    }

    fun get(url: String, key: String? = null): Resp = request("GET", url, key)

    fun postJson(url: String, key: String?, json: String): Resp =
        request("POST", url, key, json.toByteArray(Charsets.UTF_8), "application/json")

    // ---------------- search ----------------

    data class Hit(val title: String, val url: String, val snippet: String)

    fun search(engine: String, query: String, max: Int = 6): List<Hit> =
        try {
            when (engine.lowercase()) {
                "bing" -> searchBing(query, max)
                else -> searchDdg(query, max)
            }
        } catch (e: Exception) {
            // fallback to the other engine
            try {
                if (engine.lowercase() == "bing") searchDdg(query, max) else searchBing(query, max)
            } catch (_: Exception) {
                emptyList()
            }
        }

    private fun searchDdg(query: String, max: Int): List<Hit> {
        val body = "q=" + URLEncoder.encode(query, "UTF-8") + "&kl=ir-fa"
        val r = request(
            "POST", "https://html.duckduckgo.com/html/",
            body = body.toByteArray(Charsets.UTF_8),
            contentType = "application/x-www-form-urlencoded"
        )
        val html = r.text()
        val hits = mutableListOf<Hit>()
        val linkRe = Pattern.compile(
            """<a[^>]*class="result__a"[^>]*href="([^"]+)"[^>]*>([\s\S]*?)</a>""",
            Pattern.CASE_INSENSITIVE
        )
        val snipRe = Pattern.compile(
            """class="result__snippet"[^>]*>([\s\S]*?)</a>""",
            Pattern.CASE_INSENSITIVE
        )
        val lm = linkRe.matcher(html)
        val snippets = mutableListOf<String>()
        val sm = snipRe.matcher(html)
        while (sm.find()) snippets.add(htmlToText(sm.group(1)))
        var i = 0
        while (lm.find() && i < max) {
            var u = unescapeHtml(lm.group(1))
            // decode uddg redirect
            val m = Pattern.compile("uddg=([^&]+)").matcher(u)
            if (m.find()) u = java.net.URLDecoder.decode(m.group(1), "UTF-8")
            if (!u.startsWith("http")) { i++; continue }
            val title = htmlToText(lm.group(2))
            val snip = snippets.getOrElse(i) { "" }
            hits.add(Hit(title, u, snip))
            i++
        }
        return hits
    }

    private fun searchBing(query: String, max: Int): List<Hit> {
        val url = "https://www.bing.com/search?q=" + URLEncoder.encode(query, "UTF-8") + "&count=$max"
        val html = get(url).text()
        val hits = mutableListOf<Hit>()
        val blockRe = Pattern.compile(
            """<li class="b_algo"[\s\S]*?<h2><a[^>]*href="([^"]+)"[^>]*>([\s\S]*?)</a>[\s\S]*?(?:<p[^>]*>([\s\S]*?)</p>)?[\s\S]*?</li>""",
            Pattern.CASE_INSENSITIVE
        )
        val m = blockRe.matcher(html)
        while (m.find() && hits.size < max) {
            hits.add(
                Hit(
                    htmlToText(m.group(2)),
                    unescapeHtml(m.group(1)),
                    htmlToText(m.group(3) ?: "")
                )
            )
        }
        if (hits.isEmpty()) {
            // looser fallback
            val aRe = Pattern.compile("""<h2><a[^>]*href="(https?://[^"]+)"[^>]*>([\s\S]*?)</a></h2>""")
            val am = aRe.matcher(html)
            while (am.find() && hits.size < max) {
                val u = unescapeHtml(am.group(1))
                if (u.contains("bing.com")) continue
                hits.add(Hit(htmlToText(am.group(2)), u, ""))
            }
        }
        return hits
    }

    // ---------------- page fetch ----------------

    /** Fetches a URL and converts HTML to readable plain text (best effort). */
    fun fetchText(url: String, maxChars: Int = 12_000): String {
        val r = get(url)
        if (r.code !in 200..299) throw ApiException(r.code, "خطا ${r.code} در دریافت صفحه")
        var raw = r.text()
        // detect charset
        val cm = Pattern.compile("""charset=["']?([\w-]+)""", Pattern.CASE_INSENSITIVE).matcher(raw.take(2000))
        if (cm.find()) {
            try {
                raw = String(r.body, java.nio.charset.Charset.forName(cm.group(1)))
            } catch (_: Exception) {
            }
        }
        val text = if (raw.contains("<html", ignoreCase = true) || raw.contains("<body", ignoreCase = true))
            htmlToText(raw) else raw
        return text.take(maxChars)
    }

    fun htmlToText(html: String): String {
        var s = html
        s = Regex("""(?is)<(script|style|noscript|svg|head)[\s\S]*?</\1>""").replace(s, " ")
        s = Regex("""(?is)<br\s*/?>|</p>|</div>|</li>|</h[1-6]>|</tr>""").replace(s, "\n")
        s = Regex("""(?is)<li[^>]*>""").replace(s, "• ")
        s = Regex("""(?s)<[^>]+>""").replace(s, " ")
        s = unescapeHtml(s)
        s = Regex("""[ \t\u00A0]+""").replace(s, " ")
        s = Regex("""\n\s*\n\s*\n+""").replace(s, "\n\n")
        return s.trim()
    }

    fun unescapeHtml(s: String): String {
        var out = s
        out = out.replace("&nbsp;", " ").replace("&amp;", "&")
            .replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
            .replace("&#x27;", "'").replace("&hellip;", "…").replace("&mdash;", "—")
        // numeric entities
        val m = Pattern.compile("&#(\\d+);").matcher(out)
        val sb = StringBuilder()
        while (m.find()) {
            try {
                sb.append(String(Character.toChars(m.group(1).toInt())))
            } catch (_: Exception) {
                sb.append(m.group(0))
            }
            m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(sb.toString()))
            sb.setLength(0)
        }
        m.appendTail(sb)
        return sb.toString()
    }
}
