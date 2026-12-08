package com.marvarid.advisors.notify

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.marvarid.advisors.data.Ingest
import com.marvarid.advisors.domain.ListingAnalyzer
import com.marvarid.advisors.domain.ListingSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotificationChannelTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val manager: NotificationManager
        get() = context.getSystemService(NotificationManager::class.java)

    @Test
    fun alertChannelIsHighPriorityWithChimeAndVibration() {
        Notifications.ensureChannel(context)
        val channel = manager.getNotificationChannel(Notifications.CHANNEL_ID)
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel!!.importance)
        assertTrue(channel.shouldVibrate())
        assertEquals(Notifications.chimeUri(context), channel.sound)
    }

    @Test
    fun ensureChannelIsIdempotent() {
        Notifications.ensureChannel(context)
        Notifications.ensureChannel(context)
        assertEquals(1, manager.notificationChannels.count { it.id == Notifications.CHANNEL_ID })
    }

    @Test
    fun personalListingPostsNotificationOnAlertChannel() {
        val analysis = ListingAnalyzer.analyze("", "مالک هستم بدون واسطه، ۹۰ متری، قیمت ۵ میلیارد")
        val listing = Ingest.buildListing(
            id = "L1",
            title = "آگهی تست",
            text = "متن",
            url = null,
            source = ListingSource.FEED,
            fingerprint = "fp",
            analysis = analysis,
            tag = "پایش خودکار",
            now = 0L,
        )
        Notifications.notifyPersonalListing(context, listing)
        val posted = shadowOf(manager).allNotifications
        assertEquals(1, posted.size)
        assertEquals(Notifications.CHANNEL_ID, posted.first().channelId)
        assertNotNull(posted.first().contentIntent)
    }

    @Test
    fun deepLinkCarriesTargetUntilConsumed() {
        DeepLink.post(OpenTarget(OpenKind.CUSTOMER, "c-9"))
        assertEquals("c-9", DeepLink.pending.value?.id)
        DeepLink.consume()
        assertFalse(DeepLink.pending.value != null)
    }
}
