package ir.morvarid.desk.ai

import ir.morvarid.desk.core.Jalali
import ir.morvarid.desk.core.TextNorm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What the assistant is doing right now — shown as a live line in the chat. */
data class AgentActivity(
    val busy: Boolean = false,
    val label: String = "",
    val tools: List<String> = emptyList(),
    val tokensThisTurn: Int = 0,
    /** tokens the local skills saved this turn by answering instead of shipping ad text */
    val savedThisTurn: Int = 0
)

/**
 * The loop that turns a Persian sentence into work on the office database.
 *
 * Token discipline is the design, not an afterthought:
 *  - only the tools relevant to this message are described to the model,
 *  - results are compact JSON from local analysis, never raw ad text,
 *  - history is re-sent as question/answer pairs only (tool chatter is dropped),
 *  - identical tool calls inside one turn are answered from a cache,
 *  - and every request is metered against the daily budget before it leaves the phone.
 */
class MorvaridAgent(
    private val gateway: AiGateway,
    private val store: AiStore,
    private val keys: SecureKeys,
    private val skills: SkillSet,
    private val scope: CoroutineScope
) {

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages

    private val _activity = MutableStateFlow(AgentActivity())
    val activity: StateFlow<AgentActivity> = _activity

    private val _models = MutableStateFlow<List<AiModel>>(emptyList())
    val models: StateFlow<List<AiModel>> = _models

    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status

    private var running: Job? = null

    init {
        scope.launch { _messages.value = store.transcript.first() }
    }

    // ------------------------------------------------------------ key & model

    fun saveKey(providerId: String, key: String) = keys.save(providerId, key.trim())

    fun hasKey(providerId: String): Boolean = keys.has(providerId)

    fun keyPreview(providerId: String): String {
        val raw = keys.read(providerId)
        if (raw.isBlank()) return ""
        return "•".repeat(6) + " " + raw.takeLast(4)
    }

    /** Pulls the model list; also auto-selects the first model when none is chosen. */
    fun refreshModels(providerId: String? = null, onDone: (Int, String?) -> Unit = { _, _ -> }) {
        scope.launch {
            val cfg = store.current()
            val pid = providerId ?: cfg.providerId
            val provider = cfg.providers.firstOrNull { it.id == pid } ?: cfg.provider
            try {
                val list = gateway.listModels(provider, keys.read(pid))
                _models.value = list
                if (list.isNotEmpty() && cfg.modelId.isBlank()) store.setModel(list.first().id)
                onDone(list.size, null)
            } catch (e: Exception) {
                onDone(0, e.message ?: "خطا")
            }
        }
    }

    fun stop() {
        running?.cancel()
        running = null
        _activity.value = AgentActivity()
        _status.value = "متوقف شد"
    }

    // -------------------------------------------------------------------- send

    /** One user turn, run off the main thread. */
    fun send(text: String, onDone: (String?) -> Unit = { }) {
        val input = text.trim()
        if (input.isEmpty()) return
        running?.cancel()
        running = scope.launch {
            _activity.value = AgentActivity(busy = true, label = "در حال فکر کردن…")
            append(ChatMessage("user", input))
            try {
                turn(input)
                onDone(null)
            } catch (e: Exception) {
                val why = if (e is AiException) e.message ?: "خطا" else "خطای غیرمنتظره: " + (e.message ?: "")
                append(ChatMessage("system-note", why))
                onDone(why)
            } finally {
                _activity.value = AgentActivity()
            }
        }
    }

    private suspend fun turn(userText: String): String {
        val cfg = store.current()
        if (!cfg.enabled) throw AiException("هستهٔ هوش مصنوعی خاموش است؛ از تنظیمات روشنش کن.")
        val provider = cfg.provider
        val key = keys.read(provider.id)
        if (key.isBlank()) throw AiException("برای «${provider.label}» کلید API لازم است")

        val usedToday = store.spentToday()
        if (usedToday >= cfg.dailyTokenLimit) {
            throw AiException(
                "سقف مصرف امروز (" + TextNorm.faDigits(cfg.dailyTokenLimit.toString()) +
                    " توکن) پر شده است. از تنظیمات زیادش کن یا فردا ادامه بده."
            )
        }

        skills.beginTurn()
        val history = buildHistory(cfg)
        val schemas = skills.schemasFor(userText, cfg.allowWrites)
        val cache = HashMap<String, String>()
        val usedTools = ArrayList<String>()
        var turnTokens = 0
        var text = ""

        var answered = false
        for (round in 0 until MAX_ROUNDS) {
            _activity.value = AgentActivity(
                busy = true,
                label = if (round == 0) "در حال فکر کردن…" else "خواندن نتیجهٔ ابزارها…",
                tools = usedTools.toList(),
                tokensThisTurn = turnTokens,
                savedThisTurn = skills.savedThisTurn
            )
            val reply = gateway.chat(
                provider = provider,
                key = key,
                modelId = cfg.modelId,
                messages = history,
                tools = schemas,
                maxTokens = cfg.maxReplyTokens,
                temperature = cfg.temperature
            )
            turnTokens += reply.usage.total
            store.record(reply.usage, cfg.modelId)
            if (reply.text.isNotBlank()) text = reply.text

            if (reply.calls.isEmpty()) {
                // Many gateways answer a file question by typing out the tool call as JSON.
                // Run it instead of showing it, then let the next round do the talking.
                val ghost = reply.text.isNotBlank().let { AnswerPolish.recoverToolCall(reply.text) }
                if (ghost != null && ghost.name in skills.catalog) {
                    _activity.value = _activity.value.copy(label = "ابزار: " + humanTool(ghost.name))
                    val out = skills.execute(ghost.name, ghost.argsJson, cfg.allowWrites)
                    if (ghost.name !in usedTools) usedTools += ghost.name
                    history += WireMessage(role = "assistant", calls = listOf(ToolCall("ghost-$round", ghost.name, ghost.argsJson)))
                    history += WireMessage(role = "tool", content = clamp(out), callId = "ghost-$round")
                    continue
                }
                answered = true
                break
            }

            reply.calls.take(MAX_CALLS_PER_ROUND).forEach { call ->
                _activity.value = _activity.value.copy(
                    label = "ابزار: " + humanTool(call.name),
                    tools = usedTools + call.name,
                    tokensThisTurn = turnTokens,
                    savedThisTurn = skills.savedThisTurn
                )
                val cacheKey = call.name + "|" + call.argsJson
                val out = cache[cacheKey] ?: skills.execute(call.name, call.argsJson, cfg.allowWrites)
                    .also { cache[cacheKey] = it }
                if (call.name !in usedTools) usedTools += call.name
                _activity.value = _activity.value.copy(savedThisTurn = skills.savedThisTurn)
                history += WireMessage(role = "assistant", calls = listOf(call))
                history += WireMessage(role = "tool", content = clamp(out), callId = call.id)
            }
        }

        // Out of rounds (or the model kept calling tools): make it answer from what it has.
        val tail = if (answered) null else gateway.chat(
            provider = provider,
            key = key,
            modelId = cfg.modelId,
            messages = history,
            tools = emptyList(),
            maxTokens = cfg.maxReplyTokens,
            temperature = cfg.temperature
        )
        if (tail != null) {
            turnTokens += tail.usage.total
            store.record(tail.usage, cfg.modelId)
            if (tail.text.isNotBlank()) text = tail.text
        }

        var answer = AnswerPolish.polish(text)
        if (answer.isBlank()) {
            val found = skills.cards.value.size
            answer = if (found > 0) {
                TextNorm.faDigits(found.toString()) + " فایل را در پایین همین گفت‌وگو آوردم؛ " +
                    "روی هر کدام بزنی پروندهٔ کاملش باز می‌شود."
            } else {
                "کارت را باز کردم و نتیجه را در همان صفحه‌ای که هستی نشان می‌دهم."
            }
        }
        append(ChatMessage("assistant", answer, tools = usedTools, tokens = turnTokens))
        _status.value = TextNorm.faDigits(turnTokens.toString()) + " توکن · " +
            TextNorm.faDigits(skills.savedThisTurn.toString()) + " توکن محلی ذخیره شد"
        return answer
    }

    // ----------------------------------------------------------------- history

    private suspend fun buildHistory(cfg: AiConfig): MutableList<WireMessage> {
        val out = ArrayList<WireMessage>()
        out += WireMessage("system", systemPrompt(cfg))
        _messages.value
            .filter { it.role == "user" || it.role == "assistant" }
            .takeLast(cfg.historyTurns * 2)
            .forEach { out += WireMessage(it.role, it.text) }
        return out
    }

    private suspend fun systemPrompt(cfg: AiConfig): String {
        val today = Jalali.formatMillis(System.currentTimeMillis())
        val left = (cfg.dailyTokenLimit - store.spentToday()).coerceAtLeast(0)
        val writes = if (cfg.allowWrites) "مجاز" else "فقط خواندن"
        return "تو «دستیار مروارید» هستی: بازوی عملیاتی یک مشاور املاک در تهران روی داده‌های واقعی این دفتر.\n" +
            "امروز $today | باقی‌ماندهٔ توکن امروز $left | دسترسی نوشتن: $writes\n" +
            "۰. پاسخ فقط متن فارسی است. هرگز JSON، کد، نام ابزار، یا خروجی خام ابزار را " +
            "نشان نده؛ اگر فایل لازم است، ابزار را صدا بزن — فایل‌ها خودش برای کاربر کارت می‌شود.\n" +
            "۱. برای هر عدد، فهرست یا تحلیل، ابزار بزن؛ حدس نزن و دادهٔ تکراری نگیر.\n" +
            "۲. فارسی، کوتاه و کاری (حداکثر ۹۰ کلمه، مگر تحلیل کامل بخواهند). " +
            "قیمت را به «میلیارد/میلیون تومان» و متراژ را به «متر» بگو.\n" +
            "۳. اگر کاربر لیست می‌خواهد: search_files یا hot_files را بزن، با show_files همان " +
            "فیلتر را روی صفحه بنشان، و فقط در یک خط بگو چه چیزی پیدا شد (شماره فایل را تایپ نکن).\n" +
            "۴. برای حذف یا تغییر داده، اگر کاربر صریحاً تأیید نکرده، اول بپرس.\n" +
            "۵. در تحلیل حتماً این‌ها را وقتی مربوط است بگو: میانهٔ قیمت، فاصلهٔ فایل از میانه، " +
            "فایل شخصی/مالکی بودن، داغی پروژه، و یک پیشنهاد اقدام بعدی.\n" +
            "۶. خروجی خام ابزار را برای کاربر بازگو نکن؛ به تصمیم ترجمه‌اش کن.\n" +
            "۷. صرفه‌جویی در توکن بخشی از کیفیت کار است: کمترین ابزار، تازه‌ترین اطلاعات."
    }

    private fun clamp(text: String): String =
        if (text.length <= MAX_TOOL_CHARS) text else text.substring(0, MAX_TOOL_CHARS) + "…"

    /** Persian name of a tool, from the same table the settings screen reports. */
    private fun humanTool(name: String): String = skills.toolLabel(name)

    private suspend fun append(message: ChatMessage) {
        val next = _messages.value + message
        _messages.value = next
        store.saveTranscript(next)
    }

    suspend fun clearChat() {
        _messages.value = emptyList()
        store.clearTranscript()
    }

    private companion object {
        const val MAX_ROUNDS = 4
        const val MAX_CALLS_PER_ROUND = 4
        const val MAX_TOOL_CHARS = 3_200
    }
}
