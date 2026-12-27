package ir.morvarid.desk.data.seed

import ir.morvarid.desk.data.db.AreaEntity
import ir.morvarid.desk.data.db.ListingEntity

/**
 * The 11 target areas of the Morvarid office, each with a broad keyword set so the
 * scraper catches spellings the sites actually use (Arabic ی/ك, no ZWNJ, Latin
 * transliteration, zone numbers in Persian or Latin digits).
 */
object SeedData {

    private fun area(name: String, vararg keywords: String, color: String = "#14B8A6", preset: Boolean = true) =
        AreaEntity(
            name = name,
            keywords = ir.morvarid.desk.core.TextNorm.keywordsToJson(keywords.toList()),
            colorHex = color,
            isPreset = preset,
            isActive = true,
            createdAt = System.currentTimeMillis()
        )

    fun areas(): List<AreaEntity> {
        val base = System.currentTimeMillis()
        return listOf(
            area(
                "آماده کوهک رونیکا پلاس",
                "آماده کوهک", "کوهک", "رونیکا پلاس کوهک", "ronika plus",
                color = "#14B8A6", preset = true
            ).copy(sortOrder = 1),
            area(
                "رونیکا پلاس آبشار منطقه ۲۲",
                "رونیکا پلاس", "آبشار", "منطقه 22", "منطقه ۲۲", "زون 22",
                color = "#0EA5E9", preset = true
            ).copy(sortOrder = 2),
            area(
                "رونیکا پلاس مرزداران",
                "رونیکا پلاس", "مرزداران", "مرز داران",
                color = "#8B5CF6", preset = true
            ).copy(sortOrder = 3),
            area(
                "رونیکا پلاس در دشت سمت شرق",
                "رونیکا پلاس", "در دشت", "دردشت", "سمت شرق",
                color = "#F59E0B", preset = true
            ).copy(sortOrder = 4),
            area(
                "رونیکا پلاس پیروزی",
                "رونیکا پلاس", "پیروزی", "پيروزي",
                color = "#EF4444", preset = true
            ).copy(sortOrder = 5),
            area(
                "فایل های آماده و پیش فروش سه ماهه تحویل نارنجستان ۶",
                "نارنجستان", "نارنجستان 6", "نارنجستان ۶", "پیش فروش",
                "ابنیه سازان آکام", "آکام", "سه ماهه",
                color = "#10B981", preset = true
            ).copy(sortOrder = 6),
            area(
                "پروژه تندگویان",
                "تندگویان", "تند گویان", "tandgooyan",
                color = "#EC4899", preset = true
            ).copy(sortOrder = 7),
            area(
                "رونیکا پالاس تهرانسر",
                "رونیکا پالاس", "تهرانسر", "tehransar",
                color = "#06B6D4", preset = true
            ).copy(sortOrder = 8),
            area(
                "آرمان هوا فضا",
                "آرمان", "هوا فضا", "هوافضا", "arman",
                color = "#A855F7", preset = true
            ).copy(sortOrder = 9),
            area(
                "رونیکا پالاس ایرانیان",
                "رونیکا پالاس", "ایرانیان", "iranian",
                color = "#F97316", preset = true
            ).copy(sortOrder = 10),
            area(
                "واحد های آماده منطقه ۲۲",
                "واحد آماده", "منطقه 22", "منطقه ۲۲",
                color = "#84CC16", preset = true
            ).copy(sortOrder = 11)
        )
    }

