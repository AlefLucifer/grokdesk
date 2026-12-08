package com.marvarid.advisors.domain

import com.marvarid.advisors.text.PersianText

/** Everything the rule engine can extract from one ad. Money is in tomans. */
data class ListingAnalysis(
    val area: Int?,
    val rooms: Int?,
    val floor: Int?,
    val mobile: String?,
    val landlines: List<String>,
    val dealType: DealType,
    val priceToman: Long?,
    val depositToman: Long?,
    val rentToman: Long?,
    val pricePerMeterToman: Long?,
    val project: String?,
    val verdict: OwnerVerdict,
    val score: Int,
    val reasons: List<String>,
)

object ListingAnalyzer {

    private val areaRegex = Regex("""(?:متراژ\s*:?\s*(\d{2,4}))|(?:(\d{2,4})\s*(?:متر(?:\s*مربع)?|مترمربع|m2|م۲|متری)(?!ی))""")
    private val roomsRegex = Regex("""(\d{1,2}|یک|دو|سه|چهار|پنج)\s*(?:خواب|خوابه)""")
    private val floorRegex = Regex("""طبقه\s*:?\s*(\d{1,2}|همکف|اول|دوم|سوم|چهارم|پنجم|ششم|هفتم|هشتم|نهم|دهم)""")
    private val mobileRegex = Regex("""(?<!\d)(?:\+98|0098|98|0)?[\s\-]?(9\d{2})[\s\-]?(\d{3})[\s\-]?(\d{4})(?!\d)""")
    private val landlineRegex = Regex("""(?<!\d)0[1-8]\d[\s\-]?\d{7,8}(?!\d)""")
    private val amountRegex = Regex("""(\d+(?:\.\d+)?)\s*(میلیارد|میلیون)""")
    private val perMeterRegex = Regex("""متری\s*(\d+(?:\.\d+)?)\s*(میلیارد|میلیون)""")

    private val dealPatterns: List<Pair<Regex, DealType>> = listOf(
        Regex("""رهن\s*کامل""") to DealType.FULL_MORTGAGE,
        Regex("""رهن\s*و\s*اجاره|رهن\s*واجاره""") to DealType.MORTGAGE_RENT,
        Regex("""پیش\s*فروش""") to DealType.PRESALE,
        Regex("""اجاره""") to DealType.MORTGAGE_RENT,
    )

    /** Phrases that indicate an agency (بنگاه) ad. Matched on normalised text. */
    val agencyKeywords: List<String> = listOf(
        "مشاور املاک", "مشاورین املاک", "مشاوره املاک", "مشاور ملک", "مشاورین",
        "بنگاه", "املاک", "آژانس", "کارمزد", "همکاران", "دفتر ما", "دفتر",
        "گروه مشاوران", "شرکت املاک", "املاکی",
    )

    /** Phrases that indicate the poster is the owner (مالک واقعی). */
    val personalKeywords: List<String> = listOf(
        "شخصی", "مالک هستم", "مالکم", "بدون واسطه", "بی واسطه", "از طرف مالک",
        "صاحب ملک", "خودم مالک", "مالک",
    )

