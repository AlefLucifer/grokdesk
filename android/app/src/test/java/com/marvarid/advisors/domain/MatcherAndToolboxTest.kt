package com.marvarid.advisors.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MatcherAndToolboxTest {

    private val customer = CustomerProfile(
        dealType = DealType.SALE,
        budgetToman = 10_000_000_000L,
        marginPercent = 10,
        minArea = 100,
        wantedProjects = emptyList(),
    )

    private fun listing(
        deal: DealType = DealType.SALE,
        price: Long? = 10_500_000_000L,
        area: Int? = 120,
        project: String? = null,
    ) = ListingFacts(deal, price, area, project)

    @Test
    fun withinMarginIsEligibleWithExpectedScore() {
        val r = Matcher.score(customer, listing())
        // deal 40 + inside margin 20 + area 15 + no project preference 15
        assertEquals(90, r.percent)
        assertTrue(r.eligible)
    }

    @Test
    fun withinBudgetScoresHigher() {
        assertEquals(100, Matcher.score(customer, listing(price = 9_000_000_000L)).percent)
    }

    @Test
    fun dealTypeMismatchIsHardReject() {
        val r = Matcher.score(customer, listing(deal = DealType.MORTGAGE_RENT))
        assertEquals(0, r.percent)
        assertFalse(r.eligible)
    }

    @Test
    fun priceAboveNegotiationCeilingIsRejected() {
        assertFalse(Matcher.score(customer, listing(price = 12_000_000_000L)).eligible)
    }

    @Test
    fun areaBelowMinimumIsRejected() {
        assertFalse(Matcher.score(customer, listing(area = 80)).eligible)
    }

    @Test
    fun unknownAreaIsPenalisedNotRejected() {
        val r = Matcher.score(customer, listing(area = null, price = 9_000_000_000L))
        assertEquals(92, r.percent)
        assertTrue(r.eligible)
    }

    @Test
    fun wantedProjectMustMatch() {
        val c = customer.copy(wantedProjects = listOf("رونیکا پالاس کوهک"))
        assertFalse(Matcher.score(c, listing(project = "نارنجسان ششم")).eligible)
        assertTrue(Matcher.score(c, listing(project = "رونیکا پالاس کوهک")).eligible)
    }

    @Test
    fun catalogHasTenDefaultTargets() {
        assertEquals(10, TargetCatalog.defaults.size)
    }

    @Test
    fun commissionPlusVatAndAdvisorShare() {
        // 10 billion toman deal, 2% commission, 10% VAT on top, advisor keeps 50%
        val r = CommissionCalculator.calculate(10_000_000_000L, 2.0, 50.0)
        assertEquals(200_000_000L, r.commissionToman)
        assertEquals(20_000_000L, r.vatToman)
        assertEquals(220_000_000L, r.totalToman)
        assertEquals(110_000_000L, r.advisorShareToman)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsAbsurdRate() {
        CommissionCalculator.calculate(1_000L, 50.0, 50.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNegativeDeal() {
        CommissionCalculator.calculate(-1L, 2.0, 50.0)
    }

    @Test
    fun scriptContainsTagAndProject() {
        val s = ContactScript.firstCall("علی", "نارنجسان ششم", DealType.SALE)
        assertTrue("tag missing", s.contains("علی"))
        assertTrue("project missing", s.contains("نارنجسان ششم"))
    }

    @Test
    fun checklistHasFiveSteps() {
        assertEquals(5, ContractChecklist.steps.size)
    }
}
