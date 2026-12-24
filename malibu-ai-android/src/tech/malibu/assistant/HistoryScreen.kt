package tech.malibu.assistant

import android.app.AlertDialog
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Saved conversations list. */
class HistoryScreen(private val act: MainActivity) {

    val view: View
    private val ctx = act
    private lateinit var listBox: LinearLayout
    private lateinit var empty: TextView
    private lateinit var countLabel: TextView

    init {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
        }

        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 14f), Ui.dp(ctx, 14f), Ui.dp(ctx, 10f))
        }
        top.addView(Ui.tv(ctx, "گفتگوها", 18f, Ui.TEXT, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        countLabel = Ui.tv(ctx, "", 12f, Ui.TEXT3)
        top.addView(countLabel)
        root.addView(top)

        val scroll = ScrollView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val inner = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 4f), Ui.dp(ctx, 14f), Ui.dp(ctx, 14f))
        }
        scroll.addView(inner)
        root.addView(scroll)

        empty = Ui.tv(
            ctx,
            "هنوز گفتگویی ذخیره نشده است.\nاز تب «چت» اولین پیام خود را بفرستید.",
            14f, Ui.TEXT2
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(ctx, 60f), 0, 0)
        }
        inner.addView(empty)

        listBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        inner.addView(listBox)

        view = root
    }

    fun onVisible() {
        render()
    }

    private fun render() {
        val chats = Store.loadChats(ctx)
        listBox.removeAllViews()
        countLabel.text = if (chats.isEmpty()) "" else Ui.fa(chats.size.toString()) + " مورد"
        empty.visibility = if (chats.isEmpty()) View.VISIBLE else View.GONE

        for (chat in chats) {
            listBox.addView(row(chat))
        }
    }

    private fun row(chat: Chat): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.round(Ui.CARD, 14f, ctx, Ui.LINE, 1f)
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 12f), Ui.dp(ctx, 14f), Ui.dp(ctx, 12f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = Ui.dp(ctx, 10f) }
            isClickable = true
            setOnClickListener { act.openChatInTab(chat.id) }
            setOnLongClickListener {
                confirmDelete(chat)
                true
            }
        }
        val title = Ui.tv(ctx, chat.title, 14.5f, Ui.TEXT, bold = true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        row.addView(title)

        val userCount = chat.messages.count { it.role == "user" }
        val preview = chat.messages.lastOrNull()?.content?.replace('\n', ' ')?.take(70) ?: ""
        if (preview.isNotEmpty()) {
            row.addView(Ui.tv(ctx, preview, 12.5f, Ui.TEXT2).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, Ui.dp(ctx, 4f), 0, 0)
            })
        }
        row.addView(Ui.tv(
            ctx,
            Ui.fa(Store.fmtTime(chat.updated)) + "  ·  " + Ui.fa(userCount.toString()) + " پیام",
            11f, Ui.TEXT3
        ).apply { setPadding(0, Ui.dp(ctx, 6f), 0, 0) })
        return row
    }

    private fun confirmDelete(chat: Chat) {
        AlertDialog.Builder(ctx)
            .setTitle("حذف گفتگو")
            .setMessage("«${chat.title}» حذف شود؟")
            .setPositiveButton("حذف") { _, _ ->
                Store.deleteChat(ctx, chat.id)
                act.chatScreen.dropIfCurrent(chat.id)
                render()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }
}
