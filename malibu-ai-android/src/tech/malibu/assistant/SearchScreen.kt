package tech.malibu.assistant

import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

/**
 * Deep search (DuckDuckGo/Bing → fetch → synthesize with citations), deep thinking,
 * article writing presets — all on the same Malibu API.
 */
class SearchScreen(private val act: MainActivity) {

    val view: View
    private val ctx = act
    private val ui = Handler(Looper.getMainLooper())

    private lateinit var query: EditText
    private lateinit var logBox: LinearLayout
    private lateinit var resultBox: LinearLayout
    private lateinit var goBtn: TextView
    private var engineChip: TextView? = null
    private var mode = "deep"     // deep | article | summarize
    private var thinking = true
    @Volatile private var running = false
    @Volatile private var cancelled = false

    init {
        thinking = Store.thinking(ctx)
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xE60B1418.toInt())
        }
        root.addView(Ui.tv(ctx, "🧭 جستجوی عمیق", 17f, Ui.TEXT, bold = true).apply {
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 6f), Ui.dp(ctx, 14f), Ui.dp(ctx, 4f))
        })

        val scroll = ScrollView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 4f), Ui.dp(ctx, 14f), Ui.dp(ctx, 18f))
        }
        scroll.addView(body)
        root.addView(scroll)

        // modes
        val modes = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for ((key, label) in listOf(
            "deep" to "🔍 دیپ سرچ", "article" to "✍️ مقاله‌نویسی", "summarize" to "📄 خلاصه"
        )) {
            val c = Ui.tv(ctx, label, 12.5f, Ui.TEXT, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(Ui.dp(ctx, 11f), Ui.dp(ctx, 8f), Ui.dp(ctx, 11f), Ui.dp(ctx, 8f))
                background = Ui.round(Ui.CARD, 999f, ctx, Ui.LINE, 1f)
                setOnClickListener { mode = key; refreshModeChips() }
                tag = key
            }
            modes.addView(c, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = Ui.dp(ctx, 6f) })
        }
        body.addView(modes)

        // engine + thinking row
        val opts = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(ctx, 8f), 0, Ui.dp(ctx, 8f))
        }
        engineChip = Ui.tv(ctx, engineLabel(), 12f, Ui.CORAL, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 11f), Ui.dp(ctx, 7f), Ui.dp(ctx, 11f), Ui.dp(ctx, 7f))
            background = Ui.round(Ui.CARD, 999f, ctx, Ui.CORAL, 1f)
            setOnClickListener {
                val cur = Store.searchEngine(ctx)
                Store.setSearchEngine(ctx, if (cur == "ddg") "bing" else "ddg")
                text = engineLabel()
            }
        }
        opts.addView(engineChip!!)
        val thinkChip = Ui.tv(ctx, if (thinking) "🧠 تفکر عمیق: روشن" else "🧠 تفکر عمیق: خاموش", 12f, Ui.TEXT, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 11f), Ui.dp(ctx, 7f), Ui.dp(ctx, 11f), Ui.dp(ctx, 7f))
            background = Ui.round(Ui.CARD, 999f, ctx, 0x44FFFFFF, 1f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = Ui.dp(ctx, 8f) }
            setOnClickListener {
                thinking = !thinking
                Store.setThinking(ctx, thinking)
                text = if (thinking) "🧠 تفکر عمیق: روشن" else "🧠 تفکر عمیق: خاموش"
                background = Ui.round(Ui.CARD, 999f, ctx, if (thinking) Ui.CORAL else 0x44FFFFFF, 1f)
            }
        }
        opts.addView(thinkChip)
        body.addView(opts)

        query = EditText(ctx).apply {
            hint = "موضوع یا سوال… (عمیق‌ترین پاسخ با منابع)"
            setHintTextColor(Ui.TEXT3)
            setTextColor(Ui.TEXT)
            textSize = 14f
            minLines = 2
            maxLines = 4
            gravity = Gravity.TOP or Gravity.START
            background = Ui.round(Ui.CARD, 14f, ctx, Ui.LINE, 1f)
            setPadding(Ui.dp(ctx, 13f), Ui.dp(ctx, 11f), Ui.dp(ctx, 13f), Ui.dp(ctx, 11f))
        }
        body.addView(query)

        goBtn = Ui.tv(ctx, "🚀 اجرا", 14f, 0xFFFFFFFF.toInt(), bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(ctx, 13f), 0, Ui.dp(ctx, 13f))
            background = Ui.round(Ui.CORAL, 12f, ctx)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(ctx, 10f) }
            setOnClickListener { run() }
        }
        body.addView(goBtn)

        logBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, Ui.dp(ctx, 12f), 0, 0)
        }
        body.addView(logBox)

        resultBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.round(0xB316262E.toInt(), 18f, ctx, 0x33FFFFFF, 1f)
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 14f), Ui.dp(ctx, 14f), Ui.dp(ctx, 14f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(ctx, 12f) }
            visibility = View.GONE
        }
        body.addView(resultBox)

        view = root
        refreshModeChips()
    }

    private fun engineLabel() =
        "موتور: " + if (Store.searchEngine(ctx) == "bing") "Bing" else "DuckDuckGo"

    private fun refreshModeChips() {
        val modes = (query.parent as LinearLayout).getChildAt(0) as LinearLayout
        for (i in 0 until modes.childCount) {
            val c = modes.getChildAt(i) as TextView
            val on = c.tag == mode
            c.setTextColor(if (on) 0xFFFFFFFF.toInt() else Ui.TEXT)
            c.background = Ui.round(if (on) Ui.CORAL else Ui.CARD, 999f, ctx, if (on) Ui.CORAL else Ui.LINE, 1f)
        }
    }

    private fun log(line: String, color: Int = 0xFFB9CFD4.toInt()) {
        logBox.addView(Ui.tv(ctx, line, 12.5f, color).apply {
            setPadding(0, Ui.dp(ctx, 3f), 0, Ui.dp(ctx, 3f))
        })
        while (logBox.childCount > 40) logBox.removeViewAt(0)
    }

    private fun run() {
        if (running) { cancelled = true; return }
        val q = query.text.toString().trim()
        if (q.isEmpty()) { Ui.toast(ctx, "سوال را بنویسید"); return }
        running = true
        cancelled = false
        goBtn.text = "⏹ توقف"
        goBtn.background = Ui.round(Ui.RED, 12f, ctx)
        logBox.removeAllViews()
        resultBox.visibility = View.GONE
        resultBox.removeAllViews()
        val engine = Store.searchEngine(ctx)
        val useThinking = thinking

        Thread {
            try {
                val system = buildSystem(useThinking)
                when (mode) {
                    "article" -> {
                        log("✍️ نگارش مقاله با تفکر " + if (useThinking) "عمیق" else "معمولی" + "…")
                        val answer = Api.askSync(
                            Store.baseUrl(ctx), Store.apiKey(ctx), Store.model(ctx),
                            system, articlePrompt(q), 0.8, 4096
                        )
                        if (cancelled) throw Exception("لغو شد")
                        ui.post { showResult(answer, emptyList()) }
                    }
                    "summarize" -> {
                        log("📄 خلاصه‌سازی متن/لینک…")
                        val text = if (q.startsWith("http")) {
                            log("⬇ دریافت صفحه…")
                            Web.fetchText(q, 30_000)
                        } else q
                        val answer = Api.askSync(
                            Store.baseUrl(ctx), Store.apiKey(ctx), Store.model(ctx),
                            system, "متن زیر را خلاصه کن (نکات کلیدی + نتیجه‌گیری):\n\n" + text.take(24_000),
                            0.4, 3000
                        )
                        if (cancelled) throw Exception("لغو شد")
                        ui.post { showResult(answer, emptyList()) }
                    }
                    else -> {
                        log("🔍 جستجوی «$q» با $engine…")
                        val hits = Web.search(engine, q, 5)
                        if (hits.isEmpty()) throw Exception("نتیجه‌ای یافت نشد — موتور را عوض کنید")
                        hits.forEachIndexed { i, h -> log("  ${i + 1}. ${h.title.take(70)}") }
                        val sb = StringBuilder()
                        for ((i, h) in hits.withIndex()) {
                            if (cancelled) throw Exception("لغو شد")
                            log("⬇ خواندن منبع ${i + 1}: ${h.url.take(58)}…")
                            val content = try {
                                Web.fetchText(h.url, 6000)
                            } catch (_: Exception) {
                                h.snippet
                            }
                            sb.append("\n\n=== منبع ${i + 1}: ${h.title} ===\nآدرس: ${h.url}\n").append(content)
                        }
                        log("🧠 ترکیب منابع و نوشتن پاسخ…")
                        val user = buildString {
                            append("سوال: ").append(q).append("\n\n")
                            append("منابع جستجو:").append(sb)
                            append("\n\nپاسخ را با استناد به شماره منابع [۱][۲] بنویس.")
                        }
                        val answer = Api.askSync(
                            Store.baseUrl(ctx), Store.apiKey(ctx), Store.model(ctx),
                            system, user, 0.4, 4096
                        )
                        if (cancelled) throw Exception("لغو شد")
                        log("✔ کامل شد", Ui.GREEN)
                        ui.post { showResult(answer, hits) }
                    }
                }
            } catch (e: Exception) {
                ui.post {
                    log("✖ " + (e.message ?: "خطا"), Ui.RED)
                    reset()
                }
            }
        }.start()
    }

    private fun buildSystem(deep: Boolean): String {
        val base = buildString {
            append("تو موتور جستجوی عمیق و محقق Malibu AI هستی. ")
            append("پاسخ‌های دقیق، ساختاریافته و مبتنی بر منابع بده. ")
            if (deep) {
                append("حالت تفکر عمیق: اول مسئله را تحلیل کن، فرضیه‌ها را بسنج، ")
                append("سپس جمع‌بندی کن — اما پاسخ نهایی را روان و فارسی بنویس. ")
            }
            append("برای مقاله: ساختار کامل شامل تیتر، مقدمه، بدنه با زیرعنوان، نتیجه‌گیری و منابع بده. ")
            append(Store.activeSkillsText(ctx))
        }
        return base
    }

    private fun articlePrompt(q: String): String =
        "یک مقاله کامل و حرفه‌ای فارسی دربارهٔ «$q» بنویس. " +
            "حداقل ۶ بخش با تیترهای جذاب، پاراگراف‌های روان، مثال و آمار کلی. " +
            "در پایان منابع پیشنهادی را فهرست کن."

    private fun showResult(text: String, hits: List<Web.Hit>) {
        reset()
        resultBox.visibility = View.VISIBLE
        resultBox.removeAllViews()
        Markdown.render(ctx, text, resultBox, 0xFF0D171B.toInt())
        if (hits.isNotEmpty()) {
            resultBox.addView(Ui.label(ctx, "منابع").apply { setPadding(0, Ui.dp(ctx, 12f), 0, 0) })
            for (h in hits) {
                val link = Ui.tv(ctx, "• " + h.title.take(60) + "\n  " + h.url, 12f, 0xFF9BEFF5.toInt())
                link.setOnClickListener {
                    try {
                        ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(h.url)))
                    } catch (_: Exception) {}
                }
                resultBox.addView(link.apply { setPadding(0, Ui.dp(ctx, 5f), 0, 0) })
            }
        }
        // actions
        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(ctx, 12f), 0, 0)
        }
        actions.addView(actionBtn("کپی") {
            val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("result", text))
            Ui.toast(ctx, "کپی شد ✓")
        })
        actions.addView(actionBtn("➡ در چت ادامه بده") {
            act.prefillChat(text.take(1500) + "\n\n(ادامه/تحلیل این پاسخ)")
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = Ui.dp(ctx, 8f) }
        })
        resultBox.addView(actions)
        Glass.popIn(resultBox)
    }

    private fun actionBtn(text: String, onClick: () -> Unit): TextView =
        Ui.tv(ctx, text, 13f, Ui.TEXT, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 9f), Ui.dp(ctx, 14f), Ui.dp(ctx, 9f))
            background = Ui.round(Ui.CARD, 10f, ctx, Ui.CORAL, 1f)
            setOnClickListener { onClick() }
        }

    private fun reset() {
        running = false
        ui.post {
            goBtn.text = "🚀 اجرا"
            goBtn.background = Ui.round(Ui.CORAL, 12f, ctx)
        }
    }

    fun onVisible() {
        engineChip?.text = engineLabel()
    }

    /** Pre-fill the query (e.g. opened from chat long-press). */
    fun preset(text: String) {
        query.setText(text)
        mode = "deep"
        refreshModeChips()
    }
}
