package ir.darli.mobile

import java.net.Socket
import java.security.MessageDigest

/**
 * تونل روی WebSocket: سرصفحهٔ VLESS/Trojan و سپس ردوبدلِ بایت خام.
 *
 * چیدمان بایت‌ها عیناً از `darli-panel/packages/darli-client/src/tunnel.ts` آمده
 * (و همان چیزی است که `worker-core/src/protocols/{vless,trojan}.ts` می‌خواند):
 *
 *   VLESS  : 00 | uuid(16) | addonsLen(1) | cmd(1) | port(2) | atyp|addr
 *   Trojan : sha224hex(pw)(56) | CRLF | cmd(1) | atyp|addr|port(2) | CRLF
 *
 * ⚠️ دو تلهٔ کلاسیک همین‌جا هست: در VLESS پورت **پیش از** آدرس می‌آید و نوعِ
 * دامنه ۲ است؛ در Trojan پورت **پس از** آدرس می‌آید و نوعِ دامنه ۳. یک رقم
 * اشتباه یعنی سرور «协议头非法» می‌دهد و اتصال بی‌صدا بسته می‌شود.
 */
class Tunnel private constructor(
    private val ws: Ws,
    private var pending: ByteArray,
    private var pendingAt: Int
) {

    /** پیام بعدی را می‌گیرد؛ `null` یعنی تونل بسته شده. */
    fun read(): ByteArray? {
        if (pendingAt < pending.size) {
            val slice = pending.copyOfRange(pendingAt, pending.size)
            pendingAt = pending.size
            return slice
        }
        return ws.read()
    }

    fun write(bytes: ByteArray): Boolean = ws.send(bytes)

    fun close() = ws.close()

    companion object {
        const val COMMAND_TCP = 1
        const val COMMAND_VLESS_UDP = 2
        const val COMMAND_TROJAN_UDP = 3

        /**
         * @param udp true برای_associate (بستهٔ اول آدرس را حمل می‌کند و هر پیام
         *              بعدی یک دیتاگرام است)
         */
        fun open(
            node: Node,
            targetHost: String,
            targetPort: Int,
            udp: Boolean,
            timeoutMs: Int,
            insecure: Boolean,
            protect: (Socket) -> Unit
        ): Tunnel {
            val transport = node.network.lowercase()
            if (transport != "ws" && transport != "websocket") {
                throw IllegalArgumentException("ترانسپورت «${node.network}» پشتیبانی نمی‌شود (فقط WebSocket)")
            }
            if (node.protocol != "vless" && node.protocol != "trojan") {
                throw IllegalArgumentException("پروتکل «${node.protocol}» پشتیبانی نمی‌شود")
            }
            val useTls = node.security != "none" && node.security.isNotEmpty()
            val ws = Ws.connect(
                server = node.server,
                port = node.port,
                path = if (node.path.isBlank()) "/" else node.path,
                tls = useTls,
                sni = if (node.sni.isNotBlank()) node.sni else if (node.host.isNotBlank()) node.host else node.server,
                hostHeader = node.host,
                insecure = insecure,
                timeoutMs = timeoutMs,
                extraHeaders = emptyMap(),
                protect = protect
            )

            val header = if (node.protocol == "trojan") {
                trojanHeader(node.credential, targetHost, targetPort, if (udp) COMMAND_TROJAN_UDP else COMMAND_TCP)
            } else {
                vlessHeader(node.credential, targetHost, targetPort, if (udp) COMMAND_VLESS_UDP else COMMAND_TCP)
            }
            ws.send(header)

            // VLESS یک سرصفحهٔ پاسخ می‌فرستد (نسخه + وضعیت + طول پیام). نخواندنش
            // یعنی آن بایت‌ها به‌عndata به برنامه می‌رسند: HTTP خراب، TLS شکست‌خورده.
            var pending = ByteArray(0)
            if (node.protocol == "vless") {
                val reply = ws.read() ?: throw IllegalStateException("تونل بسته شد (بدون پاسخ گره)")
                if (reply.size >= 2 && (reply[1].toInt() and 0xff) != 0) {
                    val textLen = if (reply.size >= 3) reply[2].toInt() and 0xff else 0
                    val message = if (textLen > 0 && reply.size >= 3 + textLen) {
                        String(reply, 3, textLen, Charsets.UTF_8)
                    } else {
                        ""
                    }
                    ws.close()
                    throw IllegalStateException("گره رد کرد (وضعیت ${reply[1].toInt() and 0xff}" + (if (message.isEmpty()) ")" else ": $message)"))
                }
                val consumed = 2 + 1 + (if (reply.size >= 3) reply[2].toInt() and 0xff else 0)
                if (reply.size > consumed) {
                    pending = reply.copyOfRange(consumed, reply.size)
                }
            } else {
                // Trojan سه بایت پاسخ می‌دهد: 0x01 + CRLF (یا 0x00 + CRLF برای رد)
                val reply = ws.read()
                if (reply == null) throw IllegalStateException("تونل بسته شد (بدون پاسخ گره)")
                val first = reply[0].toInt() and 0xff
                if (first != 0x01) {
                    ws.close()
                    throw IllegalStateException("رمز گره رد شد (پاسخ $first)")
                }
                if (reply.size > 3) pending = reply.copyOfRange(3, reply.size)
            }
            return Tunnel(ws, pending, 0)
        }

        fun vlessHeader(uuid: String, host: String, port: Int, command: Int): ByteArray {
            val bytes = uuidBytes(uuid) ?: throw IllegalArgumentException("UUID نامعتبر است")
            val address = addressBody(host, true)
            if (address.isEmpty()) throw IllegalArgumentException("آدرس قابل‌کدگذاری نیست: $host")
            val parts = ArrayList<Byte>(24 + address.size)
            parts.add(0x00)
            for (b in bytes) parts.add(b)
            parts.add(0x00)                  // Addons خالی (بی flow، بی Mux)
            parts.add(command.toByte())
            parts.add(((port shr 8) and 0xff).toByte())
            parts.add((port and 0xff).toByte())
            for (b in address) parts.add(b)
            return ByteArray(parts.size) { parts[it]!! }
        }

        fun trojanHeader(password: String, host: String, port: Int, command: Int): ByteArray {
            val address = addressBody(host, false) + byteArrayOf(((port shr 8) and 0xff).toByte(), (port and 0xff).toByte())
            if (address.isEmpty()) throw IllegalArgumentException("آدرس قابل‌کدگذاری نیست: $host")
            val hash = sha224Hex(password)
            val head = (hash + "\r\n").toByteArray(Charsets.ISO_8859_1)
            val tail = "\r\n".toByteArray(Charsets.ISO_8859_1)
            val out = ByteArray(head.size + 1 + address.size + tail.size)
            var at = 0
            System.arraycopy(head, 0, out, at, head.size); at += head.size
            out[at++] = command.toByte()
            System.arraycopy(address, 0, out, at, address.size); at += address.size
            System.arraycopy(tail, 0, out, at, tail.size)
            return out
        }

        /** "نوع آدرس + آدرس"؛ در VLESS دامنه ۲ و IPv6 سه، در Trojan دامنه ۳ و IPv6 دو */
        private fun addressBody(host: String, vlessStyle: Boolean): ByteArray {
            if (isIpv4(host)) {
                val parts = host.split(".").map { it.toInt() }
                return byteArrayOf(1) + ByteArray(4) { parts[it].toByte() }
            }
            if (host.contains(":")) {
                val bytes = ipv6Bytes(host) ?: return ByteArray(0)
                return byteArrayOf((if (vlessStyle) 3 else 2).toByte()) + bytes
            }
            val name = host.toByteArray(Charsets.UTF_8)
            if (name.isEmpty() || name.size > 255) return ByteArray(0)
            return byteArrayOf((if (vlessStyle) 2 else 3).toByte(), name.size.toByte()) + name
        }

        private fun isIpv4(value: String): Boolean {
            val parts = value.split(".")
            if (parts.size != 4) return false
            return parts.all { it.isNotEmpty() && it.length <= 3 && it.all(Char::isDigit) && it.toInt() <= 255 }
        }

        private fun ipv6Bytes(input: String): ByteArray? {
            val clean = input.removePrefix("[").removeSuffix("]").lowercase()
            if (!clean.contains(":") || !clean.matches(Regex("^[0-9a-f:.]+$"))) return null
            val double = clean.indexOf("::")
            val headPart: List<String>
            val tailPart: List<String>
            if (double >= 0) {
                headPart = clean.substring(0, double).split(":").filter { it.isNotEmpty() }
                tailPart = clean.substring(double + 2).split(":").filter { it.isNotEmpty() }
            } else {
                headPart = clean.split(":")
                tailPart = emptyList()
            }
            val groups = ArrayList<Int>(8)
            if (!expand(headPart, groups)) return null
            if (double >= 0) {
                val missing = 8 - headPart.size - tailPart.size
                if (missing < 0) return null
                repeat(missing) { groups.add(0) }
                if (!expand(tailPart, groups)) return null
            }
            if (groups.size != 8) return null
            val out = ByteArray(16)
            groups.forEachIndexed { index, value ->
                out[index * 2] = ((value shr 8) and 0xff).toByte()
                out[index * 2 + 1] = (value and 0xff).toByte()
            }
            return out
        }

        private fun expand(parts: List<String>, into: ArrayList<Int>): Boolean {
            for (part in parts) {
                if (part.isEmpty() || part.length > 4) return false
                if (!part.matches(Regex("^[0-9a-f]{1,4}$"))) return false
                into.add(Integer.parseInt(part, 16))
            }
            return true
        }

        private fun uuidBytes(uuid: String): ByteArray? {
            val clean = uuid.replace("-", "").trim().lowercase()
            if (!clean.matches(Regex("^[0-9a-f]{32}$"))) return null
            val out = ByteArray(16)
            for (i in 0 until 16) out[i] = Integer.parseInt(clean.substring(i * 2, i * 2 + 2), 16).toByte()
            return out
        }

        private fun sha224Hex(value: String): String {
            val digest = MessageDigest.getInstance("SHA-224").digest(value.toByteArray(Charsets.UTF_8))
            val builder = StringBuilder(digest.size * 2)
            for (b in digest) {
                val v = b.toInt() and 0xff
                builder.append(HEX[v shr 4]).append(HEX[v and 0x0f])
            }
            return builder.toString()
        }

        private val HEX = "0123456789abcdef".toCharArray()
    }
}
