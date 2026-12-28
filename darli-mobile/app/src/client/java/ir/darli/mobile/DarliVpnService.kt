package ir.darli.mobile

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * سرویس VPN دارلی — قلب اپ کلاینت.
 *
 * رابط `android.net.VpnService` را می‌گیرد، یک TUN باز می‌کند و بسته‌ها را به
 * [TunStack] می‌دهد. از API ۳۴ به بعد هم نیازی به foreground service نیست:
 * خودِ سیستم این سرویس را به‌عنوان VPN زنده نگه می‌دارد (با `SERVICE_INTERFACE`
 * به آن bind می‌شود)، پس فقط یک اعلان معمولی برای دیده‌شدن وضعیت می‌گذاریم.
 */
class DarliVpnService : VpnService() {

    private var tun: ParcelFileDescriptor? = null
    private var worker: Thread? = null
    private var stack: TunStack? = null
    private var pool: LinkPool? = null

    override fun onBind(intent: Intent?): IBinder? =
        if (intent != null && intent.action == SERVICE_INTERFACE) super.onBind(intent) else null

    override fun onStartCommand(command: Intent?, flags: Int, startId: Int): Int {
        if (command != null && command.action == ACTION_STOP) {
            shutdown()
            stopSelf()
            return START_NOT_STICKY
        }
        Store.load(this)
        if (ClientState.connected) return START_STICKY
        val nodes = ClientState.nodeList()
        if (nodes.isEmpty()) {
            ClientState.lastError = "هیچ کانفیگی نیست — اول یکی اضافه کنید"
            ClientState.log(ClientState.lastError)
            stopSelf()
            return START_NOT_STICKY
        }
        openTunnel(nodes)
        return START_STICKY
    }

    private fun openTunnel(nodes: List<Node>) {
        val stats = Stats()
        ClientState.stats = stats
        ClientState.running = true
        ClientState.lastError = ""
        ClientState.log("روشن شدن VPN…")

        val builder = Builder()
            .setSession("دارلی")
            .setMtu(1400)
            .addAddress("10.255.0.1", 32)
            .addRoute("0.0.0.0", 0)
            .addDnsServer("8.8.8.8")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // تا لحظهٔ باز شدن تونل، ترافیک بیرون نرود (وگرنه یک لحظه leak می‌شود)
            try {
                builder.setBlocking(true)
            } catch (ignored: Exception) {
            }
        }

        val descriptor = try {
            builder.establish()
        } catch (error: Exception) {
            ClientState.lastError = " نتوانست TUN بسازد: ${error.message}"
            ClientState.log(ClientState.lastError)
            ClientState.running = false
            stopSelf()
            return
        }
        if (descriptor == null) {
            ClientState.lastError = "اجازهٔ VPN داده نشد"
            ClientState.running = false
            stopSelf()
            return
        }

        tun = descriptor
        val direct = DirectLink({ socket -> protect(socket) }, { datagram -> protect(datagram) })
        val linkPool = LinkPool(
            nodes = nodes,
            startAt = ClientState.selected,
            insecure = ClientState.insecure,
            protect = { socket -> protect(socket) },
            direct = direct,
            bypassPrivate = ClientState.bypassPrivate,
            onSwitch = { node, attempts ->
                ClientState.activeName = node
                ClientState.log("گرهٔ بعدی ($attempts بار خطا): $node")
            }
        )
        pool = linkPool
        ClientState.activeName = linkPool.current()?.name ?: nodes[ClientState.selected.coerceIn(0, nodes.size - 1)].name

        val resolver = RouteResolver(linkPool, direct, ClientState.dnsThroughNode)
        val engine = TunStack(
            input = FileInputStream(descriptor.fileDescriptor),
            output = FileOutputStream(descriptor.fileDescriptor),
            stats = stats,
            log = { message -> ClientState.log(message) },
            resolver = { resolver },
            onFailure = { reason ->
                // همان «سوییچ خودکار» که در هستهٔ دسکتاپ هست: خطا → گرهٔ بعدی
                ClientState.lastError = reason
                if (linkPool.failover()) ClientState.log("سوییچ خودکار به گرهٔ بعدی")
            }
        )
        stack = engine
        ClientState.connected = true
        showNotification()

        val thread = Thread({
            try {
                engine.run()
            } catch (error: Exception) {
                ClientState.log("تونل خوابید: ${error.message}")
            }
            // حلقهٔ TUN تمام شده → یا کاربر قطع کرده یا رابط بسته شده
            ClientState.connected = false
            ClientState.running = false
            closeDescriptor()
            stopSelf()
        }, "darli-vpn")
        thread.isDaemon = true
        worker = thread
        thread.start()
    }

    private fun closeDescriptor() {
        val descriptor = tun ?: return
        tun = null
        try {
            descriptor.close()
        } catch (ignored: Exception) {
        }
    }

    private fun shutdown() {
        ClientState.connected = false
        ClientState.running = false
        stack?.stop()
        pool?.close()
        closeDescriptor()
        worker = null
        ClientState.log("VPN قطع شد")
        notifyManager().cancel(NOTIFICATION_ID)
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    // ---- اعلان -------------------------------------------------------------

    private fun showNotification() {
        val manager = notifyManager()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "دارلی", NotificationManager.IMPORTANCE_LOW)
            channel.setShowBadge(false)
            manager.createNotificationChannel(channel)
        }
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, DarliVpnService::class.java).setAction(ACTION_STOP),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notification = builder
            .setContentTitle(getString(R.string.app_name))
            .setContentText("VPN روشن است · ${ClientState.activeName}")
            .setSmallIcon(R.drawable.ic_launcher)
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, getString(R.string.vpn_stop), stop).build())
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun notifyManager(): NotificationManager =
        getSystemService(NOTIFICATION_SERVICE) as NotificationManager

    companion object {
        const val ACTION_STOP = "ir.darli.mobile.action.STOP"
        private const val CHANNEL_ID = "darli-vpn"
        private const val NOTIFICATION_ID = 4201
    }
}
