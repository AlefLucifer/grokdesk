package tech.malibu.assistant

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlin.math.max

/**
 * v2: 5 tabs — چت · کد · استودیو · بازار · بیشتر (جستجو/کانکتورها/ابر/تاریخچه/سیستم/تنظیمات).
 */
class MainActivity : Activity() {

    private lateinit var container: LinearLayout
    private lateinit var navBar: LinearLayout
    private lateinit var quotaChip: TextView
    private lateinit var usageChip: TextView
    private var content: LinearLayout? = null

    private lateinit var chat: ChatScreen
    private lateinit var code: CodeScreen
    private lateinit var studio: StudioScreen
    private lateinit var market: MarketScreen
    private lateinit var more: MoreScreen

    private var activeTab = 0
    var pendingChatText: String? = null

    // voice input
    private var recognizer: SpeechRecognizer? = null
    private var voiceCallback: ((String) -> Unit)? = null
    private var pendingVoice: (() -> Unit)? = null

    private val ui = Handler(Looper.getMainLooper())

    private val tabs = listOf("💬", "⌨️", "🎨", "📈", "⋯")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Store.apiKey(this).isEmpty()) {
            val i = Intent(this, KeyActivity::class.java)
            startActivity(i)
            finish()
            return
        }
        requestNeededPermissions()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xE60B1418.toInt())
        }
        root.addView(Glass.aurora(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Ui.dp(this@MainActivity, 180f)
            )
        })

        // top strip: quota
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 4f),
                Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 4f))
        }
        quotaChip = Ui.tv(this, "📦 سهمیه: …", 12f, Ui.TEXT2).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        top.addView(quotaChip)
        usageChip = Ui.tv(this, "", 11.5f, Ui.TEXT3)
        top.addView(usageChip)
        root.addView(top)

        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        root.addView(container)

        // nav
        root.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@MainActivity, 1f)
            )
            setBackgroundColor(Ui.LINE)
        })
        navBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(0xF20D171B.toInt())
            setPadding(0, Ui.dp(this@MainActivity, 4f), 0, Ui.dp(this@MainActivity, 6f))
        }
        for (i in tabs.indices) navBar.addView(buildTabItem(i))
        root.addView(navBar)
        setContentView(root)

        // screens (lazy-ish but simple: create all)
        chat = ChatScreen(this)
        code = CodeScreen(this)
        studio = StudioScreen(this)
        market = MarketScreen(this)
        more = MoreScreen(this)

        showTab(0)
        scheduleQuotaRefresh()
    }

    private val tabLabels = listOf("چت", "کد", "استودیو", "بازار", "بیشتر")

    private fun buildTabItem(index: Int): View {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                topMargin = Ui.dp(this@MainActivity, 5f)
                bottomMargin = Ui.dp(this@MainActivity, 5f)
                leftMargin = Ui.dp(this@MainActivity, 4f)
                rightMargin = Ui.dp(this@MainActivity, 4f)
            }
            setPadding(0, Ui.dp(this@MainActivity, 7f), 0, Ui.dp(this@MainActivity, 5f))
        }
        val icon = Ui.tv(this, tabs[index], 18f, Ui.TEXT3).apply { gravity = Gravity.CENTER }
        val label = Ui.tv(this, tabLabels[index], 9.5f, Ui.TEXT3).apply { gravity = Gravity.CENTER }
        item.addView(icon)
        item.addView(label)
        item.setOnClickListener { switchTab(index) }
        return item
    }

    fun switchTab(index: Int) {
        if (index !in 0..4) return
        showTab(index)
    }

    private fun showTab(index: Int) {
        if (index == activeTab && content != null) return
        activeTab = index
        // nav highlight with pill
        for (i in 0 until navBar.childCount) {
            val item = navBar.getChildAt(i) as LinearLayout
            val icon = item.getChildAt(0) as TextView
            val label = item.getChildAt(1) as TextView
            val on = i == index
            icon.setTextColor(if (on) Ui.CORAL else Ui.TEXT3)
            label.setTextColor(if (on) Ui.CORAL else Ui.TEXT3)
            label.text = tabLabels[i]
            item.background = if (on) {
                Ui.round(Ui.CARD, 14f, this, 0x44FFFFFF, 1f)
            } else {
                android.graphics.drawable.ColorDrawable(0x00000000)
            }
        }
        val screen = when (index) {
            0 -> chat.view
            1 -> code.view
            2 -> studio.view
            3 -> market.view
            else -> more.view
        }
        content?.removeAllViews()
        val holder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        holder.addView(screen)
        container.removeAllViews()
        container.addView(holder)
        content = holder

        when (index) {
            0 -> chat.onVisible()
            1 -> code.onVisible()
            2 -> studio.onVisible()
            3 -> market.onVisible()
            else -> {
                more.onVisible()
                market.onGone()
            }
        }
        if (index != 3) market.onGone()
    }

    // ---------------- quota / usage ----------------

    fun showTokenUsage(total: Int, completion: Int) {
        usageChip.text = if (total in 1..100_000_000) {
            "توکن: " + Ui.fa(total.toString()) + " (خروجی " + Ui.fa(completion.toString()) + ")"
        } else ""
    }

    fun showQuota(remaining: String) {
        val n = remaining.filter { it.isDigit() }
        if (n.isNotEmpty()) quotaChip.text = "📦 سهمیه امروز: " + Ui.fa(n) + " توکن رایگان"
    }

    private fun scheduleQuotaRefresh() {
        refreshQuota()
        ui.postDelayed(object : Runnable {
            override fun run() {
                refreshQuota()
                ui.postDelayed(this, 240_000)
            }
        }, 240_000)
    }

    private fun refreshQuota() {
        // Lightweight probe: rate-limit headers on GET /models
        Thread {
            try {
                val conn = java.net.URL(Store.baseUrl(this) + "/models").openConnection()
                conn.connectTimeout = 12_000
                conn.readTimeout = 12_000
                (conn as? java.net.HttpURLConnection)?.apply {
                    setRequestProperty("Authorization", "Bearer " + Store.apiKey(this@MainActivity))
                }
                val remDay = conn.getHeaderField("X-RateLimit-Remaining-Request-Tokens-Day")
                val rem = conn.getHeaderField("X-RateLimit-Remaining-Tokens")
                ui.post {
                    if (remDay != null) quotaChip.text = "📦 سهمیه امروز: " + Ui.fa(remDay) + " توکن رایگان"
                    else if (rem != null) quotaChip.text = "📦 باقی‌مانده: " + Ui.fa(rem)
                    else quotaChip.text = "📦 سهمیه: —"
                }
                (conn as? java.net.HttpURLConnection)?.disconnect()
            } catch (_: Exception) {
                ui.post { quotaChip.text = "📦 سهمیه: نامشخص" }
            }
        }.start()
    }

    // ---------------- voice input ----------------

    fun startVoiceInput(onResult: (String) -> Unit) {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Ui.toast(this, "گفتار روی این دستگاه در دسترس نیست")
            return
        }
        voiceCallback = onResult
        pendingVoice = null
        startListening()
    }

    private fun startListening() {
        try {
            if (recognizer == null) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(this)
                recognizer?.setRecognitionListener(object : RecognitionListener {
                    override fun onResults(results: android.os.Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull() ?: ""
                        recognizer?.destroy()
                        recognizer = null
                        if (text.isNotEmpty()) voiceCallback?.invoke(text)
                        voiceCallback = null
                    }

                    override fun onError(error: Int) {
                        recognizer?.destroy()
                        recognizer = null
                        if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                            ui.postDelayed({ pendingVoice?.invoke(); pendingVoice = null }, 350)
                        } else if (error == SpeechRecognizer.ERROR_NO_MATCH ||
                            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                        ) {
                            Ui.toast(this@MainActivity, "صدایی شنیده نشد — دوباره")
                        } else {
                            Ui.toast(this@MainActivity, "خطای گفتار ($error)")
                        }
                    }

                    override fun onReadyForSpeech(params: android.os.Bundle?) {
                        Ui.toast(this@MainActivity, "🎧 بگویید…")
                    }

                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(partialResults: android.os.Bundle?) {}
                    override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
                })
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            recognizer?.startListening(intent)
        } catch (e: Exception) {
            Ui.toast(this, "گفتار در دسترس نیست")
        }
    }

    // ---------------- activity result ----------------

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data
        val name = queryDisplayName(uri)
        when (requestCode) {
            REQ_ATTACH_IMAGE -> chat.onAttachment(uri, name, contentResolver.getType(uri ?: return) ?: "image/*")
            REQ_ATTACH_DOC -> chat.onAttachment(uri, name, contentResolver.getType(uri ?: return) ?: "*/*")
            REQ_ANALYZE -> studio.onAnalyzeResult(uri, name)
            REQ_IMPORT_WS -> more.onImport(uri)
        }
    }

    private fun queryDisplayName(uri: Uri?): String? {
        if (uri == null) return null
        return try {
            contentResolver.query(uri, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (c.moveToFirst() && i >= 0) c.getString(i) else null
            }
        } catch (_: Exception) {
            uri.lastPathSegment
        }
    }

    private fun requestNeededPermissions() {
        if (Build.VERSION.SDK_INT < 23) return
        val wanted = mutableListOf(
            Manifest.permission.INTERNET,
            Manifest.permission.RECORD_AUDIO
        )
        if (Build.VERSION.SDK_INT >= 33) {
            wanted.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val need = wanted.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        if (need.isNotEmpty()) {
            requestPermissions(need.toTypedArray(), REQ_PERMS)
        }
    }

    // ---------------- chat helpers (called by screens) ----------------

    fun prefillChat(text: String) {
        switchTab(0)
        ui.postDelayed({ openInChat(text, false) }, 250)
    }

    fun openInChat(text: String, isHistory: Boolean) {
        switchTab(0)
        chat.open(text, isHistory)
    }

    fun searchPreset(text: String) {
        // MoreScreen pushes search; set query via broadcast-style field
        MoreScreen.pendingSearchQuery = text
        switchTab(4)
        ui.postDelayed({ more.push("search") }, 200)
    }

    /** Exposed for HistoryScreen. */
    val chatScreen: ChatScreen get() = chat

    fun openChatInTab(id: String) {
        switchTab(0)
        ui.postDelayed({ chat.openChat(id) }, 200)
    }

    fun openHistory() {
        switchTab(4)
        ui.postDelayed({ more.push("history") }, 200)
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            chat.shutdown()
            studio.shutdown()
            market.onGone()
        } catch (_: Exception) {}
        recognizer?.destroy()
    }

    companion object {
        const val REQ_PERMS = 101
        const val REQ_ATTACH_IMAGE = 201
        const val REQ_ATTACH_DOC = 202
        const val REQ_ANALYZE = 203
        const val REQ_IMPORT_WS = 204
    }
}
