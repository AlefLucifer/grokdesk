package tech.malibu.assistant

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Msg(
    var role: String,
    var content: String,
    var ts: Long = System.currentTimeMillis(),
    var promptTokens: Int = 0,
    var completionTokens: Int = 0
)

data class Chat(
    var id: String,
    var title: String,
    var created: Long,
    var updated: Long,
    var messages: MutableList<Msg> = mutableListOf()
)

/** Settings + conversation persistence (SharedPreferences / JSON files). */
object Store {
    const val DEFAULT_BASE = "https://api.malibu.tech/v1"
    const val DEFAULT_MODEL = "zai-org/glm-5.3-flash-uncensored"
    const val DEFAULT_SYSTEM =
        "تو «Malibu AI» هستی؛ دستیار هوشمند، خوش‌برخورد و دقیق. به فارسی روان و ساده پاسخ بده، " +
            "متن‌های فنی را با مثال شرح بده و اگر نیاز به توضیح بیشتر بود، بپرس. " +
            "برای کد، همیشه زبان و پلتفرم را مشخص کن."

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences("malibu_ai", Context.MODE_PRIVATE)

    fun apiKey(ctx: Context): String = prefs(ctx).getString("apiKey", "") ?: ""
    fun setApiKey(ctx: Context, v: String) = prefs(ctx).edit().putString("apiKey", v.trim()).apply()

    fun baseUrl(ctx: Context): String =
        (prefs(ctx).getString("baseUrl", DEFAULT_BASE) ?: DEFAULT_BASE).trimEnd('/')

    fun setBaseUrl(ctx: Context, v: String) =
        prefs(ctx).edit().putString("baseUrl", v.trim().trimEnd('/')).apply()

    fun model(ctx: Context): String =
        prefs(ctx).getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL

    fun setModel(ctx: Context, v: String) = prefs(ctx).edit().putString("model", v).apply()

    fun systemPrompt(ctx: Context): String =
        prefs(ctx).getString("system", DEFAULT_SYSTEM) ?: DEFAULT_SYSTEM

    fun setSystemPrompt(ctx: Context, v: String) = prefs(ctx).edit().putString("system", v).apply()

    fun temperature(ctx: Context): Float = prefs(ctx).getFloat("temp", 0.7f)
    fun setTemperature(ctx: Context, v: Float) = prefs(ctx).edit().putFloat("temp", v).apply()

    fun maxTokens(ctx: Context): Int = prefs(ctx).getInt("maxTokens", 4096)
    fun setMaxTokens(ctx: Context, v: Int) = prefs(ctx).edit().putInt("maxTokens", v).apply()

    fun streaming(ctx: Context): Boolean = prefs(ctx).getBoolean("streaming", true)
    fun setStreaming(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("streaming", v).apply()

    fun lastHeadersJson(ctx: Context): String = prefs(ctx).getString("lastHeaders", "") ?: ""
    fun setLastHeadersJson(ctx: Context, v: String) = prefs(ctx).edit().putString("lastHeaders", v).apply()

    fun lastLatency(ctx: Context): Long = prefs(ctx).getLong("lastLatency", 0L)
    fun setLastLatency(ctx: Context, v: Long) = prefs(ctx).edit().putLong("lastLatency", v).apply()

    fun lastOkAt(ctx: Context): Long = prefs(ctx).getLong("lastOkAt", 0L)
    fun setLastOkAt(ctx: Context, v: Long) = prefs(ctx).edit().putLong("lastOkAt", v).apply()

    fun resetAll(ctx: Context) = prefs(ctx).edit().clear().apply()

    // ---------- conversations ----------

    private fun dir(ctx: Context): File = File(ctx.filesDir, "chats").apply { mkdirs() }

    fun newChatId(): String =
        "c" + System.currentTimeMillis().toString(36) + "-" +
            Integer.toHexString((Math.random() * 0xffff).toInt())

    fun loadChats(ctx: Context): MutableList<Chat> {
        val out = mutableListOf<Chat>()
        val files = dir(ctx).listFiles() ?: return out
        for (f in files) {
            if (!f.name.endsWith(".json")) continue
            try {
                val o = JSONObject(f.readText(Charsets.UTF_8))
                val chat = Chat(
                    id = o.optString("id", f.nameWithoutExtension),
                    title = o.optString("title", "گفتگو"),
                    created = o.optLong("created", 0L),
                    updated = o.optLong("updated", 0L)
                )
                val arr = o.optJSONArray("messages") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val m = arr.getJSONObject(i)
                    chat.messages.add(
                        Msg(
                            role = m.optString("role", "user"),
                            content = m.optString("content", ""),
                            ts = m.optLong("ts", 0L),
                            promptTokens = m.optInt("pt", 0),
                            completionTokens = m.optInt("ct", 0)
                        )
                    )
                }
                out.add(chat)
            } catch (_: Exception) {
            }
        }
        out.sortByDescending { it.updated }
        return out
    }

