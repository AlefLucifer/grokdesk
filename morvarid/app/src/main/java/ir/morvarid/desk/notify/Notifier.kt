package ir.morvarid.desk.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ir.morvarid.desk.MainActivity
import ir.morvarid.desk.R
import ir.morvarid.desk.data.db.ListingEntity
import ir.morvarid.desk.data.prefs.SettingsStore
import ir.morvarid.desk.data.repo.AreaRepository
import ir.morvarid.desk.scrape.ScrapedListing
import ir.morvarid.desk.ui.theme.Format
import kotlinx.coroutines.flow.first

/**
 * Every sound the app can play lives here, bound to its own channel so the user can
 * tune or silence each one independently from system settings.
 */
class Notifier(
    private val context: Context,
    private val settings: SettingsStore
) {
    private val manager = NotificationManagerCompat.from(context)

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        listOf(
            channel(CH_NEW, "فایل‌های جدید", NotificationManager.IMPORTANCE_HIGH, R.raw.notify_chime),
            channel(CH_REMINDER, "یادآوری پیگیری", NotificationManager.IMPORTANCE_HIGH, R.raw.followup_chime),
            channel(CH_SERVICE, "پایش مروارید", NotificationManager.IMPORTANCE_LOW, null),
            channel(CH_CALL, "تماس‌های شناسایی‌شده", NotificationManager.IMPORTANCE_DEFAULT, null)
        ).forEach { manager.createNotificationChannel(it) }
    }

    private fun channel(id: String, name: String, importance: Int, raw: Int?): NotificationChannel {
        val ch = NotificationChannel(id, name, importance)
        ch.description = when (id) {
            CH_NEW -> "فایل‌های جدید دیوار و شیپور در مناطق پایش‌شده"
            CH_REMINDER -> "زمان پیگیری مشتری رسیده است"
            CH_SERVICE -> "اسکن پس‌زمینهٔ ۵ دقیقه‌ای"
            else -> "تماس از شماره‌ای که در CRM ثبت شده"
        }
        if (raw != null) {
            ch.setSound(
                resourceUri(raw),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
        }
        return ch
    }

    private fun resourceUri(res: Int): Uri =
        Uri.parse("android.resource://${context.packageName}/$res")

    private fun canNotify(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun notifyNewListings(listings: List<ScrapedListing>, areas: AreaRepository) {
        if (listings.isEmpty()) return
        if (!canNotify()) {
            Log.w(TAG, "notification skipped: POST_NOTIFICATIONS not granted")
            return
        }
        val first = listings.first()
        val areaName = runCatching { areas.matchArea(first.title) }?.getOrNull()?.name
        val title = if (listings.size == 1) {
            if (areaName.isNullOrBlank()) "فایل جدید پیدا شد" else "فایل جدید در $areaName"
        } else {
            "${Format.count(listings.size)} فایل جدید"
        }
        val body = if (listings.size == 1) first.title.take(90)
        else listings.take(3).joinToString("، ") { it.title.take(40) }

        manager.notify(
            NEW_BASE,
            build(CH_NEW, title, body, NEW_BASE, R.raw.notify_chime) {
                setStyle(
                    NotificationCompat.BigTextStyle().bigText(
                        listings.take(5).joinToString("\n") { it.title.take(120) }
                    )
                )
            }
        )
    }

    fun notifyNewListingEntity(listing: ListingEntity) {
        if (!canNotify()) return
        val title = if (listing.areaName.isBlank()) "فایل جدید" else "فایل جدید در ${listing.areaName}"
        val price = listing.priceTotal?.let { Format.toman(it) } ?: "قیمت ذکر نشده"
        manager.notify(
            NEW_BASE + (listing.id % 100000).toInt(),
            build(CH_NEW, title, "${listing.title.take(80)} — $price", NEW_BASE + listing.id, R.raw.notify_chime)
        )
    }

    fun notifyFollowUps(count: Int, preview: List<String>) {
        if (count <= 0 || !canNotify()) return
        val title = if (count == 1) "یک پیگیری رسیده است" else "${Format.count(count)} پیگیری رسیده است"
        val body = preview.take(2).joinToString("، ")
        manager.notify(
            REMINDER_BASE,
            build(CH_REMINDER, title, body, REMINDER_BASE, R.raw.followup_chime) {
                setStyle(NotificationCompat.BigTextStyle().bigText(preview.joinToString("\n")))
            }
        )
    }

    fun notifyKnownCall(name: String, role: String, listingLine: String) {
        if (!canNotify()) return
        val title = name.ifBlank { "تماس از شمارهٔ ثبت‌شده" }
        val body = listOf(role, listingLine).filter { it.isNotBlank() }.joinToString(" · ")
        manager.notify(CALL_BASE, build(CH_CALL, title, body, CALL_BASE, null))
    }

    fun serviceNotification(text: String, running: Boolean): Notification =
        build(CH_SERVICE, "پایش مروارید", text, SERVICE_ID, null) {
            setOngoing(running)
            setOnlyAlertOnce(true)
        }

    private fun build(
        channelId: String,
        title: String,
        body: String,
        id: Int,
        sound: Int?,
        extra: NotificationCompat.Builder.() -> NotificationCompat.Builder = {}
    ): Notification {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("from_notification", true)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_scout)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(PendingIntent.getActivity(context, id, intent, flags))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
        sound?.let { builder.setSound(resourceUri(it)) }
        extra(builder)
        return builder.build()
    }

    companion object {
        private const val TAG = "Notifier"
        const val CH_NEW = "morvarid_new"
        const val CH_REMINDER = "morvarid_reminder"
        const val CH_SERVICE = "morvarid_service"
        const val CH_CALL = "morvarid_call"
        const val SERVICE_ID = 4711
        const val NEW_BASE = 1000
        const val REMINDER_BASE = 2000
        const val CALL_BASE = 3000
    }
}
