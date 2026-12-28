package ir.darli.mobile

/**
 * بسته‌های IPv4/TCP/UDP — ساخت و خواندن خام.
 *
 * وقتی روی اندروید یک TUN باز می‌کنیم، هر خواندن یک بستهٔ IP کامل می‌دهد و ما باید
 * خودمان دوباره بسته بسازیم (پاسخ SYN-ACK، ACK، دادهٔ دانلود…). پس اینجا یک
 * لایهٔ بایتی کوچک لازم است؛ چیزی که در دسکتاپ را Node/نظام‌عامل انجام می‌داد.
 *
 * همهٔ اندیس‌ها big-endian هستند (همان شبکه).
 */
object Packet {
    const val PROTO_TCP = 6
    const val PROTO_UDP = 17
    const val IPV4 = 0x45

    /** طول سرصفحهٔ IP (معمولاً ۲۰). اگر بسته IP نباشد صفر برمی‌گرداند. */
    fun ipHeaderLength(data: ByteArray, size: Int): Int {
        if (size < 20) return 0
        if ((data[0].toInt() shr 4) != 4) return 0
        val ihl = (data[0].toInt() and 0x0f) * 4
        if (ihl < 20 || ihl > size) return 0
        return ihl
    }

    fun protocol(data: ByteArray): Int = data[9].toInt() and 0xff

    fun srcIp(data: ByteArray): Long = read32(data, 12)

    fun dstIp(data: ByteArray): Long = read32(data, 16)

    fun ipTotalLength(data: ByteArray, size: Int): Int {
        val declared = ((data[2].toInt() and 0xff) shl 8) or (data[3].toInt() and 0xff)
        return if (declared in 20..size) declared else size
    }

    /** آدرس‌های خصوصی/محلی — این‌ها باید بیرون از تونل بروند (وگرنه دسترسی به LAN می‌میرد) */
    fun isPrivate(address: Long): Boolean {
        val a = ((address shr 24) and 0xff).toInt()
        val b = ((address shr 16) and 0xff).toInt()
        return when {
            a == 10 -> true
            a == 127 -> true
            a == 0 -> true
            a == 169 && b == 254 -> true
            a == 172 && b in 16..31 -> true
            a == 192 && b == 168 -> true
            a == 192 && b == 0 -> true
            a == 198 && b in 18..19 -> true
            a == 100 && b in 64..127 -> true
            a >= 224 -> true
            else -> false
        }
    }

    fun format(address: Long): String =
        "${((address shr 24) and 0xff)}.${((address shr 16) and 0xff)}.${((address shr 8) and 0xff)}.${address and 0xff}"

    /** بازگرداندن IP مقصد به شکل رشته (برای هدر VLESS وقتی DNS دامنه نداریم) */
    fun parse(text: String): Long {
        val parts = text.split(".")
        if (parts.size != 4) return 0
        var value = 0L
        for (part in parts) {
            val number = part.toIntOrNull() ?: return 0
            if (number < 0 || number > 255) return 0
            value = (value shl 8) or number.toLong()
        }
        return value
    }

    // ---- TCP ---------------------------------------------------------------

    fun srcPort(data: ByteArray, offset: Int): Int = ((data[offset].toInt() and 0xff) shl 8) or (data[offset + 1].toInt() and 0xff)

    fun dstPort(data: ByteArray, offset: Int): Int = ((data[offset + 2].toInt() and 0xff) shl 8) or (data[offset + 3].toInt() and 0xff)

    fun tcpSeq(data: ByteArray, offset: Int): Long = read32(data, offset + 4)

    fun tcpAck(data: ByteArray, offset: Int): Long = read32(data, offset + 8)

    fun tcpFlags(data: ByteArray, offset: Int): Int = data[offset + 13].toInt() and 0xff

    fun tcpHeaderLength(data: ByteArray, offset: Int): Int = ((data[offset + 12].toInt() shr 4) and 0x0f) * 4

    const val FIN = 0x01
    const val SYN = 0x02
    const val RST = 0x04
    const val PSH = 0x08
    const val ACK = 0x10

    fun flag(fin: Boolean, syn: Boolean, rst: Boolean, psh: Boolean, ack: Boolean): Int =
        (if (fin) FIN else 0) or (if (syn) SYN else 0) or (if (rst) RST else 0) or
            (if (psh) PSH else 0) or (if (ack) ACK else 0)

    /** یک بستهٔ IPv4+TCP کامل می‌سازد (بدن می‌تواند خالی باشد) */
    fun buildTcp(
        src: Long,
        dst: Long,
        srcPort: Int,
        dstPort: Int,
        seq: Long,
        ack: Long,
        flags: Int,
        window: Int,
        body: ByteArray,
        id: Int
    ): ByteArray {
        val ip = ByteArray(20 + 20 + body.size)
        writeIpHeader(ip, body.size + 20, PROTO_TCP, src, dst, id)
        val at = 20
        ip[at] = ((srcPort shr 8) and 0xff).toByte()
        ip[at + 1] = (srcPort and 0xff).toByte()
        ip[at + 2] = ((dstPort shr 8) and 0xff).toByte()
        ip[at + 3] = (dstPort and 0xff).toByte()
        write32(ip, at + 4, seq)
        write32(ip, at + 8, ack)
        ip[at + 12] = (5 shl 4).toByte()
        ip[at + 13] = flags.toByte()
        ip[at + 14] = ((window shr 8) and 0xff).toByte()
        ip[at + 15] = (window and 0xff).toByte()
        ip[at + 16] = 0
        ip[at + 17] = 0
        ip[at + 18] = 0
        ip[at + 19] = 0
        System.arraycopy(body, 0, ip, at + 20, body.size)
        val checksum = tcpUdpChecksum(ip, ip.size, PROTO_TCP)
        ip[at + 16] = ((checksum shr 8) and 0xff).toByte()
        ip[at + 17] = (checksum and 0xff).toByte()
        return ip
    }

