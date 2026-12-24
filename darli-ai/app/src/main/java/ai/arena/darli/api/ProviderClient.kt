package ai.arena.darli.api

import ai.arena.darli.util.J
import ai.arena.darli.util.JA
import ai.arena.darli.util.JO
import ai.arena.darli.util.Json
import java.net.HttpURLConnection
import java.net.URL

/** Provider configuration (FreeModel / AnyModel / any OpenAI-compatible endpoint). */
data class ProviderCfg(val id: String, val label: String, val baseUrl: String, val apiKey: String)

/** Model entry from GET /models. */
data class ModelInfo(val id: String, val ctx: Long, val caps: Set<String>)

class ApiException(val code: Int, message: String) : Exception(message)

data class Msg(val role: String, val content: String)

data class ChatResult(val text: String, val finish: String?, val toolCalls: List<JO>)

/**
 * OpenAI-compatible client: models list, one-shot chat, SSE streaming.
 * Pure JVM (HttpURLConnection) — unit-testable without Android.
 */
class ProviderClient(private val cfg: ProviderCfg, private val retries: Int = 2) {

    fun listModels(): List<ModelInfo> {
        val (code, body) = call(cfg.baseUrl + "/models", "GET", null, retry = true)
        if (code !in 200..299) throw ApiException(code, body.take(300))
        val root = Json.parse(body) as? JO ?: throw ApiException(code, "bad /models payload")
        val data = root.arr("data") ?: return emptyList()
        return data.mapNotNull { item ->
            val o = item as? JO ?: return@mapNotNull null
            val id = o.str("id") ?: return@mapNotNull null
            val caps = o.strArr("capabilities").toSet()
            ModelInfo(id, (o.num("context_window") ?: 0.0).toLong(), caps)
        }
    }

    /** One-shot chat completion. */
    fun chat(model: String, messages: List<Msg>, system: String? = null): ChatResult {
        val payload = payload(model, messages, system, stream = false)
        val (code, body) = call(cfg.baseUrl + "/chat/completions", "POST", payload, retry = true)
        if (code !in 200..299) throw ApiException(code, body.take(400))
        val root = Json.parse(body) as? JO ?: throw ApiException(code, "bad chat payload")
        val choice = root.arr("choices")?.items?.firstOrNull() as? JO
            ?: throw ApiException(code, "no choices in response")
        val message = choice.obj("message") ?: JO()
        val tools = message.arr("tool_calls")?.items?.mapNotNull { it as? JO } ?: emptyList()
        return ChatResult(message.str("content") ?: "", choice.str("finish_reason"), tools)
    }

    /** SSE streaming chat. onDelta fires per content fragment. */
    fun chatStream(
        model: String,
        messages: List<Msg>,
        system: String? = null,
        onDelta: (String) -> Unit
    ): ChatResult {
        val payload = payload(model, messages, system, stream = true)
        val sb = StringBuilder()
        var finish: String? = null
        val tools = mutableListOf<JO>()
        val (code, err) = streamCall(cfg.baseUrl + "/chat/completions", payload) { line ->
            if (!line.startsWith("data:")) return@streamCall
            val data = line.substring(5).trim()
            if (data.isEmpty() || data == "[DONE]") return@streamCall
            val root = try {
                Json.parse(data) as? JO
            } catch (e: Exception) {
                null
            } ?: return@streamCall
            val choice = root.arr("choices")?.items?.firstOrNull() as? JO ?: return@streamCall
            val delta = choice.obj("delta") ?: return@streamCall
            delta.str("content")?.let { frag ->
                if (frag.isNotEmpty()) {
                    sb.append(frag)
                    onDelta(frag)
                }
            }
            delta.arr("tool_calls")?.items?.forEach { t ->
                (t as? JO)?.let { tools.add(it) }
            }
            choice.str("finish_reason")?.let { finish = it }
        }
        if (code !in 200..299) throw ApiException(code, err.take(400))
        return ChatResult(sb.toString(), finish, tools)
    }

    // internals

    private fun payload(model: String, messages: List<Msg>, system: String?, stream: Boolean): String {
        val arr = JA()
        if (system != null) arr.items.add(Json.o("role" to Json.s("system"), "content" to Json.s(system)))
        for (m in messages) arr.items.add(Json.o("role" to Json.s(m.role), "content" to Json.s(m.content)))
        return Json.write(
            Json.o(
                "model" to Json.s(model),
                "messages" to Json.arrOf(arr.items),
                "stream" to Json.b(stream)
            )
        )
    }

    private fun headers(conn: HttpURLConnection) {
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("Accept", "application/json, text/event-stream")
        if (cfg.apiKey.isNotEmpty()) conn.setRequestProperty("Authorization", "Bearer " + cfg.apiKey)
    }

    private fun call(url: String, method: String, body: String?, retry: Boolean): Pair<Int, String> {
        var attempt = 0
        var last: Pair<Int, String> = 0 to ""
        while (true) {
            last = try {
                raw(url, method, body)
            } catch (e: Exception) {
                0 to (e.message ?: e.javaClass.simpleName)
            }
            val retryable = last.first == 0 || last.first == 429 || last.first in 500..599
            if (!retry || !retryable || attempt >= retries) return last
            attempt++
            Thread.sleep(350L * attempt)
        }
    }

    private fun raw(url: String, method: String, body: String?): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 15000
        conn.readTimeout = 60000
        headers(conn)
        if (body != null) {
            conn.doOutput = true
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        val code = conn.responseCode
        val stream = if (code >= 400) conn.errorStream else conn.inputStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        conn.disconnect()
        return code to text
    }

    private fun streamCall(url: String, body: String, onLine: (String) -> Unit): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 15000
        conn.readTimeout = 180000
        headers(conn)
        conn.doOutput = true
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        if (code >= 400) {
            val err = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            conn.disconnect()
            return code to err
        }
        conn.inputStream.bufferedReader(Charsets.UTF_8).use { r ->
            var line = r.readLine()
            while (line != null) {
                onLine(line)
                line = r.readLine()
            }
        }
        conn.disconnect()
        return code to ""
    }
}
