package com.marvarid.advisors.text

import org.junit.Assert.assertEquals
import org.junit.Test

class PersianTextTest {

    @Test
    fun mapsArabicKafAndYehToPersianForms() {
        // Arabic kaf + teh + alef + beh
        assertEquals("کتاب", PersianText.normalize("\u0643\u062A\u0627\u0628"))
        // "ملكي" written with Arabic kaf and Arabic yeh
        assertEquals("ملکی", PersianText.normalize("ملكي"))
    }

    @Test
    fun convertsPersianAndArabicDigitsToAscii() {
        assertEquals("0912 123 4567", PersianText.normalize("۰۹۱۲ ١٢٣ ۴۵۶۷"))
        assertEquals("120", PersianText.normalize("۱۲۰"))
    }

    @Test
    fun dropsZeroWidthNonJoinerAndHarakat() {
        assertEquals("میخواهم", PersianText.normalize("می\u200Cخواهم"))
        assertEquals("سلام", PersianText.normalize("سَلام"))
    }

    @Test
    fun collapsesWhitespaceAndLowercasesLatin() {
        assertEquals("ronika palace", PersianText.normalize("  Ronika   Palace\n"))
    }

    @Test
    fun toPersianDigitsOnlyTouchesDigits() {
        assertEquals("۱۲ متر", PersianText.toPersianDigits("12 متر"))
    }

    @Test
    fun wordNumbersAndFloorWordsResolve() {
        assertEquals(2, PersianText.wordNumbers["دو"])
        assertEquals(0, PersianText.floorWords["همکف"])
    }
}
