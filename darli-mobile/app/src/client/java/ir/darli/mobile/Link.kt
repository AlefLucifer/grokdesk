package ir.darli.mobile

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * دو راهی که یک بستهٔ TUN می‌تواند از آن عبور کند:
 *  - از گره (VLESS/Trojan روی WebSocket)
 *  - مستقیم (آدرس‌های خصوصی/LAN — تا دسترسی به پرینتر، پنل روی رایانه و … نشکند)
 *
 * رابط عمداً «جریان بایت» است نه سوکت: بالاتر (TunStack) نباید بداند پشت سر چه
 * بوده؛ فقط بخواند، بنویسد و ببندد.
 */
interface Stream {
    /** دادهٔ بعدی را می‌گیرد؛ `null` یعنی تمام شده. */
    fun read(): ByteArray?

    fun write(bytes: ByteArray): Boolean

    fun close()
}

/** لینک فعال: یا گره، یا مستقیم. یک متد برای TCP و یک متد برای UDP. */
interface Link {
    fun openTcp(host: String, port: Int, timeoutMs: Int): Stream
    fun openUdp(host: String, port: Int, timeoutMs: Int): Stream
    fun close()
    val label: String
}

/** گرهٔ واقعی: هر اتصال یک WebSocket تازه (همان چیزی که سرور دارلی انتظار دارد) */
class NodeLink(private val node: Node, private val insecure: Boolean, private val protect: (Socket) -> Unit) : Link {
    override val label: String get() = node.name

    override fun openTcp(host: String, port: Int, timeoutMs: Int): Stream {
        val tunnel = Tunnel.open(node, host, port, udp = false, timeoutMs = timeoutMs, insecure = insecure, protect = protect)
        return WsStream(tunnel)
    }

    override fun openUdp(host: String, port: Int, timeoutMs: Int): Stream {
        val tunnel = Tunnel.open(node, host, port, udp = true, timeoutMs = timeoutMs, insecure = insecure, protect = protect)
        return WsStream(tunnel)
    }

    override fun close() {
        // تونل‌ها خودشان بسته می‌شوند؛ اینجا چیزی برای آزاد کردن نیست
    }
}

private class WsStream(private val tunnel: Tunnel) : Stream {
    override fun read(): ByteArray? = tunnel.read()
    override fun write(bytes: ByteArray): Boolean = tunnel.write(bytes)
    override fun close() = tunnel.close()
}

/** سوکت خام برای مقصد‌های محلی (LAN) — همان protect لازم است تا به TUN برنگردد */
class DirectLink(private val protect: (Socket) -> Unit, private val protectUdp: (DatagramSocket) -> Unit) : Link {
    override val label = "مستقیم"

    override fun openTcp(host: String, port: Int, timeoutMs: Int): Stream {
        val socket = Socket()
        socket.tcpNoDelay = true
        protect(socket)
        try {
            socket.connect(InetSocketAddress(host, port), timeoutMs)
        } catch (error: Exception) {
            try {
                socket.close()
            } catch (ignored: Exception) {
            }
            throw error
        }
        return SocketStream(socket)
    }

    override fun openUdp(host: String, port: Int, timeoutMs: Int): Stream {
        val socket = DatagramSocket()
        protectUdp(socket)
        socket.soTimeout = timeoutMs
        socket.connect(InetSocketAddress(host, port))
        return DatagramStream(socket)
    }

    override fun close() {}
}

private class SocketStream(private val socket: Socket) : Stream {
    private val buffer = ByteArray(16384)

    override fun read(): ByteArray? {
        return try {
            val input = socket.getInputStream()
            val count = input.read(buffer)
            if (count < 0) null else buffer.copyOf(count)
        } catch (error: Exception) {
            null
        }
    }

    override fun write(bytes: ByteArray): Boolean = try {
        socket.getOutputStream().write(bytes)
        socket.getOutputStream().flush()
        true
    } catch (error: Exception) {
        false
    }

    override fun close() {
        try {
            socket.close()
        } catch (ignored: Exception) {
        }
    }
}

private class DatagramStream(private val socket: DatagramSocket) : Stream {
    private val buffer = ByteArray(65535)

    override fun read(): ByteArray? = try {
        val packet = DatagramPacket(buffer, buffer.size)
        socket.receive(packet)
        if (packet.length == 0) ByteArray(0) else packet.data.copyOfRange(packet.offset, packet.offset + packet.length)
    } catch (error: SocketTimeoutException) {
        ByteArray(0)      // مهلت تمام شد اما جریان زنده است
    } catch (error: Exception) {
        null
    }

    override fun write(bytes: ByteArray): Boolean = try {
        socket.send(DatagramPacket(bytes, bytes.size))
        true
    } catch (error: Exception) {
        false
    }

    override fun close() {
        try {
            socket.close()
        } catch (ignored: Exception) {
        }
    }
}

/**
 * بازکردن تونل با چند بار تلاش روی چند گره (همان «سوییچ خودکار» که در
 * `darli-client` روی دسکتاپ هست، اینجا در سطح اتصال).
 */
class LinkPool(
    private val nodes: List<Node>,
    private val startAt: Int,
    private val insecure: Boolean,
    private val protect: (Socket) -> Unit,
    private val direct: DirectLink,
    private val bypassPrivate: Boolean,
    private val onSwitch: (String, Int) -> Unit
) {
    private var index = startAt.coerceIn(0, if (nodes.isEmpty()) 0 else nodes.size - 1)
    private var attempts = 0

    fun current(): Node? = nodes.getOrNull(index)

    /** گرهٔ فعال را عوض می‌کند (انتخاب دستی کاربر) */
    fun select(position: Int) {
        if (nodes.isNotEmpty()) index = position.coerceIn(0, nodes.size - 1)
    }

    fun close() {
        // جریانات هر اتصال جدا بسته می‌شوند؛ اینجا فقط منطق مشترک است
    }

    /** گرهٔ بعدی را انتخاب می‌کند؛ false یعنی همهٔ گره‌ها امتحان شده‌اند */
    fun failover(): Boolean {
        attempts++
        onSwitch(current()?.name ?: "-", attempts)
        if (nodes.size <= 1) return false
        index = (index + 1) % nodes.size
        return true
    }

    /**
     * مسیر یک اتصال:
     * آدرس خصوصی + حالت «LAN آزاد» → مستقیم؛ در غیر این صورت از گره.
     */
    fun open(address: String, port: Int, udp: Boolean, timeoutMs: Int): Stream {
        val numeric = Packet.parse(address)
        if (bypassPrivate && numeric != 0L && Packet.isPrivate(numeric)) {
            return if (udp) direct.openUdp(address, port, timeoutMs) else direct.openTcp(address, port, timeoutMs)
        }
        val node = current() ?: throw IllegalStateException("هیچ کانفیگی اضافه نشده است")
        val link: Link = NodeLink(node, insecure, protect)
        return try {
            if (udp) link.openUdp(address, port, timeoutMs) else link.openTcp(address, port, timeoutMs)
        } catch (error: Exception) {
            link.close()
            throw error
        }
    }

}

/** خلاصهٔ یک جریان برای لاگ: «tcp 142.250.0.1:443» */
fun describeStream(host: String, port: Int, protocol: Int): String =
    (if (protocol == Packet.PROTO_UDP) "udp " else "tcp ") + host + ":" + port
