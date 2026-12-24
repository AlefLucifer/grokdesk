package tech.malibu.assistant

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView

/** Settings: API key, endpoint, model, system prompt, sampling, data. */
class SettingsScreen(private val act: MainActivity) {

    val view: View
    private val ctx = act

    private lateinit var keyInput: EditText
    private lateinit var urlInput: EditText
    private lateinit var sysInput: EditText
    private lateinit var maxTokInput: EditText
    private lateinit var tempLabel: TextView
    private lateinit var tempBar: SeekBar
    private lateinit var streamSwitch: Switch
    private lateinit var spinner: Spinner
    private lateinit var saveBtn: Button
    private lateinit var testStatus: TextView

    private var models: MutableList<String> = mutableListOf()

    init {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
        }
        root.addView(Ui.tv(ctx, "تنظیمات", 18f, Ui.TEXT, bold = true).apply {
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 14f), Ui.dp(ctx, 14f), Ui.dp(ctx, 6f))
        })

        val scroll = ScrollView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 4f), Ui.dp(ctx, 14f), Ui.dp(ctx, 24f))
        }
        scroll.addView(body)
        root.addView(scroll)

        // ---- connection card ----
        val conn = Ui.card(ctx, 14f)
        conn.addView(Ui.label(ctx, "کلید API"))

        val keyRow = Ui.hStack(ctx)
        keyInput = field(Store.apiKey(ctx), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        keyRow.addView(keyInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        keyRow.addView(Ui.tv(ctx, "نمایش", 12.5f, Ui.CORAL, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 10f), 0, 0, 0)
            setOnClickListener {
                val showing = (keyInput.inputType and InputType.TYPE_TEXT_VARIATION_PASSWORD) == 0
                keyInput.inputType = if (showing)
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                else
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                keyInput.setSelection(keyInput.text.length)
                text = if (showing) "نمایش" else "پنهان"
            }
        })
        conn.addView(keyRow)

        conn.addView(Ui.label(ctx, "آدرس API").apply { setPadding(0, Ui.dp(ctx, 10f), 0, 0) })
        urlInput = field(Store.baseUrl(ctx), InputType.TYPE_CLASS_TEXT)
        urlInput.typeface = Typeface.MONOSPACE
        urlInput.isSingleLine = true
        conn.addView(urlInput)

        conn.addView(Ui.label(ctx, "مدل").apply { setPadding(0, Ui.dp(ctx, 10f), 0, 0) })
        val spinRow = Ui.hStack(ctx)
        spinner = Spinner(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        spinRow.addView(spinner)
        spinRow.addView(Ui.tv(ctx, "🔄", 16f, Ui.TEXT).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 12f), 0, 0, 0)
            setOnClickListener { fetchModels(true) }
        })
        conn.addView(spinRow)
        fillSpinner()

        conn.addView(Ui.label(ctx, "دستور سیستم (شخصی‌سازی رفتار)").apply { setPadding(0, Ui.dp(ctx, 10f), 0, 0) })
        sysInput = field(Store.systemPrompt(ctx), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        sysInput.minLines = 4
        sysInput.gravity = Gravity.TOP or Gravity.START
        conn.addView(sysInput)

        // temperature
        val tempRow = Ui.hStack(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        tempRow.addView(Ui.tv(ctx, "دما (Temperature)", 13.5f, Ui.TEXT).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        tempLabel = Ui.tv(ctx, "", 13f, Ui.CORAL, bold = true)
        tempRow.addView(tempLabel)
        conn.addView(tempRow.apply { setPadding(0, Ui.dp(ctx, 8f), 0, 0) })

        tempBar = SeekBar(ctx).apply {
            max = 200
            progress = (Store.temperature(ctx) * 100).toInt().coerceIn(0, 200)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    tempLabel.text = Ui.fa(String.format(java.util.Locale.US, "%.2f", p / 100.0))
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        conn.addView(tempBar)
        tempLabel.text = Ui.fa(String.format(java.util.Locale.US, "%.2f", Store.temperature(ctx)))

        // max tokens
        val maxRow = Ui.hStack(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(ctx, 12f), 0, 0)
        }
        maxRow.addView(Ui.tv(ctx, "حداکثر توکن خروجی", 13.5f, Ui.TEXT).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        maxTokInput = field(Store.maxTokens(ctx).toString(), InputType.TYPE_CLASS_NUMBER).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 92f), LinearLayout.LayoutParams.WRAP_CONTENT)
            gravity = Gravity.CENTER
        }
        maxRow.addView(maxTokInput)
        conn.addView(maxRow)

        // streaming
        val streamRow = Ui.hStack(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(ctx, 12f), 0, 0)
        }
        streamRow.addView(Ui.tv(ctx, "پاسخ تدریجی (استریم)", 13.5f, Ui.TEXT).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        streamSwitch = Switch(ctx).apply { isChecked = Store.streaming(ctx) }
        streamRow.addView(streamSwitch)
        conn.addView(streamRow)

        saveBtn = Button(ctx).apply {
            text = "ذخیره تنظیمات"
            textSize = 14.5f
            setTextColor(0xFFFFFFFF.toInt())
            typeface = Typeface.DEFAULT_BOLD
            background = Ui.round(Ui.CORAL, 12f, ctx)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 48f)).apply {
                topMargin = Ui.dp(ctx, 14f)
            }
            setOnClickListener { save() }
        }
        conn.addView(saveBtn)

        val testRow = Ui.hStack(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(ctx, 12f), 0, 0)
        }
        testRow.addView(Ui.tv(ctx, "تست اتصال", 13f, Ui.CORAL, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 8f), Ui.dp(ctx, 14f), Ui.dp(ctx, 8f))
            background = Ui.round(Ui.CARD, 999f, ctx, Ui.CORAL, 1f)
            setOnClickListener { test() }
        })
        testStatus = Ui.tv(ctx, "", 12.5f, Ui.TEXT2)
        testRow.addView(testStatus)
        conn.addView(testRow)

        body.addView(conn)

        // ---- data card ----
        val data = Ui.card(ctx, 14f).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(ctx, 12f)
            }
        }
        data.addView(Ui.label(ctx, "داده‌ها"))
        data.addView(actionRow("پاک‌سازی همه گفتگوها", "حذف", Ui.AMBER) {
            AlertDialog.Builder(ctx)
                .setTitle("پاک‌سازی")
                .setMessage("همه گفتگوها حذف شوند؟")
                .setPositiveButton("حذف همه") { _, _ ->
                    Store.clearAllChats(ctx)
                    act.chatScreen.resetChat()
                    Ui.toast(ctx, "گفتگوها پاک شدند")
                }
                .setNegativeButton("انصراف", null)
                .show()
        })
        data.addView(actionRow("خروج و حذف کلید API", "خروج", Ui.RED) {
            AlertDialog.Builder(ctx)
                .setTitle("خروج")
                .setMessage("کلید API از این دستگاه حذف شود؟")
                .setPositiveButton("خروج") { _, _ ->
                    Store.setApiKey(ctx, "")
                    Store.resetAll(ctx)
                    act.startActivity(Intent(act, KeyActivity::class.java))
                    act.finish()
                }
                .setNegativeButton("انصراف", null)
                .show()
        })
        body.addView(data)

        // ---- about card ----
        val about = Ui.card(ctx, 14f).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(ctx, 12f)
            }
        }
        about.addView(Ui.label(ctx, "درباره"))
        about.addView(Ui.tv(
            ctx,
            "Malibu AI 1.0.0\n" +
                "کلاینت رسمی‌گونه برای روتر هوش مصنوعی Malibu\n" +
                "api.malibu.tech — سازگار با OpenAI SDK\n" +
                "۱٬۰۰۰٬۰۰۰ توکن رایگان در روز روی مدل‌های منتخب",
            12.5f, Ui.TEXT2
        ))
        about.addView(Ui.tv(ctx, "باز کردن malibu.tech ↗", 13f, Ui.CORAL).apply {
            setPadding(0, Ui.dp(ctx, 10f), 0, 0)
            setOnClickListener {
                try {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://malibu.tech/")))
                } catch (_: Exception) {
                    Ui.toast(ctx, "مرورگر در دسترس نیست")
                }
            }
        })
        body.addView(about)

        view = root
    }

    private fun field(text: String, inputTypeArg: Int): EditText = EditText(ctx).apply {
        setText(text)
        setTextColor(Ui.TEXT)
        setHintTextColor(Ui.TEXT3)
        textSize = 13.5f
        inputType = inputTypeArg
        background = Ui.round(Ui.BG2, 10f, ctx, Ui.LINE, 1f)
        setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 11f), Ui.dp(ctx, 12f), Ui.dp(ctx, 11f))
    }

    private fun actionRow(title: String, action: String, color: Int, onClick: () -> Unit): LinearLayout =
        Ui.hStack(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(ctx, 6f), 0, Ui.dp(ctx, 6f))
            addView(Ui.tv(ctx, title, 13.5f, Ui.TEXT).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(Ui.tv(ctx, action, 13f, color, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 7f), Ui.dp(ctx, 12f), Ui.dp(ctx, 7f))
                background = Ui.round(Ui.CARD, 999f, ctx, color, 1f)
                setOnClickListener { onClick() }
            })
        }

    private fun fillSpinner() {
        if (models.isEmpty()) {
            models.addAll(listOf(Store.model(ctx)))
            // enrich with defaults without duplicating
            for (m in listOf(
                "zai-org/glm-5.3-flash-uncensored",
                "glm-5.3-flash",
                "glm-5.3-flash-uncensored",
                "glm-5.3"
            )) if (!models.contains(m)) models.add(m)
        }
        val adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, models)
        spinner.adapter = adapter
        val idx = models.indexOf(Store.model(ctx))
        if (idx >= 0) spinner.setSelection(idx)
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, v: View?, position: Int, id: Long) {
                // selection is applied on save
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun fetchModels(toast: Boolean) {
        if (toast) Ui.toast(ctx, "در حال دریافت فهرست مدل‌ها…")
        Api.getModels(urlInput.text.toString().trim().trimEnd('/'), keyInput.text.toString().trim(), { list ->
            if (list.isNotEmpty()) {
                models.clear()
                models.addAll(list)
                val adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, models)
                spinner.adapter = adapter
                val idx = models.indexOf(Store.model(ctx))
                if (idx >= 0) spinner.setSelection(idx)
                if (toast) Ui.toast(ctx, Ui.fa(list.size.toString()) + " مدل دریافت شد")
            } else if (toast) {
                Ui.toast(ctx, "مدلی برگردانده نشد")
            }
        }, { err ->
            if (toast) Ui.toast(ctx, err)
        })
    }

    fun onVisible() {
        // keep fields in sync with store unless user is editing
        if (keyInput.text.isNullOrEmpty()) keyInput.setText(Store.apiKey(ctx))
    }

    private fun save() {
        val key = keyInput.text.toString().trim()
        val url = urlInput.text.toString().trim().trimEnd('/')
        if (key.isEmpty()) {
            Ui.toast(ctx, "کلید API خالی است")
            return
        }
        if (!url.startsWith("http")) {
            Ui.toast(ctx, "آدرس API نامعتبر است")
            return
        }
        Store.setApiKey(ctx, key)
        Store.setBaseUrl(ctx, url)
        Store.setSystemPrompt(ctx, sysInput.text.toString())
        Store.setTemperature(ctx, tempBar.progress / 100f)
        Store.setMaxTokens(ctx, maxTokInput.text.toString().toIntOrNull() ?: 4096)
        Store.setStreaming(ctx, streamSwitch.isChecked)
        val sel = spinner.selectedItemPosition
        if (sel in models.indices) Store.setModel(ctx, models[sel])
        act.chatScreen.modelChanged()
        Ui.toast(ctx, "تنظیمات ذخیره شد ✓")
    }

    private fun test() {
        testStatus.text = "…"
        testStatus.setTextColor(Ui.TEXT2)
        val url = urlInput.text.toString().trim().trimEnd('/')
        val key = keyInput.text.toString().trim()
        val t0 = System.currentTimeMillis()
        Api.getUsage(url, key, { _, _ ->
            testStatus.text = "✓ " + Ui.fa((System.currentTimeMillis() - t0).toString()) + "ms"
            testStatus.setTextColor(Ui.GREEN)
        }, { err ->
            testStatus.text = err.take(46)
            testStatus.setTextColor(Ui.RED)
        })
    }
}