    fun analyze(
        rawTitle: String,
        rawText: String,
        businessAccount: Boolean = false,
        knownAgencyPhones: Collection<String> = emptyList(),
    ): ListingAnalysis {
        val text = PersianText.normalize("$rawTitle\n$rawText")
        val reasons = mutableListOf<String>()

        val area = areaRegex.find(text)?.let { m ->
            (m.groups[1]?.value ?: m.groups[2]?.value)?.toIntOrNull()
        }?.takeIf { it in 15..2000 }

        val rooms = roomsRegex.find(text)?.groupValues?.get(1)?.let { token ->
            token.toIntOrNull() ?: PersianText.wordNumbers[token]
        }

        val floor = floorRegex.find(text)?.groupValues?.get(1)?.let { token ->
            token.toIntOrNull() ?: PersianText.floorWords[token]
        }

        val mobiles = mobileRegex.findAll(text).map { m ->
            "0" + m.groupValues[1] + m.groupValues[2] + m.groupValues[3]
        }.toList()
        val mobile = mobiles.firstOrNull()

        val landlines = landlineRegex.findAll(text)
            .map { it.value.filter(Char::isDigit) }
            .distinct()
            .toList()

        val dealType = dealPatterns.firstOrNull { (re, _) -> re.containsMatchIn(text) }?.second
            ?: DealType.SALE

        val amounts = amountRegex.findAll(text).map { m ->
            toToman(m.groupValues[1], m.groupValues[2])
        }.toList()
        val perMeter = perMeterRegex.find(text)?.let { m -> toToman(m.groupValues[1], m.groupValues[2]) }

        val depositToman = labelledAmount(text, listOf("ودیعه", "رهن"))
        val rentToman = labelledAmount(text, listOf("اجاره"))
        val priceToman = labelledAmount(text, listOf("قیمت", "فروش", "قیمت کل"))
            ?: amounts.maxOrNull()?.takeIf { dealType == DealType.SALE || dealType == DealType.PRESALE }
            ?: amounts.maxOrNull()

        val project = TargetCatalog.detectProject(text)

        // ----- owner verdict: deterministic weighted rules -----
        var score = 0
        val agencyHits = agencyKeywords.filter { text.contains(it) }
        val personalHits = personalKeywords.filter { text.contains(it) }
        if (personalHits.isNotEmpty()) {
            score += 2 * personalHits.size.coerceAtMost(2)
            reasons += "نشانه مالک: ${personalHits.first()}"
        }
        if (agencyHits.isNotEmpty()) {
            score -= 2 * agencyHits.size.coerceAtMost(3)
            reasons += "نشانه بنگاه: ${agencyHits.first()}"
        }
        if (businessAccount) {
            score -= 10
            reasons += "حساب کسب‌وکار در منبع"
        }
        val normalizedAgencyPhones = knownAgencyPhones.map { it.filter(Char::isDigit) }.toSet()
        if (mobiles.any { it in normalizedAgencyPhones } || landlines.any { it in normalizedAgencyPhones }) {
            score -= 6
            reasons += "شماره ثبت‌شده دفتر املاک"
        }
        if (mobile == null && landlines.isNotEmpty()) {
            score -= 1
            reasons += "فقط تلفن ثابت (احتمال دفتر)"
        }
        val verdict = when {
            score >= 2 -> OwnerVerdict.PERSONAL
            score <= -2 -> OwnerVerdict.AGENCY
            else -> OwnerVerdict.UNCERTAIN
        }

        return ListingAnalysis(
            area = area,
            rooms = rooms,
            floor = floor,
            mobile = mobile,
            landlines = landlines,
            dealType = dealType,
            priceToman = priceToman,
            depositToman = depositToman,
            rentToman = rentToman,
            pricePerMeterToman = perMeter,
            project = project,
            verdict = verdict,
            score = score,
            reasons = reasons,
        )
    }

    /** Stable fingerprint used for de-duplication across polls. */
    fun fingerprint(externalId: String, normalizedText: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest((externalId + "|" + normalizedText).toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    internal fun toToman(number: String, unit: String): Long {
        val value = number.toDouble()
        val multiplier = if (unit == "میلیارد") 1_000_000_000.0 else 1_000_000.0
        return (value * multiplier).toLong()
    }

    /**
     * Finds an amount in the same clause right after a label (e.g. "ودیعه ۳ میلیارد").
     * Every occurrence of each label is tried; the clause ends at the next punctuation mark.
     */
    private fun labelledAmount(text: String, labels: List<String>): Long? {
        for (label in labels) {
            var idx = text.indexOf(label)
            while (idx >= 0) {
                val start = idx + label.length
                var end = start
                while (end < text.length && end - start < 30 && text[end] !in clauseBreaks) end++
                amountRegex.find(text.substring(start, end))?.let { m ->
                    return toToman(m.groupValues[1], m.groupValues[2])
                }
                idx = text.indexOf(label, start)
            }
        }
        return null
    }

    private val clauseBreaks = charArrayOf('،', ',', '.', ';', '\u061B', '\n', '؛')
}
