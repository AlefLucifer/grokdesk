package tech.malibu.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Agentic tool-loop engine (the «ایجنتینگ» mode) shared by Chat agent mode and GLM Code.
 * Standard OpenAI function-calling over Malibu /v1/chat/completions.
 */
object Agent {

    interface Listener {
        fun onLog(line: String)                 // tool activity / progress
        fun onAssistant(text: String)           // intermediate assistant text
        fun onDone(finalText: String)
        fun onError(msg: String)
    }

    fun tools(scope: String): JSONArray {
        val t = JSONArray()
        fun fn(name: String, desc: String, props: JSONObject, required: List<String>) {
            t.put(
                JSONObject().put("type", "function").put(
                    "function",
                    JSONObject()
                        .put("name", name)
                        .put("description", desc)
                        .put(
                            "parameters",
                            JSONObject().put("type", "object").put("properties", props)
                                .put("required", JSONArray(required))
                        )
                )
            )
        }
        fn(
            "web_search", "جستجوی وب (عمیق)",
            JSONObject().put("query", strProp("عبارت جستجو")).put("engine", strProp("ddg یا bing")),
            listOf("query")
        )
        fn("web_fetch", "خواندن محتوای یک صفحه وب",
            JSONObject().put("url", strProp("آدرس کامل http(s)")), listOf("url"))
        fn("list_files", "فهرست فایل‌های فضای کار", JSONObject(), emptyList())
        fn(
            "read_file", "خواندن فایل فضای کار",
            JSONObject().put("path", strProp("نام فایل نسبی")), listOf("path")
        )
        fn(
            "write_file", "ایجاد یا بازنویسی فایل متنی در فضای کار",
            JSONObject().put("path", strProp("نام فایل"))
                .put("content", strProp("محتوای کامل فایل")),
            listOf("path", "content")
        )
        fn(
            "create_document", "ساخت فایل سند (pdf|xlsx|docx|csv|md)",
            JSONObject().put("kind", strProp("یکی از pdf,xlsx,docx,csv,md"))
                .put("name", strProp("نام فایل خروجی"))
                .put("title", strProp("عنوان سند"))
                .put("content", strProp("متن سند — برای xlsx: CSV با ردیف‌ها")),
            listOf("kind", "name", "content")
        )
        if (scope != "code") {
            fn("image_generate", "ساخت تصویر با هوش مصنوعی",
                JSONObject().put("prompt", strProp("توصیف تصویر (انگلیسی بهتر جواب می‌دهد)")),
                listOf("prompt"))
            fn("market_data", "قیمت لحظه‌ای ارز دیجیتال",
                JSONObject().put("symbol", strProp("مثل BTC,ETH,SOL")), listOf("symbol"))
        }
        return t
    }

    private fun strProp(d: String) = JSONObject().put("type", "string").put("description", d)

    /** Runs the loop. Call from a background thread. */
    fun run(
        ctx: Context,
        baseUrl: String,
        key: String,
        model: String,
        system: String,
        messages: JSONArray,
        scope: String,
        wsRoot: File,
        listener: Listener,
        cancelled: () -> Boolean = { false }
    ) {
        val tools = tools(scope)
        var rounds = 0
        try {
            while (rounds < 10) {
                if (cancelled()) { listener.onError("لغو شد"); return }
                rounds++
                val resp = Api.chatSync(baseUrl, key, model, messages, tools, 0.4, 0)
                val choice = resp.optJSONArray("choices")?.optJSONObject(0)
                    ?: throw ApiException(500, "پاسخ نامعتبر")
                val msg = choice.optJSONObject("message") ?: throw ApiException(500, "پیام نامعتبر")
                val content = msg.optString("content", "")
                val toolCalls = msg.optJSONArray("tool_calls")

                if (toolCalls == null || toolCalls.length() == 0) {
                    listener.onDone(content)
                    return
                }
                if (content.isNotBlank()) {
                    listener.onAssistant(content)
                    listener.onLog("🧠 " + content.take(120).replace('\n', ' '))
                }
                // record assistant message with tool_calls
                messages.put(msg)
                for (i in 0 until toolCalls.length()) {
                    if (cancelled()) { listener.onError("لغو شد"); return }
                    val tc = toolCalls.optJSONObject(i) ?: continue
                    val id = tc.optString("id", "call_$i")
                    val fn = tc.optJSONObject("function") ?: continue
                    val name = fn.optString("name")
                    val argsRaw = fn.optString("arguments", "{}")
                    var result = ""
                    try {
                        val args = JSONObject(if (argsRaw.isBlank()) "{}" else argsRaw)
                        listener.onLog("🔧 $name(" + compactArgs(args) + ")")
                        result = execute(ctx, baseUrl, key, model, name, args, wsRoot)
                        listener.onLog("✅ " + result.take(160).replace('\n', ' '))
                    } catch (e: Exception) {
                        result = "ERROR: " + (e.message ?: e.javaClass.simpleName)
                        listener.onLog("⚠️ $result")
                    }
                    messages.put(
                        JSONObject()
                            .put("role", "tool")
                            .put("tool_call_id", id)
                            .put("content", result.take(12_000))
                    )
                }
            }
            listener.onDone("به سقف ۱۰ مرحله ایجنت رسیدم. خلاصه کار در لاگ‌ها است.")
        } catch (e: Exception) {
            listener.onError(if (e is ApiException) e.message ?: "خطا" else Api.netError(e))
        }
    }

