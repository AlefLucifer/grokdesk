package tech.malibu.assistant

import android.app.AlertDialog
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** «بیشتر» hub: grid of extra sections with in-place navigation + back stack. */
class MoreScreen(private val act: MainActivity) {

    val view: View
    private val ctx = act
    private lateinit var frame: FrameLayout
    private lateinit var grid: View
    private lateinit var backBtn: TextView
    private lateinit var headerTitle: TextView
    private val stack = mutableListOf<Pair<View, String>>()
    private var cloudScreen: CloudScreen? = null

    private data class Item(val title: String, val sub: String, val emoji: String, val open: () -> Unit)

    private val items by lazy {
        listOf(
            Item("جستجوی عمیق", "دیپ سرچ + مقاله‌نویسی", "🔍") { push(SearchScreen(act).view, "جستجوی عمیق") },
            Item("کانکتورها و مهارت‌ها", "تلگرام، گیت‌هاب، اسکیل…", "🔌") { push(ConnectorsScreen(act).view, "کانکتورها و مهارت‌ها") },
            Item("فضای کار و ابری", "فایل‌ها + بکاپ گیت‌هاب", "☁️") { val c = CloudScreen(act); cloudScreen = c; push(c.view, "فضای کار و ابری") },
            Item("اطلاعات سیستم", "سقف مصرف و وضعیت اتصال", "📊") { push(SystemScreen(act).view, "اطلاعات سیستم") },
            Item("تاریخچه گفتگوها", "بازخوانی و حذف مکالمات", "🕘") { push(HistoryScreen(act).view, "تاریخچه گفتگوها") },
            Item("تنظیمات", "کلید، مدل، رفتار اپ", "⚙️") { push(SettingsScreen(act).view, "تنظیمات") },
            Item("درباره و راهنما", "نسخه، منبع، امنیت", "ℹ️") { about() }
        )
    }

    init {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xE60B1418.toInt())
        }

        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 14f), Ui.dp(ctx, 14f), Ui.dp(ctx, 8f))
        }
        backBtn = Ui.tv(ctx, "→", 20f, Ui.CORAL, bold = true).apply {
            visibility = View.GONE
            setPadding(Ui.dp(ctx, 6f), 0, Ui.dp(ctx, 14f), 0)
            setOnClickListener { pop() }
        }
        header.addView(backBtn)
        headerTitle = Ui.tv(ctx, "بیشتر", 18f, Ui.TEXT, bold = true)
        header.addView(headerTitle)
        root.addView(header)

        frame = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        root.addView(frame)
        view = root

        grid = buildGrid()
        frame.addView(grid)
    }

    private fun buildGrid(): View {
        val scroll = ScrollView(ctx)
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 6f), Ui.dp(ctx, 14f), Ui.dp(ctx, 20f))
        }
        scroll.addView(body)

        // brand card
        val brand = Glass.card(ctx, 16f)
        brand.addView(Ui.tv(ctx, "Malibu AI", 20f, Ui.TEXT, bold = true))
        brand.addView(Ui.tv(
            ctx,
            "هر ابزاری که برای کار با هوش مصنوعی لازم دارید — چت، کد، جستجوی عمیق، رسانه، بازار و کانکتورها.",
            13f, Ui.TEXT2
        ).apply { setPadding(0, Ui.dp(ctx, 6f), 0, 0) })
        body.addView(brand)

        //2-column grid
        var row: LinearLayout? = null
        for ((i, item) in items.withIndex()) {
            if (i % 2 == 0) {
                row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = Ui.dp(ctx, 10f) }
                }
                body.addView(row)
            }
            val cell = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = Ui.round(0xB316262E.toInt(), 16f, ctx, 0x33FFFFFF, 1f)
                elevation = Ui.dp(ctx, 4f).toFloat()
                setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 18f), Ui.dp(ctx, 12f), Ui.dp(ctx, 16f))
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(ctx, 118f), 1f).apply {
                    rightMargin = Ui.dp(ctx, 5f)
                    leftMargin = Ui.dp(ctx, 5f)
                }
                isClickable = true
                setOnClickListener {
                    Glass.popIn(this)
                    item.open()
                }
            }
            cell.addView(Ui.tv(ctx, item.emoji, 26f, Ui.TEXT))
            cell.addView(Ui.tv(ctx, item.title, 13f, Ui.TEXT, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(ctx, 8f), 0, 0)
            })
            cell.addView(Ui.tv(ctx, item.sub, 10.5f, Ui.TEXT3).apply {
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(ctx, 3f), 0, 0)
            })
            row!!.addView(cell)
        }
        return scroll
    }

    fun onVisible() {
        // grid is static; stack preserved for back navigation
    }

    /** Programmatic navigation by key (used by MainActivity). */
    fun push(key: String) {
        when (key) {
            "search" -> {
                val sc = SearchScreen(act)
                pendingSearchQuery?.let { sc.preset(it); pendingSearchQuery = null }
                push(sc.view, "جستجوی عمیق")
            }
            "connectors" -> push(ConnectorsScreen(act).view, "کانکتورها و مهارت‌ها")
            "cloud" -> { val c = CloudScreen(act); cloudScreen = c; push(c.view, "فضای کار و ابری") }
            "system" -> push(SystemScreen(act).view, "اطلاعات سیستم")
            "settings" -> push(SettingsScreen(act).view, "تنظیمات")
            "history" -> push(HistoryScreen(act).view, "تاریخچه گفتگوها")
        }
    }

    companion object {
        var pendingSearchQuery: String? = null
    }

    private fun push(screen: View, title: String) {
        stack.add(screen to title)
        frame.addView(screen)
        grid.visibility = View.GONE
        backBtn.visibility = View.VISIBLE
        headerTitle.text = title
        screen.alpha = 0f
        screen.translationY = 16f
        screen.animate().alpha(1f).translationY(0f).setDuration(200).start()
    }

    /** File import from CloudScreen. */
    fun onImport(uri: android.net.Uri?) {
        cloudScreen?.onImport(uri)
    }

    private fun pop() {
        if (stack.isEmpty()) return
        val (top, _) = stack.removeAt(stack.size - 1)
        frame.removeView(top)
        if (stack.isEmpty()) {
            grid.visibility = View.VISIBLE
            backBtn.visibility = View.GONE
            headerTitle.text = "بیشتر"
        } else {
            headerTitle.text = stack.last().second
        }
    }

    fun about() {
        AlertDialog.Builder(ctx)
            .setTitle("Malibu AI 2.0.0")
            .setMessage(
                "کلاینت هوش مصنوعی برای api.malibu.tech\n\n" +
                    "• چت زنده + ایجنت با ابزارها\n" +
                    "• بخش کد (GLM Code) با ویرایشگر فایل\n" +
                    "• ساخت تصویر/ویدیو/سند/صدا\n" +
                    "• جستجوی عمیق، مقاله‌نویسی، تفکر عمیق\n" +
                    "• بازار ارز دیجیتال + ترید خودکار\n" +
                    "• کانکتورها: تلگرام، گیت‌هاب، اسکیل، سلاک و…\n" +
                    "• فضای کار محلی + بکاپ رایگان روی گیت‌هاب\n\n" +
                    "کلید API فقط روی دستگاه شماست (SharedPreferences) و ترافیک فقط HTTPS است."
            )
            .setPositiveButton("بستن", null)
            .show()
    }

    fun resetToGrid() {
        while (stack.isNotEmpty()) pop()
    }
}
