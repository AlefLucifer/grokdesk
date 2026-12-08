package com.marvarid.advisors.data

import com.marvarid.advisors.domain.AppState
import com.marvarid.advisors.domain.DealType
import com.marvarid.advisors.domain.Listing
import com.marvarid.advisors.domain.ListingAnalysis
import com.marvarid.advisors.domain.ListingAnalyzer
import com.marvarid.advisors.domain.ListingSource
import com.marvarid.advisors.domain.OwnerVerdict
import com.marvarid.advisors.domain.RawListing
import com.marvarid.advisors.domain.Stage
import com.marvarid.advisors.text.PersianText

data class IngestOutcome(
    val state: AppState,
    /** Newly stored personal ads that should trigger an alert. */
    val newPersonal: List<Listing>,
    val newStored: Int,
    val duplicates: Int,
    val rejectedAgency: Int,
)

/**
 * Turns raw feed items into stored listings. Pure function: no Android, no I/O,
 * so the dedupe and filtering rules are covered by plain unit tests.
 */
object Ingest {

    const val SYSTEM_TAG = "پایش خودکار"

    fun ingest(
        state: AppState,
        raw: List<RawListing>,
        now: Long,
        newId: () -> String,
    ): IngestOutcome {
        var current = state
        val newPersonal = mutableListOf<Listing>()
        var duplicates = 0
        var rejected = 0
        var stored = 0
        val seen = current.listings.map { it.fingerprint }.toMutableSet()

        for (item in raw) {
            val normalized = PersianText.normalize("${item.title}\n${item.text}")
            val fingerprint = ListingAnalyzer.fingerprint(item.externalId, normalized)
            if (!seen.add(fingerprint)) {
                duplicates++
                continue
            }
            val analysis = ListingAnalyzer.analyze(
                rawTitle = item.title,
                rawText = item.text,
                businessAccount = item.businessAccount,
                knownAgencyPhones = current.agencyPhones,
            )
            if (analysis.verdict == OwnerVerdict.AGENCY) {
                rejected++
                continue
            }
            val listing = buildListing(
                id = newId(),
                title = item.title,
                text = item.text,
                url = item.url,
                source = ListingSource.FEED,
                fingerprint = fingerprint,
                analysis = analysis,
                tag = SYSTEM_TAG,
                now = now,
            )
            current = current.copy(listings = current.listings + listing)
            stored++
            if (analysis.verdict == OwnerVerdict.PERSONAL) newPersonal += listing
        }
        return IngestOutcome(
            state = current,
            newPersonal = if (current.alertsEnabled) newPersonal else emptyList(),
            newStored = stored,
            duplicates = duplicates,
            rejectedAgency = rejected,
        )
    }

    fun buildListing(
        id: String,
        title: String,
        text: String,
        url: String?,
        source: ListingSource,
        fingerprint: String,
        analysis: ListingAnalysis,
        tag: String,
        now: Long,
    ): Listing = Listing(
        id = id,
        title = title.ifBlank { "آگهی ${analysis.dealType.label}" },
        text = text,
        url = url,
        source = source,
        fingerprint = fingerprint,
        project = analysis.project,
        dealType = analysis.dealType,
        area = analysis.area,
        rooms = analysis.rooms,
        floor = analysis.floor,
        phone = analysis.mobile ?: analysis.landlines.firstOrNull(),
        priceToman = analysis.priceToman,
        depositToman = analysis.depositToman,
        rentToman = analysis.rentToman,
        verdict = analysis.verdict,
        stage = Stage.NEW,
        followUpAt = null,
        reports = emptyList(),
        createdByTag = tag,
        createdAt = now,
        updatedAt = now,
    )

    /** Convenience for manual entry: deal type typed by the advisor overrides the detected one when chosen. */
    fun applyDealOverride(analysis: ListingAnalysis, override: DealType?): ListingAnalysis =
        if (override == null) analysis else analysis.copy(dealType = override)
}
