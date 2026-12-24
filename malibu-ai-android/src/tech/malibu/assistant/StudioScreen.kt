package tech.malibu.assistant

import android.app.AlertDialog
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Studio: image / video / voice (TTS+STT) / document generation & file analysis.
 */
class StudioScreen(private val act: MainActivity) : TextToSpeech.OnInitListener {

    val view: View
    private val ctx = act
    private val ui = Handler(Looper.getMainLooper())

    private lateinit var panelHost: LinearLayout
    private lateinit var status: TextView
    private var panel = "image"

    // image
    private lateinit var imgPrompt: EditText
    private lateinit var imgSpinner: Spinner
    private lateinit var sizeSpinner: Spinner
    private lateinit var imgResult: ImageView
    private lateinit var imgProgress: ProgressBar
    private var imageModels: List<Media.MediaModel> = emptyList()

    // video
    private lateinit var vidPrompt: EditText
    private lateinit var vidSpinner: Spinner
    private lateinit var vidSize: Spinner
    private lateinit var vidSec: Spinner
    private lateinit var vidProgress: ProgressBar
    private lateinit var vidStatus: TextView
    @Volatile private var videoJob: String? = null
    @Volatile private var videoRunning = false

    // voice
    private lateinit var ttsText: EditText
    private lateinit var ttsSpeed: SeekBar
    private lateinit var sttOut: TextView
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    // docs
    private lateinit var docKind: Spinner
    private lateinit var docTitle: EditText
    private lateinit var docContent: EditText

