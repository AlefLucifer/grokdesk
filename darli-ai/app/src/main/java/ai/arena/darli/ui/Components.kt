package ai.arena.darli.ui

import android.content.Context
import android.graphics.Typeface
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Reusable UI building blocks. */
object C {

    fun v(c: Context, color: Int = 0): View = View(c).apply { if (color != 0) setBackgroundColor(color) }

    /** Vertical screen container with standard padding. */
    fun screen(c: Context): LinearLayout =
        LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(T.BG)
        }

    fun hpad(c: Context, v: Int): Int = T.dp(c, v)

    fun row(c: Context, gravity: Int = Gravity.CENTER_VERTICAL): LinearLayout =
        LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            this.gravity = gravity
        }

    fun card(c: Context, inner: View, padDp: Int = 16, rdp: Int = 16): FrameLayout =
        FrameLayout(c).apply {
            background = T.rounded(c, T.SURFACE, rdp, 1, T.BORDER)
            setPadding(T.dp(c, padDp), T.dp(c, padDp), T.dp(c, padDp), T.dp(c, padDp))
            addView(inner)
        }

    fun chip(c: Context, text: String, selected: Boolean): TextView =
        TextView(c).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(if (selected) T.TEXT else T.TEXT2)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            background = if (selected) T.rounded(c, T.USER_BUBBLE, 100, 1, T.ACCENT)
            else T.rounded(c, T.SURFACE2, 100, 1, T.BORDER)
            val p = T.dp(c, 12)
            setPadding(p, T.dp(c, 7), p, T.dp(c, 7))
            includeFontPadding = false
        }

    fun primaryBtn(c: Context, text: String): TextView =
        TextView(c).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(T.TEXT)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = T.grad(c, 14)
            gravity = Gravity.CENTER
            val p = T.dp(c, 18)
            setPadding(p, T.dp(c, 13), p, T.dp(c, 13))
            includeFontPadding = false
        }

    fun ghostBtn(c: Context, text: String): TextView =
        TextView(c).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(T.TEXT2)
            background = T.rounded(c, T.SURFACE2, 12, 1, T.BORDER)
            gravity = Gravity.CENTER
            val p = T.dp(c, 16)
            setPadding(p, T.dp(c, 11), p, T.dp(c, 11))
            includeFontPadding = false
        }

    fun listRow(c: Context, icon: String, title: String, subtitle: String? = null, trailing: String = "›"): LinearLayout =
        LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val p = T.dp(c, 14)
            setPadding(p, p, p, p)
            background = T.rounded(c, T.SURFACE, 12, 1, T.BORDER)
            val ic = T.tv(c, icon, 16f, T.ACCENT2)
            addView(ic, LinearLayout.LayoutParams(T.dp(c, 28), LinearLayout.LayoutParams.WRAP_CONTENT))
            val col = LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                addView(T.tv(c, title, 14f, T.TEXT, bold = true))
                if (subtitle != null) addView(T.tv(c, subtitle, 11f, T.TEXT2))
            }
            addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(T.tv(c, trailing, 16f, T.TEXT3))
        }

    fun sectionLabel(c: Context, text: String): TextView =
        T.tv(c, text, 11f, T.TEXT3, bold = true).apply {
            val p = T.dp(c, 4)
            setPadding(p, T.dp(c, 14), p, T.dp(c, 6))
        }

    fun emptyState(c: Context, glyph: String, title: String, desc: String, cta: String? = null): LinearLayout =
        LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val ph = T.dp(c, 24)
            setPadding(ph, T.dp(c, 40), ph, ph)
            addView(TextView(c).apply {
                text = glyph
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 40f)
                gravity = Gravity.CENTER
                background = T.rounded(c, T.SURFACE2, 100, 1, T.BORDER)
                val p = T.dp(c, 18)
                setPadding(p, p, p, p)
            }, LinearLayout.LayoutParams(T.dp(c, 76), T.dp(c, 76)))
            addView(v(c).apply { layoutParams = LinearLayout.LayoutParams(1, T.dp(c, 16)) })
            addView(T.tv(c, title, 17f, T.TEXT, bold = true))
            addView(v(c).apply { layoutParams = LinearLayout.LayoutParams(1, T.dp(c, 8)) })
            addView(T.tv(c, desc, 13f, T.TEXT2).apply {
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(T.dp(c, 300), LinearLayout.LayoutParams.WRAP_CONTENT))
            if (cta != null) {
                addView(v(c).apply { layoutParams = LinearLayout.LayoutParams(1, T.dp(c, 20)) })
                addView(primaryBtn(c, cta))
            }
        }

    fun input(c: Context, hint: String): EditText =
        EditText(c).apply {
            this.hint = hint
            setHintTextColor(T.TEXT3)
            setTextColor(T.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            background = null
            inputType = InputType.TYPE_CLASS_TEXT
            isSingleLine = true
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }

    fun divider(c: Context): View =
        v(c, T.BORDER).apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, T.dp(c, 1)) }

    fun spacer(c: Context, dp: Int): View =
        v(c).apply { layoutParams = LinearLayout.LayoutParams(1, T.dp(c, dp)) }

    fun vspace(c: Context, dp: Int): View =
        v(c).apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, T.dp(c, dp)) }
}
