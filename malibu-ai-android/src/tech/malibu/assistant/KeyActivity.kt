package tech.malibu.assistant

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView

/** First-run screen: enter the Malibu API key (mp_…) and connect to the model. */
class KeyActivity : Activity() {

    private lateinit var keyInput: EditText
    private lateinit var urlInput: EditText
    private lateinit var status: TextView
    private lateinit var connectBtn: Button
    private lateinit var progress: ProgressBar
    private var reveal = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.statusBar(this, Ui.BG)

        val scroll = ScrollView(this).apply { setBackgroundColor(Ui.BG) }
        val root = Ui.vStack(this).apply {
            setPadding(Ui.dp(this@KeyActivity, 24f), Ui.dp(this@KeyActivity, 48f), Ui.dp(this@KeyActivity, 24f), Ui.dp(this@KeyActivity, 32f))
            gravity = Gravity.CENTER_HORIZONTAL
        }
        scroll.addView(root)
        setContentView(scroll)

        val logo = ImageView(this).apply {
            Ui.icon(this@KeyActivity, "ic_logo")?.let { setImageDrawable(it) }
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@KeyActivity, 96f), Ui.dp(this@KeyActivity, 96f)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = Ui.dp(this@KeyActivity, 24f)
                bottomMargin = Ui.dp(this@KeyActivity, 16f)
            }
        }
        root.addView(logo)

        root.addView(Ui.tv(this, "Malibu AI", 30f, Ui.TEXT, bold = true).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        })
        root.addView(Ui.tv(this, "دستیار هوش مصنوعی · GLM-5.3 Flash", 14f, Ui.CORAL).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@KeyActivity, 6f), 0, Ui.dp(this@KeyActivity, 4f))
        })
        root.addView(Ui.tv(
            this,
            "کلید API خود را وارد کنید تا اتصال به api.malibu.tech برقرار شود.\n" +
                "روزانه ۱٬۰۰۰٬۰۰۰ توکن رایگان روی مدل‌های منتخب — بدون کارت بانکی.",
            13.5f, Ui.TEXT2
        ).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(this@KeyActivity, 8f), Ui.dp(this@KeyActivity, 8f), Ui.dp(this@KeyActivity, 8f), Ui.dp(this@KeyActivity, 24f))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        })

        // key field
        val keyCard = Ui.card(this, 14f)
        keyCard.addView(Ui.label(this, "کلید API (شروع با mp_)"))
        val keyRow = Ui.hStack(this)
        keyInput = EditText(this).apply {
            hint = "mp_…"
            setHintTextColor(Ui.TEXT3)
            setTextColor(Ui.TEXT)
            setTextColor(Ui.TEXT)
            textSize = 14f
            typeface = Typeface.MONOSPACE
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSingleLine = true
            background = Ui.round(Ui.BG2, 10f, this@KeyActivity, Ui.LINE, 1f)
            setPadding(Ui.dp(this@KeyActivity, 12f), Ui.dp(this@KeyActivity, 12f), Ui.dp(this@KeyActivity, 12f), Ui.dp(this@KeyActivity, 12f))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        keyRow.addView(keyInput)
        val revealBtn = Ui.tv(this, "نمایش", 12.5f, Ui.CORAL, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(this@KeyActivity, 10f), 0, Ui.dp(this@KeyActivity, 4f), 0)
            setOnClickListener {
                reveal = !reveal
                keyInput.inputType = if (reveal)
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                else
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                keyInput.setSelection(keyInput.text.length)
                text = if (reveal) "پنهان" else "نمایش"
            }
        }
        keyRow.addView(revealBtn)
        keyCard.addView(keyRow)
        root.addView(keyCard)

        // base url
        val urlCard = Ui.card(this, 14f).apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(this@KeyActivity, 12f) } }
        urlCard.addView(Ui.label(this, "آدرس API (قابل تغییر)"))
        urlInput = EditText(this).apply {
            setText(Store.baseUrl(this@KeyActivity))
            setTextColor(Ui.TEXT)
            textSize = 13f
            typeface = Typeface.MONOSPACE
            isSingleLine = true
            background = Ui.round(Ui.BG2, 10f, this@KeyActivity, Ui.LINE, 1f)
            setPadding(Ui.dp(this@KeyActivity, 12f), Ui.dp(this@KeyActivity, 12f), Ui.dp(this@KeyActivity, 12f), Ui.dp(this@KeyActivity, 12f))
        }
        urlCard.addView(urlInput)
        root.addView(urlCard)

        status = Ui.tv(this, "", 13f, Ui.TEXT2).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@KeyActivity, 16f), 0, 0)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        root.addView(status)

        progress = ProgressBar(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@KeyActivity, 28f), Ui.dp(this@KeyActivity, 28f)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = Ui.dp(this@KeyActivity, 8f)
            }
        }
        root.addView(progress)

        connectBtn = Button(this).apply {
            text = "اتصال و شروع"
            textSize = 15f
            setTextColor(0xFFFFFFFF.toInt())
            typeface = Typeface.DEFAULT_BOLD
            background = Ui.round(Ui.CORAL, 14f, this@KeyActivity)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@KeyActivity, 52f)).apply {
                topMargin = Ui.dp(this@KeyActivity, 16f)
            }
            setOnClickListener { tryConnect() }
        }
        root.addView(connectBtn)

        root.addView(Ui.tv(this, "دریافت کلید رایگان از malibu.tech ↗", 13.5f, Ui.CORAL).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@KeyActivity, 20f), 0, 0)
            setOnClickListener {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://malibu.tech/console/keys/")))
                } catch (_: Exception) {
                    Ui.toast(this@KeyActivity, "مرورگر در دسترس نیست")
                }
            }
        })

        root.addView(Ui.tv(
            this,
            "کلید شما فقط روی همین دستگاه ذخیره می‌شود و مستقیماً به سرور Malibu ارسال می‌گردد.",
            11.5f, Ui.TEXT3
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@KeyActivity, 28f), 0, 0)
        })
    }

    private fun tryConnect() {
        val key = keyInput.text.toString().trim()
        val url = urlInput.text.toString().trim().trimEnd('/')
        if (key.isEmpty()) {
            status.text = "لطفاً کلید API را وارد کنید"
            status.setTextColor(Ui.AMBER)
            return
        }
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            status.text = "آدرس API نامعتبر است"
            status.setTextColor(Ui.AMBER)
            return
        }
        connectBtn.isEnabled = false
        progress.visibility = View.VISIBLE
        status.text = "در حال برقراری اتصال…"
        status.setTextColor(Ui.TEXT2)

        val t0 = System.currentTimeMillis()
        Api.getUsage(url, key, { _, _ ->
            val ms = System.currentTimeMillis() - t0
            progress.visibility = View.GONE
            connectBtn.isEnabled = true
            status.text = "اتصال برقرار شد ✓  (${Ui.fa(ms.toString())} میلی‌ثانیه)"
            status.setTextColor(Ui.GREEN)
            Store.setApiKey(this, key)
            Store.setBaseUrl(this, url)
            Store.setLastOkAt(this, System.currentTimeMillis())
            val self = this
            android.os.Handler(mainLooper).postDelayed({
                startActivity(Intent(self, MainActivity::class.java))
                finish()
            }, 550)
        }, { err ->
            progress.visibility = View.GONE
            connectBtn.isEnabled = true
            status.text = "اتصال ناموفق: $err"
            status.setTextColor(Ui.RED)
        })
    }
}
