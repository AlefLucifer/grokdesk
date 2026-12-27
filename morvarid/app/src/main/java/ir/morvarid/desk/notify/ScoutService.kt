package ir.morvarid.desk.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import ir.morvarid.desk.AppContainer
import ir.morvarid.desk.MorvaridApp
import ir.morvarid.desk.R
import ir.morvarid.desk.data.repo.CrmRepository
import ir.morvarid.desk.data.seed.Seeder
import ir.morvarid.desk.scrape.ScrapeEngine
import ir.morvarid.desk.ui.theme.Format
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The 5-minute heartbeat. A foreground service keeps it alive while the screen is on;
 * [ReminderReceiver] re-arms an exact alarm after every run, reboot and app update.
 */
/** DataStore is suspend-only, but onStartCommand is not; park on a worker thread. */
private fun <T> blockingFirst(block: suspend () -> T): T =
    kotlinx.coroutines.runBlocking { block() }

class ScoutService : android.app.Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var container: AppContainer
    private lateinit var engine: ScrapeEngine

    override fun onCreate() {
        super.onCreate()
        container = (application as MorvaridApp).container
        engine = ScrapeEngine(
            context = this,
            settings = container.settings,
            areaRepository = container.areaRepository,
            listingRepository = container.listingRepository,
            notifier = container.notifier
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val running = blockingFirst { container.settings.flow.first().scoutEnabled }
        startForeground(
            Notifier.SERVICE_ID,
            container.notifier.serviceNotification(
                "پایش ${Format.count(5)} دقیقه‌ای فعال است", running
            )
        )
        if (!running) {
            stopSelf()
            return START_NOT_STICKY
        }
        scope.launch {
            try {
                val report = engine.runOnce()
                Log.i(
                    TAG,
                    "scan done: fetched=${report.fetched} added=${report.added} " +
                        "errors=${report.errors} in ${report.durationMs}ms"
                )
                container.notifier.serviceNotification(
                    "آخرین اسکن: ${Format.count(report.added)} فایل جدید", true
                ).let { NotificationManagerCompat.from(this@ScoutService).notify(Notifier.SERVICE_ID, it) }
            } catch (e: Exception) {
                Log.w(TAG, "scan failed: ${e.message}")
            } finally {
                ReminderReceiver.scheduleNext(this@ScoutService)
                stopSelf()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?) = null

    companion object {
        private const val TAG = "ScoutService"

        fun start(context: Context) {
            val intent = Intent(context, ScoutService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ScoutService::class.java))
        }
    }
}

/**
 * Re-arms the next scan. WorkManager's 15-minute floor is too coarse for a
 * 5-minute cadence, so the alarm carries the interval and the service is the worker.
 */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as? MorvaridApp)?.container ?: return
        val action = intent.action ?: ""
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            when (action) {
                ACTION_SCAN -> {
                    val enabled = container.settings.flow.first().scoutEnabled
                    if (enabled) ScoutService.start(context)
                }
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_MY_PACKAGE_REPLACED,
                ACTION_REARM -> {
                    val settings = container.settings.flow.first()
                    if (settings.scoutEnabled && settings.autoStart) {
                        ScoutService.start(context)
                    }
                }
                ACTION_REMINDERS -> deliverReminders(context, container)
            }
        }
    }

    private suspend fun deliverReminders(context: Context, container: AppContainer) {
        val now = System.currentTimeMillis()
        val due = container.crmRepository.pendingReminders(now - REMINDER_WINDOW_MS)
        if (due.isEmpty()) return
        val names = due.mapNotNull { r ->
            r.customerId?.let { id -> container.crmRepository.customer(id)?.name }
        }
        val preview = names.ifEmpty { due.map { it.note.ifBlank { "پیگیری" } } }
        container.notifier.notifyFollowUps(due.size, preview)
        due.forEach { container.crmRepository.completeReminder(it.id) }
    }

    companion object {
        const val ACTION_SCAN = "ir.morvarid.desk.action.SCAN"
        const val ACTION_REARM = "ir.morvarid.desk.action.REARM"
        const val ACTION_REMINDERS = "ir.morvarid.desk.action.REMINDERS"
        private const val REMINDER_WINDOW_MS = 24 * 3600 * 1000L

        private fun pending(context: Context, action: String, requestCode: Int): PendingIntent {
            val intent = Intent(context, ReminderReceiver::class.java).setAction(action)
            return PendingIntent.getBroadcast(
                context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        fun scheduleNext(context: Context, intervalMin: Int = 5) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val triggerAt = System.currentTimeMillis() + intervalMin * 60_000L
            runCatching {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending(context, ACTION_SCAN, 41))
            }.onFailure { e -> Log.w("ReminderReceiver", "scan alarm failed: ${e.message}") }
        }

        fun scheduleReminders(context: Context, intervalMin: Int = 5) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val triggerAt = System.currentTimeMillis() + intervalMin * 60_000L
            runCatching {
                am.setInexactRepeating(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime() + intervalMin * 60_000L,
                    intervalMin * 60_000L,
                    pending(context, ACTION_REMINDERS, 42)
                )
            }
        }

        fun cancel(context: Context) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            am.cancel(pending(context, ACTION_SCAN, 41))
            am.cancel(pending(context, ACTION_REMINDERS, 42))
        }
    }
}
