package tech.malibu.assistant

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

/** Theme colors, dimension helpers and small widget factories (no AndroidX). */
object Ui {
    const val BG = 0xFF0B1418.toInt()
    const val BG2 = 0xFF101C22.toInt()
    const val CARD = 0xFF16262E.toInt()
    const val CARD2 = 0xFF1B2E38.toInt()
    const val TEAL = 0xFF143A45.toInt()
    const val TEAL2 = 0xFF1E5A6B.toInt()
    const val CORAL = 0xFFF76B57.toInt()
    const val TEXT = 0xFFEAF3F4.toInt()
    const val TEXT2 = 0xFF8FA8AF.toInt()
    const val TEXT3 = 0xFF5F757D.toInt()
    const val GREEN = 0xFF3DDC97.toInt()
    const val AMBER = 0xFFFFB454.toInt()
    const val RED = 0xFFFF6B6B.toInt()
    const val LINE = 0xFF22343C.toInt()

    fun dp(ctx: Context, v: Float): Int =
        (v * ctx.resources.displayMetrics.density + 0.5f).toInt()

    fun sp(ctx: Context, v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, ctx.resources.displayMetrics)

    fun round(color: Int, radiusDp: Float, ctx: Context, strokeColor: Int = 0, strokeDp: Float = 0f): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = dp(ctx, radiusDp).toFloat().toFloat()
        d.setColor(color)
        if (strokeDp > 0) {
            d.setStroke(dp(ctx, strokeDp), strokeColor)
        }
        return d
    }

    fun statusBar(act: Activity, color: Int) {
        act.window.statusBarColor = color
        act.window.navigationBarColor = color
    }

    fun vStack(ctx: Context): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

    fun hStack(ctx: Context): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

    fun tv(
        ctx: Context,
        text: CharSequence,
        sizeSp: Float,
        color: Int,
        bold: Boolean = false
    ): TextView = TextView(ctx).apply {
        setText(text)
        textSize = sizeSp
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        includeFontPadding = false
    }

    fun card(ctx: Context, padDp: Float = 16f): LinearLayout =
        vStack(ctx).apply {
            setPadding(dp(ctx, padDp), dp(ctx, padDp), dp(ctx, padDp), dp(ctx, padDp))
            background = round(CARD, 16f, ctx, LINE, 1f)
        }

    /** Loads a drawable by generated resource name. */
    fun icon(ctx: Context, name: String): android.graphics.drawable.Drawable? {
        val id = ctx.resources.getIdentifier(name, "drawable", ctx.packageName)
        return if (id != 0) ctx.resources.getDrawable(id) else null
    }

    fun toast(ctx: Context, msg: String) {
        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
    }

    /** 0123456789 -> ۰۱۲۳۴۵۶۷۸۹ */
    fun fa(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            sb.append(if (ch in '0'..'9') ('۰'.code + (ch - '0')) else ch)
        }
        return sb.toString()
    }

    fun faNum(n: Long): String = fa(String.format(Locale.US, "%,d", n))

    fun msToClock(totalMs: Long): String {
        var s = totalMs / 1000
        if (s < 0) s = 0
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, sec)
    }

    /** Multi-stop gradient rounded rect. */
    fun grad(
        ctx: Context,
        colors: IntArray,
        radiusDp: Float,
        orientation: android.graphics.drawable.GradientDrawable.Orientation =
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR
    ): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable(orientation, colors).apply {
            cornerRadius = dp(ctx, radiusDp).toFloat()
        }

    /** Brand avatar: coral-gradient rounded square with ✦. */
    fun brandAvatar(ctx: Context, sizeDp: Float): TextView {
        val size = dp(ctx, sizeDp)
        return TextView(ctx).apply {
            text = "✦"
            textSize = sizeDp * 0.52f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            includeFontPadding = false
            background = grad(
                ctx,
                intArrayOf(0xFFF9856B.toInt(), 0xFFE05B45.toInt()),
                sizeDp * 0.30f
            )
            layoutParams = LinearLayout.LayoutParams(size, size)
        }
    }

    fun divider(ctx: Context): View =
        View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 1f)
            ).apply { topMargin = dp(ctx, 12f); bottomMargin = dp(ctx, 12f) }
            setBackgroundColor(LINE)
        }

    fun label(ctx: Context, text: String): TextView =
        tv(ctx, text, 12f, TEXT2, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(ctx, 6f) }
        }

    fun hint(tv: TextView, text: String) {
        tv.hint = text
        tv.setHintTextColor(TEXT3)
    }
}
