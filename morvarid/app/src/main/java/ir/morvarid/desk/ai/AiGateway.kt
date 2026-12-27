package ir.morvarid.desk.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** A message exactly as the OpenAI wire format wants it. */
data class WireMessage(
    val role: String,                       // system | user | assistant | tool
    val content: String = "",
    val calls: List<ToolCall> = emptyList(),
    val callId: String = ""
)

/** One model answer: prose, requested tools, and what it cost. */
data class AiTurn(
    val text: String,
    val calls: List<ToolCall>,
    val usage: TokenUsage,
    val finishReason: String,
    val latencyMs: Long
)

/**
 * A tool the assistant may call: a name, a one-line Persian description for the model, and
 * a JSON schema of parameters. Schemas are kept tiny on purpose — every character here is
 * paid for on every request.
 */
data class ToolSchema(
    val name: String,
    val description: String,
    /** property name -> {type, description} */
    val properties: Map<String, Pair<String, String>> = emptyMap(),
    val required: List<String> = emptyList()
) {
    fun toJson(): JSONObject {
        val props = JSONObject()
        properties.forEach { (key, pair) ->
            props.put(key, JSONObject().put("type", pair.first).put("description", pair.second))
        }
        val schema = JSONObject()
            .put("type", "object")
            .put("properties", props)
        if (required.isNotEmpty()) schema.put("required", JSONArray(required))
        return JSONObject()
            .put("type", "function")
            .put("function", JSONObject().put("name", name).put("description", description).put("parameters", schema))
    }
}

/**
 * A deliberately thin OpenAI-compatible client: the same `chat/completions` shape works for
 * FreeModel, AnyModel and any gateway the user pastes. No SDK and no generated DTOs — only
 * `choices[0].message` and `usage` are read, so a gateway adding fields cannot break the app.
 *
 * Failures are translated into one Persian line, because a consultant only needs to know
 * whether the key is wrong, the budget is spent, or the service is down.
 */
class AiGateway(private val http: OkHttpClient = defaultClient()) {

