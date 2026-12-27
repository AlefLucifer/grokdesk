package ir.morvarid.desk.core

import org.json.JSONArray

/**
 * Persian/Arabic text normalisation and number helpers.
 *
 * Everything that matches user text against listing text goes through [fold] so that
 * «رونیکا پلاس», «رونيكا پلاس» and «رونیکا‌پلاس» all compare equal.
 */
object TextNorm {

    private val faDigits = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
    private val arDigits = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')

    private val diacritics = charArrayOf(
        '\u064B', '\u064C', '\u064D', '\u064E', '\u064F', '\u0650', '\u0651', '\u0652', '\u0670'
    )

    /** Folds Arabic letter variants, drops diacritics and half-spaces, lowercases. */
    fun fold(input: String): String {
        if (input.isEmpty()) return ""
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val c = when (ch) {
                'ي', 'ى' -> 'ی'
                'ك' -> 'ک'
                'ۀ', 'ۂ', 'ة' -> 'ه'
                'أ', 'إ', 'آ' -> 'ا'
                'ؤ' -> 'و'
                '\u200C' -> ' '
                else -> if (diacritics.contains(ch)) ' ' else ch
            }
            sb.append(c)
        }
        return sb.toString().lowercase().replace(Regex("\\s+"), " ").trim()
    }

    /** Latin digits only, converted from Persian/Arabic digits. */
    fun digits(s: String): String {
        val sb = StringBuilder()
        for (ch in s) {
            when {
                ch in '0'..'9' -> sb.append(ch)
                ch in faDigits -> sb.append('0' + (ch - faDigits[0]))
                ch in arDigits -> sb.append('0' + (ch - arDigits[0]))
            }
        }
        return sb.toString()
    }

    /** Converts Latin digits to Persian digits, leaving the rest untouched. */
    fun faDigits(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            sb.append(if (ch in '0'..'9') faDigits[ch - '0'] else ch)
        }
        return sb.toString()
    }

    fun keywordsFromJson(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun keywordsToJson(list: List<String>): String {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        return arr.toString()
    }

    /** True when any keyword occurs in the text (both sides folded). */
    fun matches(text: String, keywords: List<String>): Boolean {
        if (keywords.isEmpty()) return false
        val folded = fold(text)
        if (folded.isEmpty()) return false
        keywords.forEach { kw ->
            val f = fold(kw)
            if (f.length >= 2 && folded.contains(f)) return true
        }
        return false
    }

    /** Single-keyword variant used for free-text search. */
    fun matches(text: String, keyword: String): Boolean {
        val f = fold(keyword)
        if (f.length < 2) return false
        return fold(text).contains(f)
    }

    /**
     * Free-text search the way a person types it: «۱۲۰ متری کوهک» must find an ad that says
     * «آپارتمان ۱۲۰ متر در کوهک». Every meaningful word has to appear somewhere in the text —
     * order and distance do not matter — and a word also matches its plural/comparative stem.
     *
     * A superset of [matches] for one word, so nothing that used to be found is lost.
     */
    fun matchesAll(text: String, query: String): Boolean {
        val foldedText = fold(text)
        val foldedQuery = fold(query)
        if (foldedQuery.isEmpty()) return true
        if (foldedText.isEmpty()) return false
        if (foldedQuery.length < 2) return foldedText.contains(foldedQuery)
        val words = foldedQuery.split(" ").filter { it.length >= 2 && it !in QUERY_STOPWORDS }
        if (words.isEmpty()) return foldedText.contains(foldedQuery)
        return words.all { w -> stems(w).any { foldedText.contains(it) } }
    }

    /** Plural / comparative / attributive endings a Persian search term carries. */
    private fun stems(word: String): List<String> {
        val out = ArrayList<String>(4)
        out += word
        for (suffix in WORD_SUFFIXES) {
            if (word.length >= 4 && word.endsWith(suffix)) out += word.dropLast(suffix.length)
        }
        return out
    }

    /** Folded text with every space removed, so «رونیکا‌پلاس» matches «رونیکا پلاس». */
    fun squashed(text: String): String = fold(text).replace(" ", "")

    private val readySignals = listOf(
        "آماده", "نوساز", "تکمیل شده", "بدون ساکن", "کلید نخورده", "بی ساکن", "تحویل فوری",
        "آماده بهره برداري", "بلافاصله", "ساختمان تکمیل"
    )
    private val preSaleSignals = listOf(
        "پیش فروش", "پیشفروش", "فاز بندی", "فازبندی", "مشاهده بعد از", "روی نقشه", "روينقشه",
        "در حال ساخت", "درحال ساخت", "زیر ساخت", "زیرساخت", "احداث", "پیش از تکمیل"
    )

    private val QUERY_STOPWORDS = setOf(
        "که", "کی", "برای", "با", "از", "در", "به", "و", "یا", "اگه", "اگر", "هست", "هستم",
        "هستند", "من", "تو", "اون", "این", "آن", "یک", "دو", "تا", "حدود", "درباره", "خود",
        "چند", "چطور", "چگونه", "آیا", "about", "for", "the", "and", "با", "تا", "تو", "ها"
    )

    private val WORD_SUFFIXES = listOf("ترین", "های", "ها", "تر", "ای")

    /** «آمادهٔ تحویل» signal in an ad title/description. Independent of [isPreSaleText]. */
    fun isReadyText(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val f = fold(text)
        return readySignals.any { f.contains(fold(it)) }
    }

    fun isPreSaleText(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val f = fold(text)
        return preSaleSignals.any { f.contains(fold(it)) }
    }

    /**
     * Parses a Persian price string into Toman.
     * «۲۸۰,۰۰۰,۰۰۰ تومان» -> 280000000, «۲۸۰ میلیون تومان» -> 280000000,
     * «توافقی» / «تماس بگیرید» -> null (price on request, never a real 0).
     */
    fun parseToman(text: String?): Long? {
        if (text.isNullOrBlank()) return null
        val folded = fold(text)
        if (folded.contains("توافقی") || folded.contains("توافق") ||
            folded.contains("تماس") || folded.contains("بگیرید")
        ) return null
        val d = digits(text)
        if (d.length < 2) return null
        var value = d.toLongOrNull() ?: return null
        val hasBillion = folded.contains("میلیارد") || folded.contains("میلیار")
        val hasMillion = folded.contains("میلیون")
        val hasThousand = folded.contains("هزار")
        value = when {
            hasBillion -> value * 1_000_000_000L
            hasMillion -> value * 1_000_000L
            hasThousand -> value * 1_000L
            else -> value
        }
        // Some ads quote Rial while the market talks Toman.
        if (folded.contains("ریال") && !folded.contains("تومان")) value /= 10L
        if (value < 10_000L) return null
        return value
    }

    /** Keeps digits only and folds common Iranian phone prefixes to a local 09xxxxxxxxx. */
    fun normalizePhone(input: String?): String {
        if (input.isNullOrBlank()) return ""
        var d = digits(input)
        if (d.startsWith("0098") && d.length > 4) d = "0" + d.substring(4)
        if (d.startsWith("+98")) d = "0" + d.substring(3)
        if (d.length == 12 && d.startsWith("98")) d = "0" + d.substring(2)
        if (d.length == 11 && d.startsWith("9") && !d.startsWith("09")) d = "0" + d
        return d
    }

    /** Extracts a phone-looking token out of a blob of text, if any. */
    fun extractPhone(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val m = Regex("(?:\\+?98|0)?9\\d{9}").find(digits(text)) ?: return null
        return normalizePhone(m.value)
    }
}
