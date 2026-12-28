package ir.morvarid.desk.scrape

/** A normalised ad, independent of which site it came from. */
data class ScrapedListing(
    val source: String,                 // divar | sheypoor
    val sourceId: String,
    val title: String,
    val description: String = "",
    val priceTotal: Long? = null,       // Toman
    val meter: Int? = null,
    val rooms: Int? = null,
    val yearBuilt: Int? = null,
    val floor: String? = null,
    val isBuyerRequest: Boolean = false,
    val isPreSale: Boolean = false,
    /** Ready-to-move («آماده», «نوساز»…). Derived from the text by the repository when false. */
    val isReady: Boolean = false,
    val sellerName: String? = null,
    val phone: String? = null,
    val url: String? = null,
    val imageUrl: String? = null,
    val district: String? = null,
    val postedLabel: String? = null
)

data class ScrapeReport(
    val areasScanned: Int = 0,
    val queries: Int = 0,
    val fetched: Int = 0,
    val added: Int = 0,
    val errors: Int = 0,
    val durationMs: Long = 0,
    val newListings: List<ScrapedListing> = emptyList()
) {
    val ok: Boolean get() = errors == 0
}
