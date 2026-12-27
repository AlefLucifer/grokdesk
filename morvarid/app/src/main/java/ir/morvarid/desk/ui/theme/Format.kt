package ir.morvarid.desk.ui.theme

import ir.morvarid.desk.core.Jalali
import java.util.Locale

/** Persian-facing formatting helpers shared by every screen. */
object Format {

    private val GROUP = java.text.DecimalFormatSymbols(Locale.US).apply {
        groupingSeparator = '٬'
    }

    fun count(n: Int): String = faDigits(n.toString())

    fun faDigits(s: String): String = ir.morvarid.desk.core.TextNorm.faDigits(s)

    private val plain = java.text.DecimalFormat("#,##0", GROUP)

    /** Exact Toman with Persian digits and grouping: ۸٬۵۰۰٬۰۰۰٬۰۰۰ تومان */
    fun toman(v: Long): String = faDigits(plain.format(v)) + " تومان"

    /** Compact: ۸٫۵ میلیارد */
    fun compact(v: Long): String {
        val abs = kotlin.math.abs(v)
        return when {
            abs >= 1_000_000_000_000L -> faDigits(fixed(v / 1e12, 2)).trimEnd('0').trimEnd('.') + " هزار میلیارد"
            abs >= 1_000_000_000L -> faDigits(fixed(v / 1e9, 2)).trimEnd('0').trimEnd('.') + " میلیارد"
            abs >= 1_000_000L -> faDigits(fixed(v / 1e6, 2)).trimEnd('0').trimEnd('.') + " میلیون"
            abs >= 1_000L -> faDigits(plain.format(v))
            else -> faDigits(v.toString())
        }
    }

    fun perMeter(v: Long?): String = if (v == null) "—" else faDigits(plain.format(v)) + " ت/م"

    fun meter(v: Int?): String = if (v == null) "—" else faDigits(v.toString()) + " متر"

    fun rooms(v: Int?): String = when (v) {
        null -> "—"
        0 -> "بدون خواب"
        else -> faDigits(v.toString()) + " خواب"
    }

    fun percent(v: Double): String {
        val s = fixed(v, if (kotlin.math.abs(v) >= 100) 0 else 1)
        return faDigits(s) + "٪"
    }

    fun score(v: Int): String = faDigits(v.toString())

    fun time(ts: Long): String = Jalali.relative(ts)

    fun clock(ts: Long): String {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = ts }
        val h = pad2(c.get(java.util.Calendar.HOUR_OF_DAY))
        val m = pad2(c.get(java.util.Calendar.MINUTE))
        return faDigits("$h:$m")
    }

    fun date(ts: Long): String = Jalali.formatMillis(ts, "yyyy/MM/dd")

    fun phone(v: String?): String {
        if (v.isNullOrBlank()) return "—"
        val d = ir.morvarid.desk.core.TextNorm.digits(v)
        return if (d.length == 11) {
            faDigits(d.substring(0, 4) + " " + d.substring(4, 7) + " " + d.substring(7))
        } else faDigits(d)
    }

    /** Locale-safe fixed-point rendering; avoids java.lang.String.format's Locale overloads. */
    private fun fixed(v: Double, decimals: Int): String {
        val pattern = if (decimals <= 0) "0" else "0." + "#".repeat(decimals)
        return java.text.DecimalFormat(pattern, java.text.DecimalFormatSymbols(Locale.US)).format(v)
    }

    private fun pad2(v: Int): String = if (v < 10) "0$v" else "$v"
}