    /** یک بستهٔ IPv4+UDP کامل */
    fun buildUdp(src: Long, dst: Long, srcPort: Int, dstPort: Int, body: ByteArray, id: Int): ByteArray {
        val ip = ByteArray(20 + 8 + body.size)
        writeIpHeader(ip, body.size + 8, PROTO_UDP, src, dst, id)
        val at = 20
        ip[at] = ((srcPort shr 8) and 0xff).toByte()
        ip[at + 1] = (srcPort and 0xff).toByte()
        ip[at + 2] = ((dstPort shr 8) and 0xff).toByte()
        ip[at + 3] = (dstPort and 0xff).toByte()
        val total = body.size + 8
        ip[at + 4] = ((total shr 8) and 0xff).toByte()
        ip[at + 5] = (total and 0xff).toByte()
        ip[at + 6] = 0
        ip[at + 7] = 0
        System.arraycopy(body, 0, ip, at + 8, body.size)
        val checksum = tcpUdpChecksum(ip, ip.size, PROTO_UDP)
        ip[at + 6] = ((checksum shr 8) and 0xff).toByte()
        ip[at + 7] = (checksum and 0xff).toByte()
        return ip
    }

    private fun writeIpHeader(target: ByteArray, payload: Int, proto: Int, src: Long, dst: Long, id: Int) {
        target[0] = IPV4.toByte()
        target[1] = 0
        val total = payload + 20
        target[2] = ((total shr 8) and 0xff).toByte()
        target[3] = (total and 0xff).toByte()
        target[4] = ((id shr 8) and 0xff).toByte()
        target[5] = (id and 0xff).toByte()
        target[6] = 0x40                      // DF: بسته‌های بزرگ تکه‌تکه نشوند
        target[7] = 0
        target[8] = 64                        // TTL
        target[9] = proto.toByte()
        target[10] = 0
        target[11] = 0
        write32(target, 12, src)
        write32(target, 16, dst)
        val sum = checksum(target, 20)
        target[10] = ((sum shr 8) and 0xff).toByte()
        target[11] = (sum and 0xff).toByte()
    }

    /** چکسام TCP/UDP با سرصفحهٔ کاذب (IPv4 pseudo-header) */
    private fun tcpUdpChecksum(data: ByteArray, size: Int, proto: Int): Int {
        var sum = 0L
        sum += ((data[12].toLong() and 0xff) shl 8) or (data[13].toLong() and 0xff)
        sum += ((data[14].toLong() and 0xff) shl 8) or (data[15].toLong() and 0xff)
        sum += ((data[16].toLong() and 0xff) shl 8) or (data[17].toLong() and 0xff)
        sum += ((data[18].toLong() and 0xff) shl 8) or (data[19].toLong() and 0xff)
        sum += proto.toLong()
        sum += (size - 20).toLong()
        var at = 20
        while (at + 1 < size) {
            sum += ((data[at].toLong() and 0xff) shl 8) or (data[at + 1].toLong() and 0xff)
            at += 2
        }
        if (at < size) sum += ((data[at].toLong() and 0xff) shl 8)
        while (sum shr 16 != 0L) sum = (sum and 0xffff) + (sum shr 16)
        return (sum.toInt().inv()) and 0xffff
    }

    private fun checksum(data: ByteArray, size: Int): Int {
        var sum = 0L
        var at = 0
        while (at + 1 < size) {
            sum += ((data[at].toLong() and 0xff) shl 8) or (data[at + 1].toLong() and 0xff)
            at += 2
        }
        if (at < size) sum += (data[at].toLong() and 0xff) shl 8
        while (sum shr 16 != 0L) sum = (sum and 0xffff) + (sum shr 16)
        return (sum.toInt().inv()) and 0xffff
    }

    private fun read32(data: ByteArray, at: Int): Long =
        ((data[at].toLong() and 0xff) shl 24) or ((data[at + 1].toLong() and 0xff) shl 16) or
            ((data[at + 2].toLong() and 0xff) shl 8) or (data[at + 3].toLong() and 0xff)

    private fun write32(data: ByteArray, at: Int, value: Long) {
        data[at] = ((value shr 24) and 0xff).toByte()
        data[at + 1] = ((value shr 16) and 0xff).toByte()
        data[at + 2] = ((value shr 8) and 0xff).toByte()
        data[at + 3] = (value and 0xff).toByte()
    }

    /** طولِ تا ۲^۳۲ با ماسک — شمارهٔ توالی TCP در Long نگه داشته می‌شود */
    fun wrap32(value: Long): Long = value and 0xffffffffL
}