    init {
        tts = TextToSpeech(ctx, this)

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xE60B1418.toInt())
        }
        root.addView(Ui.tv(ctx, "🎨 استودیو", 17f, Ui.TEXT, bold = true).apply {
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 14f), Ui.dp(ctx, 14f), Ui.dp(ctx, 6f))
        })

        // mode chips
        val chips = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(Ui.dp(ctx, 14f), 0, Ui.dp(ctx, 14f), Ui.dp(ctx, 6f))
        }
        for ((key, label) in listOf(
            "image" to "🖼 تصویر", "video" to "🎬 ویدیو",
            "voice" to "🔊 صدا", "docs" to "📄 اسناد"
        )) {
            val c = Ui.tv(ctx, label, 12.5f, Ui.TEXT, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 8f), Ui.dp(ctx, 12f), Ui.dp(ctx, 8f))
                background = Ui.round(Ui.CARD, 999f, ctx, Ui.LINE, 1f)
                setOnClickListener { selectPanel(key) }
                tag = key
            }
            chips.addView(c, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = Ui.dp(ctx, 6f) })
        }
        root.addView(chips)

        status = Ui.tv(ctx, "", 12.5f, Ui.TEXT2).apply {
            setPadding(Ui.dp(ctx, 14f), 0, Ui.dp(ctx, 14f), 0)
            visibility = View.GONE
        }
        root.addView(status)

        val scroll = ScrollView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        panelHost = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 4f), Ui.dp(ctx, 14f), Ui.dp(ctx, 20f))
        }
        scroll.addView(panelHost)
        root.addView(scroll)
        view = root

        selectPanel("image")
    }

    override fun onInit(statusCode: Int) {
        if (statusCode == TextToSpeech.SUCCESS) {
            ttsReady = true
            val res = tts?.setLanguage(Locale("fa"))
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.setLanguage(Locale.US)
            }
            tts?.setSpeechRate(1f)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) {}
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {}
            })
        }
    }

    private fun selectPanel(key: String) {
        panel = key
        panelHost.removeAllViews()
        when (key) {
            "image" -> buildImagePanel()
            "video" -> buildVideoPanel()
            "voice" -> buildVoicePanel()
            "docs" -> buildDocsPanel()
        }
    }

    private fun setStatus(text: String, color: Int = Ui.TEXT2) {
        status.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
        status.text = text
        status.setTextColor(color)
    }

    private fun spinner(options: List<String>, initial: Int = 0): Spinner =
        Spinner(ctx).apply {
            adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, options)
            if (initial in options.indices) setSelection(initial)
        }

    // ---------------- image ----------------

    private fun buildImagePanel() {
        val card = Glass.card(ctx, 14f)
        card.addView(Ui.label(ctx, "تولید تصویر (POST /v1/images/generations)"))
        imgPrompt = EditText(ctx).apply {
            hint = "توصیف تصویر… مثلاً: a neon city at night, cinematic"
            setHintTextColor(Ui.TEXT3)
            setTextColor(Ui.TEXT)
            textSize = 14f
            minLines = 3
            gravity = Gravity.TOP or Gravity.START
            background = Ui.round(Ui.BG2, 10f, ctx, Ui.LINE, 1f)
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
        }
        card.addView(imgPrompt)

        imgSpinner = spinner(listOf(Media.guessImageModel(), "gpt-image-1", "dall-e-3", "flux-dev"))
        card.addView(Ui.label(ctx, "مدل").apply { setPadding(0, Ui.dp(ctx, 8f), 0, 0) })
        card.addView(imgSpinner)
        card.addView(Ui.tv(ctx, "🔄 دریافت فهرست مدل‌های تصویری", 12f, Ui.CORAL).apply {
            setOnClickListener { loadImageModels() }
            setPadding(0, Ui.dp(ctx, 6f), 0, 0)
        })

        sizeSpinner = spinner(listOf("1024x1024", "1536x1024", "1024x1536", "512x512"))
        card.addView(Ui.label(ctx, "اندازه").apply { setPadding(0, Ui.dp(ctx, 8f), 0, 0) })
        card.addView(sizeSpinner)

        val genBtn = Ui.tv(ctx, "✨ ساخت تصویر", 14f, 0xFFFFFFFF.toInt(), bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(ctx, 14f), 0, Ui.dp(ctx, 14f))
            background = Ui.round(Ui.CORAL, 12f, ctx)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(ctx, 12f) }
            setOnClickListener { generateImage() }
        }
        card.addView(genBtn)

        imgProgress = ProgressBar(ctx).apply { visibility = View.GONE }
        card.addView(imgProgress)

        imgResult = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Ui.dp(ctx, 260f)
            ).apply { topMargin = Ui.dp(ctx, 10f) }
            background = Ui.round(Ui.BG2, 12f, ctx, Ui.LINE, 1f)
            visibility = View.GONE
        }
        card.addView(imgResult)

        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(ctx, 8f), 0, 0)
        }
        row.addView(smallBtn("ذخیره/اشتراک") { lastImage?.let { Share.shareFile(ctx, it) } })
        row.addView(smallBtn("دانلود در Downloads") {
            lastImage?.let {
                if (Share.saveToDownloads(ctx, it)) Ui.toast(ctx, "در Downloads ذخیره شد ✓")
                else Ui.toast(ctx, "فقط اندروید ۱۰+ — از اشتراک استفاده کنید")
            }
        }.apply { layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = Ui.dp(ctx, 8f) } })
        card.addView(row)

        panelHost.addView(card)
        panelHost.addView(note("نکته: تولید تصویر نیازمند موجودی پیش‌پرداخت حساب Malibu است (گزینه Free فقط متن/چت رایگان دارد)."))
        lastImage?.let {
            imgResult.setImageBitmap(BitmapFactory.decodeFile(it.absolutePath))
            imgResult.visibility = View.VISIBLE
        }
    }

    private var lastImage: File? = null

    private fun loadImageModels() {
        setStatus("دریافت مدل‌های تصویری…")
        Thread {
            try {
                val list = Media.models(Store.baseUrl(ctx), Store.apiKey(ctx), "image")
                ui.post {
                    if (list.isNotEmpty()) {
                        imageModels = list
                        val ids = list.map { it.id }
                        imgSpinner.adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, ids)
                        setStatus("مدل‌ها بارگذاری شد ✓", Ui.GREEN)
                    } else setStatus("مدل تصویری فعالی یافت نشد — مدل را دستی وارد کنید", Ui.AMBER)
                }
            } catch (e: Exception) {
                ui.post { setStatus("خطا: " + (e.message ?: ""), Ui.RED) }
            }
        }.start()
    }

    private fun generateImage() {
        val prompt = imgPrompt.text.toString().trim()
        if (prompt.isEmpty()) { Ui.toast(ctx, "توصیف تصویر را بنویسید"); return }
        imgProgress.visibility = View.VISIBLE
        setStatus("در حال ساخت تصویر… (ممکن است ۱۰-۶۰ ثانیه طول بکشد)")
        val model = (imgSpinner.selectedItem as? String) ?: Media.guessImageModel()
        val size = (sizeSpinner.selectedItem as? String) ?: "1024x1024"
        Thread {
            try {
                val imgs = Media.generateImage(Store.baseUrl(ctx), Store.apiKey(ctx), model, prompt, 1, size, null)
                val f = Store.saveBytes(Store.mediaRoot(ctx), "img_" + System.currentTimeMillis() + ".png", imgs[0])
                ui.post {
                    imgProgress.visibility = View.GONE
                    lastImage = f
                    imgResult.setImageBitmap(BitmapFactory.decodeFile(f.absolutePath))
                    imgResult.visibility = View.VISIBLE
                    setStatus("تصویر ساخته شد ✓  (${Store.fmtSize(f.length())})", Ui.GREEN)
                    Glass.popIn(imgResult)
                }
            } catch (e: Exception) {
                ui.post {
                    imgProgress.visibility = View.GONE
                    setStatus("✖ " + Media.fmtErr(e), Ui.RED)
                }
            }
        }.start()
    }

    // ---------------- video ----------------

    private fun buildVideoPanel() {
        val card = Glass.card(ctx, 14f)
        card.addView(Ui.label(ctx, "تولید ویدیو (POST /v1/videos — آسنکرون)"))
        vidPrompt = EditText(ctx).apply {
            hint = "توصیف صحنه… مثلاً: Slow dolly shot over a tide pool at sunrise"
            setHintTextColor(Ui.TEXT3)
            setTextColor(Ui.TEXT)
            textSize = 14f
            minLines = 3
            gravity = Gravity.TOP or Gravity.START
            background = Ui.round(Ui.BG2, 10f, ctx, Ui.LINE, 1f)
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
        }
        card.addView(vidPrompt)

        vidSpinner = spinner(listOf(Media.guessVideoModel()))
        card.addView(Ui.label(ctx, "مدل").apply { setPadding(0, Ui.dp(ctx, 8f), 0, 0) })
        card.addView(vidSpinner)
        card.addView(Ui.tv(ctx, "🔄 دریافت فهرست مدل‌های ویدیویی", 12f, Ui.CORAL).apply {
            setOnClickListener { loadVideoModels() }
            setPadding(0, Ui.dp(ctx, 6f), 0, 0)
        })

        vidSize = spinner(listOf("1280x720", "720x1280", "1024x1024"))
        vidSec = spinner(listOf("4", "5", "6", "8"))
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val c1 = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        c1.addView(Ui.label(ctx, "کیفیت").apply { setPadding(0, Ui.dp(ctx, 8f), 0, 0) })
        c1.addView(vidSize)
        val c2 = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        c2.addView(Ui.label(ctx, "ثانیه").apply { setPadding(0, Ui.dp(ctx, 8f), 0, 0) })
        c2.addView(vidSec)
        row.addView(c1)
        row.addView(c2)
        card.addView(row)

        val startBtn = Ui.tv(ctx, "🎬 شروع ساخت ویدیو", 14f, 0xFFFFFFFF.toInt(), bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(ctx, 14f), 0, Ui.dp(ctx, 14f))
            background = Ui.round(Ui.CORAL, 12f, ctx)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(ctx, 12f) }
            setOnClickListener { startVideo() }
        }
        card.addView(startBtn)

        vidProgress = ProgressBar(ctx).apply { visibility = View.GONE; isIndeterminate = false; max = 100 }
        card.addView(vidProgress.apply { setPadding(0, Ui.dp(ctx, 10f), 0, 0) })
        vidStatus = Ui.tv(ctx, "", 12.5f, Ui.TEXT2)
        card.addView(vidStatus)

        panelHost.addView(card)
        panelHost.addView(note("نکته: ویدیو با موجودی پیش‌پرداخت ساخته می‌شود و بر ثانیه‌ی تکمیل‌شده حساب می‌گردد؛ شکست/لغو بازمی‌گردد."))
    }

    private fun loadVideoModels() {
        setStatus("دریافت مدل‌های ویدیویی…")
        Thread {
            try {
                val list = Media.models(Store.baseUrl(ctx), Store.apiKey(ctx), "video")
                ui.post {
                    if (list.isNotEmpty()) {
                        val ids = list.map { it.id }
                        vidSpinner.adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, ids)
                        setStatus("مدل‌های ویدیو بارگذاری شد ✓", Ui.GREEN)
                    } else setStatus("مدل ویدیویی فعالی یافت نشد", Ui.AMBER)
                }
            } catch (e: Exception) {
                ui.post { setStatus("خطا: " + (e.message ?: ""), Ui.RED) }
            }
        }.start()
    }

    private fun startVideo() {
        if (videoRunning) { Ui.toast(ctx, "یک ویدیو در حال پردازش است"); return }
        val prompt = vidPrompt.text.toString().trim()
        if (prompt.isEmpty()) { Ui.toast(ctx, "توصیف صحنه را بنویسید"); return }
        val model = (vidSpinner.selectedItem as? String) ?: Media.guessVideoModel()
        val size = (vidSize.selectedItem as? String) ?: "1280x720"
        val sec = (vidSec.selectedItem as? String) ?: "5"
        videoRunning = true
        vidProgress.visibility = View.VISIBLE
        vidProgress.progress = 0
        vidStatus.text = "در صف ساخت…"
        Thread {
            try {
                val job = Media.createVideo(Store.baseUrl(ctx), Store.apiKey(ctx), model, prompt, size, sec)
                val id = job.optString("id")
                videoJob = id
                var progress = 0
                while (videoRunning) {
                    Thread.sleep(6000)
                    val st = Media.videoStatus(Store.baseUrl(ctx), Store.apiKey(ctx), id)
                    val statusStr = st.optString("status")
                    progress = st.optInt("progress", progress)
                    ui.post {
                        vidProgress.progress = progress
                        vidStatus.text = "وضعیت: $statusStr — $progress٪"
                    }
                    when (statusStr) {
                        "completed" -> {
                            val bytes = Media.videoContent(Store.baseUrl(ctx), Store.apiKey(ctx), id)
                            val f = Store.saveBytes(Store.mediaRoot(ctx), "video_" + System.currentTimeMillis() + ".mp4", bytes)
                            ui.post {
                                vidProgress.visibility = View.GONE
                                vidStatus.text = "✓ ویدیو آماده شد (" + Store.fmtSize(f.length()) + ")"
                                setStatus("ویدیو ذخیره شد — برای اشتراک لمس کنید", Ui.GREEN)
                                vidStatus.setOnClickListener { Share.shareFile(ctx, f) }
                            }
                            videoRunning = false
                        }
                        "failed", "cancelled" -> {
                            val err = st.optJSONObject("error")?.optString("message") ?: statusStr
                            ui.post {
                                vidProgress.visibility = View.GONE
                                vidStatus.text = "✖ $err"
                            }
                            videoRunning = false
                        }
                    }
                }
            } catch (e: Exception) {
                ui.post {
                    vidProgress.visibility = View.GONE
                    vidStatus.text = "✖ " + Media.fmtErr(e)
                }
            } finally {
                videoRunning = false
            }
        }.start()
    }

    // ---------------- voice ----------------

    private fun buildVoicePanel() {
        val card = Glass.card(ctx, 14f)
        card.addView(Ui.label(ctx, "تبدیل متن به گفتار (TTS دستگاه — رایگان و آفلاین)"))
        ttsText = EditText(ctx).apply {
            hint = "متن فارسی یا انگلیسی برای پخش…"
            setHintTextColor(Ui.TEXT3)
            setTextColor(Ui.TEXT)
            textSize = 14f
            minLines = 3
            gravity = Gravity.TOP or Gravity.START
            background = Ui.round(Ui.BG2, 10f, ctx, Ui.LINE, 1f)
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
        }
        card.addView(ttsText)

        card.addView(Ui.label(ctx, "سرعت گفتار").apply { setPadding(0, Ui.dp(ctx, 8f), 0, 0) })
        ttsSpeed = SeekBar(ctx).apply {
            max = 200
            progress = 100
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    tts?.setSpeechRate(p / 100f)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        card.addView(ttsSpeed)

        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(ctx, 10f), 0, 0)
        }
        row.addView(smallBtn("▶ پخش") {
            if (!ttsReady) { Ui.toast(ctx, "موتور گفتار آماده نیست"); return@smallBtn }
            tts?.speak(ttsText.text.toString(), TextToSpeech.QUEUE_FLUSH, null, "tts1")
        })
        row.addView(smallBtn("⏹ توقف") { tts?.stop() }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = Ui.dp(ctx, 8f) }
        })
        card.addView(row)
        card.addView(Ui.label(ctx, "گفتار به متن (STT دستگاه)").apply { setPadding(0, Ui.dp(ctx, 14f), 0, 0) })
        sttOut = Ui.tv(ctx, "دکمه میکروفون را بزنید و صحبت کنید…", 13f, Ui.TEXT2).apply {
            background = Ui.round(Ui.BG2, 10f, ctx, Ui.LINE, 1f)
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
        }
        card.addView(sttOut)
        val row2 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(ctx, 8f), 0, 0)
        }
        row2.addView(smallBtn("🎤 شروع ضبط") { act.startVoiceInput { text -> sttOut.text = text } })
        row2.addView(smallBtn("کپی") {
            val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("tts", sttOut.text))
            Ui.toast(ctx, "کپی شد ✓")
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = Ui.dp(ctx, 8f) }
        })
        card.addView(row2)

        panelHost.addView(card)
        panelHost.addView(note("برای صدای فارسی، بستهٔ زبان فارسی TTS در تنظیمات گوشی نصب باشد (معمولاً Google TTS)."))
        panelHost.addView(note("🎵 موسیقی: از بخش «کانکتورها» یک کانکتور سفارشی (مثلاً Replicate/Suno API) اضافه کنید تا از همین‌جا صدا/موسیقی بسازید."))
    }

    // ---------------- docs ----------------

    private fun buildDocsPanel() {
        val card = Glass.card(ctx, 14f)
        card.addView(Ui.label(ctx, "ساخت سند (موتور بومی — بدون سرور)"))
        docKind = spinner(listOf("PDF", "XLSX", "DOCX", "CSV", "MD", "TXT"))
        card.addView(docKind)
        docTitle = EditText(ctx).apply {
            hint = "عنوان سند"
            setHintTextColor(Ui.TEXT3)
            setTextColor(Ui.TEXT)
            textSize = 14f
            isSingleLine = true
            background = Ui.round(Ui.BG2, 10f, ctx, Ui.LINE, 1f)
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 12f), Ui.dp(ctx, 12f), Ui.dp(ctx, 12f))
        }
        card.addView(Ui.label(ctx, "عنوان").apply { setPadding(0, Ui.dp(ctx, 8f), 0, 0) })
        card.addView(docTitle)
        docContent = EditText(ctx).apply {
            hint = "متن سند…\nبرای XLSX/CSV: هر ردیف در یک خط، ستون‌ها با کاما"
            setHintTextColor(Ui.TEXT3)
            setTextColor(Ui.TEXT)
            textSize = 13.5f
            minLines = 6
            gravity = Gravity.TOP or Gravity.START
            background = Ui.round(Ui.BG2, 10f, ctx, Ui.LINE, 1f)
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
        }
        card.addView(Ui.label(ctx, "محتوا").apply { setPadding(0, Ui.dp(ctx, 8f), 0, 0) })
        card.addView(docContent)

        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(ctx, 10f), 0, 0)
        }
        row.addView(smallBtn("📄 ساخت و ذخیره") { buildDoc() })
        row.addView(smallBtn("📁 تحلیل فایل") { pickAnalyzeFile() }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = Ui.dp(ctx, 8f) }
        })
        card.addView(row)

        panelHost.addView(card)

        // analysis result
        val an = Glass.card(ctx, 14f).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(ctx, 12f) }
        }
        an.addView(Ui.label(ctx, "پیش‌نمایش تحلیل فایل"))
        an.addView(Ui.tv(ctx, "هنوز فایلی انتخاب نشده.", 12.5f, Ui.TEXT3).apply { tag = "preview" })
        val sendRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(ctx, 8f), 0, 0)
        }
        sendRow.addView(smallBtn("➡ ارسال تحلیل به چت") {
            val preview = an.findViewWithTag<TextView>("preview")?.text?.toString() ?: ""
            if (preview.startsWith("هنوز")) { Ui.toast(ctx, "اول فایلی انتخاب کنید"); return@smallBtn }
            act.prefillChat("این فایل را تحلیل کن:\n\n```\n" + preview.take(6000) + "\n```")
        })
        an.addView(sendRow)
        panelHost.addView(an)
        panelHost.addView(note("PDF، DOCX، XLSX، CSV، TXT، کد — همه استخراج و تحلیل می‌شوند."))
    }

    private fun pickAnalyzeFile() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        try {
            act.startActivityForResult(intent, MainActivity.REQ_ANALYZE)
        } catch (e: Exception) {
            Ui.toast(ctx, "انتخابگر فایل باز نشد")
        }
    }

    private fun buildDoc() {
        val kind = (docKind.selectedItem as? String ?: "MD").lowercase(Locale.US)
        val title = docTitle.text.toString().ifEmpty { "سند Malibu" }
        val content = docContent.text.toString()
        if (content.isBlank()) { Ui.toast(ctx, "محتوا را بنویسید"); return }
        try {
            val bytes = when (kind) {
                "pdf" -> Docs.buildPdf(title, content)
                "xlsx" -> Docs.buildXlsx(Docs.parseCsv(content).ifEmpty { listOf(listOf("ردیف"), listOf(content.take(200))) })
                "docx" -> Docs.buildDocx(title, content)
                "csv" -> Docs.buildCsv(Docs.parseCsv(content))
                else -> (title + "\n" + content).toByteArray(Charsets.UTF_8)
            }
            val f = Store.saveBytes(Store.wsRoot(ctx), "doc_" + System.currentTimeMillis() + "." + kind, bytes)
            setStatus("سند ساخته شد: ${f.name} (${Store.fmtSize(f.length())})", Ui.GREEN)
            Share.shareFile(ctx, f)
        } catch (e: Exception) {
            setStatus("✖ خطا در ساخت سند: " + (e.message ?: ""), Ui.RED)
        }
    }

    fun onAnalyzeResult(uri: Uri?, name: String?) {
        if (uri == null) return
        val dn = name ?: "file"
        Thread {
            try {
                val text = Docs.extractText(ctx, uri, dn)
                ui.post {
                    setStatus("«$dn» استخراج شد (" + Ui.fa(text.length.toString()) + " کاراکتر)", Ui.GREEN)
                    val host = panelHost
                    for (i in 0 until host.childCount) {
                        val card = host.getChildAt(i)
                        val pv = card.findViewWithTag<TextView>("preview")
                        if (pv != null) {
                            pv.text = "«$dn»:\n" + text.take(6000)
                            pv.setTextColor(Ui.TEXT)
                        }
                    }
                }
            } catch (e: Exception) {
                ui.post { setStatus("✖ " + (e.message ?: ""), Ui.RED) }
            }
        }.start()
    }

    private fun note(text: String): TextView =
        Ui.tv(ctx, text, 11.5f, Ui.TEXT3).apply {
            setPadding(0, Ui.dp(ctx, 10f), 0, 0)
        }

    private fun smallBtn(text: String, onClick: () -> Unit): TextView =
        Ui.tv(ctx, text, 13f, Ui.TEXT, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 9f), Ui.dp(ctx, 14f), Ui.dp(ctx, 9f))
            background = Ui.round(Ui.CARD, 10f, ctx, Ui.CORAL, 1f)
            setOnClickListener { onClick() }
        }

    fun onVisible() {
        // panels rebuilt lazily on select
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        videoRunning = false
    }
}
