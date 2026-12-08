package com.marvarid.advisors.data

import com.marvarid.advisors.domain.AppState
import com.marvarid.advisors.domain.OwnerVerdict
import com.marvarid.advisors.domain.RawListing
import org.junit.Assert.assertEquals
import org.junit.Test

class IngestTest {

    private val personal = RawListing(
        externalId = "a1",
        title = "فروش ۱۲۰ متری",
        text = "مالک هستم، بدون واسطه. ۱۲۰ متر، دو خوابه، قیمت ۱۲ میلیارد تومان، ۰۹۱۲۱۲۳۴۵۶۷۸",
    )
    private val agency = RawListing(
        externalId = "a2",
        title = "مشاور املاک آرامش",
        text = "فروش واحد ۸۰ متری، کارمزد ندارد، تماس ۰۹۱۳۱۱۱۲۲۳۳",
    )
    private val unknown = RawListing(externalId = "u1", title = "فروش", text = "واحد ۶۰ متری طبقه سوم")

    private var counter = 0
    private fun newId(): String = "id-${counter++}"

    @Test
    fun storesOnlyNonAgencyAdsAndDeduplicates() {
        val out = Ingest.ingest(AppState(), listOf(personal, personal, agency, unknown), now = 1L, newId = ::newId)
        assertEquals(2, out.newStored)
        assertEquals(1, out.duplicates)
        assertEquals(1, out.rejectedAgency)
        assertEquals(2, out.state.listings.size)
        assertEquals(1, out.newPersonal.size)
        assertEquals(OwnerVerdict.PERSONAL, out.newPersonal.first().verdict)
    }

    @Test
    fun secondPollDoesNotDuplicate() {
        val first = Ingest.ingest(AppState(), listOf(personal), now = 1L, newId = ::newId)
        val second = Ingest.ingest(first.state, listOf(personal), now = 2L, newId = ::newId)
        assertEquals(0, second.newStored)
        assertEquals(1, second.duplicates)
        assertEquals(0, second.newPersonal.size)
    }

    @Test
    fun alertsCanBeSilenced() {
        val out = Ingest.ingest(AppState(alertsEnabled = false), listOf(personal), now = 1L, newId = ::newId)
        assertEquals(1, out.newStored)
        assertEquals(0, out.newPersonal.size)
    }
}