    private fun compactArgs(a: JSONObject): String {
        val keys = a.keys()
        val sb = StringBuilder()
        while (keys.hasNext()) {
            val k = keys.next()
            if (sb.isNotEmpty()) sb.append(", ")
            sb.append(k).append('=').append(a.opt(k).toString().take(60))
        }
        return sb.toString()
    }

    private fun safeFile(root: File, path: String): File {
        val clean = path.replace("\\", "/").trimStart('/')
        if (clean.contains("..")) throw Exception("مسیر نامعتبر")
        return File(root, clean)
    }

    private fun execute(
        ctx: Context,
        baseUrl: String,
        key: String,
        model: String,
        name: String,
        args: JSONObject,
        wsRoot: File
    ): String {
        when (name) {
            "web_search" -> {
                val engine = args.optString("engine").ifEmpty { Store.searchEngine(ctx) }
                val hits = Web.search(engine, args.optString("query"), 6)
                if (hits.isEmpty()) return "نتیجه‌ای یافت نشد"
                return hits.mapIndexed { i, h ->
                    "[${i + 1}] ${h.title}\n${h.url}\n${h.snippet}"
                }.joinToString("\n\n")
            }
            "web_fetch" -> {
                val text = Web.fetchText(args.optString("url"))
                return text.take(9000)
            }
            "list_files" -> {
                val files = Store.listFiles(wsRoot)
                if (files.isEmpty()) return "فضای کار خالی است"
                return files.joinToString("\n") {
                    it.relativeTo(wsRoot).path + "  (" + Store.fmtSize(it.length()) + ")"
                }
            }
            "read_file" -> {
                val f = safeFile(wsRoot, args.optString("path"))
                if (!f.exists()) return "فایل یافت نشد: ${f.name}"
                if (f.length() > 200_000) return "فایل بزرگ‌تر از ۲۰۰KB است"
                return f.readText(Charsets.UTF_8)
            }
            "write_file" -> {
                val f = safeFile(wsRoot, args.optString("path"))
                f.parentFile?.mkdirs()
                f.writeText(args.optString("content"), Charsets.UTF_8)
                return "ذخیره شد: ${f.relativeTo(wsRoot).path} (" + Store.fmtSize(f.length()) + ")"
            }
            "create_document" -> {
                val kind = args.optString("kind", "md").lowercase()
                val nameF = args.optString("name").ifEmpty { "document.$kind" }
                val title = args.optString("title").ifEmpty { "سند" }
                val content = args.optString("content")
                val bytes = when (kind) {
                    "pdf" -> Docs.buildPdf(title, content)
                    "xlsx" -> Docs.buildXlsx(Docs.parseCsv(content))
                    "docx" -> Docs.buildDocx(title, content)
                    "csv" -> Docs.buildCsv(Docs.parseCsv(content))
                    else -> (title + "\n" + content).toByteArray(Charsets.UTF_8)
                }
                val f = Store.saveBytes(wsRoot, if (nameF.contains('.')) nameF else "$nameF.$kind", bytes)
                return "ساخته شد: ${f.relativeTo(wsRoot).path} (" + Store.fmtSize(bytes.size.toLong()) + ")"
            }
            "image_generate" -> {
                val imgs = Media.generateImage(
                    baseUrl, key, Store.imageModel(ctx).ifEmpty { Media.guessImageModel() },
                    args.optString("prompt"), 1, "1024x1024", null
                )
                val f = Store.saveBytes(Store.mediaRoot(ctx), "ai_" + System.currentTimeMillis() + ".png", imgs[0])
                return "تصویر ساخته شد: ${f.absolutePath}"
            }
            "market_data" -> {
                val sym = args.optString("symbol", "BTC").uppercase().removeSuffix("USDT")
                val prices = try { Market.prices() } catch (_: Exception) { emptyMap() }
                val p = prices[sym]
                val last = try { Market.lastPrice(sym) } catch (_: Exception) { 0.0 }
                val price = p?.first ?: last
                val ch = p?.second ?: 0.0
                return "$sym: $${Market.fmtAmt(price)}  (۲۴ ساعت: %+.1f%%)".format(ch)
            }
        }
        return "ابزار ناشناخته: $name"
    }
}
