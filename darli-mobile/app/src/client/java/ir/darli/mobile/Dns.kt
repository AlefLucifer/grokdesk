package ir.darli.mobile

/**
 * دست‌کاری DNS در مسیر TUN.
 *
 * دو کار کوچک ولی سرنوشت‌ساز:
 *
 *  1. **پاسخ خالی به AAAA** — پشتهٔ ما فقط IPv4 را می‌فهمد. اگر به گوشی بگوییم
 *     «این دامنه IPv6 هم دارد»، برنامه‌ها سعی می‌کنند از راه IPv6 وصل شوند (که
 *     یا leak می‌شود یا شکست می‌خورد) و کاربر می‌بیند «سایت باز نمی‌شود». با
 *     NODATA برای AAAA، همه می‌مانند روی IPv4 و کار درست پیش می‌رود.
 *  2. **خواندن نام دامنه** — تا در لاگ به‌جای `142.250.1.1` بنویسیم `google.com`.
 */
object Dns {
    const val TYPE_A = 1
    const val TYPE_AAAA = 28

    /** آفستِ QTYPE در بستهٔ DNS (بعد از QNAME). -1 یعنی بسته خراب است. */
    private fun questionAt(packet: ByteArray): Int {
        if (packet.size < 17) return -1
        var at = 12
        while (at < packet.size) {
            val length = packet[at].toInt() and 0xff
            if (length == 0) return at + 1 + 1 + 1 + 1   // پایان QNAME + QTYPE(2) + QCLASS(2)
            if (length >= 0xc0) return -1                 // پاسخ فشرده‌شده در پرسش = غیرمتعارف
            at += 1 + length
        }
        return -1
    }

    fun queryType(packet: ByteArray): Int {
        val at = questionAt(packet)
        if (at < 0 || at + 1 >= packet.size) return 0
        return ((packet[at].toInt() and 0xff) shl 8) or (packet[at + 1].toInt() and 0xff)
    }

    /** نام دامنهٔ پرسش (برای لاگ و برای snif در هدر VLESS) */
    fun queryName(packet: ByteArray): String {
        if (packet.size < 13) return ""
        val builder = StringBuilder()
        var at = 12
        while (at < packet.size) {
            val length = packet[at].toInt() and 0xff
            if (length == 0) break
            if (length >= 0xc0) break
            if (at + 1 + length > packet.size) break
            if (builder.isNotEmpty()) builder.append('.')
            builder.append(String(packet, at + 1, length, Charsets.ISO_8859_1))
            at += 1 + length
        }
        return builder.toString()
    }

    /**
     * همان پرسش را به‌عنوان پاسخ «هیچ رکوردی ندارم» برمی‌گرداند:
     * بیت QR روشن، ANCOUNT=0، RCODE=0.
     */
    fun nodata(query: ByteArray): ByteArray {
        val at = questionAt(query)
        if (at < 0) return ByteArray(0)
        val out = query.copyOf(at + 4)
        out[2] = ((out[2].toInt() and 0x80) or 0x80).toByte()   // QR=1, RD را نگه می‌داریم
        out[6] = 0
        out[7] = 0                                              // ANCOUNT
        out[8] = 0
        out[9] = 0                                              // NSCOUNT
        out[10] = 0
        out[11] = 0                                             // ARCOUNT
        out[3] = (out[3].toInt() and 0xf0).toByte()             // RCODE = 0
        return out
    }
}
