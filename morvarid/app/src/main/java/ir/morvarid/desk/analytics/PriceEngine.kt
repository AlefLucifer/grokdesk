package ir.morvarid.desk.analytics

import ir.morvarid.desk.data.db.AreaEntity
import ir.morvarid.desk.data.db.ListingEntity
import ir.morvarid.desk.data.db.PricePointEntity
import kotlin.math.abs
import kotlin.math.roundToInt

enum class HotStatus { HOT, WARM, COLD }

enum class FairLabel(val text: String) {
    GOLD("فرصت طلایی"),
    BELOW("زیر قیمت منصفانه"),
    FAIR("منصفانه"),
    ABOVE("کمی بالاتر"),
    HIGH("خیلی گران"),
    UNKNOWN("بدون معیار")
}

/** Below-market listings worth calling a buyer about first. */
val FairLabel.isOpportunity: Boolean
    get() = this == FairLabel.GOLD || this == FairLabel.BELOW

data class AreaStats(
    val areaId: Long,
    val areaName: String = "",
    val count: Int = 0,
    val medianPerMeter: Long? = null,
    val medianTotal: Long? = null,
    val avgTotal: Long? = null,
    val minTotal: Long? = null,
    val maxTotal: Long? = null,
    val newLast7d: Int = 0,
    val newPrev7d: Int = 0,
    val trendPercent: Double = 0.0,
    val hotScore: Int = 0,
    val status: HotStatus = HotStatus.COLD
) {
    companion object {
        fun empty(areaId: Long, areaName: String = "") = AreaStats(areaId = areaId, areaName = areaName)
    }
}

data class FairResult(
    val label: FairLabel,
    val diffPercent: Double,
    val fairPrice: Long?
)

/**
 * Pricing intelligence: what the area actually trades at, and how a single file
 * compares with it.
 */
object PriceEngine {

    private const val DAY = 24L * 3600 * 1000

    fun median(values: List<Long>): Long? {
        if (values.isEmpty()) return null
        val s = values.sorted()
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2
    }

    fun statsFor(
        area: AreaEntity,
        listings: List<ListingEntity>,
        points: List<PricePointEntity>,
        now: Long
    ): AreaStats {
        val active = listings.filter { it.status == "active" }
        val perMeters = active.mapNotNull { it.pricePerMeter }.filter { it > 0 }
        val totals = active.mapNotNull { it.priceTotal }.filter { it > 0 }

        val weekAgo = now - 7 * DAY
        val twoWeeksAgo = now - 14 * DAY
        val newLast7d = active.count { it.firstSeen >= weekAgo }
        val newPrev7d = active.count { it.firstSeen >= twoWeeksAgo && it.firstSeen < weekAgo }
        val trendPercent = when {
            newPrev7d == 0 && newLast7d == 0 -> 0.0
            newPrev7d == 0 -> 100.0
            else -> (newLast7d - newPrev7d) * 100.0 / newPrev7d
        }

        // Hotness: fresh supply (0..45), momentum (0..30), depth of market (0..25).
        val freshness = (newLast7d * 7).coerceAtMost(45)
        val momentum = when {
            trendPercent >= 50 -> 30
            trendPercent > 0 -> 20
            trendPercent == 0.0 -> 10
            trendPercent > -50 -> 5
            else -> 0
        }
        val depth = when {
            active.size >= 25 -> 25
            active.size >= 12 -> 18
            active.size >= 5 -> 10
            active.size >= 1 -> 4
            else -> 0
        }
        val hotScore = (freshness + momentum + depth).coerceIn(0, 100)
        val status = when {
            hotScore >= 55 -> HotStatus.HOT
            hotScore >= 25 -> HotStatus.WARM
            else -> HotStatus.COLD
        }

        return AreaStats(
            areaId = area.id,
            areaName = area.name,
            count = active.size,
            medianPerMeter = median(perMeters),
            medianTotal = median(totals),
            avgTotal = if (totals.isEmpty()) null else totals.sum() / totals.size,
            minTotal = totals.minOrNull(),
            maxTotal = totals.maxOrNull(),
            newLast7d = newLast7d,
            newPrev7d = newPrev7d,
            trendPercent = trendPercent,
            hotScore = hotScore,
            status = status
        )
    }

    /** What a fair asking price would be for this file, and how far the ask is from it. */
    fun fairFor(listing: ListingEntity, stats: AreaStats): FairResult {
        val fair = when {
            listing.pricePerMeter != null && stats.medianPerMeter != null && listing.meter != null && listing.meter > 0 ->
                stats.medianPerMeter * listing.meter
            listing.meter != null && listing.meter > 0 && stats.medianPerMeter != null ->
                stats.medianPerMeter * listing.meter
            else -> stats.medianTotal
        }
        if (fair == null || fair <= 0) return FairResult(FairLabel.UNKNOWN, 0.0, null)
        val ask = listing.priceTotal ?: return FairResult(FairLabel.UNKNOWN, 0.0, fair)
        if (ask <= 0) return FairResult(FairLabel.UNKNOWN, 0.0, fair)
        val diff = (ask - fair) * 100.0 / fair
        val label = when {
            diff <= -15 -> FairLabel.GOLD
            diff <= -5 -> FairLabel.BELOW
            diff < 5 -> FairLabel.FAIR
            diff < 15 -> FairLabel.ABOVE
            else -> FairLabel.HIGH
        }
        return FairResult(label, diff, fair)
    }

    /** Buyer requests carry no price, so they are judged on the area median alone. */
    fun fairForBuyerRequest(listing: ListingEntity, stats: AreaStats): FairResult =
        if (listing.isBuyerRequest) {
            FairResult(FairLabel.UNKNOWN, 0.0, stats.medianTotal)
        } else {
            FairResult(FairLabel.UNKNOWN, 0.0, null)
        }

    fun hotText(status: HotStatus): String = when (status) {
        HotStatus.HOT -> "داغ"
        HotStatus.WARM -> "پایدار"
        HotStatus.COLD -> "کند"
    }

    /** Ranks listings for the "hot files first" ordering. */
    fun hotnessOf(
        listing: ListingEntity,
        stats: AreaStats,
        now: Long
    ): Int {
        var score = stats.hotScore / 4
        val age = now - listing.firstSeen
        score += when {
            age < 6 * 3600 * 1000L -> 30
            age < 24 * 3600 * 1000L -> 22
            age < 3 * DAY -> 12
            age < 7 * DAY -> 5
            else -> 0
        }
        val fair = fairFor(listing, stats)
        score += when (fair.label) {
            FairLabel.GOLD -> 25
            FairLabel.BELOW -> 15
            FairLabel.FAIR -> 5
            else -> 0
        }
        if (listing.isBuyerRequest) score += 8
        return score.coerceIn(0, 100)
    }

    fun deltaText(delta: Double): String {
        val sign = if (delta >= 0) "+" else "−"
        val a = abs(delta)
        val body = if (a >= 100) a.roundToInt().toString() else peFixed(a, 1)
        return sign + body + "٪"
    }
}


private fun peFixed(v: Double, decimals: Int): String {
    val pattern = if (decimals <= 0) "0" else "0." + "#".repeat(decimals)
    return java.text.DecimalFormat(pattern, java.text.DecimalFormatSymbols(java.util.Locale.US)).format(v)
}
