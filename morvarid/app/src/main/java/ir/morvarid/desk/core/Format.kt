package ir.morvarid.desk.core

import java.util.Locale

/** Number/date formatting helpers with Persian digits and Persian grouping. */
object Format {

    private fun group(n: Long): String {
        val s = n.toString()
        val sb = StringBuilder()
        var i = 0
        for (ch in s.reversed()) {
            if (i > 0 && i % 3 == 0) sb.append('٬')
            sb.append(ch)
            i++
        }
        return sb.reverse().toString()
    }

    /** «۲۸۰٬۰۰۰٬۰۰۰ تومان» */
    fun tomanExact(v: Long?): String {
        if (v == null) return "توافقی"
        if (v <= 0) return "توافقی"
        return TextNorm.faDigits(group(v)) + " تومان"
    }

    /** Compact human form: «۲۸۰ میلیون تومان»، «۲ میلیارد تومان». */
    fun toman(v: Long?): String {
        if (v == null || v <= 0) return "توافقی"
        return when {
            v >= 1_000_000_000L -> {
                val b = v / 1_000_000_000L
                val rem = (v % 1_000_000_000L) / 100_000_000L
                TextNorm.faDigits("$b" + if (rem > 0) ".${rem}" else "") + " میلیارد تومان"
            }
            v >= 1_000_000L -> {
                val m = v / 1_000_000L
                TextNorm.faDigits(m.toString()) + " میلیون تومان"
            }
            else -> TextNorm.faDigits(group(v)) + " تومان"
        }
    }

    /** Compact form without the unit, for tight cards. */
    fun compact(v: Long?): String {
        if (v == null || v <= 0) return "—"
        return when {
            v >= 1_000_000_000L -> TextNorm.faDigits((v / 1_000_000_000L).toString()) + " م"
            v >= 1_000_000L -> TextNorm.faDigits((v / 1_000_000L).toString()) + " میلیون"
            v >= 1_000L -> TextNorm.faDigits((v / 1_000L).toString()) + " هزار"
            else -> TextNorm.faDigits(v.toString())
        }
    }

    fun perMeter(v: Long?): String {
        if (v == null || v <= 0) return "—"
        return TextNorm.faDigits(group(v)) + " ت/م"
    }

    fun meter(v: Int?): String =
        if (v == null || v <= 0) "—" else TextNorm.faDigits(v.toString()) + " متر"

    fun rooms(v: Int?): String =
        if (v == null || v <= 0) "—" else TextNorm.faDigits(v.toString()) + " خواب"

    fun percent(delta: Double): String {
        val sign = if (delta >= 0) "+" else "−"
        val a = kotlin.math.abs(delta)
        val body = if (a >= 100) fixed(a, 0) else fixed(a, 1)
        return TextNorm.faDigits(sign + body) + "٪"
    }

    fun score(v: Int): String = TextNorm.faDigits(v.toString())
}

private fun fixed(v: Double, decimals: Int): String {
    val pattern = if (decimals <= 0) "0" else "0." + "#".repeat(decimals)
    return java.text.DecimalFormat(pattern, java.text.DecimalFormatSymbols(java.util.Locale.US)).format(v)
}
