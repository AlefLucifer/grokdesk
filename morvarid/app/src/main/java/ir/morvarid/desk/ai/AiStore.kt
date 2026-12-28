package ir.morvarid.desk.ai

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.aiDataStore by preferencesDataStore(name = "morvarid_ai")

/** One line of the assistant transcript. */
data class ChatMessage(
    val role: String,          // user | assistant | tool | system-note
    val text: String,
    val at: Long = System.currentTimeMillis(),
    val tools: List<String> = emptyList(),
    val tokens: Int = 0
) {
    val isUser: Boolean get() = role == "user"
}

/**
 * Persistent state of the assistant: which gateway and model are active, the per-day token
 * ledger, and the transcript. Keys are *not* here — they live in [SecureKeys].
 *
 * Day buckets are keyed `yyyy-MM-dd` so the budget resets on the calendar, not on a timer.
 */
class AiStore(context: Context) {

    private val store = context.applicationContext.aiDataStore

    private object Keys {
        val ENABLED = booleanPreferencesKey("ai_enabled")
        val PROVIDER = stringPreferencesKey("ai_provider")
        val MODEL = stringPreferencesKey("ai_model")
        val PROVIDERS = stringPreferencesKey("ai_providers_json")
        val ALLOW_WRITES = booleanPreferencesKey("ai_allow_writes")
        val DAILY_LIMIT = intPreferencesKey("ai_daily_limit")
        val MAX_TOKENS = intPreferencesKey("ai_max_tokens")
        val TEMPERATURE = intPreferencesKey("ai_temperature_x100")
        val HISTORY = intPreferencesKey("ai_history_turns")
        val LEDGER = stringPreferencesKey("ai_ledger_json")
        val TRANSCRIPT = stringPreferencesKey("ai_transcript_json")
    }

    // ---- config --------------------------------------------------------------

    val config: Flow<AiConfig> = store.data.map { p ->
        val custom = parseProviders(p[Keys.PROVIDERS])
        AiConfig(
            enabled = p[Keys.ENABLED] ?: false,
            providerId = p[Keys.PROVIDER] ?: AiConfig.DEFAULT_PROVIDERS[0].id,
            modelId = p[Keys.MODEL] ?: "",
            providers = AiConfig.DEFAULT_PROVIDERS + custom,
            allowWrites = p[Keys.ALLOW_WRITES] ?: true,
            dailyTokenLimit = p[Keys.DAILY_LIMIT] ?: 250_000,
            maxReplyTokens = p[Keys.MAX_TOKENS] ?: 700,
            temperature = (p[Keys.TEMPERATURE] ?: 30) / 100.0,
            historyTurns = (p[Keys.HISTORY] ?: 5).coerceIn(1, 20)
        )
    }

    suspend fun current(): AiConfig = config.first()

    suspend fun setEnabled(on: Boolean) = store.edit { it[Keys.ENABLED] = on }

    suspend fun setProvider(id: String) = store.edit { it[Keys.PROVIDER] = id }

    suspend fun setModel(id: String) = store.edit { it[Keys.MODEL] = id }

    suspend fun setAllowWrites(on: Boolean) = store.edit { it[Keys.ALLOW_WRITES] = on }

    suspend fun setDailyLimit(tokens: Int) =
        store.edit { it[Keys.DAILY_LIMIT] = tokens.coerceIn(1_000, 5_000_000) }

    suspend fun setMaxTokens(tokens: Int) =
        store.edit { it[Keys.MAX_TOKENS] = tokens.coerceIn(120, 4_000) }

    suspend fun setTemperature(value: Double) =
        store.edit { it[Keys.TEMPERATURE] = (value * 100).toInt().coerceIn(0, 150) }

    suspend fun setHistoryTurns(turns: Int) =
        store.edit { it[Keys.HISTORY] = turns.coerceIn(1, 20) }

    /** Adds (or replaces, by id) a custom gateway. */
    suspend fun addProvider(label: String, baseUrl: String, note: String = ""): AiProvider {
        val provider = AiProvider(
            id = "custom_" + System.currentTimeMillis().toString(36),
            label = label.ifBlank { baseUrl },
            baseUrl = baseUrl,
            note = note,
            builtin = false
        )
        val existing = current().providers.filterNot { it.builtin } + provider
        store.edit { it[Keys.PROVIDERS] = writeProviders(existing) }
        return provider
    }

    suspend fun removeProvider(id: String) {
        val kept = current().providers.filter { it.id != id || it.builtin }
        store.edit { it[Keys.PROVIDERS] = writeProviders(kept.filterNot { it.builtin }) }
        val active = current()
        if (active.providerId == id) setProvider(AiConfig.DEFAULT_PROVIDERS[0].id)
    }

    // ---- token ledger --------------------------------------------------------

    val usage: Flow<AiUsage> = store.data.map { p -> parseLedger(p[Keys.LEDGER]) }

