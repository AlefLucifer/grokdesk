package ai.arena.darli

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Full-screen crash report (runs in :crash process so it survives the main process death). */
class CrashActivity : Activity() {

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val trace = intent.getStringExtra("trace") ?: "unknown error"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0A0A0B"))
            setPadding(dp(20), dp(28), dp(20), dp(20))
        }
        root.addView(TextView(this).apply {
            text = "⚠️  Darli Ai متوقف شد"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            setTextColor(Color.parseColor("#FF5C7A"))
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "یک خطای غیرمنتظره رخ داده. لطفاً این متن را کپی و برای پشتیبانی بفرست:"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(Color.parseColor("#9A9AA3"))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8); bottomMargin = dp(14)
            }
        })
        root.addView(ScrollView(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.parseColor("#131316"))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.parseColor("#2A2A31"))
            }
            setPadding(dp(12), dp(12), dp(12), dp(12))
            addView(TextView(this@CrashActivity).apply {
                text = trace
                setTextColor(Color.parseColor("#F4F4F6"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.MONOSPACE
            })
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val btns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(14)
            }
            addView(TextView(this@CrashActivity).apply {
                text = "📋  کپی متن خطا"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(Color.WHITE)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                gravity = Gravity.CENTER
                background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#7C5CFF"), Color.parseColor("#22D3EE"))).apply {
                    cornerRadius = dp(14).toFloat()
                }
                setPadding(dp(20), dp(12), dp(20), dp(12))
                setOnClickListener {
                    val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("nova-crash", trace))
                    Toast.makeText(this@CrashActivity, "کپی شد ✓", Toast.LENGTH_SHORT).show()
                }
            })
            addView(View(this@CrashActivity).apply { layoutParams = LinearLayout.LayoutParams(dp(10), 1) })
            addView(TextView(this@CrashActivity).apply {
                text = "بستن"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(Color.parseColor("#9A9AA3"))
                gravity = Gravity.CENTER
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.parseColor("#1B1B20"))
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(1), Color.parseColor("#2A2A31"))
                }
                setPadding(dp(20), dp(12), dp(20), dp(12))
                setOnClickListener { finishAffinity() }
            })
        }
        root.addView(btns)
        setContentView(root)
    }
}
