package ir.morvarid.desk.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ir.morvarid.desk.MorvaridApp
import ir.morvarid.desk.analytics.AreaStats
import ir.morvarid.desk.analytics.FairResult
import ir.morvarid.desk.ai.AiConfig
import ir.morvarid.desk.ai.AiModel
import ir.morvarid.desk.ai.AiUsage
import ir.morvarid.desk.ai.AgentActivity
import ir.morvarid.desk.ai.ChatMessage
import ir.morvarid.desk.ai.MorvaridAgent
import ir.morvarid.desk.ai.SkillSet
import ir.morvarid.desk.analytics.PriceEngine
import ir.morvarid.desk.analytics.isOpportunity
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
        observeAi()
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

    private fun row(l: ListingEntity, stats: Map<Long, AreaStats>, now: Long): ListingRow {
        val s = l.areaId?.let { stats[it] }
        val blank = AreaStats.empty(l.areaId ?: 0L, l.areaName)
        val fair = if (l.isBuyerRequest) PriceEngine.fairForBuyerRequest(l, s ?: blank)
        else PriceEngine.fairFor(l, s ?: blank)
        return ListingRow(l, s, fair, PriceEngine.hotnessOf(l, s ?: blank, now))
    }

    fun rows(
        areaId: Long? = null,
        buyersOnly: Boolean = false,
        hotFirst: Boolean = true
    ): List<ListingRow> {
        val stats = _areaStats.value
        val now = System.currentTimeMillis()
        return listings.value
            .filter { areaId == null || it.areaId == areaId }
            .filter { !buyersOnly || it.isBuyerRequest }
            .map { row(it, stats, now) }
            .let { if (hotFirst) it.sortedByDescending { r -> r.hot } else it }
    }

    // ---- file filter -------------------------------------------------------

    private val _filter = MutableStateFlow(ListingFilter())
    val filter: StateFlow<ListingFilter> = _filter

    fun patchFilter(transform: (ListingFilter) -> ListingFilter) {
        _filter.value = transform(_filter.value)
    }

    /** Opens a project view: strict files of that rule only. */
    fun focusArea(areaId: Long?) {
        _filter.value = _filter.value.copy(areaId = areaId, withNearMiss = areaId != null)
    }

    fun clearFilters() {
        _filter.value = ListingFilter(areaId = _filter.value.areaId)
    }

    /** Everything the current filter allows, in display order. */
    fun filteredRows(): List<ListingRow> {
        val f = _filter.value
        val stats = _areaStats.value
        val now = System.currentTimeMillis()
        val text = f.query.trim()
        val base = listings.value
            .filter { l ->
                when {
                    f.areaId == null -> true
                    l.areaId == f.areaId -> true
                    f.withNearMiss -> l.areaId == null && l.nearMissAreaId == f.areaId
                    else -> false
                }
            }
            .filter { !f.readyOnly || it.isReady }
            .filter { !f.preSaleOnly || it.isPreSale }
            .filter { !f.buyersOnly || it.isBuyerRequest }
            .filter { !f.offersOnly || !it.isBuyerRequest }
            .filter { l ->
                val p = l.priceTotal ?: 0L
                (f.minPrice == null || p >= f.minPrice!!) && (f.maxPrice == null || p <= f.maxPrice!!)
            }
            .filter {
                text.isEmpty() || TextNorm.matchesAll(
                    it.title + " " + it.description + " " + (it.district ?: "") + " " + it.areaName, text
                )
            }
            .map { row(it, stats, now) }

        val fair = if (f.opportunityOnly) base.filter { it.fair?.label?.isOpportunity == true } else base
        return when (f.sort) {
            RowSort.HOT -> fair.sortedByDescending { it.hot }
            RowSort.NEW -> fair.sortedByDescending { it.listing.firstSeen }
            RowSort.PRICE_HIGH -> fair.sortedByDescending { it.listing.priceTotal ?: 0L }
            RowSort.PRICE_LOW -> fair.filter { it.listing.priceTotal != null }
                .sortedBy { it.listing.priceTotal ?: 0L }
            RowSort.METER -> fair.sortedByDescending { it.listing.meter ?: 0 }
        }
    }

    /**
     * Grouped for the list screen: one block per project (strict matches first, in the
     * office's own order), then the near-miss pile so nothing is hidden silently.
     */
    fun rowGroups(): List<RowGroup> {
        val f = _filter.value
        val all = filteredRows()
        if (f.areaId != null) {
            val strict = all.filter { it.listing.areaId == f.areaId }
            val near = all.filter { it.listing.areaId != f.areaId }
            val area = areas.value.firstOrNull { it.id == f.areaId }
            val out = mutableListOf(
                RowGroup(area?.name ?: "فایل‌ها", f.areaId, area?.colorHex ?: "#14B8A6", strict)
            )
            if (near.isNotEmpty() && f.withNearMiss) {
                out += RowGroup("نزدیک به این پروژه — بررسی شود", f.areaId, "#94A3B8", near, true)
            }
            return out
        }
        val byArea = all.groupBy { it.listing.areaId }
        val ordered = areas.value
            .sortedBy { it.sortOrder }
            .mapNotNull { area -> byArea[area.id]?.let { RowGroup(area.name, area.id, area.colorHex, it) } }
        val unassigned = (byArea[null] ?: emptyList())
        return if (unassigned.isEmpty()) ordered
        else ordered + RowGroup("تطبیق داده‌نشده", null, "#94A3B8", unassigned, true)
    }

    fun topHot(n: Int = 6): List<ListingRow> = rows(hotFirst = true).take(n)

    fun topNew(n: Int = 6): List<ListingRow> = rows(hotFirst = false)
        .sortedByDescending { it.listing.firstSeen }
        .take(n)

    /** Below-market files, cheapest against the district median first. */
    fun opportunities(n: Int = 4): List<ListingRow> = rows(hotFirst = true)
        .filter { it.fair?.label?.isOpportunity == true && !it.listing.isBuyerRequest }
        .sortedBy { it.fair?.diffPercent ?: 0.0 }
        .take(n)

    /** Count of ads that matched no rule — the signal that a keyword set needs widening. */
    fun unassignedCount(): Int = listings.value.count { it.areaId == null && !it.isBuyerRequest }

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

    fun addArea(
        name: String,
        keywords: String,
        colorHex: String,
        project: String = "",
        locality: String = "",
        onlyReady: Boolean = false,
        isActive: Boolean = true
    ) {
        val list = splitList(keywords)
        if (name.isBlank() || (list.isEmpty() && project.isBlank() && locality.isBlank())) {
            _toast.value = "نام لیست و دست‌کم یک نام پروژه، محله یا کلیدواژه لازم است"
            return
        }
        viewModelScope.launch {
            container.areaRepository.add(
                name = name,
                keywords = list,
                colorHex = colorHex,
                project = project,
                locality = locality,
                onlyReady = onlyReady
            ).also { id ->
                if (!isActive) container.areaRepository.byId(id)?.let {
                    container.areaRepository.update(it.copy(isActive = false))
                }
            }
            _toast.value = "«$name» اضافه شد"
            recomputeStats()
        }
    }

    fun updateArea(
        area: AreaEntity,
        name: String,
        project: String,
        locality: String,
        keywords: String,
        onlyReady: Boolean,
        colorHex: String,
        isActive: Boolean
    ) {
        viewModelScope.launch {
            container.areaRepository.update(
                area.copy(
                    name = name.ifBlank { area.name },
                    project = project,
                    locality = locality,
                    onlyReady = onlyReady,
                    colorHex = colorHex,
                    isActive = isActive,
                    keywords = TextNorm.keywordsToJson(splitList(keywords))
                )
            )
            _toast.value = "قاعده ذخیره شد؛ در اسکن بعدی فایل‌ها بازطبقه‌بندی می‌شوند"
            recomputeStats()
        }
    }

    private fun splitList(raw: String): List<String> =
        raw.split("،", ",", "\n").map { it.trim() }.filter { it.length >= 2 }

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

    // ---- AI core -----------------------------------------------------------

    /** A navigation request coming from the assistant, consumed by the app shell. */
    data class NavCommand(val route: String, val areaId: Long?)

    private val _aiConfig = MutableStateFlow(AiConfig())
    val aiConfig: StateFlow<AiConfig> = _aiConfig

    private val _aiUsage = MutableStateFlow(AiUsage())
    val aiUsage: StateFlow<AiUsage> = _aiUsage

    private val _navCommand = MutableStateFlow<NavCommand?>(null)
    val navCommand: StateFlow<NavCommand?> = _navCommand

    private val aiSkills: SkillSet by lazy {
        SkillSet(
            areas = container.areaRepository,
            listings = container.listingRepository,
            crm = container.crmRepository,
            currentRows = { filteredRows() },
            allRows = { rows() },
            stats = { _areaStats.value },
            areaList = { areas.value },
            applyFilter = { _filter.value = it },
            openScreen = { route, areaId -> _navCommand.value = NavCommand(route, areaId) },
            addRule = { name, project, locality, keywords, onlyReady, color, active ->
                addArea(name, keywords, color, project, locality, onlyReady, active)
            },
            editRule = { area, name, project, locality, keywords, onlyReady, color, active ->
                updateArea(area, name, project, locality, keywords, onlyReady, color, active)
            },
            removeRule = { deleteArea(it) },
            setListingStatus = { id, status -> markListingStatus(id, status) },
            saveCustomer = { customer, note, at -> saveCustomerWithFollowUp(customer, note, at) },
            addReminder = { customerId, note, at -> addReminder(customerId, note, at) },
            finishReminder = { completeReminder(it) },
            runScan = { scanNow() },
            usageNow = { _aiUsage.value },
            configNow = { _aiConfig.value },
            // every skill run is booked in the ledger: how often it fired, and how much raw
            // ad text it swallowed so the model never had to read it
            onToolRun = { name, saved ->
                viewModelScope.launch { container.aiStore.recordTool(name, saved) }
            }
        )
    }

    private val aiAgent: MorvaridAgent by lazy {
        MorvaridAgent(
            gateway = container.aiGateway,
            store = container.aiStore,
            keys = container.secureKeys,
            skills = aiSkills,
            scope = viewModelScope
        )
    }

    val chatMessages: StateFlow<List<ChatMessage>> get() = aiAgent.messages
    val agentActivity: StateFlow<AgentActivity> get() = aiAgent.activity
    val agentStatus: StateFlow<String> get() = aiAgent.status
    val aiModels: StateFlow<List<AiModel>> get() = aiAgent.models

    fun sendChat(text: String) = aiAgent.send(text) { err -> if (err != null) _toast.value = err }

    fun stopAgent() = aiAgent.stop()

    fun clearChat() = viewModelScope.launch { aiAgent.clearChat() }

    fun aiSaveKey(providerId: String, key: String) {
        aiAgent.saveKey(providerId, key)
        _toast.value = if (key.isBlank()) "کلید پاک شد" else "کلید در حافظهٔ رمزنگاری‌شدهٔ گوشی ذخیره شد"
    }

    fun aiKeyPreview(providerId: String): String = aiAgent.keyPreview(providerId)

    fun aiHasKey(providerId: String): Boolean = aiAgent.hasKey(providerId)

    fun aiRefreshModels(providerId: String? = null, onDone: (Int, String?) -> Unit = { _, _ -> }) =
        aiAgent.refreshModels(providerId, onDone)

    fun aiSetEnabled(on: Boolean) = viewModelScope.launch {
        container.aiStore.setEnabled(on)
        _toast.value = if (on) "دستیار روشن شد" else "دستیار خاموش شد"
    }

    fun aiSetProvider(id: String) = viewModelScope.launch {
        container.aiStore.setProvider(id)
        container.aiStore.setModel("")
        aiAgent.refreshModels(id) { count, err ->
            _toast.value = err ?: (count.toString() + " مدل از " + id + " خوانده شد")
        }
    }

    fun aiSetModel(id: String) = viewModelScope.launch { container.aiStore.setModel(id) }

    fun aiSetAllowWrites(on: Boolean) = viewModelScope.launch { container.aiStore.setAllowWrites(on) }

    fun aiSetDailyLimit(tokens: Int) = viewModelScope.launch { container.aiStore.setDailyLimit(tokens) }

    fun aiSetMaxTokens(tokens: Int) = viewModelScope.launch { container.aiStore.setMaxTokens(tokens) }

    fun aiSetTemperature(value: Double) = viewModelScope.launch { container.aiStore.setTemperature(value) }

    fun aiSetHistoryTurns(turns: Int) = viewModelScope.launch { container.aiStore.setHistoryTurns(turns) }

    fun aiAddProvider(label: String, baseUrl: String, note: String = "") = viewModelScope.launch {
        val p = container.aiStore.addProvider(label, baseUrl, note)
        _toast.value = "«" + p.label + "» اضافه شد؛ کلیدش را وارد کن"
    }

    fun aiRemoveProvider(id: String) = viewModelScope.launch { container.aiStore.removeProvider(id) }

    fun aiResetLedger() = viewModelScope.launch {
        container.aiStore.resetLedger()
        _toast.value = " شمارش مصرف توکن صفر شد"
    }

    /** Lets the shell know a command was handled. */
    fun consumeNavCommand() { _navCommand.value = null }

    /** File ids the assistant just found — rendered as real cards in the chat. */
    val agentCards: StateFlow<List<Long>> get() = aiSkills.cards

    /** One file by id, with its price verdict, for the chat cards. */
    fun rowFor(id: Long): ListingRow? {
        val l = listings.value.firstOrNull { it.id == id } ?: return null
        return row(l, _areaStats.value, System.currentTimeMillis())
    }

    /** The assistant's hands, ranked by how much work they have actually done. */
    data class ToolPower(val name: String, val label: String, val detail: String, val calls: Int, val neverUsed: Boolean)

    fun aiToolPower(): List<ToolPower> {
        val used = aiUsage.value.byTool
        // stable sort: ties keep the catalogue order, so a fresh install still reads sensibly
        return aiSkills.toolInfo.keys.sortedByDescending { used[it] ?: 0 }.map { name ->
            val pair = aiSkills.toolInfo.getValue(name)
            val calls = used[name] ?: 0
            ToolPower(name, pair.first, pair.second, calls, calls == 0)
        }
    }

    /**
     * A corrupt preferences file must never take the office down: the AI flows fall back to
     * their defaults instead of propagating an exception through the view-model scope.
     */
    private fun observeAi() {
        viewModelScope.launch {
            runCatching { container.aiStore.config.collect { _aiConfig.value = it } }
        }
        viewModelScope.launch {
            runCatching { container.aiStore.usage.collect { _aiUsage.value = it } }
        }
    }

}
