package ir.darli.mobile

import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** شمارنده‌ها برای نوار وضعیت (UI از همین‌جا می‌خواند) */
class Stats {
    @Volatile
    var up = 0L

    @Volatile
    var down = 0L

    val sessions = AtomicInteger(0)
}

/**
 * tun2socks کوچک: بسته‌های TUN را به تونل‌های VLESS/Trojan وصل می‌کند.
 *
 * ## چرا این‌قدر کد؟
 *
 * اندروید روی TUN یک **جریان بستهٔ IP** می‌دهد، نه جریان TCP. پس باید خودمان
 * سه‌دستی TCP را شبیه‌سازی کنیم: SYN را ببینیم، تونل باز کنیم، SYN-ACK بدهیم،
 * شمارهٔ توالی دو طرف را دنبال کنیم، و دادهٔ دانلود را در بسته‌هایی با seq/ack
 * درست به برنامه برگردانیم. این همان کاری است که tun2socks انجام می‌دهد؛ اینجا
 * ساده‌سازی‌شده است (بازپخش مجدد را به پشتهٔ TCP خود گوشی واگذار می‌کند) ولی
 * برای HTTP/TLS/QUIC کافی است.
 *
 * ## دو قانون که اگر رعایت نشود اپ «وصل می‌شود ولی هیچ‌چیز باز نمی‌کند»
 *
 *  1. آدرس‌های خصوصی **مستقیم** می‌روند (سوکت protect‌شده) تا LAN و پنل روی
 *     رایانه پشت VPN خفه نشوند.
 *  2. هر سوکت بالادست باید `protect()` شود، وگرنه ترافیک خودِ تونل دوباره وارد
 *     TUN می‌افتد و حلقه بی‌پایان می‌شود.
 *
 * ## بسته‌های خروجی
 *
 * بسته‌ای که به گوشی می‌نویسیم باید **از طرف مقصد** بیاید: src = آدرس سرورِ
 * درخواست، dst = آدرس TUN گوشی. اگر این دو جا عوض شوند، پشتهٔ TCP گوشی همه را
 * دور می‌ریزد و علامت ظاهری‌اش «وصل است ولی سایت باز نمی‌شود» است.
 */
