

/** Persian digit, one decimal, without pulling in String.format/locale machinery. */
private fun oneDecimal(value: Double): String {
    val rounded = kotlin.math.roundToInt(value * 10f) / 10f
    val whole = rounded.toInt()
    val frac = kotlin.math.roundToInt((rounded - whole) * 10f)
    return ir.morvarid.desk.core.TextNorm.faDigits(whole.toString() + "." + frac.toString())
}
