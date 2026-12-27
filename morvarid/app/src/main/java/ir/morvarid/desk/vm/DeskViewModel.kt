package ir.morvarid.desk.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ir.morvarid.desk.MorvaridApp
import ir.morvarid.desk.analytics.AreaStats
import ir.morvarid.desk.analytics.FairResult
import ir.morvarid.desk.analytics.PriceEngine
import ir.morvarid.desk.core.TextNorm
import ir.morvarid.desk.data.db.AreaEntity
import ir.morvarid.desk.data.db.CustomerEntity
import ir.morvarid.desk.data.db.ListingEntity
import ir.morvarid.desk.data.db.ReminderEntity
import ir.morvarid.desk.data.prefs.Settings
import ir.morvarid.desk.data.repo.SyncSummary
import ir.morvarid.desk.data.seed.Seeder
import ir.morvarid.desk.notify.ReminderReceiver
import ir.morvarid.desk.notify.ScoutService
import ir.morvarid.desk.scrape.ScrapeReport
import ir.morvarid.desk.ui.theme.Format
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A listing joined with its pricing verdict — what every list row renders. */
data class ListingRow(
    val listing: ListingEntity,
    val stats: AreaStats?,
    val fair: FairResult?,
    val hot: Int
)

data class AreaRow(
    val area: AreaEntity,
    val stats: AreaStats?,
    val keywords: List<String>
)

class DeskViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as MorvaridApp).container
    private val settingsStore = container.settings

    val settings: StateFlow<Settings> = settingsStore.flow
        .stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    val areas: StateFlow<List<AreaEntity>> = container.areaRepository.observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val listings: StateFlow<List<ListingEntity>> = container.listingRepository.observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val customers: StateFlow<List<CustomerEntity>> = container.crmRepository.observeCustomers()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val reminders: StateFlow<List<ReminderEntity>> = container.crmRepository.observePendingReminders()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning

    private val _lastReport = MutableStateFlow<ScrapeReport?>(null)
    val lastReport: StateFlow<ScrapeReport?> = _lastReport

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast

    private val _sync = MutableStateFlow<SyncSummary?>(null)
    val sync: StateFlow<SyncSummary?> = _sync

    /** Theme choice as an independent flow so `setContent` can recompose on it. */
    val themeMode: StateFlow<String> = settingsStore.flow
        .map { it.themeMode }
        .stateIn(viewModelScope, SharingStarted.Eagerly, "dark")

    /** Price statistics per area, recomputed when listings or areas change. */
    private val _areaStats = MutableStateFlow<Map<Long, AreaStats>>(emptyMap())
    val areaStats: StateFlow<Map<Long, AreaStats>> = _areaStats

    init {
        viewModelScope.launch {
            Seeder.seedIfNeeded(container)
            container.settings.flow.collect { s ->
                if (s.scoutEnabled) ScoutService.start(getApplication()) else ScoutService.stop(getApplication())
            }
        }
        viewModelScope.launch {
            listings.collect { recomputeStats() }
        }
        viewModelScope.launch {
            areas.collect { recomputeStats() }
        }
    }

    private suspend fun recomputeStats() {
        val now = System.currentTimeMillis()
        val map = HashMap<Long, AreaStats>()
        container.areaRepository.all().forEach { area ->
            map[area.id] = container.areaRepository.stats(area, now)
        }
        _areaStats.value = map
    }

    fun areaRows(): List<AreaRow> {
        val stats = _areaStats.value
        return areas.value.map { area ->
            AreaRow(
                area = area,
                stats = stats[area.id],
                keywords = TextNorm.keywordsFromJson(area.keywords)
            )
        }
    }

    fun rows(
        areaId: Long? = null,
        buyersOnly: Boolean = false,
        hotFirst: Boolean = true
    ): List<ListingRow> {
        val stats = _areaStats.value
        val now = System.currentTimeMillis()
        val base = listings.value
            .filter { areaId == null || it.areaId == areaId }
            .filter { !buyersOnly || it.isBuyerRequest }
        return base.map { l ->
            val s = l.areaId?.let { stats[it] }
            val blank = AreaStats.empty(l.areaId ?: 0L, l.areaName)
            val fair = if (l.isBuyerRequest) PriceEngine.fairForBuyerRequest(l, s ?: blank)
            else PriceEngine.fairFor(l, s ?: blank)
            ListingRow(l, s, fair, PriceEngine.hotnessOf(l, s ?: blank, now))
        }.let { if (hotFirst) it.sortedByDescending { r -> r.hot } else it }
    }

    fun scanNow() {
        if (_scanning.value) return
        _scanning.value = true
        viewModelScope.launch {
            try {
                val report = container.scrapeEngine.runOnce()
                _lastReport.value = report
                _toast.value = "اسکن انجام شد: ${Format.count(report.added)} فایل جدید"
                recomputeStats()
                ReminderReceiver.scheduleNext(getApplication())
            } catch (e: Exception) {
                _toast.value = "اسکن ناموفق: ${e.message}"
            } finally {
                _scanning.value = false
            }
        }
    }

    fun toggleScout(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setScoutEnabled(enabled)
            if (enabled) ScoutService.start(getApplication()) else ScoutService.stop(getApplication())
            _toast.value = if (enabled) "پایش فعال شد" else "پایش متوقف شد"
        }
    }

    fun setInterval(minutes: Int) {
        viewModelScope.launch {
            settingsStore.setInterval(minutes)
            ReminderReceiver.scheduleNext(getApplication(), minutes)
            _toast.value = "هر ${Format.count(minutes)} دقیقه یک بار"
        }
    }

    fun toggleOverlay(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setOverlayEnabled(enabled)
            _toast.value = if (enabled) "حباب تماس فعال است" else "حباب تماس خاموش است"
        }
    }

    fun addArea(name: String, keywords: String, colorHex: String) {
        val list = keywords.split("،", ",", "\n")
            .map { it.trim() }
            .filter { it.length >= 2 }
        if (name.isBlank() || list.isEmpty()) {
            _toast.value = "نام محله و حداقل یک کلیدواژه لازم است"
            return
        }
        viewModelScope.launch {
            container.areaRepository.add(name, list, colorHex)
            _toast.value = "«$name» اضافه شد"
            recomputeStats()
        }
    }

    fun updateArea(area: AreaEntity, keywords: String, isActive: Boolean) {
        viewModelScope.launch {
            container.areaRepository.update(
                area.copy(
                    keywords = TextNorm.keywordsToJson(
                        keywords.split("،", ",", "\n").map { it.trim() }.filter { it.length >= 2 }
                    ),
                    isActive = isActive
                )
            )
            _toast.value = "منطقه به‌روزرسانی شد"
            recomputeStats()
        }
    }

    fun deleteArea(area: AreaEntity) {
        viewModelScope.launch {
            container.areaRepository.delete(area)
            _toast.value = "منطقه حذف شد"
            recomputeStats()
        }
    }

    fun saveCustomer(customer: CustomerEntity) {
        viewModelScope.launch {
            val id = container.crmRepository.saveCustomer(customer)
            container.crmRepository.logInteraction(id, "note", "ثبت اولیه")
            _toast.value = "مشتری ذخیره شد"
        }
    }

    /** Saves the customer first so the reminder can point at the real row id. */
    fun saveCustomerWithFollowUp(customer: CustomerEntity, note: String, at: Long?) {
        viewModelScope.launch {
            val id = container.crmRepository.saveCustomer(customer)
            container.crmRepository.logInteraction(id, "note", "ثبت مشتری")
            if (at != null && at > 0L) {
                container.crmRepository.addReminder(id, null, note, at)
                ReminderReceiver.scheduleReminders(getApplication())
            }
            _toast.value = "مشتری ذخیره شد"
        }
    }

    fun deleteCustomer(id: Long) {
        viewModelScope.launch {
            container.crmRepository.deleteCustomer(id)
            _toast.value = "مشتری حذف شد"
        }
    }

    fun addReminder(customerId: Long?, note: String, at: Long) {
        viewModelScope.launch {
            container.crmRepository.addReminder(customerId, null, note, at)
            _toast.value = "یادآوری ثبت شد"
            ReminderReceiver.scheduleReminders(getApplication())
        }
    }

    fun completeReminder(id: Long) {
        viewModelScope.launch {
            container.crmRepository.completeReminder(id)
            _toast.value = "پیگیری انجام شد"
        }
    }

    fun markListingStatus(id: Long, status: String) {
        viewModelScope.launch {
            container.listingRepository.setStatus(id, status)
            _toast.value = when (status) {
                "sold" -> "فایل فروخته شد"
                "archived" -> "فایل بایگانی شد"
                else -> "فایل فعال شد"
            }
        }
    }

    fun toggleSampleData(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setSampleData(enabled)
            if (enabled) Seeder.reloadSamples(container) else Seeder.clearSamples(container)
            _toast.value = if (enabled) "دادهٔ نمونه برگردانده شد" else "دادهٔ نمونه حذف شد"
            recomputeStats()
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            val summary = container.cloudSync.syncNow()
            _sync.value = summary
            _toast.value = if (summary.ok)
                "همگام‌سازی کامل: ${Format.count(summary.rows)} ردیف"
            else "همگام‌سازی ناموفق: ${summary.error ?: ""}"
        }
    }

    fun setConsultant(name: String, office: String) {
        viewModelScope.launch {
            settingsStore.setConsultantName(name)
            settingsStore.setOfficeName(office)
            _toast.value = "پروفایل ذخیره شد"
        }
    }

    fun toggleAutoStart(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setAutoStart(enabled)
            _toast.value = if (enabled) "شروع خودکار فعال است" else "شروع خودکار خاموش است"
        }
    }

    fun toggleCloudSync(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setCloudSync(enabled)
            _toast.value = if (enabled) "همگام‌سازی فعال شد" else "همگام‌سازی خاموش شد"
        }
    }

    fun saveListingAsCustomer(listing: ListingEntity) {
        val phone = TextNorm.normalizePhone(listing.phone).ifBlank { listing.phone ?: "" }
        if (phone.isBlank()) {
            _toast.value = "این فایل شمارهٔ تماس ندارد"
            return
        }
        viewModelScope.launch {
            val existing = container.crmRepository.customerByPhone(phone)
            val entity = (existing ?: CustomerEntity(
                name = listing.sellerName?.takeIf { it.isNotBlank() } ?: "تماس ${Format.phone(phone)}",
                phone = phone,
                type = if (listing.isBuyerRequest) "buyer" else "seller",
                areaName = listing.areaName,
                notes = "از فایل «${listing.title.take(60)}»",
                createdAt = System.currentTimeMillis()
            )).copy(updatedAt = System.currentTimeMillis())
            val id = container.crmRepository.saveCustomer(entity)
            _toast.value = "در CRM ذخیره شد"
            android.util.Log.i("DeskVM", "saved customer $id from listing ${listing.id}")
        }
    }

    fun setThemeMode(mode: String) {
        viewModelScope.launch { settingsStore.setThemeMode(mode) }
    }

    fun setPriceFilter(min: Long, max: Long) {
        viewModelScope.launch {
            settingsStore.setPriceFilter(min, max)
            _toast.value = "فیلتر قیمت ذخیره شد"
        }
    }

    fun consumeToast() {
        _toast.value = null
    }
}
