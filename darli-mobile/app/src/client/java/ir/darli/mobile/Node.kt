package ir.darli.mobile

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder

/**
 * یک کانفیگ. همان چیزی که در v2rayNG می‌چسبانید: `vless://…` یا `trojan://…`.
 *
 * نسخهٔ فارسیِ نام گره از `darli-panel/packages/darli-client/src/nodes.ts` منتقل
 * شده تا لیست گره‌ها در گوشی و در دسکتاپ یک چیز را نشان بدهد (برچسب‌های چینیِ
 * اشتراک‌های ایرانی اینجا هم به فارسی تبدیل می‌شوند).
 */
data class Node(
    val name: String,
    val protocol: String,          // vless | trojan
    val server: String,
    val port: Int,
    val credential: String,        // uuid برای vless، رمز برای trojan
    val network: String,           // ws | xhttp | grpc …
    val path: String,
    val host: String,              // Host header
    val sni: String,
    val security: String,          // tls | none | reality
    val flow: String,
    val raw: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("protocol", protocol)
        put("server", server)
        put("port", port)
        put("credential", credential)
        put("network", network)
        put("path", path)
        put("host", host)
        put("sni", sni)
        put("security", security)
        put("flow", flow)
        put("raw", raw)
    }

    /** برچسب کوتاه برای نوار وضعیت: «پروتکل/ترنسپورت» */
    fun transportLabel(): String {
        val sec = if (security == "none") "" else "+$security"
        return "$protocol/${network.lowercase()}$sec"
    }

    companion object {
        private val LINK_HEAD = Regex("^(vless|trojan|ss|hysteria2|tuic)://", RegexOption.IGNORE_CASE)
        private val CJK = Regex("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\p{IsHangul}]")

        fun fromJson(value: JSONObject): Node = Node(
            name = value.optString("name", ""),
            protocol = value.optString("protocol", "vless"),
            server = value.optString("server", ""),
            port = value.optInt("port", 443),
            credential = value.optString("credential", ""),
            network = value.optString("network", "ws"),
            path = value.optString("path", "/"),
            host = value.optString("host", ""),
            sni = value.optString("sni", ""),
            security = value.optString("security", "tls"),
            flow = value.optString("flow", ""),
            raw = value.optString("raw", "")
        )

        /**
         * یک خط را به گره تبدیل می‌کند؛ `null` یعنی این خط کانفیگ نیست
         * (خط‌های نامعتبر در اشتراک نباید کل لیست را باطل کنند).
         */
        fun parse(line: String): Node? {
            val text = line.trim()
            if (!LINK_HEAD.matches(text)) return null
            val hash = text.indexOf('#')
            val body = if (hash >= 0) text.substring(0, hash) else text
            val label = if (hash >= 0) decode(text.substring(hash + 1)) else ""
            val scheme = (Regex("^([a-z0-9]+)://", RegexOption.IGNORE_CASE).find(body)?.groupValues?.get(1) ?: "").lowercase()
            val queryStart = body.indexOf('?')
            val head = if (queryStart >= 0) body.substring(0, queryStart) else body
            val query = if (queryStart >= 0) parseQuery(body.substring(queryStart + 1)) else emptyMap()

            // آخرین @ مرز اعتبارنامه است: رمزهای trojan می‌توانند خودشان @ داشته باشند
            val withoutScheme = head.substring(head.indexOf("://") + 3)
            val at = withoutScheme.lastIndexOf('@')
            val credential = if (at >= 0) withoutScheme.substring(0, at) else ""
            val authority = if (at >= 0) withoutScheme.substring(at + 1) else withoutScheme
            val server: String
            val port: Int
            when {
                authority.startsWith("[") -> {
                    val close = authority.indexOf(']')
                    server = authority.substring(1, if (close > 0) close else authority.length)
                    port = authority.substring(if (close > 0) close + 1 else authority.length).removePrefix(":").toIntOrNull() ?: 443
                }
                authority.lastIndexOf(':') >= 0 -> {
                    val cut = authority.lastIndexOf(':')
                    server = authority.substring(0, cut)
                    port = authority.substring(cut + 1).toIntOrNull() ?: 443
                }
                else -> {
                    server = authority
                    port = 443
                }
            }
            if (server.isEmpty() || credential.isEmpty()) return null
            if (scheme != "vless" && scheme != "trojan") return null

            return Node(
                name = if (label.isBlank()) "$server:$port" else label,
                protocol = scheme,
                server = server,
                port = port,
                credential = credential,
                network = (query["type"] ?: query["network"] ?: "ws").lowercase(),
                path = query["path"] ?: "/",
                host = query["host"] ?: "",
                sni = query["sni"] ?: query["peer"] ?: "",
                security = (query["security"] ?: "none").lowercase(),
                flow = query["flow"] ?: "",
                raw = text
            )
        }

        /**
         * متن اشتراک را به لیست گره تبدیل می‌کند. سه شکل رایج را می‌پذیرد:
         * لینک‌های base64، لینک‌های خام خط‌به‌خط، و JSON سینگ‌باکس/کلاش (عمداً
         * سطحی — فقط برای فهرست کردن و تست تأخیر).
         */
        fun fromSubscription(text: String): List<Node> {
            val out = ArrayList<Node>()
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return out

            // base64 لینک‌ها
            val compact = trimmed.replace("\\s".toRegex(), "")
            if (compact.length % 4 == 0 && !trimmed.contains("://") && Regex("^[A-Za-z0-9+/=]+$").matches(compact)) {
                val decoded = try {
                    String(Base64.decode(compact, Base64.DEFAULT), Charsets.UTF_8)
                } catch (error: Exception) {
                    ""
                }
                if (decoded.contains("://")) return fromSubscription(decoded)
            }

            if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                out.addAll(fromJsonPayload(trimmed))
                if (out.isNotEmpty()) return out
            }

            for (line in trimmed.split("\n")) parse(line)?.let { out.add(it) }
            return out
        }

        private fun fromJsonPayload(text: String): List<Node> {
            val out = ArrayList<Node>()
            try {
                val items: JSONArray = if (text.trimStart().startsWith("[")) JSONArray(text) else JSONObject(text).optJSONArray("outbounds") ?: JSONArray()
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    val type = item.optString("type", item.optString("protocol", ""))
                    if (type != "vless" && type != "trojan") continue
                    val server = item.optString("server", "")
                    val port = item.optInt("port", 443)
                    val opts = item.optJSONObject("opts") ?: JSONObject()
                    val uuid = item.optString("uuid", item.optString("password", ""))
                    val link = if (type == "vless") {
                        "vless://$uuid@$server:$port?type=${opts.optString("transport", "ws")}" +
                            "&path=${opts.optString("path", "/")}&security=${opts.optString("tls", "")}" +
                            "&sni=${opts.optString("host", "")}&encryption=none#${item.optString("tag", server)}"
                    } else {
                        "trojan://$uuid@$server:$port?type=${opts.optString("transport", "ws")}" +
                            "&path=${opts.optString("path", "/")}&security=${opts.optString("tls", "tls")}" +
                            "&sni=${opts.optString("host", "")}#${item.optString("tag", server)}"
                    }
                    parse(link)?.let { out.add(it) }
                }
            } catch (error: Exception) {
                // اشتراک خراب = لیست خالی، نه کرش
            }
            return out
        }

        private fun parseQuery(search: String): Map<String, String> {
            val out = HashMap<String, String>()
            for (pair in search.split("&")) {
                if (pair.isEmpty()) continue
                val eq = pair.indexOf('=')
                if (eq < 0) out[decode(pair)] = ""
                else out[decode(pair.substring(0, eq))] = decode(pair.substring(eq + 1))
            }
            return out
        }

        private fun decode(value: String): String = try {
            URLDecoder.decode(value, "UTF-8")
        } catch (error: Exception) {
            value
        }
    }
}
