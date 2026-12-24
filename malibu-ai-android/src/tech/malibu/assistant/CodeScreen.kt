package tech.malibu.assistant

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import java.io.File

/**
 * GLM Code — an agentic coding workspace (Claude-Code-like) on the same API:
 * file tree, editor, tool-driven agent, diff-style log, export.
 */
class CodeScreen(private val act: MainActivity) {

    val view: View
    private val ctx = act
    private val ui = Handler(Looper.getMainLooper())

    private lateinit var listBox: LinearLayout
    private lateinit var editor: EditText
    private lateinit var fileName: TextView
    private lateinit var logBox: LinearLayout
    private lateinit var taskInput: EditText
    private lateinit var runBtn: TextView
    private var current: File? = null
    @Volatile private var agentRunning = false
    @Volatile private var cancelled = false

    init {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xE60B1418.toInt())
        }

        // top bar
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 14f), Ui.dp(ctx, 14f), Ui.dp(ctx, 8f))
        }
        top.addView(Ui.tv(ctx, "⌨️ GLM Code", 17f, Ui.TEXT, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        top.addView(actionChip("پروژه جدید") { newProject() })
        top.addView(actionChip("خروجی ZIP") { exportZip() })
        root.addView(top)

        val scroll = ScrollView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 4f), Ui.dp(ctx, 14f), Ui.dp(ctx, 16f))
        }
        scroll.addView(body)
        root.addView(scroll)

        // files
        body.addView(Ui.label(ctx, "فایل‌های پروژه"))
        listBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        body.addView(listBox)
        body.addView(actionChip("+ فایل جدید") { newFile() }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(ctx, 8f) }
        })

        // editor
        body.addView(Ui.label(ctx, "ویرایشگر").apply { setPadding(0, Ui.dp(ctx, 14f), 0, 0) })
        fileName = Ui.tv(ctx, "(فایلی انتخاب نشده)", 12f, Ui.TEXT3)
        body.addView(fileName)
        editor = EditText(ctx).apply {
            hint = "کد یا متن فایل اینجاست…"
            setHintTextColor(Ui.TEXT3)
            setTextColor(0xFFD7E7EA.toInt())
            setTextSize(13f)
            typeface = Typeface.MONOSPACE
            gravity = Gravity.TOP or Gravity.START
            minLines = 6
            background = Ui.round(0xFF0D171B.toInt(), 12f, ctx, Ui.LINE, 1f)
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Ui.dp(ctx, 180f)
            )
        }
        body.addView(editor)

        val saveRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(ctx, 8f), 0, 0)
        }
        saveRow.addView(actionChip("ذخیره فایل") { saveCurrent() })
        saveRow.addView(actionChip("حذف فایل") { deleteCurrent() }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = Ui.dp(ctx, 8f) }
        })
        body.addView(saveRow)

        // agent
        body.addView(Ui.label(ctx, "دستور به ایجنت کدنویسی").apply {
            setPadding(0, Ui.dp(ctx, 16f), 0, 0)
        })
        val taskRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        taskInput = EditText(ctx).apply {
            hint = "مثلاً: یک پایتون برای خواندن CSV و رسم نمودار بنویس"
            setHintTextColor(Ui.TEXT3)
            setTextColor(Ui.TEXT)
            textSize = 13.5f
            maxLines = 3
            background = Ui.round(Ui.CARD, 12f, ctx, Ui.LINE, 1f)
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        taskRow.addView(taskInput)
        runBtn = Ui.tv(ctx, "اجرا", 13.5f, 0xFFFFFFFF.toInt(), bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 16f), Ui.dp(ctx, 14f), Ui.dp(ctx, 16f), Ui.dp(ctx, 14f))
            background = Ui.round(Ui.CORAL, 12f, ctx)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = Ui.dp(ctx, 8f) }
            setOnClickListener { runAgent() }
        }
        taskRow.addView(runBtn)
        body.addView(taskRow)

        // log
        body.addView(Ui.label(ctx, "کنسول ایجنت").apply { setPadding(0, Ui.dp(ctx, 14f), 0, 0) })
        logBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.round(0xE6081114.toInt(), 12f, ctx, Ui.LINE, 1f)
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
        }
        logBox.addView(Ui.tv(ctx, "آماده است. دستور بدهید تا فایل‌ها را بسازد یا ویرایش کند.", 12.5f, Ui.TEXT3))
        body.addView(logBox)

        view = root
        refreshList()
    }

    private fun actionChip(text: String, onClick: () -> Unit): TextView =
        Ui.tv(ctx, text, 12.5f, Ui.CORAL, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 7f), Ui.dp(ctx, 12f), Ui.dp(ctx, 7f))
            background = Ui.round(Ui.CARD, 999f, ctx, Ui.CORAL, 1f)
            setOnClickListener { onClick() }
        }

    // ---------- files ----------

    private fun refreshList() {
        listBox.removeAllViews()
        val files = Store.listFiles(Store.codeRoot(ctx))
        if (files.isEmpty()) {
            listBox.addView(Ui.tv(ctx, "پروژه خالی است — فایل بسازید یا به ایجنت دستور دهید.", 12.5f, Ui.TEXT3))
            return
        }
        for (f in files) {
            val rel = f.relativeTo(Store.codeRoot(ctx)).path
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.round(Ui.CARD, 10f, ctx, Ui.LINE, 1f)
                setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 9f), Ui.dp(ctx, 12f), Ui.dp(ctx, 9f))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = Ui.dp(ctx, 6f) }
                isClickable = true
                setOnClickListener { openFile(f) }
            }
            row.addView(Ui.tv(ctx, "📄", 14f, Ui.TEXT))
            row.addView(Ui.tv(ctx, rel, 13f, Ui.TEXT).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setPadding(Ui.dp(ctx, 8f), 0, 0, 0)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            row.addView(Ui.tv(ctx, Store.fmtSize(f.length()), 10.5f, Ui.TEXT3))
            listBox.addView(row)
        }
    }

    private fun openFile(f: File) {
        current = f
        fileName.text = f.name + "  ·  " + Store.fmtSize(f.length())
        editor.setText(if (f.length() < 200_000) f.readText(Charsets.UTF_8) else "«فایل بزرگ است»")
    }

    private fun saveCurrent() {
        val f = current
        if (f == null) { Ui.toast(ctx, "اول فایل را انتخاب کنید"); return }
        f.writeText(editor.text.toString(), Charsets.UTF_8)
        Ui.toast(ctx, "ذخیره شد ✓")
        refreshList()
    }

    private fun newFile() {
        val input = EditText(ctx).apply {
            hint = "نام فایل (مثلاً main.py)"
            setHintTextColor(Ui.TEXT3)
            setTextColor(Ui.TEXT)
        }
        AlertDialog.Builder(ctx)
            .setTitle("فایل جدید")
            .setView(input)
            .setPositiveButton("ایجاد") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) return@setPositiveButton
                val f = File(Store.codeRoot(ctx), name.replace(Regex("""[^\w.\-]"""), "_"))
                if (!f.exists()) f.writeText("", Charsets.UTF_8)
                refreshList()
                openFile(f)
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun deleteCurrent() {
        val f = current ?: return
        AlertDialog.Builder(ctx)
            .setTitle("حذف فایل")
            .setMessage("«${f.name}» حذف شود؟")
            .setPositiveButton("حذف") { _, _ ->
                f.delete()
                current = null
                editor.setText("")
                fileName.text = "(فایلی انتخاب نشده)"
                refreshList()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun newProject() {
        AlertDialog.Builder(ctx)
            .setTitle("پروژه جدید")
            .setMessage("کل پروژه کد پاک شود؟")
            .setPositiveButton("پاک کن") { _, _ ->
                val root = Store.codeRoot(ctx)
                Store.listFiles(root).forEach { it.delete() }
                current = null
                editor.setText("")
                fileName.text = "(فایلی انتخاب نشده)"
                refreshList()
                log("پروژه جدید ساخته شد.")
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun exportZip() {
        val files = Store.listFiles(Store.codeRoot(ctx))
        if (files.isEmpty()) { Ui.toast(ctx, "پروژه خالی است"); return }
        val map = LinkedHashMap<String, ByteArray>()
        for (f in files) map[f.relativeTo(Store.codeRoot(ctx)).path] = f.readBytes()
        val zip = Docs.zipFiles(map)
        val out = Store.saveBytes(Store.mediaRoot(ctx), "project_" + System.currentTimeMillis() + ".zip", zip)
        Ui.toast(ctx, "ZIP ساخته شد: ${out.name}")
        Share.shareFile(ctx, out)
    }

    // ---------- agent ----------

    private fun runAgent() {
        if (agentRunning) { cancelled = true; return }
        val task = taskInput.text.toString().trim()
        if (task.isEmpty()) { Ui.toast(ctx, "دستور را بنویسید"); return }
        agentRunning = true
        cancelled = false
        runBtn.text = "توقف"
        runBtn.background = Ui.round(Ui.RED, 12f, ctx)
        logBox.removeAllViews()
        log("▶ شروع ایجنت…")
        taskInput.setText("")

        Thread {
            val system = CODE_SYSTEM + "\n\n" + Store.activeSkillsText(ctx)
            val messages = JSONArray().put(
                org.json.JSONObject().put("role", "user").put("content", task)
            )
            Agent.run(
                ctx, Store.baseUrl(ctx), Store.apiKey(ctx), Store.model(ctx),
                system, messages, "code", Store.codeRoot(ctx),
                object : Agent.Listener {
                    override fun onLog(line: String) { ui.post { log(line) } }
                    override fun onAssistant(text: String) { ui.post { log("🤖 " + text.take(400)) } }
                    override fun onDone(finalText: String) {
                        ui.post {
                            log("✔ تمام شد.\n" + finalText.take(1500))
                            agentRunning = false
                            runBtn.text = "اجرا"
                            runBtn.background = Ui.round(Ui.CORAL, 12f, ctx)
                            refreshList()
                            current?.let { openFile(it) }
                            taskInput.setText("")
                        }
                    }
                    override fun onError(msg: String) {
                        ui.post {
                            log("✖ $msg")
                            agentRunning = false
                            runBtn.text = "اجرا"
                            runBtn.background = Ui.round(Ui.CORAL, 12f, ctx)
                        }
                    }
                },
                cancelled = { cancelled }
            )
        }.start()
    }

    private fun log(line: String) {
        if (logBox.childCount == 1 && (logBox.getChildAt(0) as? TextView)?.text?.startsWith("آماده") == true) {
            logBox.removeAllViews()
        }
        logBox.addView(Ui.tv(ctx, line, 12f, if (line.startsWith("✖")) Ui.RED else if (line.startsWith("✔")) Ui.GREEN else 0xFFB9CFD4.toInt()).apply {
            setPadding(0, Ui.dp(ctx, 3f), 0, Ui.dp(ctx, 3f))
        })
        // keep log bounded
        while (logBox.childCount > 80) logBox.removeViewAt(0)
    }

    fun onVisible() {
        refreshList()
    }

    companion object {
        val CODE_SYSTEM = """
تو «GLM Code» هستی؛ مهندس ارشد نرم‌افزار داخل اپلیکیشن Malibu AI.
قوانین:
- قبل از نوشتن، ساختار پروژه را با list_files ببین.
- کد را در write_file کامل و قابل اجرا بنویس (نه تکه‌تکه).
- برای تغییر فایل موجود اول read_file بزن.
- زبان و سبک را از دستور کاربر بگیر؛ اگر نگفت، پایتون یا کاتلین را ترجیح بده.
- کامنت و راهنمای اجرا به فارسی اضافه کن.
- در پایان خلاصهٔ فایل‌های ساخته/ویرایش‌شده را فهرست کن.
"""
    }
}
