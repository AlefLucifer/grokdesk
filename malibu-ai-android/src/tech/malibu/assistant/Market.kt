package tech.malibu.assistant

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Free market data (Kraken + CoinGecko) + signed orders (Binance / Kraken) + strategy engine. */
object Market {

    data class Candle(val time: Long, val o: Double, val h: Double, val l: Double, val c: Double, val v: Double)

    val SYMBOLS = linkedMapOf(
        "BTC" to "bitcoin", "ETH" to "ethereum", "SOL" to "solana",
        "XRP" to "ripple", "DOGE" to "dogecoin", "ADA" to "cardano",
        "BNB" to "binancecoin", "LINK" to "chainlink", "AVAX" to "avalanche-2"
    )

    private fun krakenPair(sym: String): String = when (sym) {
        "BTC" -> "XBTUSD"
        else -> sym + "USD"
    }

    // ---------------- public data ----------------

    /** Kraken OHLC — free, no key. interval minutes: 1,5,15,60,240,1440 */
    fun ohlc(symbol: String, intervalMin: Int, limit: Int = 120): List<Candle> {
        val url = "https://api.kraken.com/0/public/OHLC?pair=" +
            URLEncoder.encode(krakenPair(symbol), "UTF-8") + "&interval=$intervalMin"
        val r = Web.get(url)
        if (r.code !in 200..299) throw ApiException(r.code, "خطا در دریافت OHLC (${r.code})")
        val o = JSONObject(r.text())
        if (o.optInt("error", 0) != 0 && o.has("error")) {
            val err = o.optJSONArray("error")
            if (err != null && err.length() > 0) throw ApiException(502, "Kraken: ${err.getString(0)}")
        }
        val result = o.optJSONObject("result") ?: throw ApiException(502, "پاسخ نامعتبر Kraken")
        val key = result.keys().asSequence().firstOrNull { it != "last" }
            ?: throw ApiException(502, "داده‌ای برنگشت")
        val arr = result.optJSONArray(key) ?: throw ApiException(502, "آرایه OHLC خالی")
        val out = mutableListOf<Candle>()
        var i = 0
        while (i < arr.length() && out.size < limit) {
            val row = arr.optJSONArray(i) ?: break
            out.add(
                Candle(
                    row.getLong(0), row.getDouble(1), row.getDouble(2),
                    row.getDouble(3), row.getDouble(4), row.optDouble(5, 0.0)
                )
            )
            i++
        }
        return out
    }

    /** CoinGecko simple price — free, no key. */
    fun prices(): Map<String, Pair<Double, Double>> {
        val ids = SYMBOLS.values.joinToString(",")
        val url = "https://api.coingecko.com/api/v3/simple/price?ids=$ids&vs_currencies=usd&include_24hr_change=true"
        val r = Web.get(url)
        if (r.code !in 200..299) throw ApiException(r.code, "خطا در دریافت قیمت‌ها (${r.code})")
        val o = JSONObject(r.text())
        val out = LinkedHashMap<String, Pair<Double, Double>>()
        for ((sym, id) in SYMBOLS) {
            val coin = o.optJSONObject(id) ?: continue
            val price = coin.optDouble("usd", 0.0)
            val ch = coin.optDouble("usd_24h_change", 0.0)
            out[sym] = price to ch
        }
        return out
    }

    /** Kraken ticker last price for a pair. */
    fun lastPrice(symbol: String): Double {
        val r = Web.get("https://api.kraken.com/0/public/Ticker?pair=" + krakenPair(symbol))
        val o = JSONObject(r.text())
        val result = o.optJSONObject("result") ?: return 0.0
        val key = result.keys().asSequence().firstOrNull { it != "last" } ?: return 0.0
        val arr = result.optJSONArray(key)?.optJSONArray(0) ?: return 0.0
        return arr.optDouble(0, 0.0)
    }

    // ---------------- indicators ----------------

    fun sma(values: List<Double>, period: Int): List<Double> {
        val out = MutableList(values.size) { Double.NaN }
        if (values.size < period) return out
        var sum = 0.0
        for (i in 0 until values.size) {
            sum += values[i]
            if (i >= period) sum -= values[i - period]
            if (i >= period - 1) out[i] = sum / period
        }
        return out
    }

    /** Wilder RSI */
    fun rsi(closes: List<Double>, period: Int = 14): List<Double> {
        val out = MutableList(closes.size) { Double.NaN }
        if (closes.size <= period) return out
        var gain = 0.0
        var loss = 0.0
        for (i in 1..period) {
            val d = closes[i] - closes[i - 1]
            if (d >= 0) gain += d else loss -= d
        }
        gain /= period
        loss /= period
        out[period] = if (loss == 0.0) 100.0 else 100.0 - 100.0 / (1 + gain / loss)
        for (i in period + 1 until closes.size) {
            val d = closes[i] - closes[i - 1]
            val g = if (d > 0) d else 0.0
            val l = if (d < 0) -d else 0.0
            gain = (gain * (period - 1) + g) / period
            loss = (loss * (period - 1) + l) / period
            out[i] = if (loss == 0.0) 100.0 else 100.0 - 100.0 / (1 + gain / loss)
        }
        return out
    }

