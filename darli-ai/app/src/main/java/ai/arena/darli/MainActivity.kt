package ai.arena.darli

import android.animation.ObjectAnimator
import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import ai.arena.darli.ui.C
import ai.arena.darli.ui.Screens
import ai.arena.darli.ui.T

class MainActivity : Activity() {

    private lateinit var screenHost: FrameLayout
    private lateinit var panel: LinearLayout
    private lateinit var scrim: View
    private var hiddenX = 0f
    private var drawerOpen = false
    private var currentTab = 0

    private val tabLabels = listOf("چت", "کد", "ایجنت", "رسانه", "تنظیمات")
    private val tabGlyphs = listOf("💬", "</>", "✦", "▤", "⚙")
    private val navGlyphs = ArrayList<TextView>()
    private val navLabels = ArrayList<TextView>()
    private lateinit var modelChip: TextView

    private fun modelChipText(): String {
        val m = ai.arena.darli.data.Prefs.model(this)
        return if (m.isEmpty()) "انتخاب مدل ▾" else m + " ▾"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            buildUi()
        } catch (t: Throwable) {
            setContentView(fatalView(t))
        }
    }

    /** Render an in-app crash report instead of dying silently (for diagnosis without a PC). */
    private fun fatalView(t: Throwable): View {
        val sw = java.io.StringWriter()
        t.printStackTrace(java.io.PrintWriter(sw))
        val trace = "$sw\n\n${android.os.Build.FINGERPRINT}\nDarli Ai 0.1.2"
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(T.BG)
            val p = T.dp(this@MainActivity, 20)
            setPadding(p, T.dp(this@MainActivity, 36), p, p)
        }
        root.addView(T.tv(this, "⚠️  خطای راه‌اندازی", 19f, T.DANGER, bold = true))
        root.addView(C.vspace(this, 8))
        root.addView(T.tv(this, "این متن را کپی و بفرست تا رفع شود:", 13f, T.TEXT2))
        root.addView(C.vspace(this, 12))
        root.addView(ScrollView(this).apply {
            background = T.rounded(this@MainActivity, T.SURFACE, 12, 1, T.BORDER)
            val p = T.dp(this@MainActivity, 12)
            setPadding(p, p, p, p)
            addView(T.mono(this@MainActivity, trace, 11f, T.TEXT))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(C.vspace(this, 14))
        root.addView(C.primaryBtn(this, "📋  کپی خطا").apply {
            setOnClickListener {
                val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("darli-crash", trace))
                android.widget.Toast.makeText(this@MainActivity, "کپی شد ✓", android.widget.Toast.LENGTH_SHORT).show()
            }
        })
        return root
    }

    private fun buildUi() {
        val root = FrameLayout(this).apply {
            setBackgroundColor(T.BG)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        setContentView(root)

        // ── main column ──
        val main = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        main.addView(topBar())
        screenHost = FrameLayout(this)
        main.addView(screenHost, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        main.addView(bottomNav())
        root.addView(main)

        // ── drawer ──
        // IMPORTANT: setOnClickListener forces isClickable=true, so an alpha=0 scrim would
        // swallow every touch screen-wide. Gate hit-testing with visibility=GONE instead.
        scrim = View(this).apply {
            setBackgroundColor(Color.BLACK)
            alpha = 0f
            visibility = View.GONE
            setOnClickListener { closeDrawer() }
        }
        root.addView(scrim, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        panel = drawerPanel()
        val panelLp = FrameLayout.LayoutParams(T.dp(this, 300), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START)
        root.addView(panel, panelLp)
        panel.post {
            hiddenX = if (panel.layoutDirection == View.LAYOUT_DIRECTION_RTL) panel.width.toFloat() else -panel.width.toFloat()
            panel.translationX = hiddenX
        }

        switchTab(0)
    }

    // ───────────────── top bar ─────────────────
    private fun topBar(): LinearLayout =
        C.row(this).apply {
            setBackgroundColor(T.BG)
            val px = T.dp(this@MainActivity, 16)
            setPadding(px, T.dp(this@MainActivity, 12), px, T.dp(this@MainActivity, 8))
            addView(T.tv(this@MainActivity, "☰", 21f, T.TEXT).apply {
                setPadding(T.dp(this@MainActivity, 4), 0, T.dp(this@MainActivity, 12), 0)
                setOnClickListener { openDrawer() }
            })
            addView(T.tv(this@MainActivity, "✦", 18f, T.ACCENT, bold = true))
            addView(C.vspace(this@MainActivity, 0).apply { layoutParams = LinearLayout.LayoutParams(T.dp(this@MainActivity, 8), 1) })
            addView(T.tv(this@MainActivity, "Darli Ai", 17f, T.TEXT, bold = true))
            addView(C.spacer(this@MainActivity, 0), LinearLayout.LayoutParams(0, 1, 1f))
            modelChip = T.tv(this@MainActivity, modelChipText(), 12f, T.TEXT).apply {
                background = T.rounded(this@MainActivity, T.USER_BUBBLE, 100, 1, T.BORDER)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                val p = T.dp(this@MainActivity, 12)
                setPadding(p, T.dp(this@MainActivity, 6), p, T.dp(this@MainActivity, 6))
                includeFontPadding = false
                setOnClickListener { switchTab(4) }
            }
            addView(modelChip)
        }

    // ───────────────── bottom nav ─────────────────
    private fun bottomNav(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(T.SURFACE)
            addView(View(this@MainActivity).apply { setBackgroundColor(T.BORDER) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, T.dp(this@MainActivity, 1)))
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, T.dp(this@MainActivity, 58))
                for (i in tabLabels.indices) {
                    val item = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                        val g = T.tv(this@MainActivity, tabGlyphs[i], 15f, T.TEXT3)
                        val l = T.tv(this@MainActivity, tabLabels[i], 9.5f, T.TEXT3)
                        addView(g)
                        addView(l, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                            topMargin = T.dp(this@MainActivity, 3)
                        })
                        navGlyphs.add(g); navLabels.add(l)
                        setOnClickListener { switchTab(i) }
                    }
                    addView(item)
                }
            }
            addView(row)
        }

    private fun switchTab(i: Int) {
        currentTab = i
        val screen: View = when (i) {
            0 -> Screens.chat(this)
            1 -> Screens.code(this)
            2 -> Screens.agent(this)
            3 -> Screens.media(this)
            else -> Screens.settings(this)
        }
        screenHost.removeAllViews()
        screenHost.addView(screen, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        if (::modelChip.isInitialized) modelChip.text = modelChipText()
        for (j in navGlyphs.indices) {
            val color = if (j == i) T.ACCENT else T.TEXT3
            navGlyphs[j].setTextColor(color)
            navLabels[j].setTextColor(color)
        }
        closeDrawer()
    }

    // ───────────────── drawer ─────────────────
    private fun drawerPanel(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(T.SURFACE)
            elevation = 12f

            // header
            addView(C.row(this@MainActivity).apply {
                val p = T.dp(this@MainActivity, 20)
                setPadding(p, T.dp(this@MainActivity, 28), p, T.dp(this@MainActivity, 16))
                addView(ImageView(this@MainActivity).apply {
                    setImageResource(R.drawable.ic_launcher)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    contentDescription = "لوگوی Darli Ai"
                }, FrameLayout.LayoutParams(T.dp(this@MainActivity, 48), T.dp(this@MainActivity, 48)))
                addView(C.vspace(this@MainActivity, 0).apply { layoutParams = LinearLayout.LayoutParams(T.dp(this@MainActivity, 12), 1) })
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(T.tv(this@MainActivity, "Darli Ai", 16f, T.TEXT, bold = true))
                    addView(C.vspace(this@MainActivity, 2))
                    addView(T.tv(this@MainActivity, "پلتفرم هوش مصنوعی", 11f, T.TEXT2))
                })
            })
            addView(View(this@MainActivity).apply { setBackgroundColor(T.BORDER) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, T.dp(this@MainActivity, 1)))

            // dest >= 0: switch to that tab; dest = -1: honest "coming in Fx" toast
            val items = listOf(
                Triple("💬", "چت‌های من", 0),
                Triple("📂", "ورک‌اسپیس", -1),
                Triple("🖼", "ساخت عکس", 3),
                Triple("🎬", "ساخت ویدیو", 3),
                Triple("📄", "فایل‌ها", -1),
                Triple("🔌", "کانکتورها", -1),
                Triple("🧩", "اسکیل‌ها", -1),
                Triple("⚙", "تنظیمات", 4)
            )
            for ((g, t, dest) in items) {
                addView(C.row(this@MainActivity).apply {
                    val p = T.dp(this@MainActivity, 16)
                    setPadding(p, T.dp(this@MainActivity, 13), p, T.dp(this@MainActivity, 13))
                    addView(T.tv(this@MainActivity, g, 15f, T.ACCENT2), LinearLayout.LayoutParams(T.dp(this@MainActivity, 30), LinearLayout.LayoutParams.WRAP_CONTENT))
                    addView(T.tv(this@MainActivity, t, 14f, T.TEXT))
                    addView(C.spacer(this@MainActivity, 0), LinearLayout.LayoutParams(0, 1, 1f))
                    addView(T.tv(this@MainActivity, "›", 16f, T.TEXT3))
                    setOnClickListener {
                        if (dest >= 0) {
                            switchTab(dest)
                        } else {
                            closeDrawer()
                            android.widget.Toast.makeText(
                                this@MainActivity,
                                "«" + t + "» در فاز بعدی فعال می‌شود",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                })
            }

            addView(C.spacer(this@MainActivity, 0), LinearLayout.LayoutParams(1, 1, 1f))
            addView(T.tv(this@MainActivity, "Darli Ai  v0.1.2 — ساخته‌شده با اسکیل‌های حرفه‌ای", 10.5f, T.TEXT3).apply {
                gravity = Gravity.CENTER
                val p = T.dp(this@MainActivity, 16)
                setPadding(p, T.dp(this@MainActivity, 14), p, T.dp(this@MainActivity, 24))
            })
        }

    private fun openDrawer() {
        if (drawerOpen) return
        drawerOpen = true
        scrim.visibility = View.VISIBLE
        ObjectAnimator.ofFloat(panel, "translationX", 0f).setDuration(220).start()
        ObjectAnimator.ofFloat(scrim, "alpha", 0f, 0.55f).setDuration(220).start()
    }

    private fun closeDrawer() {
        if (!drawerOpen) return
        drawerOpen = false
        ObjectAnimator.ofFloat(panel, "translationX", hiddenX).setDuration(200).start()
        val fade = ObjectAnimator.ofFloat(scrim, "alpha", 0f).setDuration(200)
        fade.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                if (!drawerOpen) scrim.visibility = View.GONE
            }
        })
        fade.start()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (drawerOpen) closeDrawer() else super.onBackPressed()
    }
}
