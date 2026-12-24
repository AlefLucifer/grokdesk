package tech.malibu.assistant

import android.content.Context
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.method.LinkMovementMethod
import android.text.style.CharacterStyle
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.HorizontalScrollView

/**
 * Lightweight markdown renderer: fenced code blocks, headings, bullet lines,
 * bold / italic / inline-code. Renders into a vertical LinearLayout so it can be
 * re-rendered cheaply while a response streams in.
 */
object Markdown {

    private val INLINE_CODE = Regex("`([^`\\n]+)`")
    private val BOLD = Regex("\\*\\*([^*\\n]+)\\*\\*")
    private val ITALIC = Regex("(?<!\\*)\\*([^*\\n]+)\\*(?!\\*)")

    fun render(ctx: Context, text: String, into: LinearLayout, codeBg: Int) {
        into.removeAllViews()
        if (text.isEmpty()) return

        val parts = splitFences(text)
        for (part in parts) {
            if (part.first) {
                into.addView(codeBlock(ctx, part.second, codeBg))
            } else {
                renderText(ctx, part.second, into, codeBg)
            }
        }
    }

    /** Returns list of (isCode, content). */
    private fun splitFences(text: String): List<Pair<Boolean, String>> {
        val out = mutableListOf<Pair<Boolean, String>>()
        val re = Regex("```[a-zA-Z0-9_+-]*\\n?([\\s\\S]*?)(?:```|$)")
        var idx = 0
        while (idx < text.length) {
            val m = re.find(text, idx)
            if (m == null) {
                out.add(false to text.substring(idx))
                break
            }
            if (m.range.first > idx) {
                out.add(false to text.substring(idx, m.range.first))
            }
            out.add(true to (m.groupValues[1].trimEnd('\n')))
            idx = m.range.last + 1
        }
        return out.filter { it.second.isNotEmpty() || it.first }
    }

