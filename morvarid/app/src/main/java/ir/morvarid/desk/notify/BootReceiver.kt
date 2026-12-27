package ir.morvarid.desk.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ir.morvarid.desk.MorvaridApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Brings the watcher back after a reboot. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return
        val container = (context.applicationContext as? MorvaridApp)?.container ?: return
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val s = container.settings.flow.first()
            if (s.scoutEnabled && s.autoStart) ScoutService.start(context)
        }
    }
}