    // ---------------- signing ----------------

    private fun hmacHex(secret: String, data: String, algo: String): String {
        val mac = Mac.getInstance(algo)
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), algo))
        val raw = mac.doFinal(data.toByteArray(Charsets.UTF_8))
        return raw.joinToString("") { String.format(Locale.US, "%02x", it) }
    }

    private fun hmacB64(secret: String, data: ByteArray, algo: String): String {
        val mac = Mac.getInstance(algo)
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), algo))
        val raw = mac.doFinal(data)
        return android.util.Base64.encodeToString(raw, android.util.Base64.NO_WRAP)
    }

    private fun sha256Hex(data: String): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        return md.digest(data.toByteArray()).joinToString("") { String.format(Locale.US, "%02x", it) }
    }

    // ---------------- private: Binance ----------------

    fun binanceRequest(
        key: String,
        secret: String,
        method: String,
        path: String,
        params: Map<String, String>
    ): JSONObject {
        val nonce = System.currentTimeMillis().toString()
        val qs = (params + ("timestamp" to nonce)).entries.joinToString("&") {
            URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
        }
        val signature = hmacHex(secret, qs, "HmacSHA256")
        val url = "https://api.binance.com$path?$qs&signature=$signature"
        val r = Web.request(method, url, key, connectTimeout = 15_000, readTimeout = 30_000)
        if (r.code !in 200..299) throw ApiException(r.code, binanceErr(r.text()))
        return JSONObject(r.text())
    }

    private fun binanceErr(body: String): String = try {
        val o = JSONObject(body)
        val code = o.optInt("code", 0)
        val msg = o.optString("msg", body.take(140))
        "Binance [$code]: $msg"
    } catch (_: Exception) {
        "Binance: " + body.take(140)
    }

    // ---------------- private: Kraken ----------------

    fun krakenRequest(key: String, secret: String, path: String, params: Map<String, String>): JSONObject {
        val nonce = (System.currentTimeMillis() * 1000).toString()
        val post = (params + ("nonce" to nonce)).entries.joinToString("&") {
            URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
        }
        val message = (path + sha256Hex(post)).toByteArray()
        val sign = hmacB64(secret, message, "HmacSHA512")
        val r = Web.request(
            "POST", "https://api.kraken.com$path", null,
            post.toByteArray(Charsets.UTF_8), "application/x-www-form-urlencoded",
            extra = mapOf("API-Key" to key, "API-Sign" to sign)
        )
        if (r.code !in 200..299) throw ApiException(r.code, "Kraken HTTP ${r.code}")
        val o = JSONObject(r.text())
        val err = o.optJSONArray("error")
        if (err != null && err.length() > 0) {
            val sb = StringBuilder()
            for (i in 0 until err.length()) sb.append(err.optString(i)).append(' ')
            throw ApiException(400, "Kraken: ${sb.toString().trim()}")
        }
        return o.optJSONObject("result") ?: JSONObject()
    }

    // ---------------- trading ----------------

    fun placeOrder(
        exchange: String,
        key: String,
        secret: String,
        symbol: String,
        side: String,
        type: String,
        amount: Double,
        price: Double?
    ): String {
        require(key.isNotBlank() && secret.isNotBlank()) { "کلید صرافی تنظیم نشده است" }
        return when (exchange.lowercase(Locale.US)) {
            "binance" -> {
                val params = mutableMapOf(
                    "symbol" to (symbol + "USDT"),
                    "side" to side.uppercase(Locale.US),
                    "type" to type.uppercase(Locale.US),
                    "quantity" to fmtAmt(amount)
                )
                if (type.equals("limit", true)) {
                    params["timeInForce"] = "GTC"
                    params["price"] = fmtAmt(price ?: 0.0)
                }
                val o = binanceRequest(key, secret, "POST", "/api/v3/order", params)
                "سفارش ثبت شد ✓  orderId=" + o.optString("orderId")
            }
            else -> {
                val pair = krakenPair(symbol)
                val params = mutableMapOf(
                    "pair" to pair,
                    "type" to side.lowercase(Locale.US),
                    "ordertype" to type.lowercase(Locale.US),
                    "volume" to fmtAmt(amount)
                )
                if (type.equals("limit", true)) params["price"] = fmtAmt(price ?: 0.0)
                val o = krakenRequest(key, secret, "/0/private/AddOrder", params)
                val ids = o.optJSONArray("txid")
                val id = if (ids != null && ids.length() > 0) ids.getString(0) else "?"
                "سفارش ثبت شد ✓  txid=$id"
            }
        }
    }

    fun openOrders(exchange: String, key: String, secret: String): String {
        require(key.isNotBlank() && secret.isNotBlank()) { "کلید صرافی تنظیم نشده است" }
        return when (exchange.lowercase(Locale.US)) {
            "binance" -> {
                val o = binanceRequest(key, secret, "GET", "/api/v3/openOrders", mapOf())
                val arr = o.optJSONArray("orders") ?: JSONArray()
                if (arr.length() == 0) "سفارش بازی نیست"
                else buildString {
                    for (i in 0 until arr.length().coerceAtMost(10)) {
                        val it = arr.optJSONObject(i) ?: continue
                        append("• ").append(it.optString("symbol")).append(' ')
                            .append(it.optString("side")).append(' ')
                            .append(it.optString("type")).append(' ')
                            .append(it.optString("origQty")).append(" @ ")
                            .append(it.optString("price")).append('\n')
                    }
                }
            }
            else -> {
                val o = krakenRequest(key, secret, "/0/private/OpenOrders", mapOf())
                val open = o.optJSONObject("open") ?: return "سفارش بازی نیست"
                buildString {
                    val keys = open.keys()
                    var n = 0
                    while (keys.hasNext() && n < 10) {
                        val ord = open.optJSONObject(keys.next()) ?: continue
                        val desc = ord.optJSONObject("descr") ?: continue
                        append("• ").append(desc.optString("pair")).append(' ')
                            .append(desc.optString("type")).append(' ')
                            .append(desc.optString("ordertype")).append(' ')
                            .append(ord.optString("vol")).append(" @ ")
                            .append(desc.optString("price")).append('\n')
                        n++
                    }
                }
            }
        }
    }

    fun cancelOrder(exchange: String, key: String, secret: String, id: String): String {
        return when (exchange.lowercase(Locale.US)) {
            "binance" -> {
                binanceRequest(key, secret, "DELETE", "/api/v3/order", mapOf("orderId" to id))
                "لغو شد ✓"
            }
            else -> {
                krakenRequest(key, secret, "/0/private/CancelOrder", mapOf("txid" to id))
                "لغو شد ✓"
            }
        }
    }

    fun fmtAmt(v: Double): String =
        if (v == Math.floor(v) && !v.isInfinite()) String.format(Locale.US, "%.0f", v)
        else String.format(Locale.US, "%.8f", v).trimEnd('0').trimEnd('.')

    /** Test connectivity to a private endpoint. */
    fun testExchange(exchange: String, key: String, secret: String): String {
        return when (exchange.lowercase(Locale.US)) {
            "binance" -> {
                val o = binanceRequest(key, secret, "GET", "/api/v3/account", mapOf())
                val balances = o.optJSONArray("balances") ?: JSONArray()
                var act = 0
                for (i in 0 until balances.length()) {
                    val b = balances.optJSONObject(i) ?: continue
                    if (b.optDouble("free", 0.0) + b.optDouble("locked", 0.0) > 0) act++
                }
                "اتصال Binance ✓ — ${act} موجودی"
            }
            else -> {
                val o = krakenRequest(key, secret, "/0/private/Balance", mapOf())
                val n = o.keys().asSequence().count()
                "اتصال Kraken ✓ — ${n} حساب"
            }
        }
    }

    // ---------------- auto-trade strategy ----------------

    data class StrategyConfig(
        val type: String,        // "rsi" | "dca" | "grid"
        val amountUsd: Double,
        val rsiLow: Double,
        val rsiHigh: Double,
        val gridStepPct: Double,
        val intervalMin: Int
    )

    data class Signal(val side: String?, val reason: String)

    /** Pure strategy tick — decides an action from candles. side null = hold. */
    fun decide(cfg: StrategyConfig, candles: List<Candle>, lastActionPrice: Double): Signal {
        if (candles.size < 30) return Signal(null, "داده ناکافی")
        val closes = candles.map { it.c }
        val price = closes.last()
        return when (cfg.type) {
            "rsi" -> {
                val r = rsi(closes, 14).lastOrNull { !it.isNaN() } ?: return Signal(null, "RSI نامعتبر")
                when {
                    r <= cfg.rsiLow -> Signal("buy", "RSI=${"%.1f".format(r)} ≤ ${cfg.rsiLow} → خرید")
                    r >= cfg.rsiHigh -> Signal("sell", "RSI=${"%.1f".format(r)} ≥ ${cfg.rsiHigh} → فروش")
                    else -> Signal(null, "RSI=${"%.1f".format(r)} — انتظار")
                }
            }
            "dca" -> {
                // buy fixed amount every time price drops >= 2% from last action
                if (lastActionPrice <= 0 || price <= lastActionPrice * 0.98)
                    Signal("buy", "DCA — خرید دوره‌ای")
                else Signal(null, "DCA — انتظار (قیمت ${"%.0f".format(price)})")
            }
            "grid" -> {
                if (lastActionPrice <= 0) Signal("buy", "شروع گرید")
                val step = cfg.gridStepPct / 100.0
                when {
                    price <= lastActionPrice * (1 - step) -> Signal("buy", "برخورد به کف گرید")
                    price >= lastActionPrice * (1 + step) -> Signal("sell", "برخورد به سقف گرید")
                    else -> Signal(null, "در محدوده گرید")
                }
            }
            else -> Signal(null, "استراتژی ناشناخته")
        }
    }
}
