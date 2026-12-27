package ir.morvarid.desk.call

import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.CallLog
import android.telephony.TelephonyManager
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import ir.morvarid.desk.MorvaridApp
import ir.morvarid.desk.R
import ir.morvarid.desk.data.db.CustomerEntity
import ir.morvarid.desk.data.db.ListingEntity
import ir.morvarid.desk.ui.theme.Format
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The incoming-call glassy bubble. It looks the number up in the CRM, then pins a
 * small card to the top of the screen with the name, role and the files they asked
 * about, so the consultant answers already knowing who is calling.
 */
class CallOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var windowManager: WindowManager? = null
    private var card: View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val number = intent?.getStringExtra(EXTRA_NUMBER)
        if (number.isNullOrBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }
        scope.launch {
            val info = lookup(number)
            show(number, info)
            delay(DISMISS_MS)
            hide()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private suspend fun lookup(number: String): CallInfo {
        val container = (application as MorvaridApp).container
        val normalized = ir.morvarid.desk.core.TextNorm.normalizePhone(number) ?: number
        val customer: CustomerEntity? = container.crmRepository.customerByPhone(normalized)
        val listings: List<ListingEntity> =
            if (customer == null) container.listingRepository.byPhone(normalized)
            else container.listingRepository.byPhone(normalized)
        val role = when {
            customer != null -> when (customer.type) {
                "buyer" -> "خریدار"
                "seller" -> "فروشنده"
                else -> "مشتری"
            }
            listings.any { it.isBuyerRequest } -> "خریدار"
            listings.isNotEmpty() -> "فروشنده"
            else -> "شمارهٔ ناشناس"
        }
        val listCount = listings.size
        val areaLine = listings.firstOrNull()?.areaName ?: customer?.areaName ?: ""
        val listingLine = if (listings.isEmpty()) {
            if (customer?.notes?.isNotBlank() == true) customer.notes.take(60) else ""
        } else {
            listings.take(2).joinToString(" · ") {
                listOfNotNull(
                    it.areaName.ifBlank { null },
                    it.priceTotal?.let { p -> Format.compact(p) }
                ).joinToString(" ")
            }
        }
        return CallInfo(
            name = customer?.name ?: "",
            role = role,
            phone = normalized,
            area = areaLine,
            listingLine = listingLine,
            status = customer?.status ?: "",
            count = listCount
        )
    }

    @SuppressLint("InflateParams")
    private fun show(number: String, info: CallInfo) {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm
        hide()

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 96
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bubble_bg)
            setPadding(28, 26, 28, 26)
            elevation = 18f
        }

        val title = TextView(this).apply {
            text = info.name.ifBlank { "تماس از شمارهٔ ثبت‌شده" }
            textSize = 17f
            setTextColor(0xFFE8EEF7.toInt())
            setTypeface(resources.getFont(R.font.vazirmatn_bold))
        }
        val role = TextView(this).apply {
            text = info.role
            textSize = 13f
            setTextColor(0xFF14B8A6.toInt())
            setTypeface(resources.getFont(R.font.vazirmatn_extrabold))
        }
        val line = TextView(this).apply {
            text = buildString {
                if (info.area.isNotBlank()) append(info.area)
                if (info.listingLine.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(info.listingLine)
                }
            }
            textSize = 12f
            setTextColor(0xFF94A3B8.toInt())
            setTypeface(resources.getFont(R.font.vazirmatn_regular))
            maxLines = 2
        }
        val phone = TextView(this).apply {
            text = Format.phone(info.phone)
            textSize = 12f
            setTextColor(0xFFE8C47A.toInt())
            setTypeface(resources.getFont(R.font.vazirmatn_medium))
        }
        val count = TextView(this).apply {
            text = if (info.count > 0) "${Format.count(info.count)} فایل ثبت‌شده" else ""
            textSize = 11f
            setTextColor(0xFF94A3B8.toInt())
            setTypeface(resources.getFont(R.font.vazirmatn_regular))
        }

        root.addView(title)
        root.addView(role)
        if (line.text.isNotBlank()) root.addView(line)
        root.addView(phone)
        if (count.text.isNotBlank()) root.addView(count)

        card = root
        runCatching { wm.addView(root, params) }
            .onFailure { Log.w(TAG, "overlay addView failed: ${it.message}") }
    }

    private fun hide() {
        card?.let { runCatching { windowManager?.removeView(it) } }
        card = null
    }

    override fun onDestroy() {
        hide()
        scope.cancel()
        super.onDestroy()
    }

    data class CallInfo(
        val name: String,
        val role: String,
        val phone: String,
        val area: String,
        val listingLine: String,
        val status: String,
        val count: Int
    )

    companion object {
        private const val TAG = "CallOverlay"
        const val EXTRA_NUMBER = "number"
        private const val DISMISS_MS = 12_000L

        fun start(context: android.content.Context, number: String) {
            val intent = Intent(context, CallOverlayService::class.java).putExtra(EXTRA_NUMBER, number)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }.onFailure { Log.w(TAG, "cannot start overlay: ${it.message}") }
        }
    }
}
