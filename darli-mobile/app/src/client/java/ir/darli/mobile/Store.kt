package ir.darli.mobile

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * حالت اجرایی + ذخیرهٔ کانفیگ‌ها.
 *
 * UI و سرویس VPN دو thread متفاوت‌اند؛ تنها راه سالمِ حرف‌زدن بین‌شان یک
 * شیء مشترک است (به‌جای Intentهای پر‌شده یا Broadcast). `@Volatile` برای
 * شمارنده‌ها کافی است، چون فقط خوانده می‌شوند.
 */
object ClientState {
    val nodes = ArrayList<Node>()
    // thread سنجش می‌نویسد و UI می‌خواند
    val latency = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val logs = ArrayDeque<String>()

    @Volatile
    var running = false

    @Volatile
    var connected = false

    @Volatile
    var selected = 0

    @Volatile
    var activeName = ""

    @Volatile
    var lastError = ""

    @Volatile
    var insecure = false

    @Volatile
    var dnsThroughNode = true

    @Volatile
    var bypassPrivate = true

    @Volatile
    var stats = Stats()

    fun log(message: String) {
        synchronized(logs) {
            logs.addLast(message)
            while (logs.size > 90) logs.removeFirst()
        }
    }

    fun tail(count: Int): List<String> = synchronized(logs) { logs.takeLast(count).toList() }

    fun setNodes(list: List<Node>) {
        synchronized(nodes) {
            nodes.clear()
            nodes.addAll(list)
        }
        if (selected >= nodes.size) selected = 0
    }

    fun nodeList(): List<Node> = synchronized(nodes) { nodes.toList() }
}

/** همه‌چیز در SharedPreferences می‌نشیند — بدون دیتابیس، بدون وابستگی */
object Store {
    private const val FILE = "darli-client"
    private const val KEY_NODES = "nodes"
    private const val KEY_SUB = "subscription"
    private const val KEY_SELECTED = "selected"
    private const val KEY_INSECURE = "insecure"
    private const val KEY_DNS_NODE = "dns_node"
    private const val KEY_BYPASS = "bypass"

    private fun prefs(context: Context): SharedPreferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(context: Context) {
        val prefs = prefs(context)
        val raw = prefs.getString(KEY_NODES, "[]") ?: "[]"
        val list = ArrayList<Node>()
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                list.add(Node.fromJson(item))
            }
        } catch (error: Exception) {
            ClientState.log("فایل کانفیگ‌ها خراب بود؛ لیست خالی شد")
        }
        ClientState.setNodes(list)
        ClientState.selected = prefs.getInt(KEY_SELECTED, 0)
        ClientState.insecure = prefs.getBoolean(KEY_INSECURE, false)
        ClientState.dnsThroughNode = prefs.getBoolean(KEY_DNS_NODE, true)
        ClientState.bypassPrivate = prefs.getBoolean(KEY_BYPASS, true)
    }

    fun save(context: Context) {
        val array = JSONArray()
        synchronized(ClientState.nodes) {
            for (node in ClientState.nodes) array.put(node.toJson())
        }
        prefs(context).edit()
            .putString(KEY_NODES, array.toString())
            .putInt(KEY_SELECTED, ClientState.selected)
            .putBoolean(KEY_INSECURE, ClientState.insecure)
            .putBoolean(KEY_DNS_NODE, ClientState.dnsThroughNode)
            .putBoolean(KEY_BYPASS, ClientState.bypassPrivate)
            .apply()
    }

    fun subscription(context: Context): String = prefs(context).getString(KEY_SUB, "") ?: ""

    fun setSubscription(context: Context, url: String) {
        prefs(context).edit().putString(KEY_SUB, url).apply()
    }

    /** تعدادی بایت را به شکل فارسیِ خوانا نشان می‌دهد (برای نوار وضعیت) */
    fun human(bytes: Long): String {
        val value = bytes.toDouble()
        if (value < 1024) return "$bytes B"
        if (value < 1048576) return String.format("%.1f KB", value / 1024)
        if (value < 1073741824) return String.format("%.1f MB", value / 1048576)
        return String.format("%.2f GB", value / 1073741824)
    }

    /** برچسبِ فارسی برای نام‌های چینی/انگلیسی اشتراک (همان منطق darli-client) */
    fun prettyName(raw: String): String {
        var text = raw.trim()
        if (text.isEmpty()) return "گره"
        if (CJK_LABEL.containsMatchIn(text)) {
            for ((from, to) in FA) text = text.replace(from, to)
            text = text.replace(Regex("[\\u3400-\\u9fff\\u3040-\\u30ff\\uac00-\\ud7af]+"), "")
            text = text.replace(Regex("\\s+"), " ").trim().trim('-', '·', ':')
            if (text.isEmpty()) return "گره"
        }
        return text
    }

    private val CJK_LABEL = Regex("[\\u3400-\\u9FFF\\u3040-\\u30ff\\uac00-\\ud7af]+")

    private val FA = linkedMapOf(
        "美国" to "آمریکا", "洛杉矶" to "لس‌آنجلس", "纽约" to "نیویورک", "圣何塞" to "سن‌خوزه",
        "芝加哥" to "شیکاگو", "达拉斯" to "دالاس", "阿什本" to "آشبورن", "西雅图" to "سیاتل",
        "德国" to "آلمان", "法兰克福" to "فرانکفورت", "英国" to "بریتانیا", "伦敦" to "لندن",
        "法国" to "فرانسه", "荷兰" to "هلند", "阿姆斯特丹" to "آمستردام", "日本" to "ژاپن",
        "东京" to "توکیو", "韩国" to "کرهٔ جنوبی", "首尔" to "سئول", "新加坡" to "سنگاپور",
        "香港" to "هنگ‌کنگ", "台湾" to "تایوان", "加拿大" to "کانادا", "多伦多" to "تورنتو",
        "温哥华" to "ونکوور", "土耳其" to "ترکیه", "伊斯坦布尔" to "استانبول", "俄罗斯" to "روسیه",
        "剩余流量" to "باقی‌مانده حجم", "到期" to "مهلت", "高速" to " پرسرعت", "节点" to "گره",
        "专线" to "خط اختصاصی", "带宽" to "پهنای باند", "流量" to "حجم", "账号" to "حساب",
        "到期时间" to "زمان پایان", "正式" to "رسمی", "自营" to "مالی", "入口" to "ورودی"
    )
}

/**
 * سنجش:
 *  - `handshake` = زمان باز شدن WebSocket + دست‌دادن پروتکل (سلامت گره)
 *  - `full`      = زمان باز شدن تونل تا یک مقصد بیرونی (سلامت مسیر خروجی)
 */
object Probe {
    const val HANDSHAKE_HOST = "1.1.1.1"
    const val FULL_HOST = "1.0.0.1"
    const val FULL_PORT = 443

    fun measure(node: Node, insecure: Boolean, timeoutMs: Int): Int {
        val started = System.currentTimeMillis()
        return try {
            Tunnel.open(node, FULL_HOST, FULL_PORT, udp = false, timeoutMs = timeoutMs, insecure = insecure, protect = { })
                .close()
            (System.currentTimeMillis() - started).toInt()
        } catch (error: Exception) {
            -1
        }
    }
}
