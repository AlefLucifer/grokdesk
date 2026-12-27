package ir.morvarid.desk.data.repo

import ir.morvarid.desk.analytics.AreaStats
import ir.morvarid.desk.analytics.PriceEngine
import ir.morvarid.desk.core.AreaRule
import ir.morvarid.desk.core.TextNorm
import ir.morvarid.desk.data.db.AreaDao
import ir.morvarid.desk.data.db.AreaEntity
import ir.morvarid.desk.data.db.CustomerDao
import ir.morvarid.desk.data.db.CustomerEntity
import ir.morvarid.desk.data.db.InteractionDao
import ir.morvarid.desk.data.db.InteractionEntity
import ir.morvarid.desk.data.db.ListingDao
import ir.morvarid.desk.data.db.ListingEntity
import ir.morvarid.desk.data.db.PricePointDao
import ir.morvarid.desk.data.db.PricePointEntity
import ir.morvarid.desk.data.db.ReminderDao
import ir.morvarid.desk.data.db.ReminderEntity
import ir.morvarid.desk.scrape.ScrapedListing
import kotlinx.coroutines.flow.Flow

// ---------------------------------------------------------------------------

class AreaRepository(
    private val areaDao: AreaDao,
    private val listingDao: ListingDao,
    private val pricePointDao: PricePointDao
) {
    fun observeAll(): Flow<List<AreaEntity>> = areaDao.observeAll()
    fun observeActive(): Flow<List<AreaEntity>> = areaDao.observeActive()
    suspend fun all(): List<AreaEntity> = areaDao.all()
    suspend fun active(): List<AreaEntity> = areaDao.active()
    suspend fun byId(id: Long): AreaEntity? = areaDao.byId(id)

    suspend fun add(
        name: String,
        keywords: List<String>,
        colorHex: String,
        preset: Boolean = false,
        project: String = "",
        locality: String = "",
        onlyReady: Boolean = false
    ): Long =
        areaDao.insert(
            AreaEntity(
                name = name.trim(),
                keywords = TextNorm.keywordsToJson(keywords),
                project = project.trim(),
                locality = locality.trim(),
                onlyReady = onlyReady,
                colorHex = colorHex,
                isPreset = preset,
                sortOrder = (areaDao.all().maxOfOrNull { it.sortOrder } ?: 0) + 1,
                createdAt = System.currentTimeMillis()
            )
        )

    suspend fun addEntity(entity: AreaEntity): Long = areaDao.insert(entity)

    suspend fun update(area: AreaEntity) = areaDao.update(area)

    suspend fun delete(area: AreaEntity) {
        // Un-file everything the rule owned, including the near-misses it was holding.
        listingDao.all()
            .filter { it.areaId == area.id || it.nearMissAreaId == area.id }
            .forEach {
                listingDao.update(
                    it.copy(
                        areaId = if (it.areaId == area.id) null else it.areaId,
                        areaName = if (it.areaId == area.id) "" else it.areaName,
                        nearMissAreaId = if (it.nearMissAreaId == area.id) null else it.nearMissAreaId,
                        matchHint = if (it.nearMissAreaId == area.id) "" else it.matchHint
                    )
                )
            }
        pricePointDao.deleteForArea(area.id)
        areaDao.delete(area.id)
    }

    /**
     * Strict rule match: an ad belongs to a project only when every must-group of that
     * project (name, locality, ready-only) is present in its text. Near misses are
     * reported but never assigned, so a district search cannot flood a project list.
     */
    suspend fun matchOutcome(text: String): AreaRule.Outcome =
        AreaRule.best(areaDao.active(), text)

    /** @return the strictly matching area, or null. */
    suspend fun matchArea(text: String): AreaEntity? = matchOutcome(text).area

    suspend fun stats(area: AreaEntity, now: Long = System.currentTimeMillis()): AreaStats {
        val listings = listingDao.byArea(area.id)
        val points = pricePointDao.byAreaSince(area.id, now - 30L * 24 * 3600 * 1000)
        return PriceEngine.statsFor(area, listings, points, now)
    }

    /** Ads that came close to this project's rule but were rejected, with the reason. */
    suspend fun nearMisses(areaId: Long): List<ListingEntity> =
        listingDao.nearMiss(areaId)
}

