package tech.malibu.assistant

import android.app.AlertDialog
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import org.json.JSONObject

/**
 * Connectors (Telegram, GitHub, Slack, Supabase, Vercel, Instagram, RSS, custom…)
 * + Skills installer (URL) + Telegram background bridge switch.
 */
class ConnectorsScreen(private val act: MainActivity) {

    val view: View
    private val ctx = act
    private val ui = Handler(Looper.getMainLooper())

    private lateinit var listBox: LinearLayout
    private lateinit var skillBox: LinearLayout
    private lateinit var status: TextView

    data class Preset(
        val type: String,
        val label: String,
        val emoji: String,
        val fields: List<Pair<String, String>>, // key -> placeholder
        val test: (cfg: JSONObject) -> String
    )

    private val presets = listOf(
        Preset("telegram", "تلگرام (بات)", "✈️",
            listOf("botToken" to "123456:ABC…", "chatId" to "(اختیاری) chat id")
        ) { cfg ->
            val token = cfg.optString("botToken")
            val r = Web.request("GET", "https://api.telegram.org/bot$token/getMe", readTimeout = 15_000)
            if (r.code != 200) throw Exception("تلگرام: HTTP ${r.code}")
            val o = JSONObject(r.text())
            if (!o.optBoolean("ok")) throw Exception("توکن نامعتبر")
            "اتصال تلگرام ✓ @" + o.optJSONObject("result")?.optString("username")
        },
        Preset("github", "گیت‌هاب (فضای ابری رایگان)", "🐙",
            listOf("token" to "ghp_…", "repo" to "owner/repo")
        ) { cfg ->
            val r = Web.request(
                "GET", "https://api.github.com/user",
                extra = mapOf("Authorization" to "Bearer " + cfg.optString("token"))
            )
            if (r.code != 200) throw Exception("گیت‌هاب: HTTP ${r.code}")
            val o = JSONObject(r.text())
            "اتصال گیت‌هاب ✓ @" + o.optString("login")
        },
        Preset("slack", "اسلاک (Webhook)", "💬",
            listOf("webhook" to "https://hooks.slack.com/services/…")
        ) { cfg ->
            val r = Web.postJson(cfg.optString("webhook"), null, JSONObject().put("text", "Malibu AI test ✓").toString())
            if (r.code !in 200..299) throw Exception("اسلاک: HTTP ${r.code}")
            "اتصال اسلاک ✓"
        },
        Preset("supabase", "سوپابیس", "🗄️",
            listOf("url" to "https://xxx.supabase.co", "key" to "service_role key", "table" to "items")
        ) { cfg ->
            val url = cfg.optString("url").trimEnd('/') + "/rest/v1/" + cfg.optString("table", "items") + "?limit=1"
            val r = Web.request(
                "GET", url,
                extra = mapOf(
                    "apikey" to cfg.optString("key"),
                    "Authorization" to "Bearer " + cfg.optString("key")
                )
            )
            if (r.code !in 200..299) throw Exception("سوپابیس: HTTP ${r.code}")
            "سوپابیس ✓ — جدول پاسخ داد"
        },
        Preset("vercel", "ورسل", "▲",
            listOf("token" to "vercel_…")
        ) { cfg ->
            val r = Web.request(
                "GET", "https://api.vercel.com/v2/user",
                extra = mapOf("Authorization" to "Bearer " + cfg.optString("token"))
            )
            if (r.code != 200) throw Exception("ورسل: HTTP ${r.code}")
            "اتصال ورسل ✓"
        },
        Preset("instagram", "اینستاگرام (Graph API)", "📸",
            listOf("token" to "EAAG…", "userId" to "178414…")
        ) { cfg ->
            val r = Web.request(
                "GET", "https://graph.facebook.com/v19.0/" + cfg.optString("userId") +
                    "?fields=username&access_token=" + cfg.optString("token")
            )
            if (r.code != 200) throw Exception("اینستاگرام: HTTP ${r.code}")
            "اتصال اینستاگرام ✓ @" + JSONObject(r.text()).optString("username")
        },
        Preset("rss", "خوراک RSS", "📰",
            listOf("feed" to "https://example.com/feed.xml")
        ) { cfg ->
            val xml = Web.get(cfg.optString("feed")).text()
            val items = Regex("<item|<entry").findAll(xml).count()
            if (items == 0) throw Exception("آیتمی در خوراک نیست")
            "خوراک RSS ✓ — $items آیتم"
        },
        Preset("custom", "کانکتور دستی (هر API)", "🔧",
            listOf(
                "name" to "نام دلخواه",
                "baseUrl" to "https://api.example.com/v1",
                "method" to "GET",
                "headers" to "{\"Authorization\":\"Bearer …\"}",
                "body" to "{}"
            )
        ) { cfg ->
            val method = cfg.optString("method", "GET").uppercase()
            val headers = HashMap<String, String>()
            try {
                val h = JSONObject(cfg.optString("headers", "{}"))
                val it2 = h.keys()
                while (it2.hasNext()) { val k = it2.next(); headers[k] = h.optString(k) }
            } catch (_: Exception) {}
            val body = cfg.optString("body").takeIf { it.isNotBlank() && method != "GET" }
            val r = Web.request(
                method, cfg.optString("baseUrl"), null,
                body?.toByteArray(Charsets.UTF_8),
                if (body != null) "application/json" else null,
                headers
            )
            if (r.code !in 200..299) throw Exception("HTTP ${r.code}: " + r.text().take(120))
            "کانکتور دستی ✓ (HTTP ${r.code})"
        }
    )

