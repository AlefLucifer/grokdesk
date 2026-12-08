package com.marvarid.advisors.ui

import com.marvarid.advisors.text.PersianText
import java.util.Calendar
import java.util.Locale

/** Money in tomans, shown in the way Iranian agents read it (میلیارد / میلیون). */
fun formatToman(toman: Long?): String {
    if (toman == null) return "نامشخص"
    val text = when {
        toman >= 1_000_000_000L -> String.format(Locale.US, "%.2f میلیارد تومان", toman / 1_000_000_000.0)
        toman >= 1_000_000L -> String.format(Locale.US, "%,d میلیون تومان", toman / 1_000_000L)
        else -> String.format(Locale.US, "%,d تومان", toman)
    }
    return PersianText.toPersianDigits(text)
}

fun formatPlain(value: Number?, suffix: String = ""): String =
    if (value == null) "نامشخص" else PersianText.toPersianDigits(value.toString() + suffix)

/** Date as yyyy/MM/dd HH:mm in Persian digits (Gregorian calendar, local time zone). */
fun formatDateTime(millis: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = millis }
    val text = String.format(
        Locale.US, "%04d/%02d/%02d %02d:%02d",
        c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
        c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE),
    )
    return PersianText.toPersianDigits(text)
}

fun startOfToday(now: Long = System.currentTimeMillis()): Long {
    val c = Calendar.getInstance().apply { timeInMillis = now }
    c.set(Calendar.HOUR_OF_DAY, 0)
    c.set(Calendar.MINUTE, 0)
    c.set(Calendar.SECOND, 0)
    c.set(Calendar.MILLISECOND, 0)
    return c.timeInMillis
}

/** Parses a user-typed number, accepting Persian/Arabic digits and decimal separators. */
fun parseNumber(input: String): Double? {
    val normalized = PersianText.normalize(input).replace(",", "").replace(" ", "")
    return normalized.toDoubleOrNull()
}