// ---------------------------------------------------------------------------

enum class UpsertResult { NEW, EXISTING }

class ListingRepository(
    private val listingDao: ListingDao,
    private val pricePointDao: PricePointDao,
    private val areaRepository: AreaRepository
) {
    fun observeAll(): Flow<List<ListingEntity>> = listingDao.observeAll()
    fun observeById(id: Long): Flow<ListingEntity?> = listingDao.observeById(id)
    fun observeByArea(areaId: Long): Flow<List<ListingEntity>> = listingDao.observeByArea(areaId)

    suspend fun byId(id: Long): ListingEntity? = listingDao.byId(id)
    suspend fun byPhone(phone: String): List<ListingEntity> = listingDao.byPhone(phone)
    suspend fun all(): List<ListingEntity> = listingDao.all()
    suspend fun latest(limit: Int): List<ListingEntity> = listingDao.latest(limit)
    suspend fun count(): Int = listingDao.count()
    suspend fun countSince(since: Long): Int = listingDao.countSince(since)
    suspend fun buyerCount(): Int = listingDao.buyerCount()

    /**
     * @param reclassify when true the freshly computed rule outcome wins over whatever
     * the row was filed under before — used by the scraper so tightening a rule on the
     * areas screen actually empties a project list on the next scan.
     */
    suspend fun upsert(listing: ListingEntity, reclassify: Boolean = false): UpsertResult {
        val existing = listingDao.bySourceId(listing.source, listing.sourceId)
        return if (existing == null) {
            val id = listingDao.insert(listing)
            if (listing.areaId != null && listing.pricePerMeter != null) {
                pricePointDao.insert(
                    PricePointEntity(
                        areaId = listing.areaId!!,
                        listingId = id,
                        pricePerMeter = listing.pricePerMeter,
                        priceTotal = listing.priceTotal,
                        at = listing.firstSeen
                    )
                )
            }
            UpsertResult.NEW
        } else {
            // Refresh the classification too: widening a rule on the areas screen should
            // re-file ads already in the database on the very next scan.
            listingDao.update(
                existing.copy(
                    lastSeen = maxOf(existing.lastSeen, listing.lastSeen),
                    updatedAt = System.currentTimeMillis(),
                    areaId = if (reclassify) listing.areaId else listing.areaId ?: existing.areaId,
                    areaName = if (reclassify) listing.areaName
                    else listing.areaName.ifBlank { existing.areaName },
                    isReady = listing.isReady || existing.isReady,
                    matchHint = listing.matchHint,
                    nearMissAreaId = listing.nearMissAreaId
                )
            )
            UpsertResult.EXISTING
        }
    }

    /**
     * Converts a scraped row into a stored listing. The area is assigned only on a strict
     * rule match; a near miss keeps `areaId = null` plus the reason and the candidate area
     * so the project screen can list it under «نزدیک‌ها».
     */
    suspend fun upsertScraped(raw: ScrapedListing): UpsertResult {
        val haystack = raw.title + " " + raw.description + " " + (raw.district ?: "") + " " +
            (raw.postedLabel ?: "")
        val outcome = areaRepository.matchOutcome(haystack)
        val area = if (outcome.verdict == AreaRule.Verdict.STRICT) outcome.area else null
        val perMeter = raw.meter?.let { m -> raw.priceTotal?.let { p -> if (m > 0) p / m else null } }
        val now = System.currentTimeMillis()
        val readyFromText = TextNorm.isReadyText(haystack)
        return upsert(
            ListingEntity(
                source = raw.source,
                sourceId = raw.sourceId,
                title = raw.title,
                description = raw.description,
                areaId = area?.id,
                areaName = area?.name ?: "",
                isReady = raw.isReady || readyFromText,
                matchHint = if (area == null) outcome.reason else "",
                nearMissAreaId = if (area == null && outcome.verdict == AreaRule.Verdict.NEAR) outcome.area?.id else null,
                priceTotal = raw.priceTotal,
                pricePerMeter = perMeter,
                meter = raw.meter,
                rooms = raw.rooms,
                yearBuilt = raw.yearBuilt,
                floor = raw.floor,
                isBuyerRequest = raw.isBuyerRequest,
                isPreSale = raw.isPreSale || TextNorm.isPreSaleText(haystack),
                sellerName = raw.sellerName,
                phone = raw.phone,
                url = raw.url,
                imageUrl = raw.imageUrl,
                district = raw.district,
                postedLabel = raw.postedLabel,
                firstSeen = now,
                lastSeen = now,
                updatedAt = now
            ),
            reclassify = true
        )
    }

    suspend fun insertManual(listing: ListingEntity): Long = listingDao.insert(listing)

    suspend fun update(listing: ListingEntity) = listingDao.update(listing)

    suspend fun setStatus(id: Long, status: String) =
        listingDao.setStatus(id, status, System.currentTimeMillis())

    suspend fun delete(id: Long) = listingDao.delete(id)

    suspend fun deleteSamples() = listingDao.deleteSamples()
}

