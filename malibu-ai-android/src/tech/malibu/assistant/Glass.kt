package tech.malibu.assistant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.Gravity
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Glassmorphism + aurora animated background helpers. */
object Glass {

    /** Animated aurora background — slowly drifting colored glows. */
    fun aurora(ctx: Context): AuroraView = AuroraView(ctx)

    fun card(ctx: Context, padDp: Float = 16f): LinearLayout =
        Ui.vStack(ctx).apply {
            setPadding(Ui.dp(ctx, padDp), Ui.dp(ctx, padDp), Ui.dp(ctx, padDp), Ui.dp(ctx, padDp))
            background = Ui.round(0xB316262E.toInt(), 18f, ctx, 0x33FFFFFF, 1f)
            elevation = Ui.dp(ctx, 6f).toFloat()
        }

    fun chip(ctx: Context, text: String, accent: Boolean = false): TextView =
        Ui.tv(ctx, text, 12.5f, if (accent) 0xFFFFFFFF.toInt() else Ui.TEXT, bold = accent).apply {
            gravity = android.view.Gravity.CENTER
            setPadding(Ui.dp(ctx, 13f), Ui.dp(ctx, 8f), Ui.dp(ctx, 13f), Ui.dp(ctx, 8f))
            background = Ui.round(
                if (accent) Ui.CORAL else 0x2EFFFFFF, 999f, ctx,
                if (accent) Ui.CORAL else 0x44FFFFFF, 1f
            )
        }

    /** Pop-in animation for newly added views. */
    /** Chat bubble container; adds itself to [list] (with avatar for assistant) and returns the bubble. */
    fun chatBubble(ctx: Context, list: LinearLayout, role: String): LinearLayout {
        val bubble = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 10f), Ui.dp(ctx, 14f), Ui.dp(ctx, 10f))
            minimumWidth = Ui.dp(ctx, 56f)
            when (role) {
                "user" -> background = Ui.grad(
                    ctx,
                    intArrayOf(0xFFF9856B.toInt(), 0xFFD8553F.toInt()),
                    18f,
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR
                )
                "agent" -> {
                    background = Ui.round(0xF03A2E1A.toInt(), 18f, ctx, 0xFFD9A441.toInt(), 1.5f)
                }
                else -> background = Ui.round(0xE61A2C35.toInt(), 18f, ctx, 0x33FFFFFF, 1f)
            }
        }

        if (role == "user") {
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = Ui.dp(ctx, 5f)
            lp.bottomMargin = Ui.dp(ctx, 5f)
            lp.gravity = Gravity.END
            bubble.layoutParams = lp
            list.addView(bubble)
            return bubble
        }

        // assistant / agent: avatar + bubble row
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = Ui.dp(ctx, 5f)
                bottomMargin = Ui.dp(ctx, 5f)
            }
        }
        val avatar = TextView(ctx).apply {
            text = if (role == "agent") "⚡" else "✦"
            textSize = 11f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            includeFontPadding = false
            background = Ui.grad(
                ctx,
                if (role == "agent") intArrayOf(0xFFE0A63C.toInt(), 0xFFB9801E.toInt())
                else intArrayOf(0xFFF9856B.toInt(), 0xFFE05B45.toInt()),
                999f
            )
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 26f), Ui.dp(ctx, 26f))
        }
        row.addView(avatar)
        val blp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = Ui.dp(ctx, 8f); rightMargin = Ui.dp(ctx, 44f) }
        bubble.layoutParams = blp
        row.addView(bubble)
        list.addView(row)
        return bubble
    }

    fun popIn(v: View) {
        v.alpha = 0f
        v.scaleX = 0.92f
        v.scaleY = 0.92f
        v.animate().alpha(1f).scaleX(1f).scaleY(1f)
            .setDuration(260).setInterpolator(OvershootInterpolator(1.15f)).start()
    }

    /** Subtle press feedback. */
    fun pressEffect(v: View) {
        v.setOnTouchListener { view, event ->
            when (event.action) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start()
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                    if (event.action == android.view.MotionEvent.ACTION_UP) view.performClick()
                }
            }
            false
        }
    }

    /** Fade+slide screen transition. */
    fun transitionTo(show: View, hide: View) {
        hide.visibility = android.view.View.GONE
        show.visibility = android.view.View.VISIBLE
        show.alpha = 0f
        show.translationY = 18f
        show.animate().alpha(1f).translationY(0f).setDuration(220).start()
    }

    class AuroraView(ctx: Context) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var t = 0f
        private val colors1 = intArrayOf(0x551E5A6B, 0x001E5A6B)
        private val colors2 = intArrayOf(0x44F76B57, 0x00F76B57)
        private val colors3 = intArrayOf(0x332DD4A6, 0x002DD4A6)
        private val running = object : Runnable {
            override fun run() {
                t += 0.008f
                invalidate()
                postDelayed(this, 40)
            }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            postDelayed(running, 40)
        }

        override fun onDetachedFromWindow() {
            removeCallbacks(running)
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(0xFF0B1418.toInt())
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0 || h <= 0) return

            val x1 = w * (0.25f + 0.18f * kotlin.math.sin(t))
            val y1 = h * (0.22f + 0.12f * kotlin.math.cos(t * 0.8f))
            paint.shader = RadialGradient(x1, y1, w * 0.55f, colors1, null, Shader.TileMode.CLAMP)
            canvas.drawCircle(x1, y1, w * 0.55f, paint)

            val x2 = w * (0.78f + 0.14f * kotlin.math.cos(t * 0.7f))
            val y2 = h * (0.62f + 0.15f * kotlin.math.sin(t * 0.9f))
            paint.shader = RadialGradient(x2, y2, w * 0.48f, colors2, null, Shader.TileMode.CLAMP)
            canvas.drawCircle(x2, y2, w * 0.48f, paint)

            val x3 = w * (0.5f + 0.3f * kotlin.math.sin(t * 0.5f + 1.7f))
            val y3 = h * (0.88f + 0.08f * kotlin.math.cos(t * 0.6f))
            paint.shader = RadialGradient(x3, y3, w * 0.5f, colors3, null, Shader.TileMode.CLAMP)
            canvas.drawCircle(x3, y3, w * 0.5f, paint)

            paint.shader = null
        }
    }

    fun bigIcon(ctx: Context, name: String, sizeDp: Float): ImageView =
        ImageView(ctx).apply {
            Ui.icon(ctx, name)?.let { setImageDrawable(it) }
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, sizeDp), Ui.dp(ctx, sizeDp))
        }

    fun sectionTitle(ctx: Context, text: String): TextView =
        Ui.tv(ctx, text, 15f, 0xFF9BEFF5.toInt(), bold = true).apply {
            setPadding(0, Ui.dp(ctx, 18f), 0, Ui.dp(ctx, 8f))
        }
}
