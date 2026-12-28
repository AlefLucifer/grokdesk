package ir.morvarid.desk.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

// ---------------------------------------------------------------------------
// Areas
// ---------------------------------------------------------------------------

@Entity(tableName = "areas")
data class AreaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** JSON array of broad search keywords (soft signal, also used to build queries). */
    val keywords: String = "[]",
    /**
     * Spellings of the *building / project* name that must appear in the ad for it to join
     * this area, separated by `|`. Empty means "no project gate".
     */
    val project: String = "",
    /** Locality that must appear in the ad, same `|` syntax. Empty means "no locality gate". */
    val locality: String = "",
    /** When true only «آمادهٔ تحویل» files are accepted. */
    val onlyReady: Boolean = false,
    val colorHex: String = "#14B8A6",
    val isActive: Boolean = true,
    val isPreset: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long = 0L
)

@Dao
interface AreaDao {
    @Query("SELECT * FROM areas ORDER BY sortOrder, id")
    fun observeAll(): Flow<List<AreaEntity>>

    @Query("SELECT * FROM areas WHERE isActive = 1 ORDER BY sortOrder, id")
    fun observeActive(): Flow<List<AreaEntity>>

    @Query("SELECT * FROM areas ORDER BY sortOrder, id")
    suspend fun all(): List<AreaEntity>

    @Query("SELECT * FROM areas WHERE isActive = 1 ORDER BY sortOrder, id")
    suspend fun active(): List<AreaEntity>

    @Query("SELECT * FROM areas WHERE id = :id")
    suspend fun byId(id: Long): AreaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(area: AreaEntity): Long

    @Update
    suspend fun update(area: AreaEntity)

    @Query("DELETE FROM areas WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM areas")
    suspend fun count(): Int
}

// ---------------------------------------------------------------------------
// Listings (property files found on Divar / Sheypoor, or entered by hand)
// ---------------------------------------------------------------------------

@Entity(
    tableName = "listings",
    indices = [
        Index(value = ["source", "sourceId"], unique = true),
        Index("areaId"),
        Index("phone"),
        Index("nearMissAreaId")
    ]
)
data class ListingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val source: String,                 // divar | sheypoor | manual
    val sourceId: String,
    val title: String,
    val description: String = "",
    val areaId: Long? = null,
    val areaName: String = "",
    val priceTotal: Long? = null,       // Toman
    val pricePerMeter: Long? = null,    // Toman
    val meter: Int? = null,
    val rooms: Int? = null,
    val yearBuilt: Int? = null,
    val floor: String? = null,
    /** Buyer request (درخواست خرید) rather than an offer for sale. */
    val isBuyerRequest: Boolean = false,
    val isPreSale: Boolean = false,
    /** The ad advertises a ready-to-move unit («آماده», «نوساز», …). */
    val isReady: Boolean = false,
    val isSample: Boolean = false,
    /** Why a near-miss ad was not assigned, in Persian. Blank when it matched cleanly. */
    val matchHint: String = "",
    /** Area this near-miss almost belonged to, so the project view can list it. */
    val nearMissAreaId: Long? = null,
    val sellerName: String? = null,
    val phone: String? = null,
    val url: String? = null,
    val imageUrl: String? = null,
    val district: String? = null,
    val postedLabel: String? = null,
    val firstSeen: Long = 0L,
    val lastSeen: Long = 0L,
    val updatedAt: Long = 0L,
    val status: String = "active"       // active | sold | archived
)

@Dao
interface ListingDao {
    @Query("SELECT * FROM listings ORDER BY firstSeen DESC")
    fun observeAll(): Flow<List<ListingEntity>>

    @Query("SELECT * FROM listings WHERE id = :id")
    fun observeById(id: Long): Flow<ListingEntity?>

    @Query("SELECT * FROM listings WHERE id = :id")
    suspend fun byId(id: Long): ListingEntity?

    @Query("SELECT * FROM listings WHERE source = :source AND sourceId = :sourceId LIMIT 1")
    suspend fun bySourceId(source: String, sourceId: String): ListingEntity?

    @Query("SELECT * FROM listings WHERE phone = :phone AND phone IS NOT NULL LIMIT 5")
    suspend fun byPhone(phone: String): List<ListingEntity>

    @Query("SELECT * FROM listings WHERE areaId = :areaId ORDER BY firstSeen DESC")
    fun observeByArea(areaId: Long): Flow<List<ListingEntity>>

    @Query("SELECT * FROM listings WHERE areaId = :areaId")
    suspend fun byArea(areaId: Long): List<ListingEntity>

    @Query("SELECT * FROM listings WHERE areaId IS NULL AND nearMissAreaId = :areaId ORDER BY firstSeen DESC LIMIT 40")
    suspend fun nearMiss(areaId: Long): List<ListingEntity>

    @Query("SELECT * FROM listings")
    suspend fun all(): List<ListingEntity>

    @Query("SELECT * FROM listings ORDER BY firstSeen DESC LIMIT :limit")
    suspend fun latest(limit: Int): List<ListingEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(listing: ListingEntity): Long

    @Update
    suspend fun update(listing: ListingEntity)

    @Query("UPDATE listings SET status = :status, updatedAt = :at WHERE id = :id")
    suspend fun setStatus(id: Long, status: String, at: Long)

    @Query("DELETE FROM listings WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM listings WHERE isSample = 1")
    suspend fun deleteSamples()

    @Query("SELECT COUNT(*) FROM listings")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM listings WHERE firstSeen >= :since")
    suspend fun countSince(since: Long): Int

    @Query("SELECT COUNT(*) FROM listings WHERE isBuyerRequest = 1")
    suspend fun buyerCount(): Int