    /** Adds one request's cost to today's bucket and to the running total. */
    suspend fun record(used: TokenUsage, model: String) {
        if (used.total <= 0) return
        val today = dayKey()
        val json = JSONObject(store.data.first()[Keys.LEDGER] ?: "{}")
        val days = json.optJSONObject("days") ?: JSONObject()
        days.put(today, days.optInt(today, 0) + used.total)
        val models = json.optJSONObject("models") ?: JSONObject()
        models.put(model, models.optInt(model, 0) + used.total)
        json.put("days", days)
        json.put("models", models)
        json.put("total", json.optLong("total", 0L) + used.total)
        json.put("requests", json.optLong("requests", 0L) + 1)
        json.put("lastAt", System.currentTimeMillis())
        store.edit { it[Keys.LEDGER] = json.toString() }
    }

    /**
     * Books one local skill run: how many times it fired and how much raw ad text it replaced.
     * This is the "power" half of the report — tokens spent is only half the story if the tool
     * did the work of 400 ads locally.
     */
    suspend fun recordTool(name: String, savedTokens: Int) {
        if (name.isBlank()) return
        val json = JSONObject(store.data.first()[Keys.LEDGER] ?: "{}")
        val tools = json.optJSONObject("tools") ?: JSONObject()
        tools.put(name, tools.optInt(name, 0) + 1)
        json.put("tools", tools)
        if (savedTokens > 0) json.put("saved", json.optLong("saved", 0L) + savedTokens)
        json.put("lastAt", System.currentTimeMillis())
        store.edit { it[Keys.LEDGER] = json.toString() }
    }

    suspend fun spentToday(): Int = parseLedger(store.data.first()[Keys.LEDGER]).today

    suspend fun resetLedger() = store.edit { it.remove(Keys.LEDGER) }

    // ---- transcript ----------------------------------------------------------

    val transcript: Flow<List<ChatMessage>> = store.data.map { p ->
        parseTranscript(p[Keys.TRANSCRIPT])
    }

    suspend fun saveTranscript(messages: List<ChatMessage>) {
        val arr = JSONArray()
        messages.takeLast(MAX_TRANSCRIPT).forEach { m ->
            arr.put(
                JSONObject()
                    .put("role", m.role)
                    .put("text", m.text)
                    .put("at", m.at)
                    .put("tokens", m.tokens)
                    .put("tools", JSONArray(m.tools))
            )
        }
        store.edit { it[Keys.TRANSCRIPT] = arr.toString() }
    }

    suspend fun clearTranscript() = store.edit { it[Keys.TRANSCRIPT] = "[]" }

    // ---- helpers -------------------------------------------------------------

    private fun parseProviders(raw: String?): List<AiProvider> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                AiProvider(
                    id = o.getString("id"),
                    label = o.optString("label"),
                    baseUrl = o.optString("baseUrl"),
                    note = o.optString("note"),
                    builtin = false
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun writeProviders(list: List<AiProvider>): String {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("label", it.label)
                    .put("baseUrl", it.baseUrl)
                    .put("note", it.note)
            )
        }
        return arr.toString()
    }

    private fun parseLedger(raw: String?): AiUsage {
        val json = runCatching { JSONObject(raw ?: "{}") }.getOrDefault(JSONObject())
        val days = json.optJSONObject("days") ?: JSONObject()
        val today = days.optInt(dayKey(), 0)
        val models = json.optJSONObject("models") ?: JSONObject()
        val byModel = LinkedHashMap<String, Int>()
        for (k in models.keys()) byModel[k] = models.optInt(k, 0)
        return AiUsage(
            today = today,
            week = last7Days(days),
            total = json.optLong("total", 0L).toInt(),
            requests = json.optLong("requests", 0L).toInt(),
            lastAt = json.optLong("lastAt", 0L),
            byModel = byModel,
            byTool = parseCounts(json.optJSONObject("tools")),
            savedTokens = json.optLong("saved", 0L).toInt()
        )
    }

    private fun parseCounts(obj: JSONObject?): Map<String, Int> {
        if (obj == null) return emptyMap()
        val out = LinkedHashMap<String, Int>()
        for (k in obj.keys()) out[k] = obj.optInt(k, 0)
        return out
    }

    private fun last7Days(days: JSONObject): Int {
        var sum = 0
        for (i in 0..6) sum += days.optInt(dayKey(i), 0)
        return sum
    }

    private fun parseTranscript(raw: String?): List<ChatMessage> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                val toolsArr = o.optJSONArray("tools")
                ChatMessage(
                    role = o.optString("role"),
                    text = o.optString("text"),
                    at = o.optLong("at", System.currentTimeMillis()),
                    tokens = o.optInt("tokens", 0),
                    tools = List(toolsArr?.length() ?: 0) { j -> toolsArr?.optString(j) ?: "" }
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun dayKey(backDays: Int = 0): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US)
            .format(Date(System.currentTimeMillis() - backDays * 86_400_000L))

    private companion object {
        const val MAX_TRANSCRIPT = 80
    }
}
