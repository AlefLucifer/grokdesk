package com.marvarid.advisors.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListingAnalyzerTest {

    private val personalAd = "فروش آپارتمان ۱۲۰ متری در رونیکا پالاس ایرانیان، تهرانسر. " +
        "دو خوابه، طبقه ۴. قیمت ۱۲ میلیارد تومان. مالک هستم بدون واسطه. ۰۹۱۲۱۲۳۴۵۶۷۸"

    @Test
    fun extractsCoreFactsFromPersonalAd() {
        val a = ListingAnalyzer.analyze("", personalAd)
        assertEquals(120, a.area)
        assertEquals(2, a.rooms)
        assertEquals(4, a.floor)
        assertEquals("09121234567", a.mobile)
        assertEquals(12_000_000_000L, a.priceToman)
        assertEquals(DealType.SALE, a.dealType)
        assertEquals("رونیکا پالاس ایرانیان، تهرانسر", a.project)
    }

    @Test
    fun personalAdIsClassifiedAsOwner() {
        assertEquals(OwnerVerdict.PERSONAL, ListingAnalyzer.analyze("", personalAd).verdict)
    }

    @Test
    fun agencyAdWithLandlineIsRejected() {
        val text = "مشاور املاک آرامش: فروش واحد ۸۰ متری نارنجسان ششم، کارمزد ندارد. ۰۲۱-۸۸۰۰۱۲۳۴"
        val a = ListingAnalyzer.analyze("", text)
        assertEquals(OwnerVerdict.AGENCY, a.verdict)
        assertEquals(listOf("02188001234"), a.landlines)
        assertNull(a.mobile)
    }

    @Test
    fun businessAccountFlagForcesAgency() {
        assertEquals(OwnerVerdict.AGENCY, ListingAnalyzer.analyze("", personalAd, businessAccount = true).verdict)
    }

    @Test
    fun knownOfficePhoneLowersScore() {
        val plain = ListingAnalyzer.analyze("", personalAd)
        val flagged = ListingAnalyzer.analyze("", personalAd, knownAgencyPhones = listOf("09121234567"))
        assertNotEquals(plain.score, flagged.score)
        assertEquals(plain.score - 6, flagged.score)
    }

    @Test
    fun adWithoutSignalsIsUncertain() {
        val a = ListingAnalyzer.analyze("", "فروش واحد ۶۰ متری طبقه سوم، قیمت ۴ میلیارد")
        assertEquals(OwnerVerdict.UNCERTAIN, a.verdict)
        assertEquals(60, a.area)
        assertEquals(3, a.floor)
    }

    @Test
    fun detectsDealTypesIncludingZwnjVariants() {
        assertEquals(DealType.FULL_MORTGAGE, ListingAnalyzer.analyze("", "رهن کامل واحد ۹۰ متری").dealType)
        assertEquals(DealType.MORTGAGE_RENT, ListingAnalyzer.analyze("", "رهن و اجاره، ودیعه ۳ میلیارد").dealType)
        assertEquals(DealType.PRESALE, ListingAnalyzer.analyze("", "پیش\u200Cفروش واحد نگین پیروزی").dealType)
    }

    @Test
    fun parsesDepositAndRentAmounts() {
        val a = ListingAnalyzer.analyze("", "رهن و اجاره؛ ودیعه ۳ میلیارد، اجاره ۳۵ میلیون تومان")
        assertEquals(3_000_000_000L, a.depositToman)
        assertEquals(35_000_000L, a.rentToman)
    }

    @Test
    fun detectsTargetProjectsFromCatalog() {
        val a = ListingAnalyzer.analyze("", "پیش‌فروش در تند گویان، ۷۵ متر")
        assertEquals("تند گویان", a.project)
        val b = ListingAnalyzer.analyze("", "واحد آماده در چیتگر ۱۰۰ متری")
        assertEquals("تمام واحدهای آماده، رهن کامل و رهن و اجاره منطقه ۲۲", b.project)
    }

    @Test
    fun fingerprintIsStableAndDependsOnId() {
        val f1 = ListingAnalyzer.fingerprint("x1", "متن")
        assertEquals(f1, ListingAnalyzer.fingerprint("x1", "متن"))
        assertNotEquals(f1, ListingAnalyzer.fingerprint("x2", "متن"))
    }
}
