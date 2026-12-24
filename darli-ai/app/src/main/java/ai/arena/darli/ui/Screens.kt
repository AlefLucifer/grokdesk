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

        // model chips
        val chips = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        val labels = listOf("GPT-6 Luna" to true, "Claude Haiku 5.5" to false, "DeepSeek V4.1" to false, "GLM-5.3 Flash" to false)
        for ((t, sel) in labels) {
            chips.addView(C.chip(c, t, sel))
            chips.addView(C.vspace(c, 0).apply { layoutParams = LinearLayout.LayoutParams(T.dp(c, 8), 1) })
        }
        root.addView(HorizontalScrollView(c).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(T.dp(c, 16), T.dp(c, 4), T.dp(c, 16), T.dp(c, 4))
            addView(chips)
        })

        // messages
        val msgs = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(T.dp(c, 16), T.dp(c, 8), T.dp(c, 16), T.dp(c, 8))
        }
        // date pill
        msgs.addView(LinearLayout(c).apply {
            gravity = Gravity.CENTER
            addView(T.tv(c, "امروز", 11f, T.TEXT3).apply {
                background = T.rounded(c, T.SURFACE, 100)
                setPadding(T.dp(c, 12), T.dp(c, 4), T.dp(c, 12), T.dp(c, 4))
            })
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        msgs.addView(C.vspace(c, 14))

        // assistant row
        msgs.addView(C.row(c).apply {
            addView(avatar(c, "✦"))
            addView(C.vspace(c, 0).apply { layoutParams = LinearLayout.LayoutParams(T.dp(c, 10), 1) })
            addView(LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                addView(T.tv(c, "Darli", 12f, T.TEXT2, bold = true))
                addView(T.tv(c, "سلام! من Darli هستم — دستیار هوش مصنوعی تو. می‌تونم کد بنویسم، عکس و ویدیو بسازم، فایل ایجاد کنم و با ابزارهات (GitHub، Notion، Linear…) کار کنم.", 14f, T.TEXT).apply {
                    setLineSpacing(0f, 1.25f)
                })
            })
        })

        msgs.addView(C.vspace(c, 14))

        // user bubble (RTL: END = left side)
        msgs.addView(LinearLayout(c).apply {
            gravity = Gravity.END
            addView(T.tv(c, "یک تابع پایتون برای مرتب‌سازی سریع بنویس و توضیح بده", 14f, T.TEXT).apply {
                background = T.rounded(c, T.USER_BUBBLE, 16, 1, T.BORDER)
                val p = T.dp(c, 14)
                setPadding(p, T.dp(c, 10), p, T.dp(c, 10))
                setLineSpacing(0f, 1.25f)
            }, LinearLayout.LayoutParams(T.dp(c, 250), LinearLayout.LayoutParams.WRAP_CONTENT))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        msgs.addView(C.vspace(c, 14))

        // assistant + code card
        msgs.addView(C.row(c).apply {
            addView(avatar(c, "✦"))
            addView(C.vspace(c, 0).apply { layoutParams = LinearLayout.LayoutParams(T.dp(c, 10), 1) })
            addView(LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                addView(T.tv(c, "Darli", 12f, T.TEXT2, bold = true))
                addView(T.tv(c, "البته! سریع‌ترین راه استفاده از Timsort خود پایتون است:", 14f, T.TEXT).apply {
                    setLineSpacing(0f, 1.25f)
                })
                addView(C.vspace(c, 10))
                addView(codeCard(c))
            })
        })

        root.addView(ScrollView(c).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            isFillViewport = true
            addView(msgs)
        })

        // composer
        root.addView(composer(c))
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

    private fun composer(c: Context): View {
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
            addView(T.tv(c, "＋", 18f, T.TEXT2))
            addView(EditText(c).apply {
                hint = "پیام خود را بنویسید…"
                setHintTextColor(T.TEXT3)
                setTextColor(T.TEXT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                background = null
                isSingleLine = true
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(T.tv(c, "🎤", 16f, T.TEXT2).apply {
                setPadding(T.dp(c, 8), 0, T.dp(c, 8), 0)
            })
            addView(FrameLayout(c).apply {
                background = T.circleGrad(c)
                addView(TextView(c).apply {
                    text = "↑"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    setTextColor(T.TEXT)
                    typeface = Typeface.create("sans-serif", Typeface.BOLD)
                    gravity = Gravity.CENTER
                }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            }, FrameLayout.LayoutParams(T.dp(c, 34), T.dp(c, 34)))
        }
        bar.addView(pill)
        wrap.addView(bar)
        return wrap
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
    fun settings(c: Context): View {
        val root = C.screen(c)
        root.addView(header(c, "تنظیمات"))

        val body = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            val p = T.dp(c, 16)
            setPadding(p, 0, p, p)
        }

        body.addView(C.sectionLabel(c, "ارائه‌دهنده‌های هوش مصنوعی"))
        body.addView(providerCard(c, "⚡ FreeModel", "freemodel.in/v1 — ۱M توکن رایگان"))
        body.addView(C.vspace(c, 10))
        body.addView(providerCard(c, "◆ AnyModel", "anymodel.in/v1 — ۵M توکن با تلگرام"))

        body.addView(C.sectionLabel(c, "کلی"))
        body.addView(C.listRow(c, "🔑", "کلیدهای API", "۲ ارائه‌دهنده"))
        body.addView(C.vspace(c, 8))
        body.addView(C.listRow(c, "🎙", "صدا و مکالمه", "گفت‌وگوی صوتی"))
        body.addView(C.vspace(c, 8))
        body.addView(C.listRow(c, "⚡", "صرفه‌جویی توکن", "فعال — کاهش ~۴۰٪"))
        body.addView(C.vspace(c, 8))
        body.addView(C.listRow(c, "🧩", "اسکیل‌های نصب‌شده", "۱۶۸ اسکیل"))
        body.addView(C.vspace(c, 8))
        body.addView(C.listRow(c, "🔌", "کانکتورها", "GitHub · Notion · Linear · Supabase · Vercel · Figma"))
        body.addView(C.vspace(c, 8))
        body.addView(C.listRow(c, "ℹ️", "دربارهٔ Darli Ai", "نسخهٔ ۰.۱.۰"))

        root.addView(ScrollView(c).apply { addView(body) })
        return root
    }

    private fun providerCard(c: Context, name: String, sub: String): View =
        C.card(c, LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            addView(C.row(c).apply {
                addView(T.tv(c, name, 14f, T.TEXT, bold = true))
                addView(C.spacer(c, 0), LinearLayout.LayoutParams(0, 1, 1f))
                addView(T.tv(c, "کلید وارد نشده", 11f, T.DANGER))
            })
            addView(C.vspace(c, 4))
            addView(T.tv(c, sub, 11.5f, T.TEXT3))
            addView(C.vspace(c, 10))
            addView(C.ghostBtn(c, "افزودن کلید API"))
        }, padDp = 14)
}
