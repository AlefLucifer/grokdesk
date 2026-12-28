package ir.morvarid.desk.ai

/**
 * A gateway the office can talk to. Everything here is OpenAI-compatible: the two
 * built-in providers (FreeModel, AnyModel) and any custom endpoint the user pastes all
 * answer `GET {base}/models` and `POST {base}/chat/completions`.
 *
 * [key] is never persisted in this object — it lives in [SecureKeys] and is injected only
 * for the duration of a request.
 */
data class AiProvider(
    val id: String,
    val label: String,
    val baseUrl: String,
    val note: String = "",
    val builtin: Boolean = false
) {
    /** Normalise whatever the user typed into a usable `.../v1` root. */
    val root: String
        get() {
            var b = baseUrl.trim().trimEnd('/')
            if (b.isEmpty()) return ""
            if (!b.startsWith("http://") && !b.startsWith("https://")) b = "https://$b"
            if (!b.endsWith("/v1")) b = "$b/v1"
            return b
        }
}

/** One selectable model with the price the gateway advertises, when it advertises one. */
data class AiModel(
    val id: String,
    val label: String = id,
    val inputPer1k: Double = 0.0,
    val outputPer1k: Double = 0.0
) {
    val priceNote: String
        get() = if (inputPer1k <= 0.0 && outputPer1k <= 0.0) ""
        else "ورودی \$$inputPer1k · خروجی \$$outputPer1k / ۱٬۰۰۰"
}

/** Assistant configuration, persisted in `morvarid_ai`. */
data class AiConfig(
    val enabled: Boolean = false,
    val providerId: String = "freemodel",
    val modelId: String = "",
    val providers: List<AiProvider> = DEFAULT_PROVIDERS,
    /** Let the assistant change data (rules, filters, customers, reminders). */
    val allowWrites: Boolean = true,
    /** Hard stop for the day; the counter resets on the first request after midnight. */
    val dailyTokenLimit: Int = 250_000,
    val maxReplyTokens: Int = 700,
    val temperature: Double = 0.3,
    /** How many previous turns are re-sent (kept small on purpose — see Agent). */
    val historyTurns: Int = 5
) {
    val provider: AiProvider
        get() = providers.firstOrNull { it.id == providerId } ?: providers.firstOrNull() ?: DEFAULT_PROVIDERS[0]

    companion object {
        val DEFAULT_PROVIDERS = listOf(
            AiProvider(
                id = "freemodel",
                label = "FreeModel",
                baseUrl = "https://freemodel.in/v1",
                note = "پلن رایگان: ۱ میلیون توکن در ماه، کلید با fm_ شروع می‌شود",
                builtin = true
            ),
            AiProvider(
                id = "anymodel",
                label = "AnyModel",
                baseUrl = "https://anymodel.org/v1",
                note = "پرداخت به‌ازای توکن؛ با اتصال تلگرام ۵ میلیون توکن هدیه",
                builtin = true
            )
        )
    }
}

/** Token accounting for one request. */
data class TokenUsage(
    val input: Int = 0,
    val output: Int = 0
) {
    val total: Int get() = input + output
}

/** Aggregated spend, shown on the dashboard. */
data class AiUsage(
    val today: Int = 0,
    val week: Int = 0,
    val total: Int = 0,
    val requests: Int = 0,
    val lastAt: Long = 0L,
    val byModel: Map<String, Int> = emptyMap(),
    /** how many times each local skill was run, all-time */
    val byTool: Map<String, Int> = emptyMap(),
    /** rough estimate of raw ad-text tokens the local skills kept out of the request */
    val savedTokens: Int = 0
) {
    val toolCalls: Int get() = byTool.values.sum()
    fun shareOf(limit: Int): Float =
        if (limit <= 0) 0f else (today.toFloat() / limit.toFloat()).coerceIn(0f, 1f)

    fun budgetLeft(limit: Int): Int = (limit - today).coerceAtLeast(0)
}

/** A tool the model may call. [write] tools are hidden unless the user allowed changes. */
data class ToolCall(val id: String, val name: String, val argsJson: String)

class AiException(message: String) : Exception(message)
