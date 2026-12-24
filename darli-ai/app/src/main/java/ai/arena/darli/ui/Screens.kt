package ai.arena.darli.ui

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.app.Activity
import android.app.AlertDialog
import android.widget.Toast
import ai.arena.darli.api.ProviderClient
import ai.arena.darli.data.ChatStore
import ai.arena.darli.data.Prefs

/** The five tab shells — polished static design until live wiring (F2/F3). */
object Screens {

    private fun header(c: Context, title: String, trailing: View? = null): LinearLayout =
        C.row(c).apply {
            val p = T.dp(c, 16)
            setPadding(p, T.dp(c, 14), p, T.dp(c, 6))
            addView(T.tv(c, title, 20f, T.TEXT, bold = true))
            addView(C.spacer(c, 0), LinearLayout.LayoutParams(0, 1, 1f))
            if (trailing != null) addView(trailing)
        }

    private fun avatar(c: Context, glyph: String, sizeDp: Int = 30): FrameLayout =
        FrameLayout(c).apply {
            layoutParams = LinearLayout.LayoutParams(T.dp(c, sizeDp), T.dp(c, sizeDp))
            background = T.circleGrad(c)
            addView(TextView(c).apply {
                text = glyph
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(T.TEXT)
                typeface = Typeface.create("sans-serif", Typeface.BOLD)
                gravity = Gravity.CENTER
            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }

    // ─────────────────────────  CHAT  ─────────────────────────
    fun chat(c: Context): View {
        val root = C.screen(c)
        val activity = c as? android.app.Activity
        fun ui(block: () -> Unit) {
            if (activity != null) activity.runOnUiThread(block) else block()
        }

        var streamTv: TextView? = null
        var scroll: ScrollView? = null
        var input: EditText? = null
        var actionLabel: TextView? = null

        val msgs = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(T.dp(c, 16), T.dp(c, 8), T.dp(c, 16), T.dp(c, 8))
        }

        val modelPill = T.tv(c, "مدل", 11f, T.ACCENT2).apply {
            background = T.rounded(c, T.SURFACE, 100)
            val p = T.dp(c, 10)
            setPadding(p, T.dp(c, 3), p, T.dp(c, 3))
        }

        fun updateAction() {
            val tv = actionLabel ?: return
            if (ChatStore.streaming) {
                tv.text = "■"
                tv.setTextColor(T.DANGER)
            } else {
                tv.text = "➤"
                tv.setTextColor(T.TEXT)
            }
        }

        fun render() {
            streamTv = null
            msgs.removeAllViews()
            val model = Prefs.model(c)
            modelPill.text =
                if (model.isEmpty()) "مدل انتخاب نشده"
                else model + " · " + Prefs.label(c)

            msgs.addView(LinearLayout(c).apply {
                gravity = Gravity.CENTER
                addView(T.tv(c, "امروز", 11f, T.TEXT3).apply {
                    background = T.rounded(c, T.SURFACE, 100)
                    setPadding(T.dp(c, 12), T.dp(c, 4), T.dp(c, 12), T.dp(c, 4))
                })
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            msgs.addView(C.vspace(c, 10))

            if (ChatStore.turns.isEmpty()) {
                val hasKey = Prefs.cfg(c).apiKey.isNotEmpty()
                msgs.addView(C.row(c).apply {
                    addView(avatar(c, "✦"))
                    addView(C.vspace(c, 0).apply { layoutParams = LinearLayout.LayoutParams(T.dp(c, 10), 1) })
                    addView(LinearLayout(c).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        addView(T.tv(c, "Darli", 12f, T.TEXT2, bold = true))
                        addView(T.tv(
                            c,
                            if (hasKey) "سلام! من Darli هستم — دستیار هوش مصنوعی تو. مدل را از تنظیمات انتخاب کن و شروع کن!"
                            else "سلام! برای شروع چت واقعی، اول کلید API را در «تنظیمات» وارد کن، بعد مدل را انتخاب کن.",
                            14f, T.TEXT
                        ).apply { setLineSpacing(0f, 1.25f) })
                    })
                })
            }

            for (t in ChatStore.turns) {
                if (t.role == "user") {
                    msgs.addView(LinearLayout(c).apply {
                        gravity = Gravity.END
                        addView(T.tv(c, t.content, 14f, T.TEXT).apply {
                            background = T.rounded(c, T.USER_BUBBLE, 16, 1, T.BORDER)
                            val p = T.dp(c, 14)
                            setPadding(p, T.dp(c, 10), p, T.dp(c, 10))
                            setLineSpacing(0f, 1.25f)
                        }, LinearLayout.LayoutParams(T.dp(c, 260), LinearLayout.LayoutParams.WRAP_CONTENT))
                    }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                } else {
                    msgs.addView(C.row(c).apply {
                        addView(avatar(c, "✦"))
                        addView(C.vspace(c, 0).apply { layoutParams = LinearLayout.LayoutParams(T.dp(c, 10), 1) })
                        addView(LinearLayout(c).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                            addView(T.tv(c, "Darli", 12f, T.TEXT2, bold = true))
                            addView(T.tv(c, t.content, 14f, T.TEXT).apply {
                                setLineSpacing(0f, 1.25f)
                                tag = t
                                if (t === ChatStore.turns.lastOrNull()) streamTv = this
                            })
                        })
                    })
                }
                msgs.addView(C.vspace(c, 12))
            }

            updateAction()
            input?.hint =
                if (Prefs.cfg(c).apiKey.isEmpty()) "برای شروع، کلید API را در تنظیمات وارد کنید…"
                else "پیام خود را بنویسید…"
            scroll?.post { scroll?.fullScroll(View.FOCUS_DOWN) }
        }

        fun doSend() {
            val text = input?.text?.toString()?.trim().orEmpty()
            if (text.isEmpty() || ChatStore.streaming) return
            val cfg = Prefs.cfg(c)
            if (cfg.apiKey.isEmpty()) {
                toast(c, "اول کلید API را در تنظیمات وارد کنید")
                return
            }
            val model = Prefs.model(c)
            if (model.isEmpty()) {
                toast(c, "مدل را از تنظیمات انتخاب کنید")
                return
            }
            input?.setText("")
            ChatStore.send(
                cfg, model, text,
                onTurn = { render() },
                onDelta = { turn, _ ->
                    ui {
                        val tv = streamTv
                        if (tv != null && tv.tag === turn) tv.text = turn.content
                        else render()
                    }
                },
                onDone = { _, err ->
                    ui {
                        render()
                        if (err != null && err != "__stop__") toast(c, "خطا: " + err)
                    }
                }
            )
        }

        // status row: live model pill + new chat
        root.addView(C.row(c).apply {
            val p = T.dp(c, 16)
            setPadding(p, T.dp(c, 6), p, T.dp(c, 2))
            addView(modelPill)
            addView(C.spacer(c, 0), LinearLayout.LayoutParams(0, 1, 1f))
            addView(T.tv(c, "گفتگوی جدید", 12f, T.TEXT2).apply {
                setOnClickListener {
                    if (!ChatStore.streaming) {
                        ChatStore.clear()
                        render()
                    } else toast(c, "تا پایان پاسخ صبر کنید")
                }
            })
        })

        scroll = ScrollView(c).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            isFillViewport = true
            addView(msgs)
        }
        root.addView(scroll)

        // composer
        val wrap = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(T.SURFACE)
        }
        wrap.addView(C.divider(c))
        val bar = C.row(c).apply {
            val p = T.dp(c, 12)
            setPadding(p, T.dp(c, 10), p, T.dp(c, 10))
        }
        val pill = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = T.rounded(c, T.SURFACE2, 24, 1, T.BORDER)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            val p = T.dp(c, 14)
            setPadding(p, T.dp(c, 6), p, T.dp(c, 6))
        }
        val et = EditText(c).apply {
            hint = "پیام خود را بنویسید…"
            setHintTextColor(T.TEXT3)
            setTextColor(T.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            background = null
            isSingleLine = true
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) {
                    doSend()
                    true
                } else false
            }
        }
        input = et
        pill.addView(et, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val actionWrap = FrameLayout(c).apply {
            background = T.circleGrad(c)
            actionLabel = TextView(c).apply {
                text = "➤"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setTextColor(T.TEXT)
                typeface = Typeface.create("sans-serif", Typeface.BOLD)
                gravity = Gravity.CENTER
            }
            addView(
                actionLabel!!,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            )
            setOnClickListener {
                if (ChatStore.streaming) ChatStore.stopRequested = true
                else doSend()
            }
        }
        pill.addView(actionWrap, LinearLayout.LayoutParams(T.dp(c, 34), T.dp(c, 34)))
        bar.addView(pill)
        wrap.addView(bar)
        root.addView(wrap)

        render()
        return root
    }

    private fun codeCard(c: Context): View =
        LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = T.rounded(c, T.CODE_BG, 12, 1, T.BORDER)
            addView(C.row(c).apply {
                val p = T.dp(c, 12)
                setPadding(p, T.dp(c, 8), p, T.dp(c, 8))
                addView(T.tv(c, "python", 11f, T.TEXT2, bold = true))
                addView(C.spacer(c, 0), LinearLayout.LayoutParams(0, 1, 1f))
                addView(T.tv(c, "کپی", 11f, T.ACCENT2))
            })
            addView(C.divider(c))
            val code = LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                val p = T.dp(c, 12)
                setPadding(p, p, p, p)
            }
            val lines = listOf(
                "def quick_sort(arr):",
                "    if len(arr) <= 1:",
                "        return arr",
                "    pivot = arr[len(arr) // 2]",
                "    left  = [x for x in arr if x < pivot]",
                "    mid   = [x for x in arr if x == pivot]",
                "    right = [x for x in arr if x > pivot]",
                "    return quick_sort(left) + mid + quick_sort(right)",
                "",
                "# پایتون خودش از Timsort استفاده می‌کند:",
                "sorted_arr = sorted(arr)   # O(n log n)"
            )
            for (l in lines) code.addView(T.mono(c, l.ifEmpty { " " }, 11.5f, if (l.startsWith("#")) T.TEXT3 else T.TEXT))
            addView(code)
        }

    // ─────────────────────────  CODE  ─────────────────────────
    fun code(c: Context): View {
        val root = C.screen(c)
        root.addView(header(c, "استودیوی کد", C.ghostBtn(c, "پروژه جدید")))

        val tabs = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        tabs.addView(C.chip(c, "Main.kt  ×", true))
        tabs.addView(C.vspace(c, 0).apply { layoutParams = LinearLayout.LayoutParams(T.dp(c, 8), 1) })
        tabs.addView(C.chip(c, "＋", false))
        root.addView(HorizontalScrollView(c).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(T.dp(c, 16), T.dp(c, 4), T.dp(c, 16), T.dp(c, 8))
            addView(tabs)
        })

        val editor = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = T.rounded(c, T.CODE_BG, 14, 1, T.BORDER)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            val m = T.dp(c, 14)
            setPadding(m, 0, m, 0)
            addView(C.row(c).apply {
                setPadding(0, T.dp(c, 10), 0, T.dp(c, 6))
                addView(T.tv(c, "kotlin", 11f, T.ACCENT2, bold = true))
                addView(C.spacer(c, 0), LinearLayout.LayoutParams(0, 1, 1f))
                addView(T.tv(c, "ذخیره‌شده ✓", 11f, T.OK))
            })
            addView(C.divider(c))
            addView(ScrollView(c).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
                val code = LinearLayout(c).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, T.dp(c, 10), 0, T.dp(c, 10))
                }
                val lines = listOf(
                    "package demo",
                    "",
                    "fun main() {",
                    "    val words = listOf(\"nova\", \"ai\", \"studio\")",
                    "    val sorted = words.sortedBy { it.length }",
                    "    println(sorted.joinToString(\" - \"))",
                    "}",
                    "",
                    "// اینجا کد بنویس یا از ایجنت بخواه بنویسد…"
                )
                for (l in lines) code.addView(T.mono(c, l.ifEmpty { " " }, 12f, if (l.startsWith("//")) T.TEXT3 else T.TEXT))
                addView(code)
            })
        }
        val wrap = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            val p = T.dp(c, 16)
            setPadding(p, 0, p, 0)
            addView(editor)
        }
        root.addView(wrap)

        val actions = C.row(c).apply {
            val p = T.dp(c, 16)
            setPadding(p, T.dp(c, 10), p, T.dp(c, 16))
            addView(C.primaryBtn(c, "▶  اجرا").apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(C.vspace(c, 0).apply { layoutParams = LinearLayout.LayoutParams(T.dp(c, 10), 1) })
            addView(C.ghostBtn(c, "خروجی فایل"))
        }
        root.addView(actions)
        return root
    }

    // ─────────────────────────  AGENT  ─────────────────────────
    fun agent(c: Context): View {
        val root = C.screen(c)
        root.addView(header(c, "ایجنت", C.chip(c, "● آماده", true)))

        val body = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            val p = T.dp(c, 16)
            setPadding(p, 0, p, p)
        }

        body.addView(C.card(c, LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            addView(C.row(c).apply {
                addView(T.tv(c, "📁", 16f, T.ACCENT2))
                addView(C.vspace(c, 0).apply { layoutParams = LinearLayout.LayoutParams(T.dp(c, 8), 1) })
                addView(T.tv(c, "ورک‌اسپیس Darli", 15f, T.TEXT, bold = true))
                addView(C.spacer(c, 0), LinearLayout.LayoutParams(0, 1, 1f))
                addView(T.tv(c, "۳ فایل", 11f, T.TEXT3))
            })
            addView(C.vspace(c, 10))
            addView(T.tv(c, "📄  plan.md", 13f, T.TEXT2))
            addView(C.vspace(c, 6))
            addView(T.tv(c, "📄  main.py", 13f, T.TEXT2))
            addView(C.vspace(c, 6))
            addView(T.tv(c, "📄  report.md", 13f, T.TEXT2))
            addView(C.vspace(c, 12))
            addView(C.ghostBtn(c, "مشاهدهٔ همهٔ فایل‌ها"))
        }))
        body.addView(C.vspace(c, 12))

        body.addView(C.card(c, LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            addView(T.tv(c, "آخرین مأموریت", 13f, T.TEXT2, bold = true))
            addView(C.vspace(c, 10))
            addView(stepRow(c, "✓", T.OK, "دریافت درخواست"))
            addView(stepRow(c, "✓", T.OK, "تحلیل و برنامه‌ریزی"))
            addView(stepRow(c, "✓", T.OK, "ساخت فایل‌های پروژه"))
            addView(stepRow(c, "○", T.TEXT3, "در انتظار دستور بعدی"))
        }))
        body.addView(C.vspace(c, 16))

        body.addView(C.primaryBtn(c, "✨  شروع مأموریت جدید").apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        })
        body.addView(C.vspace(c, 8))
        body.addView(T.tv(c, "ایجنت می‌تواند فایل بسازد، عکس و ویدیو تولید کند و به کانکتورها وصل شود.", 12f, T.TEXT3).apply {
            gravity = Gravity.CENTER
        })

        root.addView(ScrollView(c).apply { addView(body) })
        return root
    }

    private fun stepRow(c: Context, glyph: String, color: Int, text: String): LinearLayout =
        C.row(c).apply {
            addView(T.tv(c, glyph, 14f, color).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(T.dp(c, 22), T.dp(c, 24)))
            addView(T.tv(c, text, 13f, T.TEXT2))
        }

    // ─────────────────────────  MEDIA  ─────────────────────────
    fun media(c: Context): View {
        val root = C.screen(c)
        root.addView(header(c, "رسانه"))

        val seg = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            background = T.rounded(c, T.SURFACE, 12)
            val p = T.dp(c, 4)
            setPadding(p, p, p, p)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            addView(T.tv(c, "🖼  عکس", 13f, T.TEXT, bold = true).apply {
                background = T.rounded(c, T.SURFACE3, 10)
                setPadding(T.dp(c, 16), T.dp(c, 8), T.dp(c, 16), T.dp(c, 8))
            })
            addView(T.tv(c, "🎬  ویدیو", 13f, T.TEXT2).apply {
                setPadding(T.dp(c, 16), T.dp(c, 8), T.dp(c, 16), T.dp(c, 8))
            })
        }
        root.addView(C.row(c).apply {
            val p = T.dp(c, 16)
            setPadding(p, T.dp(c, 4), p, T.dp(c, 4))
            addView(seg)
        })

        root.addView(C.emptyState(c, "✦", "هنوز رسانه‌ای ساخته نشده",
            "از مدل‌های تصویر و ویدیوی ارائه‌دهندگان استفاده کن — یا با کد روی خود دستگاه بساز.", "ساخت اولین عکس"))

        val chips = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        for (t in listOf("لوگوی مینیمال", "تصویر محصول", "پست اینستاگرام")) {
            chips.addView(C.chip(c, t, false))
            chips.addView(C.vspace(c, 0).apply { layoutParams = LinearLayout.LayoutParams(T.dp(c, 8), 1) })
        }
        root.addView(HorizontalScrollView(c).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(T.dp(c, 16), 0, T.dp(c, 16), T.dp(c, 16))
            addView(chips)
        })
        return root
    }

    // ─────────────────────────  SETTINGS  ─────────────────────────
    private fun toast(c: Context, msg: String) {
        Toast.makeText(c, msg, Toast.LENGTH_SHORT).show()
    }

    private fun prompt(c: Context, title: String, initial: String, hint: String, onOk: (String) -> Unit) {
        val a = c as? Activity ?: return
        val et = EditText(c).apply {
            setHint(hint)
            setHintTextColor(T.TEXT3)
            setTextColor(T.TEXT)
            setText(initial)
            setSelection(initial.length)
        }
        AlertDialog.Builder(a)
            .setTitle(title)
            .setView(et)
            .setPositiveButton("ذخیره") { _, _ -> onOk(et.text.toString().trim()) }
            .setNegativeButton("لغو", null)
            .show()
    }

    private fun maskKey(k: String): String =
        if (k.length <= 10) k else k.take(6) + "…" + k.takeLast(4)

    /** Fetch /models for the active provider and let the user pick one. */
    private fun pickModel(c: Context, onPicked: () -> Unit) {
        val cfg = Prefs.cfg(c)
        if (cfg.apiKey.isEmpty()) {
            toast(c, "اول کلید API را وارد کنید")
            return
        }
        val a = c as? Activity
        toast(c, "دریافت فهرست مدل‌ها…")
        Thread {
            try {
                val ids = ProviderClient(cfg).listModels().map { it.id }.toTypedArray()
                if (a != null) a.runOnUiThread {
                    if (ids.isEmpty()) {
                        toast(c, "مدلی پیدا نشد")
                        return@runOnUiThread
                    }
                    AlertDialog.Builder(a)
                        .setTitle("مدل را انتخاب کنید")
                        .setItems(ids) { _, i ->
                            Prefs.setModel(c, ids[i])
                            onPicked()
                        }
                        .setNegativeButton("لغو", null)
                        .show()
                }
            } catch (e: Exception) {
                if (a != null) a.runOnUiThread {
                    toast(c, "خطا: " + (e.message ?: e.javaClass.simpleName))
                }
            }
        }.start()
    }

    private fun clickRow(c: Context, glyph: String, title: String, value: String, onClick: () -> Unit): View =
        C.listRow(c, glyph, title, value).apply { setOnClickListener { onClick() } }

    fun settings(c: Context): View {
        val root = C.screen(c)
        root.addView(header(c, "تنظیمات"))

        val body = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            val p = T.dp(c, 16)
            setPadding(p, 0, p, p)
        }

        fun buildRows() {
            body.removeAllViews()
            val act = Prefs.active(c)

            body.addView(C.sectionLabel(c, "ارائه‌دهندهٔ فعال — برای تعویض، روی کارت بزن"))
            for ((id, preset) in Prefs.PRESETS) {
                val isActive = id == act
                val key = Prefs.keyOf(c, id)
                val inner = LinearLayout(c).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(C.row(c).apply {
                        addView(T.tv(
                            c,
                            (if (isActive) "● " else "○ ") + preset.first,
                            14f,
                            if (isActive) T.ACCENT2 else T.TEXT,
                            bold = true
                        ))
                        addView(C.spacer(c, 0), LinearLayout.LayoutParams(0, 1, 1f))
                        addView(T.tv(
                            c,
                            if (key.isEmpty()) "کلید ندارد" else "کلید " + maskKey(key),
                            11f,
                            if (key.isEmpty()) T.DANGER else T.TEXT3
                        ))
                    })
                    addView(C.vspace(c, 4))
                    addView(T.tv(c, Prefs.urlOf(c, id), 11.5f, T.TEXT3))
                    addView(C.vspace(c, 10))
                }
                val btn = C.ghostBtn(c, if (key.isEmpty()) "افزودن کلید API" else "ویرایش کلید")
                btn.setOnClickListener {
                    prompt(c, "کلید API — " + preset.first, key, "کلید را اینجا بچسبان") { v ->
                        if (v.isNotEmpty()) {
                            Prefs.setKeyOf(c, id, v)
                            toast(c, "کلید ذخیره شد")
                            buildRows()
                        }
                    }
                }
                inner.addView(btn)
                val card = C.card(c, inner, padDp = 14)
                card.setOnClickListener {
                    if (Prefs.active(c) != id) {
                        Prefs.setActive(c, id)
                        toast(c, "فعال شد: " + preset.first)
                        buildRows()
                    }
                }
                body.addView(card)
                body.addView(C.vspace(c, 10))
            }

            body.addView(C.sectionLabel(c, "اتصال (برای ارائه‌دهندهٔ فعال)"))
            val model = Prefs.model(c)
            body.addView(clickRow(c, "🤖", "مدل فعال", if (model.isEmpty()) "انتخاب نشده" else model) {
                pickModel(c) { buildRows() }
            })
            body.addView(C.vspace(c, 8))
            body.addView(clickRow(c, "🌐", "آدرس پایه", Prefs.baseUrl(c)) {
                prompt(c, "آدرس پایه (سازگار OpenAI)", Prefs.baseUrl(c), "https://…/v1") { v ->
                    if (v.isNotEmpty()) {
                        Prefs.setBaseUrl(c, v)
                        buildRows()
                    }
                }
            })

            body.addView(C.sectionLabel(c, "کلی"))
            body.addView(clickRow(c, "🧹", "پاک کردن تاریخچهٔ گفتگو", ChatStore.turns.size.toString() + " پیام") {
                ChatStore.clear()
                toast(c, "تاریخچه پاک شد")
                buildRows()
            })
            body.addView(C.vspace(c, 8))
            body.addView(C.listRow(c, "🎙", "صدا و مکالمه", "به‌زودی — شرطی"))
            body.addView(C.vspace(c, 8))
            body.addView(C.listRow(c, "⚡", "صرفه‌جویی توکن", "به‌زودی — کاهش ~۴۰٪"))
            body.addView(C.vspace(c, 8))
            body.addView(C.listRow(c, "🧩", "اسکیل‌های نصب‌شده", "۱۷۱ اسکیل"))
            body.addView(C.vspace(c, 8))
            body.addView(C.listRow(c, "🔌", "کانکتورها", "GitHub · Notion · Linear · Supabase · Vercel · Figma"))
            body.addView(C.vspace(c, 8))
            body.addView(C.listRow(c, "ℹ️", "دربارهٔ Darli Ai", "نسخهٔ ۰.۱.۱"))
        }

        buildRows()
        root.addView(ScrollView(c).apply { addView(body) })
        return root
    }
}
