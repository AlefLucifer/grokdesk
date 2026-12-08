package com.marvarid.advisors.domain

enum class Role { ADMIN, ADVISOR }

enum class DealType(val label: String) {
    SALE("فروش / آماده"),
    FULL_MORTGAGE("رهن کامل"),
    MORTGAGE_RENT("رهن و اجاره"),
    PRESALE("پیش‌فروش"),
}

enum class Stage(val label: String) {
    NEW("جدید"),
    CALLED("تماس گرفته شده"),
    VIEWING("قرار بازدید"),
    NEGOTIATING("در حال مذاکره"),
    CONTRACT_SIGNED("قرارداد موفق"),
    ARCHIVED("بایگانی"),
}

enum class OwnerVerdict(val label: String) {
    PERSONAL("شخصی (مالک)"),
    AGENCY("بنگاهی / املاک"),
    UNCERTAIN("نامشخص"),
}

enum class ListingSource(val label: String) {
    MANUAL("ثبت دستی"),
    FEED("پایش خودکار"),
}

data class Account(
    val id: String,
    val username: String,
    val passwordHashHex: String,
    val saltHex: String,
    val fullName: String,
    val tag: String,
    val role: Role,
    val active: Boolean,
    val createdAt: Long,
)

data class Report(val id: String, val text: String, val at: Long, val byTag: String)

data class Listing(
    val id: String,
    val title: String,
    val text: String,
    val url: String?,
    val source: ListingSource,
    val fingerprint: String,
    val project: String?,
    val dealType: DealType,
    val area: Int?,
    val rooms: Int?,
    val floor: Int?,
    val phone: String?,
    val priceToman: Long?,
    val depositToman: Long?,
    val rentToman: Long?,
    val verdict: OwnerVerdict,
    val stage: Stage,
    val followUpAt: Long?,
    val reports: List<Report>,
    val createdByTag: String,
    val createdAt: Long,
    val updatedAt: Long,
)

data class Customer(
    val id: String,
    val fullName: String,
    val phone: String,
    val notes: String,
    val projects: List<String>,
    val dealType: DealType,
    val budgetToman: Long?,
    val marginPercent: Int,
    val minArea: Int?,
    val stage: Stage,
    val followUpAt: Long?,
    val createdByTag: String,
    val createdAt: Long,
    val updatedAt: Long,
)

/** A raw item pulled from a monitored feed before analysis. */
data class RawListing(
    val externalId: String,
    val title: String,
    val text: String,
    val url: String? = null,
    val businessAccount: Boolean = false,
)

data class AppState(
    val accounts: List<Account> = emptyList(),
    val listings: List<Listing> = emptyList(),
    val customers: List<Customer> = emptyList(),
    val feedUrls: List<String> = emptyList(),
    val sessionAccountId: String? = null,
    val agencyPhones: List<String> = emptyList(),
    val alertsEnabled: Boolean = true,
)