    /**
     * A small, clearly-marked sample set so the dashboard, filters and price labels can
     * be judged before the first live scrape lands. «داده نمونه» removes them all.
     */
    fun sampleListings(): List<ListingEntity> {
        val now = System.currentTimeMillis()
        var seq = 0L
        fun id() = "sample-${seq++}"

        fun listing(
            title: String,
            areaName: String,
            price: Long?,
            meter: Int?,
            rooms: Int?,
            source: String,
            hoursAgo: Long,
            buyer: Boolean = false,
            preSale: Boolean = false,
            phone: String? = null,
            district: String? = null
        ): ListingEntity {
            val perMeter = if (price != null && meter != null && meter > 0) price / meter else null
            val sid = id()
            return ListingEntity(
                source = source,
                sourceId = sid,
                title = title,
                description = title,
                areaName = areaName,
                priceTotal = price,
                pricePerMeter = perMeter,
                meter = meter,
                rooms = rooms,
                sellerName = null,
                phone = phone,
                url = "https://divar.ir/v/$sid",
                district = district,
                postedLabel = "نمونه",
                isBuyerRequest = buyer,
                isPreSale = preSale,
                isSample = true,
                firstSeen = now - hoursAgo * 3600_000L,
                lastSeen = now - hoursAgo * 3600_000L,
                updatedAt = now - hoursAgo * 3600_000L
            )
        }

        return listOf(
            listing(
                "آپارتمان ۱۲۰ متری آماده کوهک، رونیکا پلاس", "آماده کوهک رونیکا پلاس",
                8_500_000_000L, 120, 3, "divar", 3, phone = "09121234567", district = "کوهک"
            ),
            listing(
                "رونیکا پلاس آبشار، واحد ۱۰۵ متری فول", "رونیکا پلاس آبشار منطقه ۲۲",
                7_200_000_000L, 105, 2, "sheypoor", 7, phone = "09351234567", district = "آبشار"
            ),
            listing(
                "رونیکا پلاس مرزداران، ۱۴۰ متر ۳ خواب", "رونیکا پلاس مرزداران",
                12_000_000_000L, 140, 3, "divar", 12, phone = "09011234567", district = "مرزداران"
            ),
            listing(
                "رونیکا پلاس در دشت سمت شرق، ۹۵ متر", "رونیکا پلاس در دشت سمت شرق",
                6_300_000_000L, 95, 2, "sheypoor", 20, district = "در دشت"
            ),
            listing(
                "رونیکا پلاس پیروزی، ۱۱۰ متر دو خواب", "رونیکا پلاس پیروزی",
                7_800_000_000L, 110, 2, "divar", 30, phone = "09191234567", district = "پیروزی"
            ),
            listing(
                "پیش فروش نارنجستان ۶، تحویل سه ماهه، ابنیه سازان آکام", "فایل های آماده و پیش فروش سه ماهه تحویل نارنجستان ۶",
                5_900_000_000L, 90, 2, "divar", 5, preSale = true, phone = "09120000001", district = "نارنجستان"
            ),
            listing(
                "پروژه تندگویان، واحد ۸۵ متری", "پروژه تندگویان",
                5_100_000_000L, 85, 2, "sheypoor", 40, district = "تندگویان"
            ),
            listing(
                "رونیکا پالاس تهرانسر، ۱۳۰ متر ۳ خواب", "رونیکا پالاس تهرانسر",
                9_400_000_000L, 130, 3, "divar", 50, phone = "09301234567", district = "تهرانسر"
            ),
            listing(
                "آرمان هوا فضا، آپارتمان ۱۰۰ متر", "آرمان هوا فضا",
                6_900_000_000L, 100, 2, "sheypoor", 60, district = "هوا فضا"
            ),
            listing(
                "رونیکا پالاس ایرانیان، ۱۱۵ متر", "رونیکا پالاس ایرانیان",
                8_200_000_000L, 115, 3, "divar", 80, phone = "09401234567", district = "ایرانیان"
            ),
            listing(
                "واحد آماده منطقه ۲۲، ۱۰۰ متر دو خواب", "واحد های آماده منطقه ۲۲",
                6_600_000_000L, 100, 2, "sheypoor", 100, district = "منطقه ۲۲"
            ),
            listing(
                "پیش فروش نارنجستان ۶، ابنیه سازان آکام، ۱۱۰ متر", "فایل های آماده و پیش فروش سه ماهه تحویل نارنجستان ۶",
                7_100_000_000L, 110, 3, "sheypoor", 130, preSale = true, phone = "09120000002"
            ),
            listing(
                "خریدار برای رونیکا پلاس آبشار منطقه ۲۲، بودجه ۸ میلیارد", "رونیکا پلاس آبشار منطقه ۲۲",
                null, 110, 2, "divar", 9, buyer = true, phone = "09123334455"
            ),
            listing(
                "درخواست خرید رونیکا پلاس پیروزی، حدود ۱۰۰ متر", "رونیکا پلاس پیروزی",
                null, 100, 2, "sheypoor", 15, buyer = true, phone = "09364445566"
            )
        )
    }
}
