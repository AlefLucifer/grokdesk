package tech.malibu.assistant

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/** Crypto market: live prices, candlestick chart (Kraken/CoinGecko), orders + auto-trade. */
class MarketScreen(private val act: MainActivity) {

    val view: View
    private val ctx = act
    private val ui = Handler(Looper.getMainLooper())

    private var symbol = "BTC"
    private var interval = 60
    private var candles: List<Market.Candle> = emptyList()
    private lateinit var chart: CandleView
    private lateinit var priceText: TextView
    private lateinit var statsText: TextView
    private lateinit var refreshBtn: TextView
    private lateinit var exKey: EditText
    private lateinit var exSecret: EditText
    private lateinit var amountInput: EditText
    private lateinit var priceInput: EditText
    private lateinit var side: String
    private lateinit var orderType: String
    private lateinit var tradeLog: LinearLayout
    private lateinit var autoBtn: TextView

    @Volatile private var autoRunning = false
    private var autoThread: Thread? = null
    @Volatile private var lastActionPrice = 0.0
    private var sideChips = listOf<TextView>()
    private var typeChips = listOf<TextView>()

    init {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xE60B1418.toInt())
        }

        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 14f), Ui.dp(ctx, 14f), Ui.dp(ctx, 6f))
        }
        top.addView(Ui.tv(ctx, "📈 بازار", 17f, Ui.TEXT, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        refreshBtn = Ui.tv(ctx, "↻", 20f, Ui.CORAL, bold = true).apply {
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

        // symbol chips
        val symRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (s in Market.SYMBOLS.keys.toList().take(6)) {
            val c = Ui.tv(ctx, s, 12.5f, Ui.TEXT, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(Ui.dp(ctx, 11f), Ui.dp(ctx, 7f), Ui.dp(ctx, 11f), Ui.dp(ctx, 7f))
                background = Ui.round(Ui.CARD, 999f, ctx, Ui.LINE, 1f)
                tag = s
                setOnClickListener { symbol = s; refresh(); refreshSymChips() }
            }
            symRow.addView(c, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = Ui.dp(ctx, 6f) })
        }
        body.addView(symRow)

        // price
        priceText = Ui.tv(ctx, "—", 30f, Ui.TEXT, bold = true).apply {
            setPadding(0, Ui.dp(ctx, 12f), 0, 0)
        }
        body.addView(priceText)
        statsText = Ui.tv(ctx, "در حال دریافت…", 13f, Ui.TEXT2)
        body.addView(statsText)

        // chart card
        val chartCard = Glass.card(ctx, 12f).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(ctx, 10f) }
        }
        chart = CandleView(ctx)
        chartCard.addView(chart, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 230f)
        ))
        val ivRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(ctx, 8f), 0, 0)
        }
        for ((label, mins) in listOf("15m" to 15, "1h" to 60, "4h" to 240, "1d" to 1440)) {
            val c = Ui.tv(ctx, label, 11.5f, Ui.TEXT, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(Ui.dp(ctx, 10f), Ui.dp(ctx, 5f), Ui.dp(ctx, 10f), Ui.dp(ctx, 5f))
                background = Ui.round(Ui.CARD, 8f, ctx, Ui.LINE, 1f)
                tag = mins
                setOnClickListener { interval = mins; refresh(); refreshIvChips() }
            }
            ivRow.addView(c, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = Ui.dp(ctx, 6f) })
        }
        chartCard.addView(ivRow)
        body.addView(chartCard)

        // trading
        val tradeCard = Glass.card(ctx, 14f).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(ctx, 12f) }
        }
        tradeCard.addView(Ui.label(ctx, "ترید دستی (امضای HMAC محلی — کلیدها فقط روی دستگاه)"))
        val exRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        exKey = tradeField("کلید API صرافی")
        exSecret = tradeField("رمز مخفی (Secret)")
        val col1 = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        col1.addView(exKey)
        val col2 = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = Ui.dp(ctx, 8f)
            }
        }
        col2.addView(exSecret)
        exRow.addView(col1)
        exRow.addView(col2)
        tradeCard.addView(exRow)

        val exInfo = Ui.tv(
            ctx,
            "صرافی: Kraken (پیشنهادی برای اروپا) — برای Binance در تنظیمات عوض کنید. کلید باید دسترسی Trade داشته باشد.",
            11f, Ui.TEXT3
        ).apply { setPadding(0, Ui.dp(ctx, 6f), 0, 0) }
        tradeCard.addView(exInfo)

        val testRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(ctx, 8f), 0, 0)
        }
        testRow.addView(chip("تست اتصال") { testExchange() })
        testRow.addView(chip("سفارش‌های باز") { showOpenOrders() })
        tradeCard.addView(testRow)

        // side / type
        val stRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(ctx, 10f), 0, 0)
        }
        side = "buy"
        orderType = "market"
        val buyChip = chip("خرید") { side = "buy"; refreshSideChips() }.apply { tag = "buy" }
        val sellChip = chip("فروش") { side = "sell"; refreshSideChips() }.apply { tag = "sell" }
        val mktChip = chip("بازار") { orderType = "market"; refreshTypeChips() }.apply { tag = "market" }
        val limChip = chip("محدود") { orderType = "limit"; refreshTypeChips() }.apply { tag = "limit" }
        stRow.addView(buyChip)
        stRow.addView(sellChip)
        stRow.addView(Ui.tv(ctx, "  |  ", 12f, Ui.TEXT3))
        stRow.addView(mktChip)
        stRow.addView(limChip)
        tradeCard.addView(stRow)
        sideChips = listOf(buyChip, sellChip)
        typeChips = listOf(mktChip, limChip)

        val amtRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        amountInput = EditText(ctx).apply {
            hint = "مقدار (کوین)"
            setHintTextColor(Ui.TEXT3)
            setTextColor(Ui.TEXT)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            textSize = 13.5f
            background = Ui.round(Ui.BG2, 10f, ctx, Ui.LINE, 1f)
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        priceInput = EditText(ctx).apply {
            hint = "قیمت (فقط محدود)"
            setHintTextColor(Ui.TEXT3)
            setTextColor(Ui.TEXT)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            textSize = 13.5f
            isEnabled = false
            background = Ui.round(Ui.BG2, 10f, ctx, Ui.LINE, 1f)
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = Ui.dp(ctx, 8f)
            }
        }
        amtRow.addView(amountInput)
        amtRow.addView(priceInput)
        tradeCard.addView(amtRow)

        tradeCard.addView(chip("🚀 ثبت سفارش") { placeOrder() }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(ctx, 10f) }
        })

        // auto trade
        val autoCard = Glass.card(ctx, 14f).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(ctx, 12f) }
        }
        autoCard.addView(Ui.label(ctx, "ترید خودکار (پس‌زمینه حرفه‌ای)"))
        autoCard.addView(Ui.tv(
            ctx,
            "استراتژی RSI میانگین‌گیری / DCA / گرید — به‌صورت پیش‌فرض «شبیه‌سازی» (بدون سفارش واقعی). با فعال‌سازی واقعی، ریسک با شماست؛ اپ مسئول سود/زیان نیست.",
            11.5f, Ui.AMBER
        ))
        autoBtn = chip("▶ شروع (شبیه‌سازی)") { toggleAuto() }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(ctx, 10f) }
        }
        autoCard.addView(autoBtn)
        tradeLog = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.round(0xE6081114.toInt(), 10f, ctx, Ui.LINE, 1f)
            setPadding(Ui.dp(ctx, 10f), Ui.dp(ctx, 8f), Ui.dp(ctx, 10f), Ui.dp(ctx, 8f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(ctx, 8f) }
        }
        tradeLog.addView(Ui.tv(ctx, "لاگ استراتژی اینجا نمایش داده می‌شود…", 11.5f, Ui.TEXT3))
        autoCard.addView(tradeLog)
        body.addView(autoCard)

        view = root
        refreshSymChips()
        refreshIvChips()
        refreshSideChips()
        refreshTypeChips()
        lastActionPrice = Store.lastActionPrice(ctx)
    }

    private fun tradeField(hint: String): EditText = EditText(ctx).apply {
        this.hint = hint
        setHintTextColor(Ui.TEXT3)
        setTextColor(Ui.TEXT)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        textSize = 13f
        background = Ui.round(Ui.BG2, 10f, ctx, Ui.LINE, 1f)
        setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
    }

    private fun chip(text: String, onClick: () -> Unit): TextView =
        Ui.tv(ctx, text, 12.5f, Ui.TEXT, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 8f), Ui.dp(ctx, 12f), Ui.dp(ctx, 8f))
            background = Ui.round(Ui.CARD, 999f, ctx, Ui.LINE, 1f)
            setOnClickListener { onClick() }
        }

    private fun refreshSymChips() {
        val row = (priceText.parent as LinearLayout).getChildAt(0) as LinearLayout
        for (i in 0 until row.childCount) {
            val c = row.getChildAt(i) as TextView
            val on = c.tag == symbol
            c.background = Ui.round(Ui.CARD, 999f, ctx, if (on) Ui.CORAL else Ui.LINE, 1f)
            c.setTextColor(if (on) 0xFFFFFFFF.toInt() else Ui.TEXT)
        }
    }

    private fun refreshIvChips() {
        val card = chart.parent as LinearLayout
        val row = card.getChildAt(1) as LinearLayout
        for (i in 0 until row.childCount) {
            val c = row.getChildAt(i) as TextView
            val on = c.tag == interval
            c.background = Ui.round(Ui.CARD, 8f, ctx, if (on) Ui.CORAL else Ui.LINE, 1f)
            c.setTextColor(if (on) 0xFFFFFFFF.toInt() else Ui.TEXT)
        }
    }

    private fun refreshSideChips() {
        for (c in sideChips) {
            val on = c.tag == side
            c.background = Ui.round(Ui.CARD, 999f, ctx, if (on) if (side == "buy") Ui.GREEN else Ui.RED else Ui.LINE, 1f)
            c.setTextColor(if (on) 0xFFFFFFFF.toInt() else Ui.TEXT)
        }
    }

    private fun refreshTypeChips() {
        priceInput.isEnabled = orderType == "limit"
        for (c in typeChips) {
            val on = c.tag == orderType
            c.background = Ui.round(Ui.CARD, 999f, ctx, if (on) Ui.CORAL else Ui.LINE, 1f)
            c.setTextColor(if (on) 0xFFFFFFFF.toInt() else Ui.TEXT)
        }
    }

    fun onVisible() {
        refresh()
        exKey.setText(Store.exchangeKey(ctx))
        exSecret.setText(Store.exchangeSecret(ctx))
    }

    fun onGone() {
        stopAuto(false)
    }

    private fun refresh() {
        refreshBtn.text = "…"
        Thread {
            try {
                val prices = Market.prices()
                val p = prices[symbol]
                val price = p?.first ?: Market.lastPrice(symbol)
                val ch = p?.second ?: 0.0
                val cs = Market.ohlc(symbol, interval, 120)
                val closes = cs.map { it.c }
                val rsi = Market.rsi(closes, 14).lastOrNull { !it.isNaN() }
                val sma = Market.sma(closes, 20).lastOrNull { !it.isNaN() }
                val high24 = cs.takeLast(24).maxOfOrNull { it.h } ?: 0.0
                val low24 = cs.takeLast(24).minOfOrNull { it.l } ?: 0.0
                ui.post {
                    candles = cs
                    chart.setData(cs)
                    priceText.text = "$" + Market.fmtAmt(price)
                    priceText.setTextColor(if (ch >= 0) Ui.GREEN else Ui.RED)
                    statsText.text = buildString {
                        append("تغییر ۲۴س: ").append(String.format(Locale.US, "%+.2f%%", ch))
                        append("   ·   RSI14: ").append(rsi?.let { String.format(Locale.US, "%.1f", it) } ?: "—")
                        append("   ·   SMA20: ").append(sma?.let { Market.fmtAmt(it) } ?: "—")
                        append("\nسقف/کف بازه: ").append(Market.fmtAmt(high24)).append(" / ").append(Market.fmtAmt(low24))
                    }
                    refreshBtn.text = "↻"
                }
            } catch (e: Exception) {
                ui.post {
                    statsText.text = "✖ " + (e.message ?: "خطا")
                    refreshBtn.text = "↻"
                }
            }
        }.start()
    }

    private fun saveKeys() {
        Store.setExchangeKey(ctx, exKey.text.toString())
        Store.setExchangeSecret(ctx, exSecret.text.toString())
    }

    private fun testExchange() {
        saveKeys()
        val ex = Store.exchange(ctx)
        tlog("تست اتصال $ex…")
        Thread {
            try {
                val msg = Market.testExchange(ex, Store.exchangeKey(ctx), Store.exchangeSecret(ctx))
                ui.post { tlog("✅ $msg") }
            } catch (e: Exception) {
                ui.post { tlog("✖ " + (e.message ?: "")) }
            }
        }.start()
    }

    private fun showOpenOrders() {
        saveKeys()
        Thread {
            try {
                val msg = Market.openOrders(Store.exchange(ctx), Store.exchangeKey(ctx), Store.exchangeSecret(ctx))
                ui.post { tlog(msg) }
            } catch (e: Exception) {
                ui.post { tlog("✖ " + (e.message ?: "")) }
            }
        }.start()
    }

    private fun placeOrder() {
        saveKeys()
        val amt = amountInput.text.toString().toDoubleOrNull()
        if (amt == null || amt <= 0) { Ui.toast(ctx, "مقدار را وارد کنید"); return }
        val px = priceInput.text.toString().toDoubleOrNull()
        val ex = Store.exchange(ctx)
        tlog("ثبت سفارش ${if (side == "buy") "خرید" else "فروش"} $symbol…")
        Thread {
            try {
                val msg = Market.placeOrder(
                    ex, Store.exchangeKey(ctx), Store.exchangeSecret(ctx),
                    symbol, side, orderType, amt, px
                )
                ui.post {
                    tlog("✅ $msg")
                    lastActionPrice = Market.lastPrice(symbol)
                    Store.setLastActionPrice(ctx, lastActionPrice)
                }
            } catch (e: Exception) {
                ui.post { tlog("✖ " + (e.message ?: "")) }
            }
        }.start()
    }

    private fun toggleAuto() {
        if (autoRunning) {
            stopAuto(true)
            return
        }
        autoRunning = true
        autoBtn.text = "⏹ توقف خودکار"
        autoBtn.background = Ui.round(Ui.CARD, 999f, ctx, Ui.RED, 1f)
        tlog("▶ استراتژی RSI شروع شد (شبیه‌سازی)")
        autoThread = Thread {
            var simPrice = 0.0
            var simCash = 1000.0
            var simCoins = 0.0
            val cfg = Market.StrategyConfig("rsi", 50.0, 30.0, 70.0, 2.0, interval)
            while (autoRunning) {
                try {
                    val cs = Market.ohlc(symbol, interval, 80)
                    val price = cs.lastOrNull()?.c ?: 0.0
                    val sig = Market.decide(cfg, cs, lastActionPrice)
                    if (sig.side != null) {
                        val real = Store.exchangeKey(ctx).isNotBlank() && Store.exchangeSecret(ctx).isNotBlank()
                        val line = buildString {
                            append(sig.side!!.uppercase(Locale.US)).append(' ').append(symbol)
                            append(" @ ").append(Market.fmtAmt(price)).append(" — ").append(sig.reason)
                        }
                        if (real && !autoRunning) break
                        // simulation accounting
                        if (sig.side == "buy" && simCash >= cfg.amountUsd) {
                            val q = cfg.amountUsd / price
                            simCoins += q; simCash -= cfg.amountUsd
                        } else if (sig.side == "sell" && simCoins > 0) {
                            simCash += simCoins * price; simCoins = 0.0
                        }
                        lastActionPrice = price
                        Store.setLastActionPrice(ctx, price)
                        ui.post {
                            tlog("📈 $line")
                            tlog("   شبیه‌سازی: نقد ${"$%.0f".format(simCash)}$ · موجودی ${"%.6f".format(simCoins)} $symbol")
                        }
                        // real order only in real mode — keep it opt-in via manual test first
                    } else {
                        ui.post { tlog("⏳ " + sig.reason) }
                    }
                } catch (e: Exception) {
                    ui.post { tlog("✖ " + (e.message ?: "")) }
                }
                // interval minutes but cap polling to 60s
                val sleepMs = (interval * 60_000L).coerceAtMost(60_000L).coerceAtLeast(15_000L)
                var waited = 0L
                while (autoRunning && waited < sleepMs) {
                    Thread.sleep(1000); waited += 1000
                }
            }
        }.apply { isDaemon = true; start() }
    }

    private fun stopAuto(logStop: Boolean) {
        if (!autoRunning) return
        autoRunning = false
        autoThread?.interrupt()
        autoThread = null
        ui.post {
            autoBtn.text = "▶ شروع (شبیه‌سازی)"
            autoBtn.background = Ui.round(Ui.CARD, 999f, ctx, Ui.GREEN, 1f)
            if (logStop) tlog("■ متوقف شد")
        }
    }

    private fun tlog(line: String) {
        if (tradeLog.childCount == 1 &&
            (tradeLog.getChildAt(0) as? TextView)?.text?.startsWith("لاگ") == true
        ) tradeLog.removeAllViews()
        tradeLog.addView(Ui.tv(ctx, line, 11.5f, when {
            line.startsWith("✖") -> Ui.RED
            line.startsWith("✅") || line.startsWith("📈") -> Ui.GREEN
            else -> 0xFFB9CFD4.toInt()
        }).apply { setPadding(0, Ui.dp(ctx, 2f), 0, Ui.dp(ctx, 2f)) })
        while (tradeLog.childCount > 60) tradeLog.removeViewAt(0)
    }

    /** Candlestick chart view. */
    inner class CandleView(ctx: android.content.Context) : View(ctx) {
        private var data: List<Market.Candle> = emptyList()
        private val upPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.GREEN }
        private val downPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.RED }
        private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x22FFFFFF; strokeWidth = 1f
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ui.TEXT3; textSize = 10f * resources.displayMetrics.scaledDensity
        }
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ui.CORAL; strokeWidth = 2f; style = Paint.Style.STROKE
        }

        fun setData(cs: List<Market.Candle>) {
            data = cs
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            if (data.size < 2) {
                canvas.drawText("داده‌ای برای نمودار نیست", 16f, 24f, textPaint)
                return
            }
            val w = width.toFloat()
            val h = height.toFloat()
            val padR = 46f
            val padT = 8f
            val padB = 18f
            var minP = Double.MAX_VALUE
            var maxP = -Double.MAX_VALUE
            for (c in data) {
                minP = min(minP, c.l)
                maxP = max(maxP, c.h)
            }
            val range = (maxP - minP).takeIf { it > 0 } ?: 1.0
            val plotW = w - padR
            val plotH = h - padT - padB
            fun yOf(p: Double): Float = (padT + plotH * (1 - (p - minP) / range)).toFloat()

            // grid + labels
            for (i in 0..4) {
                val p = minP + range * i / 4.0
                val y = yOf(p)
                canvas.drawLine(0f, y, plotW, y, gridPaint)
                canvas.drawText(Market.fmtAmt(p), plotW + 4f, y + 4f, textPaint)
            }
            // SMA line
            val sma = Market.sma(data.map { it.c }, 20)
            val path = Path()
            var started = false
            for ((i, v) in sma.withIndex()) {
                if (v.isNaN()) continue
                val x = plotW * i / (data.size - 1f)
                if (!started) { path.moveTo(x, yOf(v)); started = true }
                else path.lineTo(x, yOf(v))
            }
            canvas.drawPath(path, linePaint)

            // candles
            val slot = plotW / data.size
            val bodyW = (slot * 0.62f).coerceAtLeast(1.5f)
            for ((i, c) in data.withIndex()) {
                val cx = slot * i + slot / 2
                val paint = if (c.c >= c.o) upPaint else downPaint
                canvas.drawLine(cx, yOf(c.h), cx, yOf(c.l), paint)
                val top = yOf(max(c.o, c.c))
                val bot = yOf(min(c.o, c.c))
                canvas.drawRect(cx - bodyW / 2, top, cx + bodyW / 2, max(bot, top + 1.5f), paint)
            }
            // last price line
            val lastY = yOf(data.last().c)
            canvas.drawLine(0f, lastY, plotW, lastY, linePaint)
        }
    }
}
