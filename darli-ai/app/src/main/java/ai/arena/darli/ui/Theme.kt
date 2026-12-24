package ai.arena.darli.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.widget.TextView

/** Darli Ai design tokens — dark, modern, arena-grade. */
object T {
    val BG = Color.parseColor("#0A0A0B")
    val SURFACE = Color.parseColor("#131316")
    val SURFACE2 = Color.parseColor("#1B1B20")
    val SURFACE3 = Color.parseColor("#23232B")
    val BORDER = Color.parseColor("#2A2A31")
    val TEXT = Color.parseColor("#F4F4F6")
    val TEXT2 = Color.parseColor("#9A9AA3")
    val TEXT3 = Color.parseColor("#6B6B75")
    val ACCENT = Color.parseColor("#7C5CFF")
    val ACCENT2 = Color.parseColor("#22D3EE")
    val USER_BUBBLE = Color.parseColor("#1E1B33")
    val CODE_BG = Color.parseColor("#0D0D11")
    val DANGER = Color.parseColor("#FF5C7A")
    val OK = Color.parseColor("#34D399")

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density + 0.5f).toInt()

    fun rounded(c: Context, color: Int, rdp: Int, strokeDp: Int = 0, strokeColor: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(c, rdp).toFloat()
            if (strokeDp > 0) setStroke(dp(c, strokeDp), strokeColor)
        }

    fun pill(c: Context, color: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(c, 100).toFloat()
        }

    fun grad(c: Context, rdp: Int = 14): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(ACCENT, ACCENT2)).apply {
            cornerRadius = dp(c, rdp).toFloat()
        }

    fun circleGrad(c: Context): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(ACCENT, ACCENT2)).apply {
            shape = GradientDrawable.OVAL
        }

    fun tv(c: Context, text: String, sizeSp: Float, color: Int, bold: Boolean = false): TextView =
        TextView(c).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
            includeFontPadding = false
        }

    fun mono(c: Context, text: String, sizeSp: Float, color: Int): TextView =
        TextView(c).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            typeface = Typeface.create("monospace", Typeface.NORMAL)
            includeFontPadding = false
        }
}
