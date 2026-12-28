package ir.darli.mobile

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * دریافت اشتراک با دستکمترین چیزها: HttpURLConnection، سقف ۲ مگابایت،
 * سه بار چرخش دوباره. چرا دستی؟ چون نمی‌خواهیم برای یک GET به OkHttp/Retrofit
 * وابسته شویم — همان دلیلی که WebSocket را هم خام نوشتیم.
 */
object Http {
    private const val LIMIT = 2 * 1024 * 1024

    fun get(address: String): String {
        var current = address
        repeat(4) {
            val connection = URL(current).openConnection() as HttpURLConnection
            connection.connectTimeout = 12000
            connection.readTimeout = 20000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("User-Agent", "Darli-Client/1.2 (Android)")
            connection.setRequestProperty("Accept", "*/*")
            val code = connection.responseCode
            try {
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location") ?: throw IllegalStateException("بدون آدرس مقصد")
                    current = if (location.startsWith("http")) location else URL(URL(current), location).toString()
                    return@repeat
                }
                if (code < 200 || code > 299) {
                    throw IllegalStateException("پاسخ سرور: $code")
                }
                val input = connection.inputStream
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16384)
                while (out.size() < LIMIT) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                }
                input.close()
                return String(out.toByteArray(), Charsets.UTF_8)
            } finally {
                connection.disconnect()
            }
        }
        throw IllegalStateException("چرخش‌های دوبارهٔ بی‌پایان")
    }
}
