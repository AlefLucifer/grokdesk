package ir.morvarid.desk.vm

/** How the file list is ordered. */
enum class RowSort(val label: String) {
    HOT("داغ‌ترین"),
    NEW("جدیدترین"),
    PRICE_HIGH("گران‌ترین"),
    PRICE_LOW("ارزان‌ترین"),
    METER("بزرگ‌ترین")
}

/**
 * The file-list filter. One project can hold units of the same brand in several
 * neighbourhoods, so filtering by *rule* (project / locality / ready-only) is the primary
 * axis and free text is only a refinement.
 */
data class ListingFilter(
    val areaId: Long? = null,
    val query: String = "",
    val readyOnly: Boolean = false,
    val preSaleOnly: Boolean = false,
    val buyersOnly: Boolean = false,
    val offersOnly: Boolean = false,
    val opportunityOnly: Boolean = false,
    val withNearMiss: Boolean = false,
    val minPrice: Long? = null,
    val maxPrice: Long? = null,
    val sort: RowSort = RowSort.HOT
) {
    val isDefault: Boolean
        get() = areaId == null && query.isBlank() && !readyOnly && !preSaleOnly &&
            !buyersOnly && !offersOnly && !opportunityOnly && !withNearMiss &&
            minPrice == null && maxPrice == null && sort == RowSort.HOT

    /** How many refinements are on, for the filter button badge. */
    val activeCount: Int
        get() = listOf(
            query.isNotBlank(), readyOnly, preSaleOnly, buyersOnly, offersOnly,
            opportunityOnly, withNearMiss, minPrice != null, maxPrice != null,
            sort != RowSort.HOT
        ).count { it }

    fun summary(): String {
        val parts = mutableListOf<String>()
        if (query.isNotBlank()) parts += "«$query»"
        if (readyOnly) parts += "آمادهٔ تحویل"
        if (preSaleOnly) parts += "پیش‌فروش"
        if (buyersOnly) parts += "درخواست خرید"
        if (offersOnly) parts += "فروش"
        if (opportunityOnly) parts += "فرصت قیمتی"
        if (withNearMiss) parts += "نزدیک‌ها"
        if (minPrice != null || maxPrice != null) parts += "بازهٔ قیمت"
        if (sort != RowSort.HOT) parts += RowSort.HOT.let { sort.label }
        return parts.joinToString(" · ")
    }
}

/** A titled block of the file list: one project, or the rejected-but-close pile. */
data class RowGroup(
    val title: String,
    val areaId: Long?,
    val accentHex: String,
    val rows: List<ListingRow>,
    val isNearMiss: Boolean = false
)
