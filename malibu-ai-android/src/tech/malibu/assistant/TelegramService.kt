package tech.malibu.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import org.json.JSONArray
import org.json.JSONObject

/**
 * Telegram bridge: long-polls getUpdates and replies with the model — runs as a
 * foreground service so it keeps working while the app is in the background.
 */
class TelegramService : Service() {

    @Volatile private var running = false
    private var worker: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop") {
            running = false
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }
        if (running) return START_STICKY
        running = true
        startForegroundCompat()
        worker = Thread {
            loop()
        }.apply { isDaemon = true; start() }
        return START_STICKY
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(CHANNEL, "پل تلگرام", NotificationManager.IMPORTANCE_LOW)
            ch.description = "پاسخ خودکار مدل به پیام‌های تلگرام"
            nm.createNotificationChannel(ch)
        }
        val stopIntent = Intent(this, TelegramService::class.java).setAction("stop")
        val stopPi = PendingIntent.getService(
            this, 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val open = Intent(this, MainActivity::class.java)
        val openPi = PendingIntent.getActivity(
            this, 2, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26)
            Notification.Builder(this, CHANNEL)
        else
            Notification.Builder(this)
        val notif = builder
            .setContentTitle("Malibu AI · پل تلگرام فعال")
            .setContentText("در حال پاسخ به پیام‌ها با هوش مصنوعی…")
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentIntent(openPi)
            .addAction(Notification.Action.Builder(null, "توقف", stopPi).build())
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(101, notif, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(101, notif)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= 24) stopForeground(true) else @Suppress("DEPRECATION") stopForeground(true)
    }

    private fun loop() {
        var offset = 0L
        val base = "https://api.telegram.org"
        while (running) {
            try {
                val conn = Store.findConnector(this, "telegram") ?: break
                val cfg = conn.optJSONObject("config") ?: break
                val token = cfg.optString("botToken")
                if (token.isBlank()) break

                val r = Web.request(
                    "GET",
                    "$base/bot$token/getUpdates?offset=$offset&timeout=30&allowed_updates=%5B%22message%22%5D",
                    connectTimeout = 20_000, readTimeout = 45_000
                )
                if (r.code != 200) {
                    Thread.sleep(5000); continue
                }
                val o = JSONObject(r.text())
                if (!o.optBoolean("ok", false)) { Thread.sleep(5000); continue }
                val results = o.optJSONArray("result") ?: JSONArray()
                val onlyChat = cfg.optString("chatId")
                for (i in 0 until results.length()) {
                    if (!running) break
                    val upd = results.optJSONObject(i) ?: continue
                    offset = upd.optLong("id", offset) + 1
                    val msg = upd.optJSONObject("message") ?: continue
                    val text = msg.optString("text")
                    if (text.isBlank()) continue
                    val chatId = msg.optJSONObject("chat")?.optString("id") ?: continue
                    if (onlyChat.isNotBlank() && onlyChat != chatId) continue
                    if (text.startsWith("/start")) {
                        send(token, chatId, "سلام! من Malibu AI هستم 🤖\nهر سوالی بفرستید تا با مدل هوش مصنوعی پاسخ بدهم.")
                        continue
                    }
                    // answer with the model
                    val system = Store.systemPrompt(this) + "\n\n" + Store.activeSkillsText(this)
                    var answer = ""
                    try {
                        answer = Api.askSync(
                            Store.baseUrl(this), Store.apiKey(this), Store.model(this),
                            system, text, Store.temperature(this).toDouble(), 2048
                        )
                    } catch (e: Exception) {
                        answer = "⚠️ خطا: " + (e.message ?: "اتصال ناموفق")
                    }
                    if (answer.isBlank()) answer = "(پاسخ خالی)"
                    // Telegram messages max 4096 chars
                    val chunks = chunkText(answer, 4000)
                    for (c in chunks) send(token, chatId, c)
                }
            } catch (_: InterruptedException) {
                break
            } catch (_: Exception) {
                try { Thread.sleep(4000) } catch (_: Exception) { break }
            }
        }
        running = false
    }

    private fun chunkText(s: String, size: Int): List<String> {
        if (s.length <= size) return listOf(s)
        val out = mutableListOf<String>()
        var i = 0
        while (i < s.length) {
            val end = (i + size).coerceAtMost(s.length)
            out.add(s.substring(i, end))
            i = end
        }
        return out
    }

    private fun send(token: String, chatId: String, text: String) {
        try {
            val body = JSONObject().put("chat_id", chatId).put("text", text).toString()
            Web.postJson("https://api.telegram.org/bot$token/sendMessage", null, body)
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "tg_bridge"
        @Volatile var isRunning = false
    }
}
