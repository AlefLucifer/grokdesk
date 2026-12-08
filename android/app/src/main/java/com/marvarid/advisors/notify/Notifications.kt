package com.marvarid.advisors.notify

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import com.marvarid.advisors.MainActivity
import com.marvarid.advisors.R
import com.marvarid.advisors.domain.Listing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Which screen a tapped notification should open. */
enum class OpenKind { LISTING, CUSTOMER }

data class OpenTarget(val kind: OpenKind, val id: String)

/** Holds a deep-link target between the notification tap and the UI. */
object DeepLink {
    private val _pending = MutableStateFlow<OpenTarget?>(null)
    val pending: StateFlow<OpenTarget?> = _pending.asStateFlow()

    fun post(target: OpenTarget) { _pending.value = target }
    fun consume() { _pending.value = null }
}

object Notifications {

    const val CHANNEL_ID = "marvarid_alerts"
    const val EXTRA_KIND = "open_kind"
    const val EXTRA_ID = "open_id"
    const val EXTRA_TITLE = "reminder_title"
    private val VIBRATION = longArrayOf(0, 450, 200, 450, 200, 900)

    /**
     * Creates the high-priority alert channel with the bundled chime and vibration.
     * Android freezes channel sound after creation, so the channel id is versioned
     * through [CHANNEL_ID] and is only ever created with these settings.
     */
    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.alert_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.alert_channel_desc)
            enableVibration(true)
            vibrationPattern = VIBRATION
            enableLights(true)
            setSound(chimeUri(context), audioAttributes())
        }
        manager.createNotificationChannel(channel)
    }

    fun chimeUri(context: Context): Uri =
        Uri.parse("android.resource://${context.packageName}/${R.raw.alert_chime}")

    private fun audioAttributes(): AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    fun notifyPersonalListing(context: Context, listing: Listing) {
        ensureChannel(context)
        val title = "آگهی شخصی جدید"
        val body = listing.title + (listing.priceToman?.let { " — ${it / 1_000_000} میلیون تومان" } ?: "")
        post(context, listing.id.hashCode(), title, body, OpenKind.LISTING, listing.id)
    }

    fun notifyReminder(context: Context, kind: OpenKind, id: String, text: String) {
        ensureChannel(context)
        post(context, ("reminder-$id").hashCode(), "یادآور پیگیری", text, kind, id)
    }

    private fun post(
        context: Context,
        notificationId: Int,
        title: String,
        body: String,
        kind: OpenKind,
        id: String,
    ) {
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_KIND, kind.name)
            putExtra(EXTRA_ID, id)
        }
        val pi = PendingIntent.getActivity(
            context,
            notificationId,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSound(chimeUri(context))
            .setVibrate(VIBRATION)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(notificationId, notification)
    }

    /** Plays the alert chime once so the advisor can verify the sound from settings. */
    fun playTestChime(context: Context) {
        val player = MediaPlayer.create(context, R.raw.alert_chime) ?: return
        player.setOnCompletionListener { it.release() }
        player.start()
    }
}

/** Schedules a reminder for a follow-up time. Uses an exact alarm when allowed, else an inexact one. */
object ReminderScheduler {

    fun schedule(context: Context, kind: OpenKind, id: String, atMillis: Long, text: String) {
        val alarm = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(Notifications.EXTRA_KIND, kind.name)
            putExtra(Notifications.EXTRA_ID, id)
            putExtra(Notifications.EXTRA_TITLE, text)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            ("reminder-$id").hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarm.canScheduleExactAlarms()) {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
        } else {
            alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val kind = runCatching { OpenKind.valueOf(intent.getStringExtra(Notifications.EXTRA_KIND).orEmpty()) }
            .getOrElse { OpenKind.LISTING }
        val id = intent.getStringExtra(Notifications.EXTRA_ID).orEmpty()
        val text = intent.getStringExtra(Notifications.EXTRA_TITLE).orEmpty()
        if (id.isNotEmpty()) Notifications.notifyReminder(context, kind, id, text)
    }
}
