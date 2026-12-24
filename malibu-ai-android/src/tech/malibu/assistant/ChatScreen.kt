package tech.malibu.assistant

import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale

/**
 * v2 Chat: multimodal attachments, agent mode (deep tool loop), mic input, TTS,
 * skills-extended system, on the same Malibu API/model.
 */
class ChatScreen(private val act: MainActivity) : Markdown.MessageView {

    val view: View
    private val ctx = act
    private val ui = Handler(Looper.getMainLooper())

    private data class Attachment(val uri: Uri, val name: String, val mime: String)
    private val attachments = mutableListOf<Attachment>()
    private var agentMode = false
    private var busy = false
    private var currentJob: CallHandle? = null

    private lateinit var list: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var attachRow: LinearLayout
    private lateinit var agentBtn: TextView
    private lateinit var sendBtn: TextView
    private lateinit var micBtn: TextView

    private var currentChat: Chat? = null
    private var apiMsgs = JSONArray()
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    /** ChatMessage for the markdown renderer actions. */
    private class ChatMessage(
        var text: String,
        var role: String = "assistant",
        var actions: List<Pair<String, () -> Unit>> = emptyList()
    ) : Markdown.Message {
        override val body: String get() = text
    }

    init {
        tts = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                var r = tts?.setLanguage(Locale("fa"))
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED)
                    r = tts?.setLanguage(Locale.US)
                tts?.setSpeechRate(1f)
            }
        }

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xE60B1418.toInt())
        }

        // header
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 6f), Ui.dp(ctx, 14f), Ui.dp(ctx, 6f))
        }
        header.addView(Ui.tv(ctx, "💬 چت Malibu AI", 16f, Ui.TEXT, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(Ui.tv(ctx, "🧹", 16f, Ui.TEXT).apply {
            setPadding(Ui.dp(ctx, 8f), 0, Ui.dp(ctx, 8f), 0)
            setOnClickListener { clearChat() }
        })
        header.addView(Ui.tv(ctx, "🕘", 16f, Ui.TEXT).apply {
            setOnClickListener { act.openHistory() }
        })
        root.addView(header)

        scroll = ScrollView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        list = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 6f), Ui.dp(ctx, 14f), Ui.dp(ctx, 6f))
        }
        scroll.addView(list)
        root.addView(scroll)

        // attachments preview
        attachRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 6f), Ui.dp(ctx, 14f), 0)
            visibility = View.GONE
        }
        root.addView(attachRow)

        // input bar
        val inputCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 8f), Ui.dp(ctx, 12f), Ui.dp(ctx, 12f))
        }

        val bar = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        micBtn = Ui.tv(ctx, "🎤", 17f, Ui.TEXT).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 8f), Ui.dp(ctx, 8f), Ui.dp(ctx, 8f), Ui.dp(ctx, 8f))
            setOnClickListener { act.startVoiceInput { text -> input.setText(text) } }
        }
        bar.addView(micBtn)

        input = EditText(ctx).apply {
            hint = "پیام… (تصویر/فایل/متن وصل کنید)"
            setHintTextColor(Ui.TEXT3)
            setTextColor(Ui.TEXT)
            textSize = 14f
            maxLines = 5
            minLines = 1
            minLines = 1
            gravity = Gravity.TOP or Gravity.START
            background = Ui.round(Ui.CARD, 16f, ctx, Ui.LINE, 1f)
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 10f), Ui.dp(ctx, 14f), Ui.dp(ctx, 10f))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = Ui.dp(ctx, 8f)
                leftMargin = Ui.dp(ctx, 4f)
            }
        }
        bar.addView(input)

        agentBtn = Ui.tv(ctx, "⚡", 17f, Ui.TEXT).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 8f), Ui.dp(ctx, 8f), Ui.dp(ctx, 8f), Ui.dp(ctx, 8f))
            setOnClickListener {
                agentMode = !agentMode
                agentBtn.setTextColor(if (agentMode) Ui.CORAL else Ui.TEXT)
                agentBtn.background = Ui.round(if (agentMode) Ui.CARD else 0x00000000, 999f, ctx, if (agentMode) Ui.CORAL else 0x00000000, 1f)
                Ui.toast(ctx, if (agentMode) "حالت ایجنت فعال — با فایل‌ها و جستجو کار می‌کند" else "حالت چت عادی")
            }
            background = Ui.round(0x00000000, 999f, ctx, 0x00000000, 1f)
        }
        bar.addView(agentBtn)

        sendBtn = Ui.tv(ctx, "↑", 18f, 0xFFFFFFFF.toInt(), bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 9f), Ui.dp(ctx, 14f), Ui.dp(ctx, 9f))
            background = Ui.round(Ui.CORAL, 14f, ctx)
            setOnClickListener {
                if (busy) cancelCurrent() else send()
            }
        }
        bar.addView(sendBtn)

        inputCard.addView(bar)

        // attach + tools row
        val toolRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(ctx, 8f), 0, 0)
        }
        toolRow.addView(miniBtn("📎 فایل/تصویر", ::attach))
        toolRow.addView(miniBtn("🖼 تصویر", ::attachImage))
        toolRow.addView(miniBtn("🔎 دیپ سرچ") {
            input.setText("🔎 ")
            send()
        })
        root.addView(inputCard)
        root.addView(toolRow)
        view = root

        list.addView(welcome())
        // prefill observer
        ui.postDelayed(object : Runnable {
            override fun run() {
                val p = act.pendingChatText
                if (p != null) {
                    act.pendingChatText = null
                    input.setText(p)
                }
                ui.postDelayed(this, 300)
            }
        }, 300)
    }

    private fun welcome(): View {
        val v = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            tag = "welcome"
            setPadding(Ui.dp(ctx, 18f), Ui.dp(ctx, 18f), Ui.dp(ctx, 18f), Ui.dp(ctx, 18f))
        }
        v.addView(Ui.tv(ctx, "سلام 👋 من دستیار Malibu AI هستم.", 16f, Ui.TEXT, bold = true))
        v.addView(Ui.tv(
            ctx,
            "• متن، تصویر، ویدیو و فایل بفرست — تحلیل می‌کنم\n" +
                "• ⚡ ایجنت: با فایل‌ها کار می‌کند، جستجو می‌کند، سند می‌سازد\n" +
                "• 🎤 میکروفون: بگو و بنویس\n" +
                "• پاسخ‌ها قابل تکرار/کپی/اشتراک‌اند (لمس طولانی)",
            13f, Ui.TEXT2
        ).apply { setPadding(0, Ui.dp(ctx, 8f), 0, 0) })
        return v
    }

    private fun miniBtn(text: String, onClick: () -> Unit): TextView =
        Ui.tv(ctx, text, 12f, Ui.TEXT).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 10f), Ui.dp(ctx, 7f), Ui.dp(ctx, 10f), Ui.dp(ctx, 7f))
            background = Ui.round(Ui.CARD, 999f, ctx, Ui.LINE, 1f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = Ui.dp(ctx, 6f) }
            setOnClickListener { onClick() }
        }

    // ---------------- attachments ----------------

    private fun attach() {
        AlertDialog.Builder(ctx)
            .setTitle("افزودن پیوست")
            .setItems(arrayOf("🖼 تصویر", "📄 فایل متنی/سند", "لغو")) { _, which ->
                when (which) {
                    0 -> attachImage()
                    1 -> pickDoc()
                }
            }
            .show()
    }

    private fun attachImage() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        try {
            act.startActivityForResult(intent, MainActivity.REQ_ATTACH_IMAGE)
        } catch (e: Exception) {
            Ui.toast(ctx, "انتخابگر باز نشد")
        }
    }

    private fun pickDoc() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        try {
            act.startActivityForResult(intent, MainActivity.REQ_ATTACH_DOC)
        } catch (e: Exception) {
            Ui.toast(ctx, "انتخابگر باز نشد")
        }
    }

    fun onAttachment(uri: Uri?, name: String?, mime: String?) {
        if (uri == null) return
        val n = name ?: "file"
        attachments.add(Attachment(uri, n, mime ?: "*/*"))
        renderAttachments()
    }

    private fun renderAttachments() {
        attachRow.removeAllViews()
        attachRow.visibility = if (attachments.isEmpty()) View.GONE else View.VISIBLE
        for ((i, a) in attachments.withIndex()) {
            val chip = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.round(Ui.CARD, 999f, ctx, Ui.CORAL, 1f)
                setPadding(Ui.dp(ctx, 8f), Ui.dp(ctx, 4f), Ui.dp(ctx, 10f), Ui.dp(ctx, 4f))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = Ui.dp(ctx, 6f) }
            }
            if (a.mime.startsWith("image/")) {
                val thumb = ImageView(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 22f), Ui.dp(ctx, 22f))
                    try {
                        val stream = ctx.contentResolver.openInputStream(a.uri)
                        val bmp = BitmapFactory.decodeStream(stream)
                        stream?.close()
                        if (bmp != null) setImageBitmap(bmp)
                    } catch (_: Exception) {}
                    scaleType = ImageView.ScaleType.CENTER_CROP
                }
                chip.addView(thumb)
            } else {
                chip.addView(Ui.tv(ctx, "📄", 12f, Ui.TEXT))
            }
            chip.addView(Ui.tv(ctx, " " + a.name.take(16), 11.5f, Ui.TEXT).apply {
                setPadding(Ui.dp(ctx, 4f), 0, 0, 0)
            })
            chip.addView(Ui.tv(ctx, " ✕", 11.5f, Ui.RED).apply {
                setPadding(Ui.dp(ctx, 6f), 0, 0, 0)
                setOnClickListener {
                    attachments.removeAt(i)
                    renderAttachments()
                }
            })
            attachRow.addView(chip)
        }
    }

    // ---------------- sending ----------------

    fun send() {
        val text = input.text.toString().trim()
        if (text.isEmpty() && attachments.isEmpty()) return
        if (busy) return
        input.setText("")
        val atts = attachments.toList()
        attachments.clear()
        renderAttachments()

        if (agentMode) {
            sendAgent(text.ifEmpty { "با پیوست‌هایم کار کن." }, atts)
        } else {
            sendStandard(text, atts)
        }
    }

    fun sendRaw(text: String) {
        if (busy) return
        sendStandard(text, emptyList())
    }

    private fun sendStandard(text: String, atts: List<Attachment>) {
        val userPlain = renderUserText(text, atts)
        appendUser(text, atts, userPlain)
        patchLastUserContent(buildApiMessages(text, atts))
        addBubble("user", userPlain, emptyList(), atts.map { it.name })
        startStream(apiMsgs)
    }

    private fun renderUserText(text: String, atts: List<Attachment>): String {
        if (atts.isEmpty()) return text
        val names = atts.joinToString("، ") { it.name }
        return (text + if (text.isNotEmpty()) "\n" else "") + "📎 " + names
    }

    private fun buildApiMessages(text: String, atts: List<Attachment>): JSONArray {
        val msgs = JSONArray()
        val content: Any = if (atts.any { it.mime.startsWith("image/") }) {
            // multimodal content array when images present
            val arr = JSONArray()
            if (text.isNotEmpty()) arr.put(JSONObject().put("type", "text").put("text", text))
            for (a in atts) {
                if (a.mime.startsWith("image/")) {
                    try {
                        val bytes = ctx.contentResolver.openInputStream(a.uri)?.use { it.readBytes() }
                        if (bytes != null) {
                            val scaled = Docs.scaleImage(bytes, 1024)
                            val b64 = android.util.Base64.encodeToString(scaled, android.util.Base64.NO_WRAP)
                            arr.put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:${a.mime};base64,$b64")))
                        }
                    } catch (_: Exception) {}
                } else {
                    val body = Docs.extractText(ctx, a.uri, a.name).take(12_000)
                    arr.put(JSONObject().put("type", "text").put("text", "[فایل ${a.name}]\n$body"))
                }
            }
            if (arr.length() == 0) arr.put(JSONObject().put("type", "text").put("text", text))
            arr
        } else {
            val sb = StringBuilder(text)
            for (a in atts) {
                try {
                    val body = Docs.extractText(ctx, a.uri, a.name).take(16_000)
                    sb.append("\n\n[فایل ").append(a.name).append("]\n").append(body)
                } catch (_: Exception) {}
            }
            sb.toString()
        }
        msgs.put(JSONObject().put("role", "user").put("content", content))
        return msgs
    }

    private fun startStream(msgs: JSONArray) {
        busy = true
        sendBtn.text = "■"
        sendBtn.setTextColor(Ui.RED)
        val msg = ChatMessage("")
        addBubbleView(msg)
        val handle = CallHandle()
        currentJob = handle
        Api.chat(
            Store.baseUrl(ctx), Store.apiKey(ctx), Store.model(ctx),
            msgs, Store.temperature(ctx).toDouble(), Store.maxTokens(ctx),
            true, null, handle,
            onHeaders = {},
            onDelta = { c ->
                if (c.isNotEmpty()) {
                    msg.text += c
                    ui.post { rerender(msg) }
                }
            },
            onDone = { pt, ct, _, _ ->
                currentJob = null
                ui.post {
                    act.showTokenUsage(pt, ct)
                    rerender(msg)
                    finish()
                    appendAssistant(msg.text)
                    autoSpeak(msg.text)
                }
            },
            onErr = { e ->
                currentJob = null
                ui.post {
                    if (msg.text.isEmpty()) msg.text = "✖ " + e
                    rerender(msg)
                    finish()
                    autoSpeak(msg.text)
                }
            }
        )
    }

    private fun sendAgent(text: String, atts: List<Attachment>) {
        busy = true
        sendBtn.text = "■"
        sendBtn.setTextColor(Ui.RED)
        appendUser(text, atts, renderUserText(text, atts))
        addBubble("user", renderUserText(text, atts), emptyList(), atts.map { it.name })
        val log = ChatMessage("")
        addBubbleView(log, "agent")
        Thread {
            try {
                val msgs = apiMsgs
                Agent.run(
                    ctx, Store.baseUrl(ctx), Store.apiKey(ctx), Store.model(ctx),
                    systemPrompt(), msgs, "chat", Store.wsRoot(ctx),
                    object : Agent.Listener {
                        override fun onLog(line: String) {
                            ui.post {
                                log.text += line + "\n"
                                rerender(log)
                            }
                        }

                        override fun onAssistant(text: String) {
                            ui.post {
                                if (text.isNotBlank()) {
                                    log.text += text + "\n"
                                    rerender(log)
                                }
                            }
                        }

                        override fun onDone(finalText: String) {
                            ui.post {
                                log.text = finalText
                                rerender(log)
                                finish()
                                appendAssistant(finalText)
                                autoSpeak(finalText)
                            }
                        }

                        override fun onError(msg2: String) {
                            ui.post {
                                log.text = "✖ " + msg2
                                rerender(log)
                                finish()
                            }
                        }
                    },
                    cancelled = { false }
                )
            } catch (e: Exception) {
                ui.post {
                    log.text = "✖ " + (e.message ?: "خطا در ایجنت")
                    rerender(log)
                    finish()
                }
            }
        }.start()
    }

    private fun finish() {
        busy = false
        sendBtn.text = "↑"
        sendBtn.setTextColor(0xFFFFFFFF.toInt())
        ui.post {
            scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun cancelCurrent() {
        currentJob?.cancel()
        currentJob = null
        finish()
        Ui.toast(ctx, "لغو شد")
    }

    private fun autoSpeak(text: String) {
        if (!Store.autoTts(ctx)) return
        if (!ttsReady) return
        val plain = text.replace(Regex("""#+\s*"""), "")
            .replace(Regex("""[*_`>#-]"""), "")
            .take(1200)
        if (plain.isNotBlank()) tts?.speak(plain, TextToSpeech.QUEUE_FLUSH, null, "chat1")
    }

    fun speak(text: String) {
        if (!ttsReady) { Ui.toast(ctx, "موتور گفتار آماده نیست"); return }
        tts?.speak(text.replace(Regex("""[*_`]"""), "").take(3000), TextToSpeech.QUEUE_FLUSH, null, "speak1")
    }

    // ---------------- bubbles ----------------

    private val bubbleOf = HashMap<ChatMessage, LinearLayout>()

    private fun appendUser(text: String, atts: List<Attachment>, plain: String) {
        val chat = currentChat ?: run {
            val c = Chat(
                id = Store.newChatId(),
                title = plain.replace('\n', ' ').take(40),
                created = System.currentTimeMillis(),
                updated = System.currentTimeMillis()
            )
            currentChat = c
            c
        }
        chat.messages.add(Msg("user", plain, System.currentTimeMillis()))
        chat.updated = System.currentTimeMillis()
        rebuildApi()
        Thread { Store.saveChat(ctx, chat) }.start()
    }

    private fun appendAssistant(content: String) {
        val chat = currentChat ?: return
        if (content.isBlank()) return
        chat.messages.add(Msg("assistant", content, System.currentTimeMillis()))
        chat.updated = System.currentTimeMillis()
        rebuildApi()
        Thread { Store.saveChat(ctx, chat) }.start()
    }

    /** Replace last user message content with structured (images/files) variant. */
    private fun patchLastUserContent(oneMsg: JSONArray) {
        if (oneMsg.length() == 0 || apiMsgs.length() == 0) return
        val last = apiMsgs.length() - 1
        if (apiMsgs.optJSONObject(last)?.optString("role") != "user") return
        val content = oneMsg.getJSONObject(0).get("content")
        apiMsgs.put(last, JSONObject().put("role", "user").put("content", content))
    }

    private fun rebuildApi() {
        val arr = JSONArray()
        val chat = currentChat ?: run { apiMsgs = arr; return }
        for (m in chat.messages) {
            if (m.role == "user" || m.role == "assistant") {
                arr.put(JSONObject().put("role", m.role).put("content", m.content))
            }
        }
        apiMsgs = arr
    }

    private fun defaultActions(text: () -> String): List<Pair<String, () -> Unit>> = listOf(
        "کپی" to {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("chat", text()))
            Ui.toast(ctx, "کپی شد ✓")
        },
        "🔊" to { speak(text()) },
        "↗" to { Share.shareFileText(ctx, text()) }
    )

    private fun addBubble(role: String, text: String, actions: List<Pair<String, () -> Unit>> = emptyList(), names: List<String> = emptyList()) {
        val msg = ChatMessage(text, role)
        msg.actions = actions.ifEmpty {
            if (role == "user") emptyList() else defaultActions { msg.text }
        }
        addBubbleView(msg, role, msg.actions)
        // record for history
        // persistence handled in appendUser/appendAssistant
    }

    private fun addBubbleView(msg: ChatMessage, role: String = msg.role, actions: List<Pair<String, () -> Unit>> = emptyList()) {
        msg.role = role
        if (actions.isNotEmpty()) msg.actions = actions
        // remove welcome on first
        if (list.childCount == 1 && list.getChildAt(0).tag == "welcome") list.removeAllViews()
        val bubble = Glass.chatBubble(ctx, list, role)
        bubbleOf[msg] = bubble
        if (role == "user") {
            // plain text for user
            val tv = Ui.tv(ctx, msg.text, 14f, Ui.TEXT)
            if (msg.text.length > 400) {
                tv.maxHeight = Ui.dp(ctx, 360f)
                // allow inner scroll via movement
                tv.ellipsize = null
            }
            bubble.addView(tv)
        } else {
            Markdown.render(
                ctx, msg.body, bubble, 0xFF0D171B.toInt(),
                this, actions, if (role == "agent") 0xFFB98A2E.toInt() else null,
                msg
            )
        }
        Glass.popIn(bubble)
        ui.post {
            scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun rerender(msg: ChatMessage) {
        val bubble = bubbleOf[msg] ?: return
        bubble.removeAllViews()
        if (msg.role == "user") {
            bubble.addView(Ui.tv(ctx, msg.text, 14f, Ui.TEXT))
        } else {
            Markdown.render(
                ctx, msg.body, bubble, 0xFF0D171B.toInt(),
                this, msg.actions,
                if (msg.role == "agent") 0xFFB98A2E.toInt() else null,
                msg
            )
        }
    }

    private fun clearChat() {
        AlertDialog.Builder(ctx)
            .setTitle("پاک کردن چت")
            .setMessage("گفتگوی فعلی پاک شود؟ (در تاریخچه می‌ماند)")
            .setPositiveButton("پاک کن") { _, _ ->
                currentChat = null
                rebuildApi()
                list.removeAllViews()
                bubbleOf.clear()
                list.addView(welcome())
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun optionsDialog(text: String) {
        val items = arrayOf("کپی", "اشتراک", "تکرار با صدا", "ادامه در چت", "تولید مقاله", "تولید کد", "جستجوی عمیق")
        AlertDialog.Builder(ctx)
            .setTitle("عملیات")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("chat", text))
                        Ui.toast(ctx, "کپی شد ✓")
                    }
                    1 -> Share.shareFileText(ctx, text)
                    2 -> speak(text)
                    3 -> sendRaw(text)
                    4 -> sendRaw("یک مقاله کامل و حرفه‌ای فارسی دربارهٔ این موضوع بنویس:\n\n" + text.take(1500))
                    5 -> sendRaw("کد مربوط به این را بنویس و توضیح بده:\n\n" + text.take(1500))
                    6 -> {
                        act.switchTab(2)
                        ui.postDelayed({ act.searchPreset(text.take(300)) }, 350)
                    }
                }
            }
            .show()
    }

    fun systemPrompt(): String = buildString {
        append(Store.systemPrompt(ctx))
        append(" همیشه به فارسی روان و حرفه‌ای پاسخ بده مگر کاربر زبان دیگری خواسته باشد. ")
        append("کد را با بلاک کد فرمت کن. ")
        append(Store.activeSkillsText(ctx))
        if (Store.thinking(ctx)) {
            append("تفکر عمیق: پاسخ مهم را در ذهن ساختاردهی کن و سپس ارائه بده. ")
        }
    }

    fun onVisible() {
        ui.post { scroll.post { scroll.fullScroll(View.FOCUS_DOWN) } }
    }

    fun open(text: String, isHistory: Boolean) {
        input.setText(text)
        if (isHistory) Ui.toast(ctx, "در ورودی — برای ارسال بزنید ↑")
        else send()
    }

    /** Load a saved conversation into the UI. */
    fun openChat(id: String) {
        val chat = Store.loadChats(ctx).firstOrNull { it.id == id } ?: return
        currentChat = chat
        rebuildApi()
        list.removeAllViews()
        bubbleOf.clear()
        if (chat.messages.isEmpty()) {
            list.addView(welcome())
            return
        }
        for (m in chat.messages) {
            if (m.role != "user" && m.role != "assistant") continue
            val msg = ChatMessage(m.content, m.role)
            addBubbleView(msg, m.role)
        }
        ui.post { scroll.post { scroll.fullScroll(View.FOCUS_DOWN) } }
    }

    /** Force-reset current conversation (settings «clear chats»). */
    fun resetChat() {
        currentChat = null
        rebuildApi()
        list.removeAllViews()
        bubbleOf.clear()
        list.addView(welcome())
    }

    /** Model changed in settings — drop stale context. */
    fun modelChanged() {
        rebuildApi()
    }

    /** Reset current conversation when it gets deleted elsewhere. */
    fun dropIfCurrent(id: String) {
        if (currentChat?.id != id) return
        currentChat = null
        rebuildApi()
        list.removeAllViews()
        bubbleOf.clear()
        list.addView(welcome())
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        cancelCurrent()
    }

    /** Markdown.MessageView send → this input+send. */
    override fun send(text: String) {
        input.setText(text)
        send()
    }

    override fun ask(text: String) = sendRaw(text)

    override fun onLongPress(text: String) = optionsDialog(text)
}
