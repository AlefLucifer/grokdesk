package tech.malibu.assistant

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.Executors

class CallHandle {
    @Volatile var cancelled = false
    @Volatile internal var conn: HttpURLConnection? = null

    fun cancel() {
        cancelled = true
        try {
            conn?.disconnect()
        } catch (_: Exception) {
        }
    }
}

/** Thin OpenAI-compatible client for https://api.malibu.tech/v1 (streaming SSE + quota). */
class ApiException(val code: Int, message: String) : Exception(message)

object Api {
    private val exec = Executors.newCachedThreadPool { r ->
        Thread(r, "malibu-api").apply { isDaemon = true }
    }
    private val main = Handler(Looper.getMainLooper())

    fun ui(r: Runnable) {
        main.post(r)
    }

    fun humanError(code: Int, body: String): String {
        var detail = ""
        try {
            val o = JSONObject(body)
            val err = o.optJSONObject("error")
            detail = when {
                err != null -> err.optString("message").ifEmpty {
                    err.optString("code").ifEmpty { err.optString("type") }
                }
                o.has("message") -> o.optString("message")
                else -> ""
            }
            if (detail.isEmpty()) detail = body.take(180)
        } catch (_: Exception) {
            detail = body.take(180)
        }
        val base = when (code) {
            400 -> "درخواست نامعتبر است"
            401 -> "کلید API نامعتبر یا منقضی است"
            403 -> "دسترسی مجاز نیست"
            404 -> "آدرس یافت نشد — نشانی API را بررسی کنید"
            408 -> "زمان اتصال تمام شد"
            413 -> "حجم درخواست بیش از حد مجاز است"
            429 -> "محدودیت نرخ یا سقف روزانه تمام شده است"
            500 -> "خطای داخلی سرویس"
            502 -> "خطای موقت دروازه (502)"
            503 -> "سرویس موقتاً در دسترس نیست — بعداً تلاش کنید"
            504 -> "پاسخ سرویس دیر رسید (504)"
            else -> "خطای HTTP $code"
        }
        return if (detail.isNotEmpty() && !detail.startsWith("{")) "$base\n$detail" else base
    }

    fun netError(e: Exception): String = when (e) {
        is UnknownHostException -> "عدم دسترسی به اینترنت — اتصال شبکه را بررسی کنید"
        is SocketTimeoutException -> "زمان اتصال تمام شد — دوباره تلاش کنید"
        else -> "خطای اتصال: ${e.message ?: e.javaClass.simpleName}"
    }

    private fun openConn(
        url: String,
        method: String,
        key: String,
        body: String?,
        extraHeaders: Map<String, String>?
    ): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15_000
        c.readTimeout = 60_000
        c.setRequestProperty("Authorization", "Bearer $key")
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("Accept", "application/json, text/event-stream")
        c.setRequestProperty("User-Agent", "MalibuAI-Android/1.0")
        if (extraHeaders != null) {
            for ((k, v) in extraHeaders) c.setRequestProperty(k, v)
        }
        if (body != null) {
            c.doOutput = true
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        return c
    }

    private fun readAll(s: InputStream?): String =
        s?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""

    // ---------------- GET helpers ----------------

    fun getJson(
        ctxLike: Any?,
        path: String,
        baseUrl: String,
        key: String,
        onOk: (JSONObject) -> Unit,
        onErr: (String) -> Unit
    ) {
        exec.execute {
            try {
                val c = openConn(baseUrl + path, "GET", key, null, null)
                val code = c.responseCode
                val text = readAll(if (code in 200..299) c.inputStream else c.errorStream)
                if (code in 200..299) {
                    val o = JSONObject(text)
                    ui { onOk(o) }
                } else {
                    ui { onErr(humanError(code, text)) }
                }
            } catch (e: Exception) {
                ui { onErr(netError(e)) }
            }
        }
    }

    /** GET /v1/usage — returns quota object (handles both wrapped and flat shapes). */
    fun getUsage(
        baseUrl: String,
        key: String,
        onOk: (quota: JSONObject, full: JSONObject) -> Unit,
        onErr: (String) -> Unit
    ) {
        getJson(null, "/usage", baseUrl, key, { o ->
            val quota = o.optJSONObject("quota") ?: o
            onOk(quota, o)
        }, onErr)
    }

