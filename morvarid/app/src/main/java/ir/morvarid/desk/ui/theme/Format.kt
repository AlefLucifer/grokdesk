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
            abs >= 1_000_000_000_000L -> faDigits(String.format(Locale.US, "%.2f", v / 1e12)).trimEnd('0').trimEnd('.') + " هزار میلیارد"
            abs >= 1_000_000_000L -> faDigits(String.format(Locale.US, "%.2f", v / 1e9)).trimEnd('0').trimEnd('.') + " میلیارد"
            abs >= 1_000_000L -> faDigits(String.format(Locale.US, "%.2f", v / 1e6)).trimEnd('0').trimEnd('.') + " میلیون"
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
        val s = String.format(Locale.US, if (kotlin.math.abs(v) >= 100) "%.0f" else "%.1f", v)
        return faDigits(s) + "٪"
    }

    fun score(v: Int): String = faDigits(v.toString())

    fun time(ts: Long): String = Jalali.relative(ts)

    fun clock(ts: Long): String {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = ts }
        return faDigits(
            String.format(
                Locale.US, "%02d:%02d",
                c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE)
            )
        )
    }

    fun date(ts: Long): String = Jalali.format(ts, "yyyy/MM/dd")

    fun phone(v: String?): String {
        if (v.isNullOrBlank()) return "—"
        val d = ir.morvarid.desk.core.TextNorm.digits(v)
        return if (d.length == 11) {
            faDigits(d.substring(0, 4) + " " + d.substring(4, 7) + " " + d.substring(7))
        } else faDigits(d)
    }
}
