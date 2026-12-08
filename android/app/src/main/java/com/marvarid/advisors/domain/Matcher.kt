package com.marvarid.advisors.domain

import com.marvarid.advisors.text.PersianText

/** One of the monitored targets. Keywords are matched on normalised text. */
data class TargetProject(val name: String, val keywords: List<String>)

object TargetCatalog {
    /** The ten default targets requested by the agency. */
    val defaults: List<TargetProject> = listOf(
        TargetProject("رونیکا پالاس ایرانیان، تهرانسر", listOf("رونیکا پالاس ایرانیان")),
        TargetProject("رونیکا پالاس هشت هزار واحدی تهرانسر", listOf("رونیکا پالاس هشت هزار", "هشت هزار واحدی")),
        TargetProject("رونیکا پالاس کوهک", listOf("رونیکا پالاس کوهک", "کوهک")),
        TargetProject("رونیکا پالاس آبشار", listOf("رونیکا پالاس آبشار", "آبشار")),
        TargetProject("رونیکا پالاس مرزداران", listOf("رونیکا پالاس مرزداران", "مرزداران")),
        TargetProject("رونیکا پالاس دردشت", listOf("رونیکا پالاس دردشت", "دردشت")),
        TargetProject("رونیکا پالاس نگین پیروزی", listOf("رونیکا پالاس نگین پیروزی", "نگین پیروزی")),
        TargetProject("نارنجسان ششم", listOf("نارنجسان ششم", "نارنجسان")),
        TargetProject("تند گویان", listOf("تند گویان", "تندگویان")),
        TargetProject(
            "تمام واحدهای آماده، رهن کامل و رهن و اجاره منطقه ۲۲",
            listOf("منطقه 22", "منطقه ۲۲", "چیتگر", "دریاچه چیتگر"),
        ),
    )

    /** Returns the most specific (longest keyword) project found in the normalised text. */
    fun detectProject(normalizedText: String): String? {
        var best: Pair<String, Int>? = null
        for (project in defaults) {
            for (keyword in project.keywords) {
                val kw = PersianText.normalize(keyword)
                if (normalizedText.contains(kw) && (best == null || kw.length > best.second)) {
                    best = project.name to kw.length
                }
            }
        }
        return best?.first
    }
}

data class CustomerProfile(
    val dealType: DealType,
    val budgetToman: Long?,
    val marginPercent: Int,
    val minArea: Int?,
    val wantedProjects: List<String>,
)

data class ListingFacts(
    val dealType: DealType,
    val priceToman: Long?,
    val area: Int?,
    val project: String?,
)

data class MatchResult(val percent: Int, val eligible: Boolean, val reasons: List<String>)

/**
 * Deterministic compatibility score. A deal-type mismatch or a price above the
 * negotiable ceiling makes the pair ineligible regardless of other criteria.
 *
 *  - deal type ........ 40 points (hard requirement)
 *  - budget ........... 30 points (hard ceiling = budget + margin)
 *  - area ............. 15 points (hard minimum when specified)
 *  - project .......... 15 points (any wanted project, or any when none chosen)
 */
object Matcher {
    const val ELIGIBLE_THRESHOLD = 60

    fun score(customer: CustomerProfile, listing: ListingFacts): MatchResult {
        val reasons = mutableListOf<String>()
        if (customer.dealType != listing.dealType) {
            return MatchResult(0, false, listOf("نوع معامله متفاوت است"))
        }
        reasons += "نوع معامله مطابق"

        var points = 40
        val budget = customer.budgetToman
        val price = listing.priceToman
        val ceiling = budget?.let { it + it * customer.marginPercent / 100 }
        when {
            budget == null || price == null -> {
                points += 15
                reasons += "بودجه یا قیمت نامشخص"
            }
            price <= budget -> {
                points += 30
                reasons += "در بودجه"
            }
            ceiling != null && price <= ceiling -> {
                points += 20
                reasons += "در حاشیه مذاکره"
            }
            else -> return MatchResult(0, false, listOf("قیمت بالاتر از سقف مذاکره"))
        }

        val minArea = customer.minArea
        when {
            minArea == null -> points += 15
            listing.area == null -> {
                points += 7
                reasons += "متراژ نامشخص"
            }
            listing.area >= minArea -> {
                points += 15
                reasons += "متراژ کافی"
            }
            else -> return MatchResult(0, false, listOf("متراژ کمتر از حداقل"))
        }

        if (customer.wantedProjects.isEmpty()) {
            points += 15
        } else if (listing.project != null && customer.wantedProjects.contains(listing.project)) {
            points += 15
            reasons += "پروژه مورد نظر"
        } else {
            return MatchResult(0, false, listOf("پروژه مورد نظر نیست"))
        }

        val percent = points.coerceIn(0, 100)
        return MatchResult(percent, percent >= ELIGIBLE_THRESHOLD, reasons)
    }
}