    @Query("SELECT COUNT(*) FROM listings WHERE source = :source")
    suspend fun countBySource(source: String): Int
}

// ---------------------------------------------------------------------------
// Customers (CRM)
// ---------------------------------------------------------------------------

@Entity(tableName = "customers", indices = [Index(value = ["phone"], unique = true)])
data class CustomerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Normalised local phone: 09xxxxxxxxx. */
    val phone: String,
    /** buyer | seller | both */
    val type: String = "buyer",
    val areaId: Long? = null,
    val areaName: String = "",
    val budgetMin: Long? = null,
    val budgetMax: Long? = null,
    val meterMin: Int? = null,
    val meterMax: Int? = null,
    val notes: String = "",
    /** new | contacting | negotiating | visited | closed | lost */
    val status: String = "new",
    val followUpAt: Long? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers WHERE id = :id")
    fun observeById(id: Long): Flow<CustomerEntity?>

    @Query("SELECT * FROM customers WHERE id = :id")
    suspend fun byId(id: Long): CustomerEntity?

    @Query("SELECT * FROM customers WHERE phone = :phone LIMIT 1")
    suspend fun byPhone(phone: String): CustomerEntity?

    @Query("SELECT * FROM customers ORDER BY updatedAt DESC")
    suspend fun all(): List<CustomerEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(customer: CustomerEntity): Long

    @Update
    suspend fun update(customer: CustomerEntity)

    @Query("DELETE FROM customers WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM customers")
    suspend fun count(): Int
}

// ---------------------------------------------------------------------------
// Reminders
// ---------------------------------------------------------------------------

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long? = null,
    val listingId: Long? = null,
    val note: String = "",
    val at: Long,
    val done: Boolean = false,
    val createdAt: Long = 0L
)

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders WHERE done = 0 ORDER BY at ASC")
    fun observePending(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE done = 0 AND at >= :since ORDER BY at ASC")
    suspend fun pending(since: Long): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE customerId = :customerId ORDER BY at DESC")
    fun observeForCustomer(customerId: Long): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun byId(id: Long): ReminderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(reminder: ReminderEntity): Long

    @Update
    suspend fun update(reminder: ReminderEntity)

    @Query("UPDATE reminders SET done = 1 WHERE id = :id")
    suspend fun markDone(id: Long)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM reminders WHERE customerId = :customerId")
    suspend fun deleteForCustomer(customerId: Long)
}

// ---------------------------------------------------------------------------
// Interaction history
// ---------------------------------------------------------------------------

@Entity(tableName = "interactions")
data class InteractionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long,
    /** call | visit | message | note */
    val type: String,
    val note: String = "",
    val at: Long = 0L
)

@Dao
interface InteractionDao {
    @Query("SELECT * FROM interactions WHERE customerId = :customerId ORDER BY at DESC")
    fun observeForCustomer(customerId: Long): Flow<List<InteractionEntity>>

    @Insert
    suspend fun insert(interaction: InteractionEntity): Long

    @Query("DELETE FROM interactions WHERE customerId = :customerId")
    suspend fun deleteForCustomer(customerId: Long)
}

// ---------------------------------------------------------------------------
// Price history (one point per newly seen listing, per area)
// ---------------------------------------------------------------------------

@Entity(tableName = "price_points", indices = [Index("areaId")])
data class PricePointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val areaId: Long,
    val listingId: Long? = null,
    val pricePerMeter: Long? = null,
    val priceTotal: Long? = null,
    val at: Long
)

@Dao
interface PricePointDao {
    @Query("SELECT * FROM price_points WHERE areaId = :areaId ORDER BY at ASC")
    fun observeByArea(areaId: Long): Flow<List<PricePointEntity>>

    @Query("SELECT * FROM price_points WHERE areaId = :areaId AND at >= :since")
    suspend fun byAreaSince(areaId: Long, since: Long): List<PricePointEntity>

    @Query("SELECT * FROM price_points WHERE areaId = :areaId ORDER BY at DESC LIMIT :limit")
    suspend fun latest(areaId: Long, limit: Int): List<PricePointEntity>

    @Insert
    suspend fun insert(point: PricePointEntity): Long

    @Query("DELETE FROM price_points WHERE areaId = :areaId")
    suspend fun deleteForArea(areaId: Long)
}

// ---------------------------------------------------------------------------

@Database(
    entities = [
        AreaEntity::class,
        ListingEntity::class,
        CustomerEntity::class,
        ReminderEntity::class,
        InteractionEntity::class,
        PricePointEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun areaDao(): AreaDao
    abstract fun listingDao(): ListingDao
    abstract fun customerDao(): CustomerDao
    abstract fun reminderDao(): ReminderDao
    abstract fun interactionDao(): InteractionDao
    abstract fun pricePointDao(): PricePointDao

    companion object {
        /**
         * v1 → v2: watched areas gained precise match rules (project name, locality,
         * ready-only) and listings gained delivery status plus the near-miss bookkeeping
         * that explains why an ad was *not* filed under a project.
         */
        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE areas ADD COLUMN project TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE areas ADD COLUMN locality TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE areas ADD COLUMN onlyReady INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE listings ADD COLUMN isReady INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE listings ADD COLUMN matchHint TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE listings ADD COLUMN nearMissAreaId INTEGER")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_listings_nearMissAreaId ON listings(nearMissAreaId)")
            }
        }

        fun build(context: android.content.Context): AppDatabase =
            androidx.room.Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "morvarid.db"
            ).addMigrations(MIGRATION_1_2).fallbackToDestructiveMigration().build()
    }
}
