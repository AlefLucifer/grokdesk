package ir.darli.mobile

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/**
 * WebSocket خام (RFC 6455) — بدون هیچ وابستگی.
 *
 * این فایل ترجمهٔ مستقیم `darli-panel/packages/darli-client/src/ws.ts` است؛ همان
 * دست‌دادن HTTP، همان فریم‌های ماسک‌شده، همان پینگ/پونگ. دلیلی که دستی نوشته
 * می‌شود این است که دیتاپلین دارلی روی همان WebSocket ساده کار می‌کند و ما می‌خواهیم
 * رفتار گوشی و رایانه از یک منبع بیاید، نه از دو کتابخانهٔ متفاوت.
 */
class Ws private constructor(
    private val socket: Socket,
    private val input: InputStream,
    private val output: OutputStream
) {

    private val writeLock = Any()
    private var closed = false
    private val random = SecureRandom()

    /** یک پیام باینری می‌فرستد (فریم سمت کلاینت باید ماسک‌شده باشد). */
    fun send(payload: ByteArray): Boolean {
        if (payload.isEmpty() || closed) return false
        val frame = encode(payload, OP_BINARY)
        synchronized(writeLock) {
            if (closed) return false
            output.write(frame)
            output.flush()
        }
        return true
    }

    /**
     * پیام بعدی را می‌خواند. `null` یعنی اتصال تمام شده است.
     * پینگ را با پونگ جواب می‌دهد و فریم‌های تکه‌ای را به هم می‌چسباند.
     */
    fun read(): ByteArray? {
        val message = ByteArrayOutputStream()
        while (!closed) {
            val head = readExact(2) ?: return null
            val fin = (head[0].toInt() and 0x80) != 0
            val opcode = head[0].toInt() and 0x0f
            val masked = (head[1].toInt() and 0x80) != 0
            var length = head[1].toInt() and 0x7f
            if (length == 126) {
                val ext = readExact(2) ?: return null
                length = ((ext[0].toInt() and 0xff) shl 8) or (ext[1].toInt() and 0xff)
            } else if (length == 127) {
                val ext = readExact(8) ?: return null
                var total = 0L
                for (b in ext) total = (total shl 8) or (b.toLong() and 0xff)
                if (total > MAX_FRAME_BYTES) return null
                length = total.toInt()
            }
            if (length > MAX_FRAME_BYTES) return null
            var key: ByteArray? = null
            if (masked) {
                key = readExact(4) ?: return null
            }
            val payload = readExact(length) ?: return null
            if (key != null) {
                for (i in payload.indices) payload[i] = (payload[i].toInt() xor key[i and 3].toInt()).toByte()
            }
            when (opcode) {
                OP_CLOSE -> {
                    close()
                    return null
                }
                OP_PING -> trySend(encode(payload, OP_PONG))
                OP_PONG -> { /* نادیده */ }
                else -> {
                    message.write(payload)
                    if (fin) return message.toByteArray()
                }
            }
        }
        return null
    }

    fun close() {
        if (closed) return
        closed = true
        try {
            synchronized(writeLock) { output.write(encode(ByteArray(0), OP_CLOSE)) ; output.flush() }
        } catch (error: Exception) {
            // سوکت از قبل بسته است
        }
        try {
            socket.close()
        } catch (error: Exception) {
            // بی‌اهمیت
        }
    }

    private fun trySend(frame: ByteArray) {
        try {
            synchronized(writeLock) {
                if (!closed) {
                    output.write(frame)
                    output.flush()
                }
            }
        } catch (error: Exception) {
            closed = true
        }
    }

    private fun readExact(count: Int): ByteArray? {
        if (count <= 0) return ByteArray(0)
        val buffer = ByteArray(count)
        var got = 0
        while (got < count) {
            val read = try {
                input.read(buffer, got, count - got)
            } catch (error: Exception) {
                return null
            }
            if (read < 0) return null
            got += read
        }
        return buffer
    }

    private fun encode(payload: ByteArray, opcode: Int): ByteArray {
        val len = payload.size
        val head = ArrayList<ByteArray>(16)
        head.add(byteArrayOf((0x80 or opcode).toByte()))
        val maskBit = 0x80
        when {
            len < 126 -> head.add(byteArrayOf((maskBit or len).toByte()))
            len < 65536 -> {
                head.add(byteArrayOf((maskBit or 126).toByte()))
                head.add(byteArrayOf(((len shr 8) and 0xff).toByte(), (len and 0xff).toByte()))
            }
            else -> {
                head.add(byteArrayOf((maskBit or 127).toByte()))
                val big = ByteArray(8)
                for (i in 0..7) big[7 - i] = ((len.toLong() shr (8 * i)) and 0xff).toByte()
                head.add(big)
            }
        }
        val key = ByteArray(4).also { random.nextBytes(it) }
        head.add(key)
        val masked = ByteArray(len)
        for (i in 0 until len) masked[i] = (payload[i].toInt() xor key[i and 3].toInt()).toByte()
        head.add(masked)

        var size = 0
        for (part in head) size += part.size
        val out = ByteArray(size)
        var offset = 0
        for (part in head) {
            System.arraycopy(part, 0, out, offset, part.size)
            offset += part.size
        }
        return out
    }

    companion object {
        private const val OP_CONT = 0x00
        private const val OP_BINARY = 0x02
        private const val OP_CLOSE = 0x08
        private const val OP_PING = 0x09
        private const val OP_PONG = 0x0a
        private const val MAX_FRAME_BYTES = 16L * 1024L * 1024L
        private const val GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        /**
         * اتصال را باز می‌کند.
         *
         * @param protect تابع VpnService.protect — باید صدا زده شود وگرنه ترافیک خودِ
         *        تونل دوباره وارد TUN می‌افتد و حلقهٔ بی‌پایان درست می‌شود.
         */
        fun connect(
            server: String,
            port: Int,
            path: String,
            tls: Boolean,
            sni: String,
            hostHeader: String,
            insecure: Boolean,
            timeoutMs: Int,
            extraHeaders: Map<String, String>,
            protect: (Socket) -> Unit
        ): Ws {
            val plain = Socket()
            plain.tcpNoDelay = true
            plain.connect(InetSocketAddress(server, port), timeoutMs)
            protect(plain)
            val socket: Socket = if (!tls) plain else wrapTls(plain, server, port, sni, insecure, timeoutMs)

            val keyBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val key = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
            val authority = if (hostHeader.isNotEmpty()) hostHeader else server
            val lines = ArrayList<String>()
            lines.add("GET ${if (path.isEmpty()) "/" else path} HTTP/1.1")
            lines.add("Host: $authority" + if (!tls && port != 80) ":$port" else "")
            lines.add("User-Agent: $USER_AGENT")
            lines.add("Upgrade: websocket")
            lines.add("Connection: Upgrade")
            lines.add("Sec-WebSocket-Key: $key")
            lines.add("Sec-WebSocket-Version: 13")
            for ((name, value) in extraHeaders) {
                if (!name.equals("host", ignoreCase = true)) lines.add("$name: $value")
            }
            val request = (lines.joinToString("\r\n") + "\r\n\r\n").toByteArray(Charsets.UTF_8)

            val output = socket.getOutputStream()
            val input = socket.getInputStream()
            output.write(request)
            output.flush()

            val head = readHandshake(input)
            if (!head.startsWith("HTTP/1.1 101") && !head.startsWith("HTTP/1.0 101")) {
                val status = head.lineSequence().firstOrNull() ?: "پاسخ بی‌سرصفحه"
                socket.close()
                throw IllegalStateException("دست‌دادن WebSocket رد شد: $status")
            }
            val accept = headerValue(head, "sec-websocket-accept")
            val expected = Base64.encodeToString(sha1((key + GUID).toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
            if (accept != null && accept != expected) {
                socket.close()
                throw IllegalStateException("کلید پاسخ WebSocket درست نیست")
            }
            return Ws(socket, input, output)
        }

        private fun wrapTls(
            plain: Socket,
            server: String,
            port: Int,
            sni: String,
            insecure: Boolean,
            timeoutMs: Int
        ): SSLSocket {
            val context = SSLContext.getInstance("TLSv1.2")
            val trust: Array<javax.net.ssl.TrustManager>? = if (insecure) {
                arrayOf<javax.net.ssl.TrustManager>(object : X509TrustManager {
                    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
                    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
                    override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
                })
            } else {
                null
            }
            context.init(null, trust, SecureRandom())
            val factory = context.socketFactory
            // SNI از روی sni (یا خود سرور) گرفته می‌شود؛ این همان چیزی است که
            // گره‌های پشت Cloudflare برای مسیریابی لازم دارند.
            val tlsHost = if (sni.isNotBlank()) sni else server
            val ssl = factory.createSocket(plain, tlsHost, port, true) as SSLSocket
            // ALPN: فقط http/1.1 می‌خواهیم؛ اگر h2 مذاکره شود دست‌دادن WebSocket
            // شکست می‌خورد. روی بعضی APIها این متد نیست، پس با reflection و بی‌ریختن
            // استثنایی که اتصال را می‌بندد.
            try {
                val params = ssl.sslParameters
                val setter = params.javaClass.getMethod("setApplicationProtocols", Array<String>::class.java)
                setter.invoke(params, arrayOf("http/1.1"))
                ssl.sslParameters = params
            } catch (error: Exception) {
                // بعضی ROMها ALPN را نمی‌پذیرند؛ WebSocket روی همان TLS عادی کار می‌کند
            }
            ssl.soTimeout = timeoutMs
            if (insecure) {
                // SSLSocket هاست‌نیم‌وریفایر ندارد (آن مال HttpsURLConnection است).
                // بررسی نام میزبان از طریق endpointIdentificationAlgorithm خاموش می‌شود؛
                // trustManager بالا هم گواهی را رد نمی‌کند.
                try {
                    val params = ssl.sslParameters
                    val setter = params.javaClass.getMethod("setEndpointIdentificationAlgorithm", String::class.java)
                    setter.invoke(params, "")
                    ssl.sslParameters = params
                } catch (error: Exception) {
                    // اگر API پشتیبانی نکرد، همان trustManagerِ پذیرنده کافی است
                }
            }
            ssl.startHandshake()
            return ssl
        }

        private fun readHandshake(input: InputStream): String {
            val buffer = ByteArrayOutputStream()
            var matched = 0
            val tail = byteArrayOf('\r'.code.toByte(), '\n'.code.toByte(), '\r'.code.toByte(), '\n'.code.toByte())
            while (buffer.size() < 16384) {
                val value = input.read()
                if (value < 0) break
                buffer.write(value)
                matched = if (value.toByte() == tail[matched]) matched + 1 else if (value.toByte() == tail[0]) 1 else 0
                if (matched == 4) break
            }
            return String(buffer.toByteArray(), Charsets.ISO_8859_1)
        }

        private fun headerValue(block: String, name: String): String? {
            val wanted = name.lowercase()
            for (line in block.split("\r\n").drop(1)) {
                val colon = line.indexOf(':')
                if (colon < 0) continue
                if (line.substring(0, colon).trim().lowercase() == wanted) return line.substring(colon + 1).trim()
            }
            return null
        }

        private fun sha1(data: ByteArray): ByteArray =
            java.security.MessageDigest.getInstance("SHA-1").digest(data)
    }
}