    init {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xE60B1418.toInt())
        }
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 6f), Ui.dp(ctx, 14f), Ui.dp(ctx, 4f))
        }
        top.addView(Ui.tv(ctx, "کانکتورها و مهارت‌ها", 16f, Ui.TEXT, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        top.addView(Ui.tv(ctx, "+ کانکتور", 13f, Ui.CORAL, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 11f), Ui.dp(ctx, 7f), Ui.dp(ctx, 11f), Ui.dp(ctx, 7f))
            background = Ui.round(Ui.CARD, 999f, ctx, Ui.CORAL, 1f)
            setOnClickListener { addDialog() }
        })
        root.addView(top)

        status = Ui.tv(ctx, "", 12f, Ui.TEXT2).apply {
            setPadding(Ui.dp(ctx, 14f), 0, Ui.dp(ctx, 14f), 0)
            visibility = View.GONE
        }
        root.addView(status)

        val scroll = ScrollView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 4f), Ui.dp(ctx, 14f), Ui.dp(ctx, 20f))
        }
        scroll.addView(body)
        root.addView(scroll)

        listBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        body.addView(listBox)

        // telegram bridge
        val tgCard = Glass.card(ctx, 14f).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(ctx, 12f) }
        }
        tgCard.addView(Ui.label(ctx, "پل تلگرام (پاسخ خودکار در پس‌زمینه)"))
        val tgRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tgRow.addView(Ui.tv(ctx, "فعال‌سازی سرویس پس‌زمینه", 13.5f, Ui.TEXT).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val tgSwitch = Switch(ctx).apply {
            isChecked = TelegramServiceState.running
            setOnCheckedChangeListener { _, checked ->
                if (checked) {
                    val conn = Store.findConnector(ctx, "telegram")
                    if (conn == null || conn.optJSONObject("config")?.optString("botToken").isNullOrBlank()) {
                        Ui.toast(ctx, "اول کانکتور تلگرام را اضافه و تست کنید")
                        isChecked = false
                        return@setOnCheckedChangeListener
                    }
                    startTg()
                } else stopTg()
            }
        }
        tgRow.addView(tgSwitch)
        tgCard.addView(tgRow)
        tgCard.addView(Ui.tv(ctx, "با هر پیام، مدل جواب می‌دهد (تا وقتی اپ یا سرویس فعال است).", 11.5f, Ui.TEXT3))
        body.addView(tgCard)

        // skills
        body.addView(Ui.label(ctx, "مهارت‌ها (Skills) — قابل نصب از لینک").apply {
            setPadding(0, Ui.dp(ctx, 16f), 0, 0)
        })
        val skillBtns = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        skillBtns.addView(smallBtn("+ نصب از لینک") { installSkillDialog() })
        skillBtns.addView(smallBtn("+ مهارت پیش‌فرض") { builtinSkillsDialog() })
        body.addView(skillBtns)
        skillBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, Ui.dp(ctx, 8f), 0, 0)
        }
        body.addView(skillBox)

        view = root
        seedBuiltins()
        render()
        renderSkills()
    }

    private object TelegramServiceState {
        val running: Boolean get() = companionRunning
        var companionRunning = false
    }

    private fun startTg() {
        try {
            val i = android.content.Intent(ctx, TelegramService::class.java)
            if (android.os.Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
            TelegramServiceState.companionRunning = true
            Ui.toast(ctx, "پل تلگرام فعال شد ✓")
        } catch (e: Exception) {
            Ui.toast(ctx, "خطا در شروع سرویس: " + (e.message ?: ""))
        }
    }

    private fun stopTg() {
        try {
            val i = android.content.Intent(ctx, TelegramService::class.java).setAction("stop")
            ctx.startService(i)
            TelegramServiceState.companionRunning = false
            Ui.toast(ctx, "پل تلگرام متوقف شد")
        } catch (_: Exception) {}
    }

    private fun render() {
        listBox.removeAllViews()
        val arr = Store.connectors(ctx)
        if (arr.length() == 0) {
            listBox.addView(Glass.card(ctx, 14f).apply {
                addView(Ui.tv(ctx, "هنوز کانکتوری ندارید.\nتلگرام، گیت‌هاب، اسکیل، ورسل، سوپابیس، اینستاگرام یا هر API دلخواهی را اضافه کنید.", 13f, Ui.TEXT2))
            })
            return
        }
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val type = o.optString("type")
            val preset = presets.firstOrNull { it.type == type }
            val card = Glass.card(ctx, 12f).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = Ui.dp(ctx, 8f) }
            }
            val head = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(Ui.tv(ctx, (preset?.emoji ?: "🔌") + " " + o.optString("name", preset?.label ?: type), 14f, Ui.TEXT, bold = true).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            head.addView(statusDot(o.optBoolean("ok", false)))
            card.addView(head)
            val cfg = o.optJSONObject("config") ?: JSONObject()
            val summary = cfg.keys().asSequence()
                .filter { it != "body" }
                .joinToString("  ") { k ->
                    val v = cfg.optString(k)
                    k + "=" + if (v.length > 18) v.take(12) + "…" else v
                }
            card.addView(Ui.tv(ctx, summary, 11.5f, Ui.TEXT3).apply {
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            val actions = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, Ui.dp(ctx, 8f), 0, 0)
            }
            actions.addView(smallBtn("تست") { testConn(o) })
            actions.addView(smallBtn("ویرایش") { editDialog(o) }.apply {
                layoutParams = lpLeft()
            })
            actions.addView(smallBtn("حذف") {
                Store.deleteConnector(ctx, o.optString("id"))
                render()
            }.apply { layoutParams = lpLeft() })
            card.addView(actions)
            listBox.addView(card)
        }
    }

    private fun statusDot(ok: Boolean): TextView =
        Ui.tv(ctx, if (ok) "● فعال" else "○ تست‌نشده", 11f, if (ok) Ui.GREEN else Ui.TEXT3)

    private fun lpLeft() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { leftMargin = Ui.dp(ctx, 6f) }

    private fun testConn(o: JSONObject) {
        val preset = presets.firstOrNull { it.type == o.optString("type") } ?: return
        setStatus("در حال تست…")
        Thread {
            try {
                val msg = preset.test(o.optJSONObject("config") ?: JSONObject())
                o.put("ok", true)
                Store.saveConnector(ctx, o)
                ui.post {
                    setStatus("✅ $msg", Ui.GREEN)
                    render()
                }
            } catch (e: Exception) {
                o.put("ok", false)
                Store.saveConnector(ctx, o)
                ui.post {
                    setStatus("✖ " + (e.message ?: "ناموفق"), Ui.RED)
                    render()
                }
            }
        }.start()
    }

    private fun setStatus(text: String, color: Int = Ui.TEXT2) {
        status.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
        status.text = text
        status.setTextColor(color)
    }

    private fun addDialog() {
        val labels = presets.map { it.emoji + " " + it.label }
        AlertDialog.Builder(ctx)
            .setTitle("نوع کانکتور")
            .setItems(labels.toTypedArray()) { _, which -> editDialog(null, presets[which]) }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun editDialog(existing: JSONObject?, presetGiven: Preset? = null) {
        val preset = presetGiven ?: presets.firstOrNull { it.type == existing?.optString("type") } ?: return
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 20f), Ui.dp(ctx, 8f), Ui.dp(ctx, 20f), 0)
        }
        val inputs = mutableMapOf<String, EditText>()
        val cfg = existing?.optJSONObject("config") ?: JSONObject()
        for ((key, ph) in preset.fields) {
            container.addView(Ui.label(ctx, key))
            val et = EditText(ctx).apply {
                hint = ph
                setHintTextColor(Ui.TEXT3)
                setTextColor(Ui.TEXT)
                textSize = 13f
                typeface = android.graphics.Typeface.MONOSPACE
                setText(cfg.optString(key))
                if (key in setOf("token", "botToken", "key", "secret", "service")) {
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                background = Ui.round(Ui.BG2, 10f, ctx, Ui.LINE, 1f)
                setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
            }
            inputs[key] = et
            container.addView(et)
        }
        AlertDialog.Builder(ctx)
            .setTitle((if (existing == null) "کانکتور جدید — " else "ویرایش — ") + preset.label)
            .setView(container)
            .setPositiveButton("ذخیره") { _, _ ->
                val config = JSONObject()
                for ((k, et) in inputs) config.put(k, et.text.toString().trim())
                val id = existing?.optString("id") ?: ("c" + System.currentTimeMillis().toString(36))
                val obj = JSONObject()
                    .put("id", id)
                    .put("type", preset.type)
                    .put("name", inputs["name"]?.text?.toString()?.takeIf { it.isNotBlank() }
                        ?: existing?.optString("name") ?: preset.label)
                    .put("config", config)
                    .put("ok", existing?.optBoolean("ok", false) ?: false)
                Store.saveConnector(ctx, obj)
                render()
                Ui.toast(ctx, "ذخیره شد — تست کنید")
                // auto-test
                testConn(obj)
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    // ---------------- skills ----------------

    private fun seedBuiltins() {
        if (Store.skills(ctx).length() > 0) return
        Store.saveSkill(ctx, "s_article", "مقاله‌نویس حرفه‌ای فارسی", "",
            "هنگام نوشتن مقاله: ساختار کامل با تیتر جذاب، مقدمه، بدنه منظم، مثال، آمار و نتیجه‌گیری بده. لحن روان، حرفه‌ای و بدون اغراق باشد.", true)
        Store.saveSkill(ctx, "s_teacher", "مدرس کدنویسی", "",
            "کدها را با توضیح خط‌به‌خط فارسی، مثال اجرایی و نکات بهینه‌سازی ارائه بده. خطاهای رایج را هم پیش‌بینی کن.", true)
        Store.saveSkill(ctx, "s_analyst", "تحلیلگر بازار ارز دیجیتال", "",
            "تحلیل‌ها را با داده، سناریوی صعودی/نزولی، حد ضرر و مدیریت ریسک بنویس. هشدار ده که توصیه مالی نیست.", true)
        Store.saveSkill(ctx, "s_translator", "مترجم تخصصی", "",
            "ترجمه روان و وفادار به متن اصلی بده؛ اصطلاحات تخصصی را حفظ و در صورت نیاز توضیح بده.", false)
    }

    private fun renderSkills() {
        skillBox.removeAllViews()
        val arr = Store.skills(ctx)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.round(Ui.CARD, 10f, ctx, Ui.LINE, 1f)
                setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 9f), Ui.dp(ctx, 12f), Ui.dp(ctx, 9f))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = Ui.dp(ctx, 6f) }
            }
            val nameCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            nameCol.addView(Ui.tv(ctx, o.optString("name"), 13f, Ui.TEXT, bold = true))
            nameCol.addView(Ui.tv(
                ctx,
                (if (o.optString("url").isNotEmpty()) o.optString("url") else "پیش‌فرض/دستی") +
                    "  ·  " + o.optString("content").take(36) + "…",
                10.5f, Ui.TEXT3
            ))
            row.addView(nameCol)
            val sw = Switch(ctx).apply {
                isChecked = o.optBoolean("enabled", false)
                setOnCheckedChangeListener { _, checked ->
                    o.put("enabled", checked)
                    Store.saveSkill(ctx, o.optString("id"), o.optString("name"), o.optString("url"), o.optString("content"), checked)
                }
            }
            row.addView(sw)
            row.addView(Ui.tv(ctx, "✕", 16f, Ui.RED).apply {
                setPadding(Ui.dp(ctx, 12f), 0, 0, 0)
                setOnClickListener {
                    Store.deleteSkill(ctx, o.optString("id"))
                    renderSkills()
                }
            })
            skillBox.addView(row)
        }
        if (arr.length() == 0) {
            skillBox.addView(Ui.tv(ctx, "مهارتی نصب نیست.", 12.5f, Ui.TEXT3))
        }
    }

    private fun installSkillDialog() {
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 20f), Ui.dp(ctx, 8f), Ui.dp(ctx, 20f), 0)
        }
        val nameEt = EditText(ctx).apply {
            hint = "نام مهارت"
            setHintTextColor(Ui.TEXT3); setTextColor(Ui.TEXT)
        }
        val urlEt = EditText(ctx).apply {
            hint = "لینک مستقیم متن/Markdown (مثلاً raw گیت‌هاب)"
            setHintTextColor(Ui.TEXT3); setTextColor(Ui.TEXT)
            textSize = 12.5f
            typeface = android.graphics.Typeface.MONOSPACE
        }
        container.addView(Ui.label(ctx, "نام"))
        container.addView(nameEt)
        container.addView(Ui.label(ctx, "لینک").apply { setPadding(0, Ui.dp(ctx, 8f), 0, 0) })
        container.addView(urlEt)
        AlertDialog.Builder(ctx)
            .setTitle("نصب مهارت از لینک")
            .setView(container)
            .setPositiveButton("نصب") { _, _ ->
                val name = nameEt.text.toString().trim().ifEmpty { "مهارت جدید" }
                val url = urlEt.text.toString().trim()
                if (url.isEmpty()) { Ui.toast(ctx, "لینک را وارد کنید"); return@setPositiveButton }
                setStatus("دریافت مهارت…")
                Thread {
                    try {
                        val text = Web.get(url).text()
                        if (text.length < 20) throw Exception("محتوا خیلی کوتاه است")
                        val id = "s" + System.currentTimeMillis().toString(36)
                        Store.saveSkill(ctx, id, name, url, text.take(20_000), true)
                        ui.post {
                            setStatus("✓ مهارت «$name» نصب شد", Ui.GREEN)
                            renderSkills()
                        }
                    } catch (e: Exception) {
                        ui.post { setStatus("✖ " + (e.message ?: ""), Ui.RED) }
                    }
                }.start()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun builtinSkillsDialog() {
        val options = arrayOf(
            "نویسنده ایمیل رسمی",
            "خلاقیت و ایده‌پردازی",
            "خبرنگار و گزارش‌نویس",
            "دستیار شخصی و برنامه‌ریزی"
        )
        val contents = mapOf(
            "نویسنده ایمیل رسمی" to "ایمیل‌ها را رسمی، کوتاه و مؤدبانه بنویس؛ موضوع، متن و خوش‌آمدگویی مناسب اضافه کن.",
            "خلاقیت و ایده‌پردازی" to "برای هر چالش حداقل ۵ ایده متفاوت با قابلیت اجرا بده و اولویت‌بندی کن.",
            "خبرنگار و گزارش‌نویس" to "گزارش خبری با ساختار لید، بدنه، نقل‌قول و جمع‌بندی بنویس؛ بی‌طرفانه باشد.",
            "دستیار شخصی و برنامه‌ریزی" to "برنامه روزانه/هفتگی با اولویت‌بندی ماتریکس فوریت/اهمیت بساز و خلاصه کن."
        )
        AlertDialog.Builder(ctx)
            .setTitle("مهارت پیش‌فرض")
            .setItems(options) { _, which ->
                val n = options[which]
                Store.saveSkill(ctx, "b" + which + System.currentTimeMillis().toString(36).takeLast(4), n, "", contents[n] ?: "", true)
                renderSkills()
                Ui.toast(ctx, "«$n» فعال شد")
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun smallBtn(text: String, onClick: () -> Unit): TextView =
        Ui.tv(ctx, text, 12.5f, Ui.TEXT, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 7f), Ui.dp(ctx, 12f), Ui.dp(ctx, 7f))
            background = Ui.round(Ui.CARD, 999f, ctx, Ui.CORAL, 1f)
            setOnClickListener { onClick() }
        }

    fun onVisible() {
        render()
        renderSkills()
    }
}