    /** `GET {root}/models` — validates the key and fills the model picker at once. */
    suspend fun listModels(provider: AiProvider, key: String): List<AiModel> =
        withContext(Dispatchers.IO) {
            if (provider.root.isEmpty()) throw AiException("نشانی سرویس خالی است")
            val request = Request.Builder()
                .url(provider.root + "/models")
                .header("Authorization", "Bearer " + key.trim())
                .header("Accept", "application/json")
                .get()
                .build()
            val body = execute(request, provider)
            val arr = body.optJSONArray("data") ?: JSONArray()
            val out = ArrayList<AiModel>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { o.optString("name") }
                if (id.isBlank()) continue
                out += AiModel(
                    id = id,
                    label = o.optString("name", id).ifBlank { id },
                    inputPer1k = safeDouble(o, "price_per_1k_input", "input_price_per_1k"),
                    outputPer1k = safeDouble(o, "price_per_1k_output", "output_price_per_1k")
                )
            }
            out.distinctBy { it.id }.sortedBy { it.id }
        }

    /** One completion turn. Requested tool calls are returned for the agent to execute. */
    suspend fun chat(
        provider: AiProvider,
        key: String,
        modelId: String,
        messages: List<WireMessage>,
        tools: List<ToolSchema>,
        maxTokens: Int,
        temperature: Double
    ): AiTurn = withContext(Dispatchers.IO) {
        if (provider.root.isEmpty()) throw AiException("نشانی سرویس خالی است")
        if (key.isBlank()) throw AiException("کلید API برای «" + provider.label + "» ثبت نشده")
        if (modelId.isBlank()) throw AiException("اول یک مدل انتخاب کنید")

        val payload = JSONObject()
            .put("model", modelId)
            .put("temperature", temperature)
            .put("max_tokens", maxTokens)
            .put("messages", wiresToJson(messages))
        if (tools.isNotEmpty()) {
            val arr = JSONArray()
            tools.forEach { arr.put(it.toJson()) }
            payload.put("tools", arr)
        }

        val started = System.currentTimeMillis()
        val request = Request.Builder()
            .url(provider.root + "/chat/completions")
            .header("Authorization", "Bearer " + key.trim())
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON_TYPE))
            .build()
        val json = execute(request, provider)
        val choice = json.optJSONArray("choices")?.optJSONObject(0)
            ?: throw AiException("پاسخ سرویس قابل خواندن نبود")
        val message = choice.optJSONObject("message") ?: JSONObject()
        val usage = json.optJSONObject("usage") ?: JSONObject()
        val calls = ArrayList<ToolCall>()
        message.optJSONArray("tool_calls")?.let { arr ->
            for (i in 0 until arr.length()) {
                val tc = arr.optJSONObject(i) ?: continue
                val fn = tc.optJSONObject("function") ?: continue
                val name = fn.optString("name")
                if (name.isBlank()) continue
                calls += ToolCall(
                    id = tc.optString("id", "call_$i"),
                    name = name,
                    argsJson = fn.optString("arguments", "{}")
                )
            }
        }
        AiTurn(
            text = message.optString("content", "").trim(),
            calls = calls,
            usage = TokenUsage(
                input = usage.optInt("prompt_tokens", 0),
                output = usage.optInt("completion_tokens", 0)
            ),
            finishReason = choice.optString("finish_reason", "stop"),
            latencyMs = System.currentTimeMillis() - started
        )
    }

    private fun wiresToJson(messages: List<WireMessage>): JSONArray {
        val arr = JSONArray()
        messages.forEach { m ->
            val o = JSONObject()
            when {
                m.role == "tool" -> o.put("role", "tool")
                    .put("tool_call_id", m.callId)
                    .put("content", m.content)

                m.role == "assistant" && m.calls.isNotEmpty() -> {
                    val calls = JSONArray()
                    m.calls.forEachIndexed { i, c ->
                        calls.put(
                            JSONObject()
                                .put("id", c.id.ifBlank { "call_$i" })
                                .put("type", "function")
                                .put(
                                    "function",
                                    JSONObject().put("name", c.name).put("arguments", c.argsJson)
                                )
                        )
                    }
                    o.put("role", "assistant").put("tool_calls", calls)
                    if (m.content.isNotBlank()) o.put("content", m.content)
                }

                else -> o.put("role", m.role).put("content", m.content)
            }
            arr.put(o)
        }
        return arr
    }

    private fun execute(request: Request, provider: AiProvider): JSONObject {
        val response = try {
            http.newCall(request).execute()
        } catch (e: Exception) {
            throw AiException("اتصال به " + provider.label + " برقرار نشد: " + (e.message ?: "خطا"))
        }
        val body = response.use { it.body?.string() ?: "" }
        if (!response.isSuccessful) throw AiException(explain(response.code, body, provider.label))
        return runCatching { JSONObject(body) }
            .getOrNull() ?: throw AiException("پاسخ " + provider.label + " JSON نبود")
    }

    /** Turns an HTTP status into the one sentence that tells the user what to do next. */
    private fun explain(code: Int, body: String, label: String): String {
        val detail = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("").take(180)
        return when (code) {
            401, 403 -> "کلید API در «$label» پذیرفته نشد" + (if (detail.isBlank()) "" else " · $detail")
            402 -> "اعتبار «$label» تمام شده است" + (if (detail.isBlank()) "" else " · $detail")
            404 -> "مدل یا نشانی در «$label» پیدا نشد" + (if (detail.isBlank()) "" else " · $detail")
            429 -> "محدودیت تعداد درخواست در «$label» — چند لحظه دیگر دوباره امتحان کنید"
            in 500..599 -> "سرویس «$label» موقتاً از دسترس خارج است"
            else -> "خطای $code از «$label»" + (if (detail.isBlank()) "" else " · $detail")
        }
    }

    private fun safeDouble(o: JSONObject, vararg keys: String): Double {
        keys.forEach { k ->
            val v = o.optDouble(k, Double.NaN)
            if (!v.isNaN()) return v
        }
        return 0.0
    }

    private companion object {
        val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
