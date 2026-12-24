package ai.arena.darli.data

import ai.arena.darli.api.Msg
import ai.arena.darli.api.ProviderCfg
import ai.arena.darli.api.ProviderClient

/**
 * Pure-JVM chat state: history + streaming send with stop support.
 * UI threads attach via callbacks (callers wrap them in runOnUiThread).
 */
object ChatStore {

    const val SYSTEM =
        "تو «دارلی»، دستیار هوش مصنوعی کاربر هستی. به فارسی روان و مفید پاسخ بده. " +
            "برای کد، بلوک کد با زبان مشخص بنویس. مختصر و حرفه‌ای باش."

    class Turn(val role: String) {
        @Volatile var content: String = ""
    }

    val turns = mutableListOf<Turn>()
    @Volatile var streaming: Boolean = false
    @Volatile var stopRequested: Boolean = false

    fun clear() {
        synchronized(turns) { turns.clear() }
    }

    /** Request messages: non-empty turns only (never send a blank assistant stub). */
    fun apiMsgs(): List<Msg> = synchronized(turns) {
        turns.filter { it.content.isNotEmpty() }.map { Msg(it.role, it.content) }
    }

    /**
     * Append user turn, start background SSE stream into a new assistant turn.
     * onTurn fires synchronously on the caller thread (once per turn);
     * onDelta/onDone fire on the worker thread.
     * onDone err: null = ok, "__stop__" = user stopped, else error text.
     */
    fun send(
        cfg: ProviderCfg,
        model: String,
        userText: String,
        onTurn: (Turn) -> Unit,
        onDelta: (Turn, String) -> Unit,
        onDone: (Turn, String?) -> Unit
    ) {
        if (streaming) return
        val user = Turn("user").apply { content = userText }
        synchronized(turns) { turns.add(user) }
        onTurn(user)

        val request = apiMsgs() // history + this user message
        val bot = Turn("assistant")
        synchronized(turns) { turns.add(bot) }
        streaming = true
        stopRequested = false
        onTurn(bot)

        Thread {
            var err: String? = null
            try {
                val client = ProviderClient(cfg)
                client.chatStream(model, request, SYSTEM) { frag ->
                    if (stopRequested) throw RuntimeException("__stop__")
                    bot.content += frag
                    onDelta(bot, frag)
                }
            } catch (e: Exception) {
                err = if (stopRequested || e.message == "__stop__") "__stop__"
                else (e.message ?: e.javaClass.simpleName)
                if (err != "__stop__") {
                    bot.content = if (bot.content.isEmpty()) "⚠️ " + err
                    else bot.content + "\n⚠️ " + err
                }
            } finally {
                streaming = false
                onDone(bot, err)
            }
        }.start()
    }
}
