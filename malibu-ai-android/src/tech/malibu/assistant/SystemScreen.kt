package tech.malibu.assistant

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** System / account information: daily quota, rate-limit headers, connection & device. */
class SystemScreen(private val act: MainActivity) {

    val view: View
    private val ctx = act

    private lateinit var ring: QuotaRing
    private lateinit var remainText: TextView
    private lateinit var subText: TextView
    private lateinit var windowText: TextView
    private lateinit var countdown: TextView
    private lateinit var statusText: TextView
    private lateinit var reqText: TextView
    private lateinit var connText: TextView
    private lateinit var keysText: TextView
    private lateinit var deviceText: TextView
    private lateinit var refreshBtn: TextView

    private var quota: JSONObject? = null
    private var fullUsage: JSONObject? = null
    private var lastHeaders: Map<String, String> = emptyMap()
    private val ui = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            updateCountdown()
            ui.postDelayed(this, 1000)
        }
    }

    init {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
        }
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 14f), Ui.dp(ctx, 14f), Ui.dp(ctx, 8f))
        }
        top.addView(Ui.tv(ctx, "اطلاعات سیستم", 18f, Ui.TEXT, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        refreshBtn = Ui.tv(ctx, "↻ به‌روزرسانی", 13f, Ui.CORAL, bold = true).apply {
            setOnClickListener { refresh() }
        }
        top.addView(refreshBtn)
        root.addView(top)

        val scroll = ScrollView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 4f), Ui.dp(ctx, 14f), Ui.dp(ctx, 20f))
        }
        scroll.addView(body)
        root.addView(scroll)

        // --- quota card ---
        val quotaCard = Ui.card(ctx, 16f)
        quotaCard.addView(Ui.label(ctx, "سقف مصرف روزانه (رایگان)"))
        val qRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        ring = QuotaRing(ctx)
        qRow.addView(ring, LinearLayout.LayoutParams(Ui.dp(ctx, 118f), Ui.dp(ctx, 118f)))
        val qCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(Ui.dp(ctx, 16f), 0, 0, 0)
        }
        remainText = Ui.tv(ctx, "—", 24f, Ui.TEXT, bold = true)
        qCol.addView(remainText)
        subText = Ui.tv(ctx, "در حال دریافت…", 12.5f, Ui.TEXT2)
        qCol.addView(subText)
        windowText = Ui.tv(ctx, "", 11.5f, Ui.TEXT3).apply { setPadding(0, Ui.dp(ctx, 6f), 0, 0) }
        qCol.addView(windowText)
        countdown = Ui.tv(ctx, "", 12.5f, Ui.AMBER, bold = true).apply { setPadding(0, Ui.dp(ctx, 4f), 0, 0) }
        qCol.addView(countdown)
        qRow.addView(qCol)
        quotaCard.addView(qRow)

        statusText = Ui.tv(ctx, "وضعیت: در انتظار اولین درخواست", 12.5f, Ui.TEXT2).apply {
            setPadding(0, Ui.dp(ctx, 12f), 0, 0)
        }
        quotaCard.addView(statusText)
        body.addView(quotaCard)

        // --- last request ---
        val reqCard = Ui.card(ctx, 16f).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(ctx, 12f)
            }
        }
        reqCard.addView(Ui.label(ctx, "آخرین درخواست"))
        reqText = Ui.tv(ctx, "—", 12.5f, Ui.TEXT2)
        reqCard.addView(reqText)
        body.addView(reqCard)

        // --- connection ---
        val connCard = Ui.card(ctx, 16f).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(ctx, 12f)
            }
        }
        connCard.addView(Ui.label(ctx, "اتصال"))
        connText = Ui.tv(ctx, "", 12.5f, Ui.TEXT2)
        connCard.addView(connText)
        keysText = Ui.tv(ctx, "", 12f, Ui.TEXT3).apply { setPadding(0, Ui.dp(ctx, 8f), 0, 0) }
        connCard.addView(keysText)
        body.addView(connCard)

        // --- device ---
        val devCard = Ui.card(ctx, 16f).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(ctx, 12f)
            }
        }
        devCard.addView(Ui.label(ctx, "دستگاه و برنامه"))
        deviceText = Ui.tv(ctx, "", 12.5f, Ui.TEXT2)
        devCard.addView(deviceText)
        body.addView(devCard)

        body.addView(Ui.tv(
            ctx,
            "ساعت بازنشانی سقف: نیمه‌شب UTC\nمنبع: GET /v1/usage و هدرهای X-RateLimit-*",
            11.5f, Ui.TEXT3
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(ctx, 16f), 0, 0)
        })

        view = root
        fillStatic()
    }

    private fun fillStatic() {
        val key = Store.apiKey(ctx)
        val masked = if (key.length > 10) key.take(6) + "••••" + key.takeLast(4) else "—"
        connText.text = buildString {
            append("نشانی: ").append(Store.baseUrl(ctx)).append('\n')
            append("کلید: ").append(masked).append('\n')
            append("مدل: ").append(Store.model(ctx)).append('\n')
            append("استریم: ").append(if (Store.streaming(ctx)) "فعال" else "غیرفعال")
        }
        deviceText.text = buildString {
            append("نسخه برنامه: 1.0.0\n")
            append("اندروید: ").append(Ui.fa(android.os.Build.VERSION.RELEASE)).append(" (API ")
                .append(Ui.fa(android.os.Build.VERSION.SDK_INT.toString())).append(")\n")
            append("دستگاه: ").append(android.os.Build.MANUFACTURER).append(' ').append(android.os.Build.MODEL).append('\n')
            append("زمان دستگاه: ").append(SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()))
        }
        parseHeaders()
        renderReq()
    }

    fun onVisible() {
        fillStatic()
        refresh()
        ui.postDelayed(tick, 250)
    }

    fun onGone() {
        ui.removeCallbacks(tick)
    }

    private fun refresh() {
        refreshBtn.text = "…در حال بررسی"
        Api.getUsage(Store.baseUrl(ctx), Store.apiKey(ctx), { q, full ->
            quota = q
            fullUsage = full
            refreshBtn.text = "↻ به‌روزرسانی"
            renderQuota()
            renderKeys(full)
        }, { err ->
            refreshBtn.text = "↻ به‌روزرسانی"
            statusText.text = "خطا: $err"
            statusText.setTextColor(Ui.RED)
        })
    }

    private fun renderKeys(q: JSONObject) {
        // usage response may list keys by prefix/status at the top level or under "quota"
        val arr = q.optJSONArray("keys") ?: q.optJSONObject("quota")?.optJSONArray("keys") ?: return
        val sb = StringBuilder("کلیدها:\n")
        for (i in 0 until arr.length()) {
            val k = arr.optJSONObject(i) ?: continue
            val prefix = k.optString("prefix").ifEmpty { k.optString("key_prefix") }
            val st = k.optString("status", "فعال")
            sb.append("• ").append(prefix).append(" — ").append(st).append('\n')
        }
        keysText.text = sb.toString().trimEnd()
    }

    private fun renderQuota() {
        val q = quota ?: return
        val limit = q.optLong("daily_tokens_limit", 1_000_000L)
        val used = q.optLong("daily_tokens_used", 0L)
        val remaining = q.optLong("daily_tokens_remaining", (limit - used).coerceAtLeast(0))
        val reserved = q.optLong("daily_tokens_reserved", 0L)
        val date = q.optString("window_date", "")

        val pct = if (limit > 0) (100.0 * remaining / limit).coerceIn(0.0, 100.0) else 0.0
        ring.setProgress(pct.toFloat())
        remainText.text = Ui.faNum(remaining) + " توکن"
        remainText.setTextColor(if (pct > 40) Ui.GREEN else if (pct > 10) Ui.AMBER else Ui.RED)
        subText.text = "باقی‌مانده از " + Ui.faNum(limit) + " توکن در روز"
        windowText.text = buildString {
            append("مصرف‌شده: ").append(Ui.faNum(used))
            if (reserved > 0) append(" · رزرو: ").append(Ui.faNum(reserved))
            if (date.isNotEmpty()) append(" · پنجره UTC: ").append(Ui.fa(date))
        }
        statusText.text = "وضعیت: " + when {
            pct > 40 -> "سالم ✓"
            pct > 10 -> "رو به کاهش"
            pct > 0 -> "نزدیک به سقف"
            else -> "سقف روزانه تمام شده است"
        }
        statusText.setTextColor(
            when {
                pct > 40 -> Ui.GREEN
                pct > 10 -> Ui.AMBER
                pct > 0 -> Ui.AMBER
                else -> Ui.RED
            }
        )
        updateCountdown()
    }

    private fun parseHeaders() {
        try {
            val s = Store.lastHeadersJson(ctx)
            if (s.isNotEmpty()) {
                val o = JSONObject(s)
                lastHeaders = o.keys().asSequence().associateWith { o.optString(it) }
            }
        } catch (_: Exception) {
            lastHeaders = emptyMap()
        }
    }

    private fun renderReq() {
        val h = lastHeaders
        val latency = Store.lastLatency(ctx)
        val okAt = Store.lastOkAt(ctx)
        val sb = StringBuilder()
        if (h.isEmpty() && okAt == 0L) {
            sb.append("هنوز درخواستی ارسال نشده است.")
        } else {
            if (okAt > 0) {
                sb.append("آخرین پاسخ موفق: ")
                    .append(SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.US).format(Date(okAt)))
                    .append('\n')
            }
            val limit = h["x-ratelimit-limit"]
            val rem = h["x-ratelimit-remaining"]
            if (limit != null || rem != null) {
                sb.append("X-RateLimit: ").append(Ui.fa(rem ?: "?")).append(" / ").append(Ui.fa(limit ?: "?")).append('\n')
            }
            val reset = h["x-ratelimit-reset"]?.toLongOrNull()
            if (reset != null && reset > 0) {
                sb.append("بازنشانی: ")
                    .append(SimpleDateFormat("HH:mm", Locale.US).format(Date(reset * 1000)))
                    .append(" UTC\n")
            }
            val reqId = h["x-request-id"]
            if (!reqId.isNullOrEmpty()) {
                sb.append("Request-ID: ").append(reqId.take(18)).append("…\n")
            }
            val provider = h["x-provider-id"]
            if (!provider.isNullOrEmpty()) {
                sb.append("Provider: ").append(provider.take(22)).append('\n')
            }
            if (latency > 0) sb.append("تأخیر: ").append(Ui.fa(latency.toString())).append(" میلی‌ثانیه")
        }
        reqText.text = sb.toString().trimEnd()
    }

    private fun updateCountdown() {
        val now = System.currentTimeMillis()
        val toReset = 86_400_000L - (now % 86_400_000L)
        countdown.text = "بازنشانی بعدی: " + Ui.fa(Ui.msToClock(toReset))
    }

    /** Circular progress ring for the daily quota. */
    inner class QuotaRing(ctx: android.content.Context) : View(ctx) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = resources.displayMetrics.density * 11f
            color = 0xFF22343C.toInt()
            strokeCap = Paint.Cap.ROUND
        }
        private val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = resources.displayMetrics.density * 11f
            color = Ui.GREEN
            strokeCap = Paint.Cap.ROUND
        }
        private var progress = 0f
        private val rect = RectF()

        fun setProgress(p: Float) {
            progress = p
            fgPaint.color = when {
                p > 40 -> Ui.GREEN
                p > 10 -> Ui.AMBER
                else -> Ui.RED
            }
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val pad = bgPaint.strokeWidth / 2f + resources.displayMetrics.density * 2f
            rect.set(pad, pad, width - pad, height - pad)
            canvas.drawArc(rect, 0f, 360f, false, bgPaint)
            canvas.drawArc(rect, -90f, 360f * (progress / 100f), false, fgPaint)
        }
    }
}
