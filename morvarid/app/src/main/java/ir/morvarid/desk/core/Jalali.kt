package ir.morvarid.desk.core

import java.util.Calendar
import java.util.concurrent.TimeUnit

/** A date in the Jalali (Persian) calendar. Month is 1..12, 1 = Farvardin. */
data class JDate(val jy: Int, val jm: Int, val jd: Int)

/**
 * Exact Gregorian <-> Jalali conversion, ported from jalaali-js v2
 * (Kazimierz M. Borkowski's algorithm, exact for Jalali years -61..3177).
 */
object Jalali {

    private val BREAKS = intArrayOf(
        -61, 9, 38, 199, 426, 686, 756, 818, 1111, 1181,
        1210, 1635, 2060, 2097, 2192, 2262, 2324, 2394, 2456, 3178
    )
    private const val MIN_YEAR = -61
    private const val MAX_YEAR = 3177

    val MONTHS = arrayOf(
        "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
        "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"
    )
    val WEEKDAYS = arrayOf("شنبه", "یکشنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنج‌شنبه", "جمعه")

    private fun div(a: Long, b: Long): Long = a / b
    private fun mod(a: Long, b: Long): Long {
        val r = a % b
        return if (r < 0) r + b else r
    }

    fun g2d(gy: Int, gm: Int, gd: Int): Long {
        var d = div((gy + div((gm - 8).toLong(), 6) + 100100) * 1461L, 4) +
            div(153L * mod((gm + 9).toLong(), 12L) + 2L, 5) +
            gd - 34840408L
        d = d - div(div((gy + 100100 + div((gm - 8).toLong(), 6)).toLong(), 100L) * 3L, 4L) + 752L
        return d
    }

    fun d2g(jdn: Long): IntArray {
        var j = 4L * jdn + 139361631L
        j = j + div(div(4L * jdn + 183187720L, 146097L) * 3L, 4L) * 4L - 3908L
        val i = div(mod(j, 1461L), 4L) * 5L + 308L
        val gd = div(mod(i, 153L), 5L) + 1L
        val gm = mod(div(i, 153L), 12L) + 1L
        val gy = div(j, 1461L) - 100100L + div(8L - gm, 6L)
        return intArrayOf(gy.toInt(), gm.toInt(), gd.toInt())
    }

    private data class CalCore(val gy: Int, val march: Int, val jump: Int, val n: Int)

    private fun jalCalCore(jy: Int): CalCore {
        val gy = jy + 621
        var leapJ = -14
        var jp = BREAKS[0]
        var jm = 0
        var jump = 0
        for (i in 1 until BREAKS.size) {
            jm = BREAKS[i]
            jump = jm - jp
            if (jy < jm) break
            leapJ = leapJ + (jump / 33) * 8 + ((jump % 33) / 4)
            jp = jm
        }
        val n = jy - jp
        leapJ = leapJ + (n / 33) * 8 + (((n % 33) + 3) / 4)
        if ((jump % 33) == 4 && (jump - n) == 4) leapJ += 1
        val leapG = gy / 4 - (((gy / 100) + 1) * 3) / 4 - 150
        val march = 20 + leapJ - leapG
        return CalCore(gy, march, jump, n)
    }

    private fun leapFromCycle(jump: Int, n: Int): Int {
        var adjusted = n
        if (jump - n < 6) adjusted = n - jump + ((jump + 4) / 33) * 33
        var leap = mod((adjusted + 1).toLong(), 33L).toInt() - 1
        if (leap == -1) leap = 4
        return leap
    }

    fun j2d(jy: Int, jm: Int, jd: Int): Long {
        val r = jalCalCore(jy)
        return g2d(r.gy, 3, r.march) + (jm - 1) * 31L - (jm / 7) * (jm - 7).toLong() + jd - 1
    }

    fun d2j(jdn: Long): JDate {
        val gy = d2g(jdn)[0]
        var jy = minOf(gy - 621, MAX_YEAR)
        val r = jalCalCore(jy)
        val jdn1f = g2d(r.gy, 3, r.march)
        val leap = leapFromCycle(r.jump, r.n)
        var k = jdn - jdn1f
        return if (k >= 0) {
            if (k <= 185) {
                JDate(jy, 1 + (k / 31L).toInt(), (k % 31L).toInt() + 1)
            } else {
                k -= 186
                JDate(jy, 7 + (k / 30L).toInt(), (k % 30L).toInt() + 1)
            }
        } else {
            jy -= 1
            k += 179
            if (leap == 1) k += 1
            JDate(jy, 7 + (k / 30L).toInt(), (k % 30L).toInt() + 1)
        }
    }

    fun toJalali(gy: Int, gm: Int, gd: Int): JDate = d2j(g2d(gy, gm, gd))

    fun toGregorian(jy: Int, jm: Int, jd: Int): IntArray = d2g(j2d(jy, jm, jd))

    fun isLeap(jy: Int): Boolean = leapFromCycle(jalCalCore(jy).jump, jalCalCore(jy).n) == 0

    fun monthLength(jy: Int, jm: Int): Int = when {
        jm <= 6 -> 31
        jm <= 11 -> 30
        else -> if (isLeap(jy)) 30 else 29
    }

    fun now(): JDate {
        val c = Calendar.getInstance()
        return toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }

    fun of(millis: Long): JDate {
        val c = Calendar.getInstance()
        c.timeInMillis = millis
        return toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }

    /** Saturday-based weekday index: 0 = شنبه … 6 = جمعه. */
    fun weekdayIndex(millis: Long): Int {
        val c = Calendar.getInstance()
        c.timeInMillis = millis
        return c.get(Calendar.DAY_OF_WEEK) % 7
    }

    fun weekdayName(millis: Long): String = WEEKDAYS[weekdayIndex(millis)]

    fun format(j: JDate): String =
        "${TextNorm.faDigits(j.jd.toString())} ${MONTHS[j.jm - 1]} ${TextNorm.faDigits(j.jy.toString())}"

    fun format(jy: Int, jm: Int, jd: Int): String = format(JDate(jy, jm, jd))

    /** Jalali date of an epoch-millis stamp, rendered with yyyy / MM / dd placeholders. */
    fun formatMillis(millis: Long, pattern: String = "yyyy/MM/dd"): String {
        val j = of(millis)
        return pattern
            .replace("yyyy", j.jy.toString())
            .replace("MM", j.jm.toString().padStart(2, '0'))
            .replace("dd", j.jd.toString().padStart(2, '0'))
    }

    fun formatShort(j: JDate): String {
        val y = TextNorm.faDigits(j.jy.toString())
        val m = TextNorm.faDigits((if (j.jm < 10) "0" else "") + j.jm)
        val d = TextNorm.faDigits((if (j.jd < 10) "0" else "") + j.jd)
        return "$y/$m/$d"
    }

    fun relative(millis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val diff = nowMillis - millis
        if (diff < 0) return "الان"
        val minutes = TimeUnit.MILLISECONDS.toMinutes(diff)
        return when {
            minutes < 1 -> "لحظاتی پیش"
            minutes < 60 -> "${TextNorm.faDigits(minutes.toString())} دقیقه پیش"
            minutes < 60 * 24 -> "${TextNorm.faDigits((minutes / 60).toString())} ساعت پیش"
            minutes < 60 * 24 * 3 -> "${TextNorm.faDigits((minutes / (60 * 24)).toString())} روز پیش"
            else -> format(of(millis))
        }
    }
}
