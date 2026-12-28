package ir.darli.mobile

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/**
 * پوستهٔ موبایل دارلی.
 *
 * کار این Activity عمداً کوچک است: نشانی پنل را یک‌بار می‌گیرد، روی همان شبکهٔ
 * داخلی یا دامنهٔ عمومی WebView را باز می‌کند و هیچ منطق دیگری را دوباره
 * پیاده نمی‌کند. رابط فارسی و همهٔ حالت‌ها (گره‌ها، اتصال، حجم) در خودِ اپ
 * اپِ دارلی نوشته شده‌اند — این‌جا فقط درِ موبایل است.
 *
 * دو چیز که معمولاً جا می‌افتند و اپ را «سفید» می‌کنند، هر دو لحاظ شده‌اند:
 * ترافیک http (شبکهٔ داخلی) در manifest مجاز است، و چرخش صفحه با
 * configChanges مدیریت می‌شود تا WebView از نو ساخته نشود.
 */
class PanelActivity : Activity() {

    private lateinit var web: WebView
    private lateinit var setup: LinearLayout
    private lateinit var errorBox: LinearLayout
    private lateinit var topbar: LinearLayout
    private lateinit var progress: ProgressBar
    private lateinit var title: TextView
    private lateinit var address: EditText
    private lateinit var setupHint: TextView
    private lateinit var prefs: SharedPreferences

    private var home: String = ""

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        web = findViewById(R.id.web)
        setup = findViewById(R.id.setup)
        errorBox = findViewById(R.id.errorBox)
        topbar = findViewById(R.id.topbar)
        progress = findViewById(R.id.progress)
        title = findViewById(R.id.title)
        address = findViewById(R.id.address)
        setupHint = findViewById(R.id.setupHint)

        findViewById<TextView>(R.id.brand).text = getString(R.string.app_name)
        title.text = getString(R.string.app_name)

        web.setBackgroundColor(COLOR_BG)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.cacheMode = WebSettings.LOAD_DEFAULT
        web.settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        web.settings.useWideViewPort = true
        web.settings.loadWithOverviewMode = true
        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                progress.visibility = View.VISIBLE
                if (home.isNotEmpty()) title.text = host(url)
            }

            override fun onPageFinished(view: WebView, url: String) {
                progress.visibility = View.GONE
                if (!url.startsWith("chrome-error")) hideError()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                // فقط خطای فریم اصلی را نشان می‌دهیم؛ خطای یک آیکون کوچک نباید
                // کل صفحه را زیر پوشش «پنل در دسترس نیست» نبرد.
                if (request.isForMainFrame) showError(error.description?.toString().orEmpty())
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme ?: return false
                if (scheme == "http" || scheme == "https") return false
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, request.url))
                    true
                } catch (error: Exception) {
                    true
                }
            }
        }

        findViewById<Button>(R.id.save).setOnClickListener { connect(address.text.toString()) }
        findViewById<ImageButton>(R.id.reload).setOnClickListener { if (home.isNotEmpty()) web.reload() else showSetup() }
        findViewById<ImageButton>(R.id.editHost).setOnClickListener { showSetup() }
        findViewById<Button>(R.id.retry).setOnClickListener { hideError(); web.reload() }
        findViewById<Button>(R.id.change).setOnClickListener { showSetup() }

        val saved = prefs.getString(KEY_HOME, BuildConfig.DEFAULT_URL).orEmpty()
        if (saved.isNotBlank()) {
            home = saved
            showWeb()
            web.loadUrl(home)
        } else {
            showSetup()
        }
    }

    /** نشانی را به یک URL قابل‌بارگذاری تبدیل می‌کند؛ اگر شدنی نبود رشتهٔ خالی می‌دهد */
    private fun normalize(raw: String): String {
        val value = raw.trim().trimEnd('/')
        if (value.isEmpty()) return ""
        val withScheme = if (value.startsWith("http://") || value.startsWith("https://")) value else "https://$value"
        return try {
            val uri = android.net.Uri.parse(withScheme)
            if (uri.host.isNullOrBlank() || !uri.scheme!!.startsWith("http")) "" else withScheme
        } catch (error: Exception) {
            ""
        }
    }

    private fun connect(raw: String) {
        val url = normalize(raw)
        if (url.isEmpty()) {
            setupHint.text = getString(R.string.bad_address)
            setupHint.setTextColor(COLOR_BAD)
            return
        }
        setupHint.setTextColor(COLOR_DIM)
        prefs.edit().putString(KEY_HOME, url).apply()
        home = url
        showWeb()
        web.loadUrl(home)
    }

    private fun showWeb() {
        setup.visibility = View.GONE
        topbar.visibility = View.VISIBLE
        web.visibility = View.VISIBLE
    }

    private fun showSetup() {
        errorBox.visibility = View.GONE
        web.visibility = View.GONE
        topbar.visibility = View.GONE
        setup.visibility = View.VISIBLE
        address.setText(home)
        address.setSelection(address.text.length)
    }

    private fun showError(detail: String) {
        if (home.isEmpty()) return
        errorBox.visibility = View.VISIBLE
        val text = findViewById<TextView>(R.id.errorText)
        val base = getString(R.string.error_body)
        text.text = if (detail.isBlank()) base else "$base\n\n$detail"
    }

    private fun hideError() {
        errorBox.visibility = View.GONE
    }

    private fun host(url: String): String = try {
        android.net.Uri.parse(url).host ?: url
    } catch (error: Exception) {
        url
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        // اول تاریخچهٔ وب‌ویو، بعد خروج — دقیقاً همان چیزی که کاربر انتظار دارد
        if (::web.isInitialized && web.visibility == View.VISIBLE && web.canGoBack()) {
            web.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        if (::web.isInitialized) {
            web.destroy()
        }
        super.onDestroy()
    }

    private companion object {
        const val PREFS = "darli"
        const val KEY_HOME = "home"
        val COLOR_BG = Color.parseColor("#08120F")
        val COLOR_BAD = Color.parseColor("#FF6B6B")
        val COLOR_DIM = Color.parseColor("#8FB3A6")
    }
}