class TunStack(
    private val input: FileInputStream,
    private val output: FileOutputStream,
    private val stats: Stats,
    private val log: (String) -> Unit,
    private val resolver: () -> RouteResolver,
    private val onFailure: (String) -> Unit
) {

    @Volatile
    private var stopped = false

    private val tunLock = Any()
    private val nextIpId = AtomicInteger(1)

    private val tcpFlows = ConcurrentHashMap<String, TcpFlow>()
    private val udpFlows = ConcurrentHashMap<String, UdpFlow>()

    fun stop() {
        stopped = true
        for (flow in tcpFlows.values) flow.hardClose()
        for (flow in udpFlows.values) flow.close()
        tcpFlows.clear()
        udpFlows.clear()
    }

    /** حلقهٔ اصلی: هر خواندن یک بستهٔ IP کامل است. */
    fun run() {
        val buffer = ByteArray(65535)
        janitor()
        while (!stopped) {
            val size = try {
                input.read(buffer)
            } catch (error: Exception) {
                break
            }
            if (size <= 0) continue
            try {
                dispatch(buffer.copyOf(size), size)
            } catch (error: Exception) {
                // یک بستهٔ عجیب نباید کل VPN را بخواباند
            }
        }
        stop()
    }

    private fun dispatch(packet: ByteArray, size: Int) {
        val ihl = Packet.ipHeaderLength(packet, size)
        if (ihl == 0) return
        val protocol = Packet.protocol(packet)
        if (protocol != Packet.PROTO_TCP && protocol != Packet.PROTO_UDP) return
        val total = Packet.ipTotalLength(packet, size)
        if (total < ihl + 8) return
        val dst = Packet.dstIp(packet)
        val src = Packet.srcIp(packet)

        if (protocol == Packet.PROTO_UDP) handleUdp(packet, total, ihl, src, dst)
        else {
            val tcpHeader = Packet.tcpHeaderLength(packet, ihl)
            if (tcpHeader >= 20 && ihl + tcpHeader <= total) handleTcp(packet, total, ihl, tcpHeader, src, dst)
        }
    }

    // ---- TCP ---------------------------------------------------------------

    private fun handleTcp(packet: ByteArray, size: Int, at: Int, tcpHeader: Int, src: Long, dst: Long) {
        val srcPort = Packet.srcPort(packet, at)
        val dstPort = Packet.dstPort(packet, at)
        val flags = Packet.tcpFlags(packet, at)
        val seq = Packet.tcpSeq(packet, at)
        val ack = Packet.tcpAck(packet, at)
        val window = ((packet[at + 14].toInt() and 0xff) shl 8) or (packet[at + 15].toInt() and 0xff)
        val bodyFrom = at + tcpHeader
        val body = if (bodyFrom < size) packet.copyOfRange(bodyFrom, size) else ByteArray(0)
        val key = "$src/$dst/$srcPort/$dstPort"

        if ((flags and Packet.SYN) != 0 && (flags and Packet.ACK) == 0) {
            if (tcpFlows.containsKey(key)) return
            val flow = TcpFlow(key, src, dst, srcPort, dstPort, Packet.format(dst))
            tcpFlows[key] = flow
            flow.start(seq, body, window)
            return
        }

        val flow = tcpFlows[key] ?: return
        flow.clientAck(ack, window)
        if ((flags and Packet.RST) != 0) {
            flow.hardClose()
            return
        }
        if (body.isNotEmpty()) flow.clientData(seq, body)
        if ((flags and Packet.FIN) != 0) flow.clientFin(seq)
    }

    private inner class TcpFlow(
        private val key: String,
        private val clientIp: Long,
        private val serverIp: Long,
        private val clientPort: Int,
        private val serverPort: Int,
        private val target: String
    ) {
        private val queue = LinkedBlockingQueue<Segment>(64)
        private val sendLock = Any()

        @Volatile
        private var expect = 0L

        @Volatile
        private var outSeq = 0L

        @Volatile
        private var acked = 0L

        @Volatile
        private var window = 65535

        @Volatile
        private var stream: Stream? = null

        @Volatile
        private var finished = false

        init {
            stats.sessions.incrementAndGet()
        }

        fun start(synSeq: Long, earlyBody: ByteArray, clientWindow: Int) {
            expect = Packet.wrap32(synSeq + 1)
            window = if (clientWindow > 0) clientWindow else 65535
            Thread({ supervisor(earlyBody) }, "darli-tcp-$key").apply { isDaemon = true }.start()
        }

        /** گره را باز می‌کند و دو خواننده را راه می‌اندازد؛ خطا = RST به برنامه */
        private fun supervisor(earlyBody: ByteArray) {
            outSeq = Packet.wrap32((Math.random() * 4000000000.0).toLong() + 1L)
            val opened: Stream = try {
                resolver().open(target, serverPort, false, 12000)
            } catch (error: Exception) {
                val message = error.message ?: "خطا"
                log("$message · $target:$serverPort")
                safeClose(if (finished) null else stream)
                close()
                sendRst()
                try {
                    onFailure(message)
                } catch (ignored: Exception) {
                }
                return
            }
            if (finished) {
                safeClose(opened)
                return
            }
            stream = opened
            acked = expect
            // SYN-ACK: یک شمارهٔ توالی مصرف می‌کند
            sendPacket(Packet.buildTcp(serverIp, clientIp, serverPort, clientPort, outSeq, expect, Packet.SYN or Packet.ACK, windowOf(), ByteArray(0), nextIpId.getAndIncrement())) {
                outSeq = Packet.wrap32(outSeq + 1)
            }
            if (earlyBody.isNotEmpty()) queue.offer(Segment(expect, earlyBody))

            Thread({ downstream(opened) }, "darli-down-$key").apply { isDaemon = true }.start()
            upstream(opened)
        }

        private fun upstream(opened: Stream) {
            while (!stopped && !finished) {
                val item = try {
                    queue.poll(120, TimeUnit.MILLISECONDS)
                } catch (error: InterruptedException) {
                    break
                } ?: continue

                if (item.fin) {
                    if (item.body.isNotEmpty()) opened.write(item.body)
                    expect = Packet.wrap32(item.seq + item.body.size + 1)
                    sendPacket(Packet.buildTcp(serverIp, clientIp, serverPort, clientPort, outSeq, expect, Packet.FIN or Packet.ACK, windowOf(), ByteArray(0), nextIpId.getAndIncrement())) {
                        outSeq = Packet.wrap32(outSeq + 1)
                    }
                    close()
                    safeClose(opened)
                    return
                }

                if (item.body.isEmpty()) continue
                if (Packet.wrap32(item.seq) != expect) {
                    // تکراری یا پریده: دوباره ACK می‌دهیم و forward نمی‌کنیم، وگرنه
                    // جریان بایتی خراب می‌شود (TLS exact-length است).
                    sendAck()
                    continue
                }
                if (!opened.write(item.body)) {
                    sendRst()
                    close()
                    safeClose(opened)
                    return
                }
                stats.up += item.body.size
                expect = Packet.wrap32(expect + item.body.size)
                sendAck()
            }
            close()
            safeClose(opened)
        }

        private fun downstream(opened: Stream) {
            while (!stopped && !finished) {
                val data = try {
                    opened.read()
                } catch (error: Exception) {
                    null
                } ?: break
                if (data.isEmpty()) continue
                stats.down += data.size
                var offset = 0
                while (offset < data.size && !finished) {
                    val take = minOf(MSS, data.size - offset)
                    val chunk = data.copyOfRange(offset, offset + take)
                    offset += take
                    if (!waitWindow(chunk.size)) break
                    sendPacket(Packet.buildTcp(serverIp, clientIp, serverPort, clientPort, outSeq, expect, Packet.PSH or Packet.ACK, windowOf(), chunk, nextIpId.getAndIncrement())) {
                        outSeq = Packet.wrap32(outSeq + chunk.size)
                    }
                }
            }
            if (!finished) {
                sendPacket(Packet.buildTcp(serverIp, clientIp, serverPort, clientPort, outSeq, expect, Packet.FIN or Packet.ACK, windowOf(), ByteArray(0), nextIpId.getAndIncrement())) {
                    outSeq = Packet.wrap32(outSeq + 1)
                }
            }
            close()
        }

        private fun sendAck() {
            sendPacket(Packet.buildTcp(serverIp, clientIp, serverPort, clientPort, outSeq, expect, Packet.ACK, windowOf(), ByteArray(0), nextIpId.getAndIncrement())) {}
        }

        private fun sendRst() {
            try {
                sendPacket(Packet.buildTcp(serverIp, clientIp, serverPort, clientPort, outSeq, expect, Packet.RST or Packet.ACK, windowOf(), ByteArray(0), nextIpId.getAndIncrement())) {}
            } catch (ignored: Exception) {
            }
        }

        /** تا جایی که پنجرهٔ برنامه اجازه می‌دهد جلو می‌رویم؛ وگرنه صبر می‌کند */
        private fun waitWindow(size: Int): Boolean {
            var waited = 0
            while (!stopped && !finished) {
                val outstanding = Packet.wrap32(outSeq + size - acked)
                val budget = maxOf(window.toLong(), 1L) * WINDOW_SLACK
                if (outstanding <= budget) return true
                try {
                    Thread.sleep(20)
                } catch (error: InterruptedException) {
                    return false
                }
                waited += 20
                if (waited > 8000) return false
            }
            return false
        }

        private fun windowOf(): Int = if (window <= 0) 65535 else minOf(window, MAX_WINDOW)

        fun clientData(seq: Long, body: ByteArray) {
            queue.offer(Segment(seq, body))
        }

        fun clientFin(seq: Long) {
            queue.offer(Segment(seq, ByteArray(0), fin = true))
        }

        fun clientAck(ack: Long, newWindow: Int) {
            acked = ack
            if (newWindow > 0) window = newWindow
        }

        /** از بیرون (RST یا توقف VPN) */
        fun hardClose() {
            close()
            stream?.let { safeClose(it) }
        }

        private fun sendPacket(packet: ByteArray, advance: () -> Unit) {
            synchronized(sendLock) {
                writeTun(packet)
                advance()
            }
        }

        private fun close() {
            if (finished) return
            finished = true
            tcpFlows.remove(key)
            stats.sessions.decrementAndGet()
        }

    }

    // ---- UDP (DNS، QUIC، …) ----------------------------------------------

    private inner class UdpFlow(
        private val key: String,
        private val clientIp: Long,
        private val serverIp: Long,
        private val clientPort: Int,
        private val serverPort: Int,
        private val opened: Stream
    ) {
        @Volatile
        var lastUsed = System.currentTimeMillis()

        private val queue = LinkedBlockingQueue<ByteArray>(256)

        fun start() {
            Thread({ writer() }, "darli-udp-send-$key").apply { isDaemon = true }.start()
            Thread({ reader() }, "darli-udp-recv-$key").apply { isDaemon = true }.start()
        }

        fun push(bytes: ByteArray) {
            lastUsed = System.currentTimeMillis()
            queue.offer(bytes)
        }

        private fun writer() {
            while (!stopped) {
                val item = try {
                    queue.poll(200, TimeUnit.MILLISECONDS)
                } catch (error: InterruptedException) {
                    break
                } ?: continue
                if (!opened.write(item)) break
            }
            close()
        }

        private fun reader() {
            while (!stopped) {
                val data = try {
                    opened.read()
                } catch (error: Exception) {
                    null
                } ?: break
                if (data.isEmpty()) continue
                lastUsed = System.currentTimeMillis()
                stats.down += data.size
                // پاسخ باید از سمت مقصدِ درخواست بیاید
                writeTun(Packet.buildUdp(serverIp, clientIp, serverPort, clientPort, data, nextIpId.getAndIncrement()))
            }
            close()
        }

        fun close() {
            udpFlows.remove(key)
            try {
                opened.close()
            } catch (ignored: Exception) {
            }
        }
    }

    private fun handleUdp(packet: ByteArray, size: Int, at: Int, src: Long, dst: Long) {
        val srcPort = Packet.srcPort(packet, at)
        val dstPort = Packet.dstPort(packet, at)
        val declared = ((packet[at + 4].toInt() and 0xff) shl 8) or (packet[at + 5].toInt() and 0xff)
        val bodyFrom = at + 8
        if (bodyFrom + 1 > size) return
        val bodySize = if (declared >= 8) minOf(declared - 8, size - bodyFrom) else size - bodyFrom
        if (bodySize <= 0) return
        val body = packet.copyOfRange(bodyFrom, bodyFrom + bodySize)

        // DNS: پرسش AAAA را خودمان خفه می‌کنیم — پشتهٔ ما فقط IPv4 است و اگر گوشی
        //record IPv6 بگیرد، آن ترافیک از تونل بیرون می‌زند و کاربر «نصفه‌نیمه» می‌بیند.
        if (dstPort == 53 && Dns.queryType(body) == Dns.TYPE_AAAA) {
            val reply = Dns.nodata(body)
            if (reply.isNotEmpty()) writeTun(Packet.buildUdp(dst, src, 53, srcPort, reply, nextIpId.getAndIncrement()))
            return
        }

        val key = "$src/$dst/$srcPort/$dstPort"
        val existing = udpFlows[key]
        if (existing != null) {
            stats.up += bodySize
            existing.push(body)
            return
        }
        openUdpFlow(key, src, dst, srcPort, dstPort, body)
    }

    private fun openUdpFlow(key: String, src: Long, dst: Long, srcPort: Int, dstPort: Int, first: ByteArray) {
        Thread({
            val host = Packet.format(dst)
            val opened = try {
                val stream = resolver().open(host, dstPort, true, 10000)
                stream.write(first)
                stats.up += first.size
                stream
            } catch (error: Exception) {
                log("UDP ${error.message ?: "خطا"} · $host:$dstPort")
                return@Thread
            }
            val flow = UdpFlow(key, src, dst, srcPort, dstPort, opened)
            udpFlows[key] = flow
            flow.start()
        }, "darli-udp-open").apply { isDaemon = true }.start()
    }

    /** جریان‌های بی‌استفاده را می‌بندد (وگرنه socketهای مرده جمع می‌شوند) */
    private fun janitor() {
        Thread({
            while (!stopped) {
                try {
                    Thread.sleep(15000)
                } catch (error: InterruptedException) {
                    break
                }
                val now = System.currentTimeMillis()
                for ((key, flow) in udpFlows) {
                    if (now - flow.lastUsed > 90000) {
                        udpFlows.remove(key)
                        flow.close()
                    }
                }
            }
        }, "darli-janitor").apply { isDaemon = true }.start()
    }

    private fun writeTun(packet: ByteArray) {
        synchronized(tunLock) {
            try {
                output.write(packet)
                output.flush()
            } catch (error: Exception) {
                stopped = true
            }
        }
    }

    private fun safeClose(stream: Stream?) {
        if (stream == null) return
        try {
            stream.close()
        } catch (ignored: Exception) {
        }
    }

    private companion object {
        const val MSS = 1440
        const val MAX_WINDOW = 65535

        /** گوشی ACKها را عقب می‌اندازد؛ کمی بیشتر از پنجره اعلامی اجازه می‌دهیم */
        const val WINDOW_SLACK = 4L
    }
}

/** یک قطعهٔ TCP که از TUN آمده و باید به تونل برود */
private class Segment(val seq: Long, val body: ByteArray, val fin: Boolean = false)

/** تصمیم می‌گیرد یک اتصال از گره برود یا مستقیم (DNS هم همین‌جا انتخاب می‌شود) */
class RouteResolver(
    private val pool: LinkPool,
    private val direct: DirectLink,
    private val dnsThroughNode: Boolean
) {
    fun open(host: String, port: Int, udp: Boolean, timeoutMs: Int): Stream {
        if (udp && port == 53 && !dnsThroughNode) {
            val numeric = Packet.parse(host)
            if (numeric != 0L) return direct.openUdp(host, port, timeoutMs)
        }
        return pool.open(host, port, udp, timeoutMs)
    }
}
