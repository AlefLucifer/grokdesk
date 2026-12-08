package com.marvarid.advisors.domain

import com.marvarid.advisors.text.PersianText

data class CommissionResult(
    val commissionToman: Long,
    val vatToman: Long,
    val totalToman: Long,
    val advisorShareToman: Long,
)

/**
 * Commission calculator. The rate is an input, not a hard-coded table: the
 * union publishes its tariff per deal type and it changes over time, so the
 * advisor enters the current percentage. VAT is 10% on top of commission.
 */
object CommissionCalculator {
    const val VAT_PERCENT = 10.0
    const val DEFAULT_RATE_PERCENT = 2.0

    fun calculate(
        dealValueToman: Long,
        ratePercent: Double,
        advisorSharePercent: Double,
    ): CommissionResult {
        require(dealValueToman >= 0) { "مبلغ معامله منفی است" }
        require(ratePercent in 0.0..10.0) { "نرخ کمیسیون نامعتبر است" }
        require(advisorSharePercent in 0.0..100.0) { "سهم مشاور نامعتبر است" }
        val commission = dealValueToman * ratePercent / 100.0
        val vat = commission * VAT_PERCENT / 100.0
        val total = commission + vat
        val advisorShare = total * advisorSharePercent / 100.0
        return CommissionResult(
            commissionToman = commission.toLong(),
            vatToman = vat.toLong(),
            totalToman = total.toLong(),
            advisorShareToman = advisorShare.toLong(),
        )
    }
}

object ContactScript {
    /** First call to the owner. Written as plain Persian; the tag is the advisor's display name tag. */
    fun firstCall(advisorTag: String, project: String?, dealType: DealType): String {
        val subject = project ?: "ملک آگهی‌شده"
        val intent = when (dealType) {
            DealType.SALE -> "فروش"
            DealType.PRESALE -> "پیش‌فروش"
            DealType.FULL_MORTGAGE -> "رهن کامل"
            DealType.MORTGAGE_RENT -> "رهن و اجاره"
        }
        return """
            سلام، وقت بخیر. بنده $advisorTag از مجموعه مشاوران مروارید هستم.
            در مورد آگهی $intent $subject تماس گرفتم.
            ببخشید، واحد هنوز آماده $intent است؟
            متراژ دقیق و طبقه‌ی واحد چقدر است و آیا امکان بازدید در یکی از روزهای این هفته هست؟
            اگر مایل باشید، مشتری‌های معتبری دارم که با همین مشخصات به دنبال ملک هستند؛ حضوری هم صحبت می‌کنیم.
        """.trimIndent()
    }

    /** Text sent to a customer over messaging apps when a listing matches. */
    fun customerPitch(customerName: String, advisorTag: String, listingTitle: String, priceToman: Long?, area: Int?): String {
        val price = priceToman?.let { "قیمت: ${PersianText.toPersianDigits(formatMillions(it))}" } ?: "قیمت: با هماهنگی"
        val size = area?.let { "متراژ: ${PersianText.toPersianDigits(it.toString())} متر" } ?: ""
        return listOf(
            "سلام $customerName عزیز،",
            "فرصتی مناسب با مشخصات درخواستی شما پیدا شده:",
            listingTitle,
            listOf(price, size).filter { it.isNotBlank() }.joinToString(" | "),
            "برای بازدید و اطلاعات بیشتر با من تماس بگیرید. — $advisorTag، مشاوران مروارید",
        ).joinToString("\n")
    }

    internal fun formatMillions(toman: Long): String {
        val millions = toman / 1_000_000.0
        return if (millions >= 1000) "%.2f میلیارد تومان".format(millions / 1000)
        else "%,.0f میلیون تومان".format(millions)
    }
}

object ContractChecklist {
    val steps: List<String> = listOf(
        "۱. احراز مالکیت: سند و استعلام اولیه از مالک گرفته و با شناسنامه/کارت ملی تطبیق داده شود.",
        "۲. بازدید حضوری و ثبت مشخصات دقیق: متراژ، طبقه، وضعیت واحد و امکانات، با عکس.",
        "۳. توافق قیمت و شرایط پرداخت: قیمت نهایی، ودیعه/پیش‌پرداخت و زمان‌بندی کتبی شود.",
        "۴. تنظیم پیش‌نویس قرارداد و امضای مبایعه/اجاره‌نامه در حضور طرفین و شهود در صورت نیاز.",
        "۵. ثبت نهایی، پرداخت کمیسیون طبق تعرفه اتحادیه (به‌همراه ۱۰٪ ارزش افزوده) و بایگانی مدارک.",
    )
}