    fun saveChat(ctx: Context, chat: Chat) {
        val o = JSONObject()
        o.put("id", chat.id)
        o.put("title", chat.title)
        o.put("created", chat.created)
        o.put("updated", chat.updated)
        val arr = JSONArray()
        for (m in chat.messages) {
            val mo = JSONObject()
            mo.put("role", m.role)
            mo.put("content", m.content)
            mo.put("ts", m.ts)
            mo.put("pt", m.promptTokens)
            mo.put("ct", m.completionTokens)
            arr.put(mo)
        }
        o.put("messages", arr)
        File(dir(ctx), chat.id + ".json").writeText(o.toString(), Charsets.UTF_8)
    }

    fun deleteChat(ctx: Context, id: String) {
        File(dir(ctx), id + ".json").delete()
    }

    fun clearAllChats(ctx: Context) {
        val files = dir(ctx).listFiles() ?: return
        for (f in files) f.delete()
    }

    fun countChats(ctx: Context): Int = (dir(ctx).listFiles() ?: emptyArray()).count {
        it.name.endsWith(".json")
    }

    fun fmtTime(ts: Long): String =
        SimpleDateFormat("yyyy/MM/dd – HH:mm", Locale.US).format(Date(ts))

    // ---------- v2: skills / connectors / workspace / trade ----------

    fun thinking(ctx: Context): Boolean = prefs(ctx).getBoolean("thinking", true)
    fun setThinking(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("thinking", v).apply()

    fun searchEngine(ctx: Context): String = prefs(ctx).getString("engine", "ddg") ?: "ddg"
    fun setSearchEngine(ctx: Context, v: String) = prefs(ctx).edit().putString("engine", v).apply()

    fun autoTts(ctx: Context): Boolean = prefs(ctx).getBoolean("autoTts", false)
    fun setAutoTts(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("autoTts", v).apply()

    fun imageModel(ctx: Context): String = prefs(ctx).getString("imgModel", "") ?: ""
    fun setImageModel(ctx: Context, v: String) = prefs(ctx).edit().putString("imgModel", v).apply()

    fun videoModel(ctx: Context): String = prefs(ctx).getString("vidModel", "") ?: ""
    fun setVideoModel(ctx: Context, v: String) = prefs(ctx).edit().putString("vidModel", v).apply()

    fun exchange(ctx: Context): String = prefs(ctx).getString("exchange", "kraken") ?: "kraken"
    fun setExchange(ctx: Context, v: String) = prefs(ctx).edit().putString("exchange", v).apply()

    fun exchangeKey(ctx: Context): String = prefs(ctx).getString("exKey", "") ?: ""
    fun setExchangeKey(ctx: Context, v: String) = prefs(ctx).edit().putString("exKey", v.trim()).apply()

    fun exchangeSecret(ctx: Context): String = prefs(ctx).getString("exSecret", "") ?: ""
    fun setExchangeSecret(ctx: Context, v: String) = prefs(ctx).edit().putString("exSecret", v.trim()).apply()

    fun lastActionPrice(ctx: Context): Double = prefs(ctx).getFloat("lastActionPx", 0f).toDouble()
    fun setLastActionPrice(ctx: Context, v: Double) = prefs(ctx).edit().putFloat("lastActionPx", v.toFloat()).apply()

    fun readJsonArray(ctx: Context, key: String): JSONArray {
        val s = prefs(ctx).getString(key, "[]") ?: "[]"
        return try { JSONArray(s) } catch (_: Exception) { JSONArray() }
    }

    fun writeJsonArray(ctx: Context, key: String, arr: JSONArray) {
        prefs(ctx).edit().putString(key, arr.toString()).apply()
    }

    // ----- skills -----

    fun skills(ctx: Context): JSONArray = readJsonArray(ctx, "skills")

    fun saveSkill(ctx: Context, id: String, name: String, url: String, content: String, enabled: Boolean) {
        val arr = skills(ctx)
        var found = false
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("id") == id) {
                o.put("name", name); o.put("url", url); o.put("content", content); o.put("enabled", enabled)
                found = true
            }
        }
        if (!found) {
            arr.put(
                JSONObject()
                    .put("id", id).put("name", name).put("url", url)
                    .put("content", content).put("enabled", enabled)
                    .put("at", System.currentTimeMillis())
            )
        }
        writeJsonArray(ctx, "skills", arr)
    }

