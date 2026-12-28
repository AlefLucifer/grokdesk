package ir.morvarid.desk.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import android.util.Log
import ir.morvarid.desk.MorvaridApp
import ir.morvarid.desk.core.TextNorm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Watches the call state and pops the bubble while the phone is ringing.
 * The bubble is only shown for numbers the CRM knows.
 */
class CallStateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        if (state != TelephonyManager.EXTRA_STATE_RINGING) return

        val raw = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER) ?: return
        val normalized = TextNorm.normalizePhone(raw) ?: raw
        val container = (context.applicationContext as? MorvaridApp)?.container ?: return

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val settings = container.settings.flow.first()
            if (!settings.overlayEnabled) return@launch
            if (!android.provider.Settings.canDrawOverlays(context)) return@launch
            val known = container.crmRepository.customerByPhone(normalized) != null ||
                container.listingRepository.byPhone(normalized).isNotEmpty()
            if (!known) {
                Log.i(TAG, "unregistered number, no bubble")
                return@launch
            }
            CallOverlayService.start(context, normalized)
        }
    }

    companion object {
        private const val TAG = "CallStateReceiver"
    }
}
