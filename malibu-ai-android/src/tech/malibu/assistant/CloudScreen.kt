package tech.malibu.assistant

import android.app.AlertDialog
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Workspace files + free cloud backup/restore via GitHub (PAT connector). */
class CloudScreen(private val act: MainActivity) {

    val view: View
    private val ctx = act
    private val ui = Handler(Looper.getMainLooper())

    private lateinit var stats: TextView
    private lateinit var listBox: LinearLayout
    private lateinit var status: TextView
    private var tab = "workspace"

    init {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xE60B1418.toInt())
        }
        root.addView(Ui.tv(ctx, "☁️ فضای کار و ابری", 16f, Ui.TEXT, bold = true).apply {
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 6f), Ui.dp(ctx, 14f), Ui.dp(ctx, 4f))
        })

        stats = Ui.tv(ctx, "", 12.5f, Ui.TEXT2).apply {
            setPadding(Ui.dp(ctx, 14f), 0, Ui.dp(ctx, 14f), 0)
        }
        root.addView(stats)
        status = Ui.tv(ctx, "", 12f, Ui.TEXT2).apply {
            setPadding(Ui.dp(ctx, 14f), 0, Ui.dp(ctx, 14f), 0)
            visibility = View.GONE
        }
        root.addView(status)

        // tabs
        val tabs = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 8f), Ui.dp(ctx, 14f), Ui.dp(ctx, 4f))
        }
        for ((key, label) in listOf(
            "workspace" to "📂 فضای کار", "code" to "⌨️ پروژه کد", "media" to "🎬 رسانه"
        )) {
            val c = Ui.tv(ctx, label, 12.5f, Ui.TEXT, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(Ui.dp(ctx, 11f), Ui.dp(ctx, 7f), Ui.dp(ctx, 11f), Ui.dp(ctx, 7f))
                background = Ui.round(Ui.CARD, 999f, ctx, Ui.LINE, 1f)
                tag = key
                setOnClickListener { tab = key; render(); refreshTabChips(tabs) }
            }
            tabs.addView(c, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = Ui.dp(ctx, 6f) })
        }
        root.addView(tabs)
        refreshTabChips(tabs)

        val scroll = ScrollView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 4f), Ui.dp(ctx, 14f), Ui.dp(ctx, 20f))
        }
        scroll.addView(body)
        root.addView(scroll)

        // actions
        val actions = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(btn("+ فایل متنی") { newFile() })
        actions.addView(btn("📥 ورود از دستگاه") { importFile() })
        actions.addView(btn("⬆ بکاپ گیت‌هاب") { githubBackup() })
        actions.addView(btn("⬇ بازیابی") { githubRestore() })
        body.addView(actions)

        // github card
        val gh = Glass.card(ctx, 14f).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(ctx, 12f) }
        }
        gh.addView(Ui.label(ctx, "ابر رایگان: گیت‌هاب"))
        gh.addView(Ui.tv(
            ctx,
            "با کانکتور GitHub (توکن + مخزن) فضای کار شما روی اینترنت — رایگان و خصوصی — بکاپ می‌شود. از بخش «کانکتورها» توکن `ghp_` و مخزن `owner/repo` را وارد و تست کنید.",
            12f, Ui.TEXT2
        ))
        body.addView(gh)

        listBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, Ui.dp(ctx, 12f), 0, 0)
        }
        body.addView(listBox)

        view = root
        render()
    }

    private fun refreshTabChips(tabs: LinearLayout) {
        for (i in 0 until tabs.childCount) {
            val c = tabs.getChildAt(i) as TextView
            val on = c.tag == tab
            c.background = Ui.round(Ui.CARD, 999f, ctx, if (on) Ui.CORAL else Ui.LINE, 1f)
            c.setTextColor(if (on) 0xFFFFFFFF.toInt() else Ui.TEXT)
        }
    }

    private fun root(): File = when (tab) {
        "code" -> Store.codeRoot(ctx)
        "media" -> Store.mediaRoot(ctx)
        else -> Store.wsRoot(ctx)
    }

    private fun render() {
        val ws = Store.listFiles(Store.wsRoot(ctx))
        val code = Store.listFiles(Store.codeRoot(ctx))
        val media = Store.listFiles(Store.mediaRoot(ctx))
        stats.text = buildString {
            append("فضای کار: ").append(ws.size).append(" فایل · ")
            append(Ui.fa(Store.fmtSize(Store.dirSize(Store.wsRoot(ctx)))))
            append("   |   کد: ").append(code.size).append(" · ")
            append(Ui.fa(Store.fmtSize(Store.dirSize(Store.codeRoot(ctx)))))
            append("   |   رسانه: ").append(media.size).append(" · ")
            append(Ui.fa(Store.fmtSize(Store.dirSize(Store.mediaRoot(ctx)))))
        }
        listBox.removeAllViews()
        val files = Store.listFiles(root())
        if (files.isEmpty()) {
            listBox.addView(Ui.tv(ctx, "خالی است — فایل بسازید یا ایجنت/استودیو بسازد.", 12.5f, Ui.TEXT3))
            return
        }
        for (f in files) {
            val rel = f.relativeTo(root()).path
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
            row.addView(Ui.tv(ctx, "📄", 13f, Ui.TEXT))
            row.addView(Ui.tv(ctx, rel, 12.5f, Ui.TEXT).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setPadding(Ui.dp(ctx, 8f), 0, Ui.dp(ctx, 8f), 0)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            row.addView(Ui.tv(ctx, Store.fmtSize(f.length()), 10f, Ui.TEXT3))
            row.addView(Ui.tv(ctx, "↗", 15f, Ui.CORAL).apply {
                setPadding(Ui.dp(ctx, 8f), 0, 0, 0)
                setOnClickListener { Share.shareFile(ctx, f) }
            })
            row.addView(Ui.tv(ctx, "🗑", 14f, Ui.RED).apply {
                setPadding(Ui.dp(ctx, 8f), 0, 0, 0)
                setOnClickListener {
                    AlertDialog.Builder(ctx)
                        .setTitle("حذف فایل")
                        .setMessage("«${f.name}» حذف شود؟")
                        .setPositiveButton("حذف") { _, _ -> f.delete(); render() }
                        .setNegativeButton("انصراف", null)
                        .show()
                }
            })
            if (f.length() < 100_000 && Docs.kindOf(f.name) in setOf("text", "csv")) {
                row.setOnClickListener { editFile(f) }
            }
            listBox.addView(row)
        }
    }

    private fun newFile() {
        val input = EditText(ctx).apply {
            hint = "نام فایل (مثلاً notes.md)"
            setHintTextColor(Ui.TEXT3); setTextColor(Ui.TEXT)
        }
        AlertDialog.Builder(ctx)
            .setTitle("فایل جدید در " + tab)
            .setView(input)
            .setPositiveButton("ایجاد") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) return@setPositiveButton
                val f = File(root(), name.replace(Regex("""[^\w.\-]"""), "_"))
                if (!f.exists()) f.writeText("", Charsets.UTF_8)
                render()
                editFile(f)
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun editFile(f: File) {
        val et = EditText(ctx).apply {
            setText(f.readText(Charsets.UTF_8))
            setTextColor(0xFFD7E7EA.toInt())
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = 13f
            gravity = Gravity.TOP or Gravity.START
            background = Ui.round(0xFF0D171B.toInt(), 10f, ctx, Ui.LINE, 1f)
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
        }
        AlertDialog.Builder(ctx)
            .setTitle(f.name)
            .setView(et)
            .setPositiveButton("ذخیره") { _, _ ->
                f.writeText(et.text.toString(), Charsets.UTF_8)
                render()
                Ui.toast(ctx, "ذخیره شد ✓")
            }
            .setNeutralButton("اشتراک") { _, _ -> Share.shareFile(ctx, f) }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun importFile() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        try {
            act.startActivityForResult(intent, MainActivity.REQ_IMPORT_WS)
        } catch (e: Exception) {
            Ui.toast(ctx, "انتخابگر باز نشد")
        }
    }

    fun onImport(uri: Uri?) {
        if (uri == null) return
        Thread {
            try {
                val resolver = ctx.contentResolver
                val name = resolver.query(uri, null, null, null, null)?.use { c ->
                    val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (c.moveToFirst() && i >= 0) c.getString(i) else null
                } ?: "imported_" + System.currentTimeMillis()
                val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return@Thread
                val f = Store.saveBytes(root(), name, bytes)
                ui.post {
                    setStatus("وارد شد: ${f.name} (${Store.fmtSize(f.length())})", Ui.GREEN)
                    render()
                }
            } catch (e: Exception) {
                ui.post { setStatus("✖ " + (e.message ?: ""), Ui.RED) }
            }
        }.start()
    }

    // ---------------- GitHub cloud ----------------

    private fun ghConfig(): Pair<String, String>? {
        val conn = Store.findConnector(ctx, "github") ?: return null
        val cfg = conn.optJSONObject("config") ?: return null
        val token = cfg.optString("token")
        val repo = cfg.optString("repo")
        if (token.isBlank() || !repo.contains('/')) return null
        return token to repo
    }

    private fun ghApi(method: String, url: String, token: String, body: JSONObject?): JSONObject {
        val r = Web.request(
            method, url, null,
            body?.toString()?.toByteArray(Charsets.UTF_8),
            if (body != null) "application/json" else null,
            mapOf(
                "Authorization" to "Bearer $token",
                "Accept" to "application/vnd.github+json",
                "User-Agent" to "MalibuAI-Android"
            )
        )
        if (r.code !in 200..299) throw Exception("گیت‌هاب HTTP ${r.code}: " + r.text().take(160))
        return if (r.body.isEmpty()) JSONObject() else JSONObject(r.text())
    }

    private fun githubBackup() {
        val gh = ghConfig()
        if (gh == null) { Ui.toast(ctx, "اول کانکتور گیت‌هاب را تنظیم و تست کنید"); return }
        val (token, repo) = gh
        val files = Store.listFiles(root())
        if (files.isEmpty()) { Ui.toast(ctx, "چیزی برای بکاپ نیست"); return }
        setStatus("بکاپ ${files.size} فایل روی گیت‌هاب…")
        Thread {
            var ok = 0
            var fail = 0
            for (f in files) {
                try {
                    val path = "malibu/" + tab + "/" + f.relativeTo(root()).path
                    val content = android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP)
                    // check existing sha
                    var sha: String? = null
                    try {
                        val head = ghApi(
                            "GET",
                            "https://api.github.com/repos/$repo/contents/" + path.encodeUrl(),
                            token, null
                        )
                        sha = head.optString("sha").takeIf { it.isNotEmpty() }
                    } catch (_: Exception) {}
                    val body = JSONObject()
                        .put("message", "backup ${f.name}")
                        .put("content", content)
                        .put("branch", "main")
                    if (sha != null) body.put("sha", sha)
                    ghApi(
                        "PUT",
                        "https://api.github.com/repos/$repo/contents/" + path.encodeUrl(),
                        token, body
                    )
                    ok++
                } catch (e: Exception) {
                    fail++
                }
            }
            ui.post {
                setStatus(
                    if (fail == 0) "✅ بکاپ کامل شد: $ok فایل روی $repo"
                    else "بکاپ: $ok موفق · $fail ناموفق",
                    if (fail == 0) Ui.GREEN else Ui.AMBER
                )
            }
        }.start()
    }

    private fun githubRestore() {
        val gh = ghConfig()
        if (gh == null) { Ui.toast(ctx, "کانکتور گیت‌هاب لازم است"); return }
        val (token, repo) = gh
        setStatus("دریافت فهرست فایل‌ها از گیت‌هاب…")
        Thread {
            try {
                val tree = ghApi(
                    "GET",
                    "https://api.github.com/repos/$repo/git/trees/HEAD?recursive=1",
                    token, null
                )
                val arr = tree.optJSONArray("tree") ?: JSONArray()
                var n = 0
                for (i in 0 until arr.length()) {
                    val t = arr.optJSONObject(i) ?: continue
                    val path = t.optString("path")
                    if (!path.startsWith("malibu/$tab/")) continue
                    if (t.optString("type") != "blob") continue
                    val rel = path.removePrefix("malibu/$tab/")
                    val blob = ghApi(
                        "GET",
                        "https://api.github.com/repos/$repo/contents/" + path.encodeUrl(),
                        token, null
                    )
                    val b64 = blob.optString("content").replace("\n", "")
                    if (b64.isEmpty()) continue
                    val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                    val out = File(root(), rel)
                    out.parentFile?.mkdirs()
                    out.writeBytes(bytes)
                    n++
                }
                ui.post {
                    setStatus("✅ $n فایل بازیابی شد", Ui.GREEN)
                    render()
                }
            } catch (e: Exception) {
                ui.post { setStatus("✖ " + (e.message ?: ""), Ui.RED) }
            }
        }.start()
    }

    private fun String.encodeUrl(): String =
        java.net.URLEncoder.encode(this, "UTF-8").replace("+", "%20")

    private fun setStatus(text: String, color: Int = Ui.TEXT2) {
        status.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
        status.text = text
        status.setTextColor(color)
    }

    private fun btn(text: String, onClick: () -> Unit): TextView =
        Ui.tv(ctx, text, 12f, Ui.TEXT, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 10f), Ui.dp(ctx, 8f), Ui.dp(ctx, 10f), Ui.dp(ctx, 8f))
            background = Ui.round(Ui.CARD, 10f, ctx, Ui.CORAL, 1f)
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = Ui.dp(ctx, 6f); bottomMargin = Ui.dp(ctx, 6f) }
        }

    fun onVisible() {
        render()
    }
}