    /** GET /v1/models — list of model ids. */
    fun getModels(
        baseUrl: String,
        key: String,
        onOk: (List<String>) -> Unit,
        onErr: (String) -> Unit
    ) {
        getJson(null, "/models", baseUrl, key, { o ->
            val list = mutableListOf<String>()
            val data = o.optJSONArray("data")
            if (data != null) {
                for (i in 0 until data.length()) {
                    val m = data.optJSONObject(i) ?: continue
                    val id = m.optString("id").ifEmpty { m.optString("name") }
                    if (id.isNotEmpty()) list.add(id)
                }
            }
            if (list.isEmpty()) {
                // some gateways return a plain array under "models"
                val arr = o.optJSONArray("models")
                if (arr != null) for (i in 0 until arr.length()) list.add(arr.optString(i))
            }
            onOk(list)
        }, onErr)
    }

    // ---------------- chat ----------------

    private fun headerMap(c: HttpURLConnection): Map<String, String> {
        val out = HashMap<String, String>()
        try {
            val fields = c.headerFields ?: return out
            for ((k, vs) in fields) {
                if (k == null || vs == null || vs.isEmpty()) continue
                out[k.lowercase(Locale.US)] = vs[0]
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun buildBody(
        model: String,
        messages: JSONArray,
        stream: Boolean,
        temperature: Double?,
        maxTokens: Int
    ): String {
        val o = JSONObject()
        o.put("model", model)
        o.put("messages", messages)
        o.put("stream", stream)
        if (temperature != null) o.put("temperature", temperature)
        if (maxTokens > 0) o.put("max_tokens", maxTokens)
        return o.toString()
    }

    /**
     * Streaming chat completion (SSE). Callbacks are delivered on the main thread.
     * [onDone] receives prompt/completion token counts (0 when unknown), response headers and latency.
     */
    fun chat(
        baseUrl: String,
        key: String,
        model: String,
        messages: JSONArray,
        temperature: Double?,
        maxTokens: Int,
        stream: Boolean,
        conversationTag: String?,
        handle: CallHandle,
        onHeaders: (Map<String, String>) -> Unit,
        onDelta: (String) -> Unit,
        onDone: (pt: Int, ct: Int, headers: Map<String, String>, latencyMs: Long) -> Unit,
        onErr: (String) -> Unit
    ) {
        exec.execute {
            val started = System.currentTimeMillis()
            var headers: Map<String, String> = emptyMap()
            try {
                val extra = HashMap<String, String>()
                if (!conversationTag.isNullOrEmpty()) {
                    extra["X-MacProvider-Conversation"] = conversationTag
                }
                val body = buildBody(model, messages, stream, temperature, maxTokens)
                var c: HttpURLConnection
                var code: Int
                var attempt = 0
                while (true) {
                    c = openConn(baseUrl + "/chat/completions", "POST", key, body, extra)
                    handle.conn = c
                    code = c.responseCode
                    // auto-retry short-lived capacity / gateway errors
                    if ((code == 429 || code == 502 || code == 503) && attempt < 2 && !handle.cancelled) {
                        attempt++
                        try { c.disconnect() } catch (_: Exception) {}
                        Thread.sleep(1200L * attempt)
                        continue
                    }
                    break
                }
                if (code !in 200..299) {
                    val text = readAll(c.errorStream)
                    val extraNote = if (attempt > 0) " (پس از ${attempt + 1} تلاش)" else ""
                    ui { onErr(humanError(code, text) + extraNote) }
                    return@execute
                }
                headers = headerMap(c)
                ui { onHeaders(headers) }
                val firstByte = System.currentTimeMillis()

                var pt = 0
                var ct = 0

                if (!stream) {
                    val text = readAll(c.inputStream)
                    val o = JSONObject(text)
                    val choice = o.optJSONArray("choices")?.optJSONObject(0)
                    val content = choice?.optJSONObject("message")?.optString("content") ?: ""
                    if (content.isNotEmpty()) ui { onDelta(content) }
                    val usage = o.optJSONObject("usage")
                    if (usage != null) {
                        pt = usage.optInt("prompt_tokens")
                        ct = usage.optInt("completion_tokens")
                    }
                    ui { onDone(pt, ct, headers, System.currentTimeMillis() - started) }
                    return@execute
                }

                val reader = BufferedReader(InputStreamReader(c.inputStream, Charsets.UTF_8))
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    if (handle.cancelled) break
                    val l = line ?: continue
                    if (!l.startsWith("data:")) continue
                    val payload = l.substring(5).trim()
                    if (payload.isEmpty() || payload == "[DONE]") continue
                    try {
                        val o = JSONObject(payload)
                        val usage = o.optJSONObject("usage")
                        if (usage != null) {
                            pt = usage.optInt("prompt_tokens", pt)
                            ct = usage.optInt("completion_tokens", ct)
                        }
                        val choice = o.optJSONArray("choices")?.optJSONObject(0) ?: continue
                        val delta = choice.optJSONObject("delta")
                        val piece = delta?.optString("content")
                            ?: choice.optJSONObject("message")?.optString("content")
                        if (!piece.isNullOrEmpty()) {
                            val p = piece
                            ui { onDelta(p) }
                        }
                    } catch (_: Exception) {
                        // ignore malformed keep-alive chunks
                    }
                }
                try {
                    reader.close()
                } catch (_: Exception) {
                }
                val latency = System.currentTimeMillis() - started
                if (headers.containsKey("x-ratelimit-remaining") && ct == 0) {
                    // leave as-is; quota endpoint is authoritative
                }
                ui { onDone(pt, ct, headers, System.currentTimeMillis() - started.coerceAtLeast(firstByte)) }
            } catch (e: Exception) {
                if (handle.cancelled) {
                    ui {
                        onDone(0, 0, headers, System.currentTimeMillis() - started)
                    }
                } else {
                    ui { onErr(netError(e)) }
                }
            }
        }
    }

    /** Builds the OpenAI-style messages array for a chat, including the system prompt. */
    fun buildMessages(systemPrompt: String, history: List<Msg>): JSONArray {
        val arr = JSONArray()
        if (systemPrompt.isNotBlank()) {
            arr.put(JSONObject().put("role", "system").put("content", systemPrompt))
        }
        for (m in history) {
            if (m.content.isBlank() && m.role != "assistant") continue
            arr.put(JSONObject().put("role", m.role).put("content", m.content))
        }
        return arr
    }

    /** Synchronous OpenAI-style chat (optionally with tools). Throws ApiException on HTTP errors. */
    fun chatSync(
        baseUrl: String,
        key: String,
        model: String,
        messages: JSONArray,
        tools: JSONArray? = null,
        temperature: Double? = null,
        maxTokens: Int = 0,
        extraBody: JSONObject? = null
    ): JSONObject {
        val body = JSONObject()
        body.put("model", model)
        body.put("messages", messages)
        body.put("stream", false)
        if (temperature != null) body.put("temperature", temperature)
        if (maxTokens > 0) body.put("max_tokens", maxTokens)
        if (tools != null) {
            body.put("tools", tools)
            body.put("tool_choice", "auto")
        }
        if (extraBody != null) {
            val keys = extraBody.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                body.put(k, extraBody.get(k))
            }
        }
        val r = Web.postJson(baseUrl + "/chat/completions", key, body.toString())
        if (r.code !in 200..299) throw ApiException(r.code, humanError(r.code, r.text()))
        return JSONObject(r.text())
    }

    /** Simple one-shot text completion returning the assistant content. */
    fun askSync(
        baseUrl: String,
        key: String,
        model: String,
        system: String,
        user: String,
        temperature: Double? = null,
        maxTokens: Int = 0
    ): String {
        val msgs = JSONArray()
        if (system.isNotBlank()) msgs.put(JSONObject().put("role", "system").put("content", system))
        msgs.put(JSONObject().put("role", "user").put("content", user))
        val resp = chatSync(baseUrl, key, model, msgs, null, temperature, maxTokens)
        return resp.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
            ?: ""
    }
}
