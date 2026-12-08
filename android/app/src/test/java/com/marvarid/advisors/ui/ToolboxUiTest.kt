package com.marvarid.advisors.ui

import com.marvarid.advisors.domain.DealType
import com.marvarid.advisors.domain.ListingAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Formatting used across the toolbox screens must stay Persian and human-readable. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ToolboxUiTest {

    @Test
    fun tomanFormatsInBillionsAndMillions() {
        assertEquals("۱۲.۰۰ میلیارد تومان", formatToman(12_000_000_000L))
        assertEquals("۳۵۰ میلیون تومان", formatToman(350_000_000L))
        assertEquals("نامشخص", formatToman(null))
    }

    @Test
    fun persianDigitsInPlainNumbers() {
        assertEquals("۱۲۰", formatPlain(120))
        assertEquals("نامشخص", formatPlain(null))
    }

    @Test
    fun parseNumberAcceptsPersianDigits() {
        assertEquals(12.5, parseNumber("۱۲٫۵")!!, 0.0001)
        assertEquals(null, parseNumber("abc"))
    }

    @Test
    fun analyzerDealTypeFeedsFilters() {
        assertEquals(DealType.PRESALE, ListingAnalyzer.analyze("", "پیش فروش").dealType)
    }
}