// ---------------------------------------------------------------------------

class CrmRepository(
    private val customerDao: CustomerDao,
    private val reminderDao: ReminderDao,
    private val interactionDao: InteractionDao
) {
    fun observeCustomers(): Flow<List<CustomerEntity>> = customerDao.observeAll()
    fun observeCustomer(id: Long): Flow<CustomerEntity?> = customerDao.observeById(id)
    fun observePendingReminders(): Flow<List<ReminderEntity>> = reminderDao.observePending()
    fun observeRemindersFor(customerId: Long): Flow<List<ReminderEntity>> =
        reminderDao.observeForCustomer(customerId)

    fun observeInteractions(customerId: Long): Flow<List<InteractionEntity>> =
        interactionDao.observeForCustomer(customerId)

    suspend fun customers(): List<CustomerEntity> = customerDao.all()
    suspend fun customer(id: Long): CustomerEntity? = customerDao.byId(id)
    suspend fun customerByPhone(phone: String): CustomerEntity? = customerDao.byPhone(phone)
    suspend fun count(): Int = customerDao.count()

    /** Inserts, or updates in place when the phone already exists. */
    suspend fun saveCustomer(customer: CustomerEntity): Long {
        val existing = customerDao.byPhone(customer.phone)
        return if (existing == null) {
            customerDao.insert(customer)
        } else {
            customerDao.update(
                customer.copy(
                    id = existing.id,
                    createdAt = existing.createdAt,
                    updatedAt = System.currentTimeMillis()
                )
            )
            existing.id
        }
    }

    suspend fun deleteCustomer(id: Long) {
        reminderDao.deleteForCustomer(id)
        interactionDao.deleteForCustomer(id)
        customerDao.delete(id)
    }

    suspend fun addReminder(customerId: Long?, listingId: Long?, note: String, at: Long): Long =
        reminderDao.insert(
            ReminderEntity(
                customerId = customerId,
                listingId = listingId,
                note = note,
                at = at,
                createdAt = System.currentTimeMillis()
            )
        )

    suspend fun completeReminder(id: Long) = reminderDao.markDone(id)

    suspend fun deleteReminder(id: Long) = reminderDao.delete(id)

    suspend fun pendingReminders(since: Long = 0L): List<ReminderEntity> = reminderDao.pending(since)

    suspend fun logInteraction(customerId: Long, type: String, note: String) =
        interactionDao.insert(
            InteractionEntity(
                customerId = customerId,
                type = type,
                note = note,
                at = System.currentTimeMillis()
            )
        )
}
