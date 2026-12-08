package com.marvarid.advisors.text

/**
 * Deterministic Persian text normalisation. No network, no ML: every rule is a
 * plain character mapping so results are reproducible and unit-testable.
 */
object PersianText {

    private const val ZWNJ = '\u200C'

    /** Maps Arabic/Persian look-alikes, digits and separators to one canonical form. */
    fun normalize(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when {
                isDroppable(ch) -> Unit
                ch == '\u064A' || ch == '\u0649' -> sb.append('\u06CC') // ي ى -> ی
                ch == '\u0643' -> sb.append('\u06A9')                   // ك -> ک
                ch == '\u0629' || ch == '\u06C0' -> sb.append('\u0647') // ة ۀ -> ه
                ch == '\u0623' || ch == '\u0625' || ch == '\u0622' -> sb.append('\u0627') // أ إ آ -> ا
                ch == '\u060C' || ch == '\u066C' -> sb.append(',')      // ، ٬
                ch == '\u066B' -> sb.append('.')                        // ٫
                ch == '\u066A' -> sb.append('%')                        // ٪
                ch in '\u06F0'..'\u06F9' -> sb.append('0' + (ch - '\u06F0'))
                ch in '\u0660'..'\u0669' -> sb.append('0' + (ch - '\u0660'))
                ch == '\u00A0' -> sb.append(' ')
                else -> sb.append(ch)
            }
        }
        return sb.toString().lowercase().replace(Regex("\\s+"), " ").trim()
    }

    /** Converts ASCII digits to Persian digits for display. */
    fun toPersianDigits(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            if (ch in '0'..'9') sb.append('\u06F0' + (ch - '0')) else sb.append(ch)
        }
        return sb.toString()
    }

    /** Persian number words that show up in ads ("دو خوابه", "یک میلیارد"). */
    val wordNumbers: Map<String, Int> = mapOf(
        "یک" to 1, "دو" to 2, "سه" to 3, "چهار" to 4, "پنج" to 5,
        "شش" to 6, "هفت" to 7, "هشت" to 8, "نه" to 9, "ده" to 10,
    )

    /** Ordinal floor names. "همکف" is ground floor and is returned as 0. */
    val floorWords: Map<String, Int> = mapOf(
        "همکف" to 0, "اول" to 1, "دوم" to 2, "سوم" to 3, "چهارم" to 4,
        "پنجم" to 5, "ششم" to 6, "هفتم" to 7, "هشتم" to 8, "نهم" to 9, "دهم" to 10,
    )

    private fun isDroppable(ch: Char): Boolean {
        val c = ch.code
        return ch == ZWNJ ||
            c in 0x064B..0x065F || // Arabic harakat
            c == 0x0670 ||         // superscript alef
            c == 0x0640 ||         // tatweel
            c == 0x200D || c == 0x200E || c == 0x200F ||
            c in 0x202A..0x202E    // bidi controls
    }
}