    private fun codeBlock(ctx: Context, code: String, bg: Int): LinearLayout {
        val scroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = Ui.dp(ctx, 6f)
                bottomMargin = Ui.dp(ctx, 6f)
            }
        }
        val tv = TextView(ctx).apply {
            setText(code)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(Typeface.MONOSPACE)
            setTextColor(0xFFD7E7EA.toInt())
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
            background = Ui.round(bg, 10f, ctx)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        scroll.addView(tv)
        val wrap = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        wrap.addView(scroll)
        return wrap
    }

    private fun renderText(ctx: Context, chunk: String, into: LinearLayout, codeBg: Int) {
        val lines = chunk.split('\n')
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            when {
                trimmed.isEmpty() -> {
                    i++
                    continue
                }
                trimmed.startsWith("### ") || trimmed.startsWith("#### ") -> {
                    into.addView(paragraph(ctx, inline(trimmed.trimStart('#').trim()), 15f, true, 0xFF7FE3F0.toInt()))
                    i++
                }
                trimmed.startsWith("## ") || trimmed.startsWith("# ") -> {
                    into.addView(paragraph(ctx, inline(trimmed.trimStart('#').trim()), 16.5f, true, 0xFF9BEFF5.toInt()))
                    i++
                }
                trimmed.startsWith("> ") -> {
                    val sb = StringBuilder()
                    while (i < lines.size && lines[i].trim().startsWith("> ")) {
                        sb.append(lines[i].trim().substring(2)).append('\n')
                        i++
                    }
                    val v = paragraph(ctx, inline(sb.toString().trim()), 13.5f, false, 0xFFB9CFD4.toInt())
                    v.setPadding(Ui.dp(ctx, 10f), 0, 0, 0)
                    v.background = Ui.round(Ui.TEAL, 8f, ctx).apply {
                        // left accent bar
                        setStroke(Ui.dp(ctx, 2f), Ui.CORAL)
                    }
                    into.addView(v)
                }
                isBullet(trimmed) -> {
                    val sb = StringBuilder()
                    while (i < lines.size && isBullet(lines[i].trim())) {
                        val t = lines[i].trim().trimStart('-', '*', '•', ' ').trim()
                        sb.append("• ").append(t).append('\n')
                        i++
                    }
                    into.addView(paragraph(ctx, inline(sb.toString().trim()), 14f, false, Ui.TEXT))
                }
                trimmed.startsWith("---") || trimmed.startsWith("***") -> {
                    into.addView(Ui.divider(ctx))
                    i++
                }
                else -> {
                    // gather a paragraph of plain lines
                    val sb = StringBuilder()
                    var first = true
                    while (i < lines.size) {
                        val t = lines[i]
                        val tt = t.trim()
                        if (tt.isEmpty() || tt.startsWith("#") || tt.startsWith(">") ||
                            tt.startsWith("```") || isBullet(tt) || tt.startsWith("---")
                        ) break
                        if (!first) sb.append('\n')
                        sb.append(t)
                        first = false
                        i++
                    }
                    into.addView(paragraph(ctx, inline(sb.toString()), 14f, false, Ui.TEXT))
                }
            }
        }
    }

    private fun isBullet(line: String): Boolean =
        line.startsWith("- ") || line.startsWith("* ") || line.startsWith("• ")

    private fun paragraph(
        ctx: Context,
        text: CharSequence,
        sizeSp: Float,
        bold: Boolean,
        color: Int
    ): TextView = TextView(ctx).apply {
        setText(text)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.START
        includeFontPadding = false
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = Ui.dp(ctx, 3f)
            bottomMargin = Ui.dp(ctx, 3f)
        }
        movementMethod = LinkMovementMethod.getInstance()
    }

    /** Inline **bold**, *italic*, `code` and links. */
    fun inline(raw: String): SpannableStringBuilder {
        val sb = SpannableStringBuilder(raw)
        applyRegex(sb, BOLD) {
            arrayOf<CharacterStyle>(
                StyleSpan(Typeface.BOLD),
                ForegroundColorSpan(0xFFFFFFFF.toInt())
            )
        }
        applyRegex(sb, ITALIC) { StyleSpan(Typeface.ITALIC) }
        applyRegex(sb, INLINE_CODE) {
            arrayOf<CharacterStyle>(
                TypefaceSpan("monospace"),
                ForegroundColorSpan(0xFFFFB454.toInt())
            )
        }
        applyRegex(sb, INLINE_CODE) { android.text.style.BackgroundColorSpan(0xFF0D171B.toInt()) }
        return sb
    }

    private fun applyRegex(
        sb: SpannableStringBuilder,
        re: Regex,
        styles: (MatchResult) -> Any
    ) {
        // collect matches first to avoid concurrent modification
        val matches = re.findAll(sb.toString()).toList()
        for (m in matches.asReversed()) {
            val start = m.range.first
            val end = m.range.last + 1
            if (start >= end || end > sb.length) continue
            val s = styles(m)
            when (s) {
                is Array<*> -> for (one in s) {
                    if (one is CharacterStyle) sb.setSpan(one, start, end, 0)
                }
                is CharacterStyle -> sb.setSpan(s, start, end, 0)
            }
        }
    }

    // ================= v2 =================

    /** A rendered chat message body. */
    interface Message {
        val body: String
    }

    /** Callbacks for actions attached to rendered messages. */
    interface MessageView {
        fun send(text: String)
        fun ask(text: String)
        fun onLongPress(text: String)
    }

    /**
     * Full render: markdown + long-press menu + optional action chips + accent stroke.
     * Safe to call repeatedly while streaming.
     */
    fun render(
        ctx: Context,
        text: String,
        into: LinearLayout,
        codeBg: Int,
        view: MessageView?,
        actions: List<Pair<String, () -> Unit>>,
        accent: Int?,
        msg: Any?
    ) {
        render(ctx, text, into, codeBg)
        if (accent != null) {
            (into.background as? android.graphics.drawable.GradientDrawable)
                ?.setStroke(Ui.dp(ctx, 1.5f), accent)
        }
        if (view != null) {
            into.setOnLongClickListener {
                view.onLongPress(text)
                true
            }
        }
        if (actions.isNotEmpty()) {
            val row = android.widget.LinearLayout(ctx).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                setPadding(0, Ui.dp(ctx, 8f), 0, 0)
            }
            for ((label, fn) in actions) {
                val chip = android.widget.TextView(ctx).apply {
                    setText(label)
                    textSize = 11.5f
                    setTextColor(0xFFFFFFFF.toInt())
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setPadding(Ui.dp(ctx, 10f), Ui.dp(ctx, 6f), Ui.dp(ctx, 10f), Ui.dp(ctx, 6f))
                    background = Ui.round(Ui.CARD, 999f, ctx, Ui.CORAL, 1f)
                    setOnClickListener { fn() }
                }
                row.addView(chip, android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = Ui.dp(ctx, 6f) })
            }
            into.addView(row)
        }
    }
}