    fun deleteSkill(ctx: Context, id: String) {
        val arr = skills(ctx)
        val out = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("id") != id) out.put(o)
        }
        writeJsonArray(ctx, "skills", out)
    }

    /** Concatenated system-prompt extension from enabled skills. */
    fun activeSkillsText(ctx: Context): String {
        val arr = skills(ctx)
        val sb = StringBuilder()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (!o.optBoolean("enabled", false)) continue
            val name = o.optString("name")
            val content = o.optString("content")
            if (content.isBlank()) continue
            sb.append("— مهارت فعال «").append(name).append("» —\n").append(content.take(4000)).append("\n\n")
        }
        return sb.toString()
    }

    // ----- connectors -----

    fun connectors(ctx: Context): JSONArray = readJsonArray(ctx, "connectors")

    fun saveConnector(ctx: Context, obj: JSONObject) {
        val arr = connectors(ctx)
        val id = obj.optString("id")
        var found = false
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("id") == id) { arr.put(i, obj); found = true }
        }
        if (!found) arr.put(obj)
        writeJsonArray(ctx, "connectors", arr)
    }

    fun deleteConnector(ctx: Context, id: String) {
        val arr = connectors(ctx)
        val out = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("id") != id) out.put(o)
        }
        writeJsonArray(ctx, "connectors", out)
    }

    fun findConnector(ctx: Context, type: String): JSONObject? {
        val arr = connectors(ctx)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("type") == type) return o
        }
        return null
    }

    // ----- workspace (files + cloud) -----

    fun wsRoot(ctx: Context): File = File(ctx.filesDir, "workspace").apply { mkdirs() }
    fun codeRoot(ctx: Context): File = File(ctx.filesDir, "code").apply { mkdirs() }
    fun attRoot(ctx: Context): File = File(ctx.filesDir, "attachments").apply { mkdirs() }
    fun mediaRoot(ctx: Context): File = File(ctx.filesDir, "media").apply { mkdirs() }

    fun listFiles(root: File): List<File> {
        val out = mutableListOf<File>()
        fun walk(d: File, prefix: String) {
            val children = d.listFiles() ?: return
            for (c in children.sortedBy { it.name.lowercase() }) {
                if (c.isDirectory) walk(c, prefix + c.name + "/")
                else out.add(c)
            }
        }
        walk(root, "")
        return out
    }

    fun saveBytes(dir: File, name: String, bytes: ByteArray): File {
        val safe = name.replace(Regex("""[^\w.\-؀-ۿ]"""), "_")
        var f = File(dir, safe)
        var i = 1
        while (f.exists()) {
            val dot = safe.lastIndexOf('.')
            f = if (dot > 0) File(dir, safe.substring(0, dot) + "_$i" + safe.substring(dot))
            else File(dir, "${safe}_$i")
            i++
        }
        f.writeBytes(bytes)
        return f
    }

    fun dirSize(f: File): Long {
        var total = 0L
        if (f.isDirectory) {
            val ch = f.listFiles() ?: return 0
            for (c in ch) total += dirSize(c)
        } else total = f.length()
        return total
    }

    fun fmtSize(bytes: Long): String = when {
        bytes >= 1 shl 30 -> String.format(java.util.Locale.US, "%.2f GB", bytes / 1073741824.0)
        bytes >= 1 shl 20 -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0)
        bytes >= 1024 -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}
