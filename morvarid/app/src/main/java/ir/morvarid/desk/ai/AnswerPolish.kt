package ir.morvarid.desk.ai

import ir.morvarid.desk.core.TextNorm
import org.json.JSONArray
import org.json.JSONObject

/**
 * Some models cannot resist answering a file question with the JSON they were handed, even
 * after being told not to. The user asked for files, not code — so instead of hoping, the
 * answer is normalised here:
 *
 *  - fenced blocks and raw JSON are converted into readable Persian lines,
 *  - a JSON *tool call* written as prose is recovered and run instead of displayed,
 *  - markdown noise (`**`, table rules) is stripped,
 *  - and if nothing survives but the skills did find files, a plain sentence is returned.
 *
 * Everything is defensive: a shape we do not recognise is cut, never shown as code.
 */
object AnswerPolish {

    /** A tool call the model wrote as text instead of emitting as a function call. */
    data class Recovered(val name: String, val argsJson: String)

    private val FENCE = Regex("```[a-zA-Z0-9_+-]*")
    private val LISTING_KEYS = listOf("t", "title", "name", "id", "price", "project")

    fun recoverToolCall(text: String): Recovered? {
        val body = unwrap(text) ?: return null
        val obj = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val name = listOf("name", "tool", "function", "tool_name", "action")
            .firstNotNullOfOrNull { key -> obj.optString(key).takeIf { it.isNotBlank() && it.length < 40 } }
            ?: return null
        val args = when (val raw = obj.opt("arguments") ?: obj.opt("args") ?: obj.opt("params")) {
            is JSONObject -> raw.toString()
            is String -> raw
            null -> "{}"
            else -> "{}"
        }
        return Recovered(name, args)
    }

    fun polish(raw: String): String {
        var text = raw.trim()
        if (text.isEmpty()) return ""

        // whole reply is a JSON blob: read it, do not show it
        unwrap(text)?.let { body ->
            if (looksStructured(body)) {
                val rendered = renderStructured(body)
                if (rendered.isNotBlank()) return rendered
            }
        }

        // remove fences, rendering any JSON block they wrapped
        text = FENCE.replace(text, "\n")
        Regex("\\{[\\s\\S]*\\}|\\[[\\s\\S]*\\]").findAll(text).toList().forEach { match ->
            val inner = match.value
            if (looksStructured(inner)) {
                val rendered = renderStructured(inner)
                if (rendered.isNotBlank()) text = text.replace(inner, rendered)
            }
        }

        text = text
            .replace(Regex("(?m)^\\s*\\|?[-: ]{3,}\\|?\\s*$"), "")   // markdown table rules
            .replace(Regex("(?m)^\\s*\\|(.+)\\|\\s*$")) { m ->       // table rows -> one line
                val cells = m.groupValues[1].split("|").map { it.trim() }.filter { it.isNotEmpty() }
                "• " + cells.joinToString(" · ")
            }
            .replace("**", "")
            .replace("__", "")
            .replace(Regex("(?m)^#{1,4}\\s*"), "")
            .replace(Regex("[ \\t]+\\n"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()

        // a reply that is still braces: drop it rather than show garbage
        if (text.length < 3 && text.isNotEmpty()) return ""
        return if (text.startsWith("{") || text.startsWith("[")) "" else text
    }

    // ------------------------------------------------------------- rendering

    private fun unwrap(text: String): String? {
        val stripped = FENCE.replace(text, "").trim()
        return if (stripped.startsWith("{") || stripped.startsWith("[")) stripped else null
    }

    private fun looksStructured(body: String): Boolean =
        body.length < 20_000 && LISTING_KEYS.any { body.contains("\"$it\"") } ||
            body.trimStart().let { it.startsWith("{") || it.startsWith("[") }

    /** Turns files/objects into short Persian lines — the shape a consultant actually reads. */
    private fun renderStructured(body: String): String {
        val arr = runCatching { JSONArray(body) }.getOrNull()
            ?: runCatching { JSONObject(body).optJSONArray("files") }.getOrNull()
            ?: return singleObject(body)
        if (arr.length() == 0) return ""
        val lines = ArrayList<String>(arr.length())
        for (i in 0 until arr.length().coerceAtMost(12)) {
            val o = runCatching { arr.getJSONObject(i) }.getOrNull() ?: continue
            val line = lineFor(o)
            if (line.isNotBlank()) lines += line
        }
        return lines.joinToString("\n")
    }

    private fun singleObject(body: String): String {
        val o = runCatching { JSONObject(body) }.getOrNull() ?: return ""
        listOf("message", "answer", "text", "result", "note").forEach { key ->
            val v = o.optString(key)
            if (v.isNotBlank() && v.length > 3) return v
        }
        val file = lineFor(o)
        return file
    }

    private fun lineFor(o: JSONObject): String {
        val title = o.optString("t").ifBlank { o.optString("title") }.ifBlank { o.optString("name") }
        if (title.isBlank()) {
            val customer = o.optString("customer")
            val whenText = o.optString("when")
            val note = o.optString("note")
            return listOf(customer, whenText, note).filter { it.isNotBlank() }.joinToString(" · ")
                .let { if (it.isBlank()) "" else "• $it" }
        }
        val price = money(o.opt("price") ?: o.opt("price_toman") ?: o.opt("budget"))
        val project = o.optString("project").ifBlank { o.optString("district") }
        val meter = o.optInt("meter", 0).takeIf { it > 0 }
        val parts = ArrayList<String>(4)
        parts += title
        if (price.isNotBlank()) parts += price
        if (meter != null) parts += TextNorm.faDigits("$meter") + " متر"
        if (project.isNotBlank() && project != "-") parts += project
        return "• " + parts.joinToString(" — ")
    }

    /** Toman → «۳٫۲ میلیارد تومان» / «۴۵۰ میلیون تومان». */
    private fun money(value: Any?): String {
        val toman = (value as? Number)?.toLong() ?: value?.toString()?.toLongOrNull() ?: return ""
        if (toman <= 0L) return ""
        val billion = toman / 1_000_000_000.0
        return when {
            billion >= 1.0 -> {
                val tenths = kotlin.math.round(billion * 10.0).toLong()
                TextNorm.faDigits("${tenths / 10}.${tenths % 10}") + " میلیارد تومان"
            }
            toman / 1_000_000L >= 1 ->
                TextNorm.faDigits((toman / 1_000_000L).toString()) + " میلیون تومان"
            else -> TextNorm.faDigits(toman.toString()) + " تومان"
        }
    }
}
