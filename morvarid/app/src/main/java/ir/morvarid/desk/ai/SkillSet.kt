package ir.morvarid.desk.ai

import ir.morvarid.desk.analytics.AreaStats
import ir.morvarid.desk.analytics.FairLabel
import ir.morvarid.desk.analytics.HotStatus
import ir.morvarid.desk.analytics.PriceEngine
import ir.morvarid.desk.analytics.isOpportunity
import ir.morvarid.desk.core.AreaRule
import ir.morvarid.desk.core.TextNorm
import ir.morvarid.desk.data.db.AreaEntity
import ir.morvarid.desk.data.db.CustomerEntity
import ir.morvarid.desk.data.db.ListingEntity
import ir.morvarid.desk.data.repo.AreaRepository
import ir.morvarid.desk.data.repo.CrmRepository
import ir.morvarid.desk.data.repo.ListingRepository
import ir.morvarid.desk.vm.ListingFilter
import ir.morvarid.desk.vm.ListingRow
import ir.morvarid.desk.vm.RowSort
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * The assistant's hands.
 *
 * Every skill runs **locally** over the office database and returns a small, dense JSON
 * result. That is the whole token strategy: the model never sees raw ad text, it sees the
 * answer of a deterministic function — one number instead of five hundred rows. Skills are
 * also the safety boundary: nothing outside this list is reachable, and write skills are
 * hidden entirely unless the user allowed changes in the settings.
 */
class SkillSet(
    private val areas: AreaRepository,
    private val listings: ListingRepository,
    private val crm: CrmRepository,
    /** rows for the current filter, with price verdicts already computed */
    private val currentRows: () -> List<ListingRow>,
    /** all rows, unfiltered — used by analysis skills */
    private val allRows: () -> List<ListingRow>,
    private val stats: () -> Map<Long, AreaStats>,
    private val areaList: () -> List<AreaEntity>,
    private val applyFilter: (ListingFilter) -> Unit,
    private val openScreen: (String, Long?) -> Unit,
    private val addRule: (name: String, project: String, locality: String, keywords: String, onlyReady: Boolean, color: String, active: Boolean) -> Unit,
    private val editRule: (AreaEntity, name: String, project: String, locality: String, keywords: String, onlyReady: Boolean, color: String, active: Boolean) -> Unit,
    private val removeRule: (AreaEntity) -> Unit,
    private val setListingStatus: (Long, String) -> Unit,
    private val saveCustomer: (CustomerEntity, String, Long?) -> Unit,
    private val addReminder: (Long?, String, Long) -> Unit,
    private val finishReminder: (Long) -> Unit,
    private val runScan: () -> Unit,
    private val usageNow: () -> AiUsage,
    private val configNow: () -> AiConfig,
    /** called after every skill run with the tool name and the tokens its output replaced */
    private val onToolRun: (String, Int) -> Unit = { _, _ -> }
) {

    private val day = 86_400_000L

    /**
     * File ids the skills just found. The chat renders them as real file cards instead of
     * asking the model to recite a list — that is both cheaper (no tokens for enumeration)
     * and the reason the assistant never answers in JSON again.
     */
    private val _cards = MutableStateFlow<List<Long>>(emptyList())
    val cards: StateFlow<List<Long>> = _cards

    /** chars of raw ad text the local skills swallowed for the call in flight */
    private var rawChars = 0
    private var turnSaved = 0

    /** tokens the local skills saved the model since [beginTurn] */
    val savedThisTurn: Int get() = turnSaved

    fun beginTurn() {
        _cards.value = emptyList()
        rawChars = 0
        turnSaved = 0
    }

    private fun showCards(rows: List<ListingRow>) {
        _cards.value = (rows.map { it.listing.id } + _cards.value).distinct().take(40)
    }

    /**
     * What this call saved: the full ad text the skill read locally and did *not* send,
     * minus the compact answer it returned. Roughly four characters to a token.
     */
    private fun charge(rows: List<ListingRow>) {
        rawChars += rows.sumOf { it.listing.title.length + (it.listing.description?.length ?: 0) }
    }

    // ---------------------------------------------------------------- routing

    /**
     * Picks the tools relevant to this message. Sending all 20 schemas on every turn costs
     * ~2 500 tokens; routing usually keeps it under 900 without losing a capability, because
     * [FALLBACK] tells the model how to ask for anything else.
     */
    fun schemasFor(message: String, allowWrites: Boolean): List<ToolSchema> {
        val m = TextNorm.fold(message)
        val out = LinkedHashSet<ToolSchema>()
        val fileTalk = hit(m, "فایل", "آگهی", "اگه", "لیست", "ليست", "مورد", "اثر", "واحد", "خانه", "آپارتمان", "اپارتمان", "سوئیت", "سویت", "ویلا", "وللا", "زمین", "arlzi", "رهن", "اجاره", "اجاره‌نامه")

        // The three tools every office question can need — always cheap, always available.
        out += officeSnapshot
        out += openPage
        if (fileTalk || hasNumber(m) || hit(m, "پیدا", "پیداکن", "بگرد", "جست", "نشان", "چندتا", "چند تا", "چیا", "کدوم", "کدام", "بده", "برگردون")) {
            out += searchFiles
        }

        if (hit(m, "قیمت", "قیمتها", "قیمت روز", "میانگین", "میانگين", "میانه", "متر", "متری", "ارزان", " ارزون", "ارزون", "گران", "گرون", "میلیارد", "ميليارد", "میلیون", "تومان", "بودجه", "چقدر", "چند", "کم کرد", "کاهش", "تخفیف", "چال", "معوض", "پیش‌فروش", "تحلیل", "گزارش", "رشد", "حباب", "منطقی", "عدال", "منصفانه", "زیر قیمت", "زیرِ قیمت", "زير قيمت", "گرانی", "افت")) {
            out += priceAnalysis
            out += opportunities
            out += searchFiles
        }
        if (hit(m, "داغ", "تازه", "تازگی", "فوری", "فورى", "نردبان", "شلوغ", "بازار", "جدید", "جديd", "آخرین", "آخرين", "این هفته", "دیروز", "امروز", "بروز", "به‌روز", "شتاب", "پرترددید", "پربازدید", "کلید نخورده", "نوساز", "بازسازی")) {
            out += hotFiles
        }
        if (hit(m, "شخصی", "شخصي", "مالک", "مالکی", "از مالک", "بدون واسطه", "بی واسطه", "بي واسطه", "واسطه", "کمیسیون", "سایطه", "مشاور", "املاک", "دفتر", "خودمالک", "مستقیم", "مستقيم")) {
            out += personalFiles
        }
        if (hit(m, "خریدار", "متقاضی", "متقاضي", "جست‌وجوگر", "مشتری", "موکل", "لیست مشتری", "بولری", "خریدار دارد", "پول دارد", "نقد")) {
            out += findBuyers
        }
        val projectTalk = hit(m, "پروژه", "پروژه‌ها", "محله", "منطقه", "قاعده", "قوانین", "کلیدواژه", "کلمه", "کلمات", "نام پروژه", "پروژه‌ی") || mentionsProject(m)
        if (projectTalk) {
            out += areaRules
            out += areaReport
            out += searchFiles
        }
        if (hit(m, "پیگیری", "یادآوری", "تماس", "زنگ", "قرارداد", "قول", "جلسه", "بازدید", "عقب افتاد", "پاسخ نداد", "دنبال", "ددلاين", "ددلاین", "ملاقات")) {
            out += followups
            out += customers
        }
        if (hit(m, "توکن", "مصرف", "هزینه", "هزينه", "صندوق", "سقف", "بودجه مصرف", "پول", "رایگان", "charge")) out += tokenUsage
        if (fileTalk) {
            out += fileDetail
            out += showFiles
        }
        if (hit(m, "اسکن", "برو بگرد", "جست‌وجوی جدید", "دیوار", "ديوار", "شیپور", "شيپور", "بگرد", "به‌روز کن", "خونک", "جدید بخون", "crawl")) out += runScanTool

        if (allowWrites) {
            if (hit(m, "بساز", "ساخت", "ساز", "افزود", "اضافه", "ثبت", "ذخیره", "ویرایش", "عوض", "تغییر", "حذف", "پاک", "برگردون", "کنسل", "فعال", "غیرفعال", "رنگ", "دسته")) {
                out += saveRule
                out += deleteRule
            }
            if (hit(m, "مشتری", "شماره", "تماس", "پیگیری", "یادآوری", "قرارداد", "پیام", "اسم", "نام", "ثبت کن", "افزودن")) {
                out += saveCustomerTool
                out += addFollowup
                out += completeFollowup
            }
            if (hit(m, "وضعیت", "فروخته", "رفیع", "رهن", "اجاره", "معامله", "بسته", "باز", "خریدم", "فروختم", "کنسل", "پیش‌نویس")) out += setFileStatus
        }

        // Never leave the model with a bare schema list: a question we failed to read still
        // deserves the office's core tools rather than a hallucinated answer.
        if (out.size < 3) out += searchFiles
        return out.toList()
    }

    /** Needle matching that survives half-spaces, Arabic letters and diacritics. */
    private fun hit(foldedMessage: String, vararg needles: String): Boolean =
        needles.any { n -> val f = TextNorm.fold(n); f.isNotEmpty() && foldedMessage.contains(f) }

    private fun hasNumber(foldedMessage: String): Boolean = Regex("[۰-۹0-9]").containsMatchIn(foldedMessage)

    /** True when the message names one of the office's own projects («رونیکا», «آکام», …). */
    private fun mentionsProject(foldedMessage: String): Boolean = areaList().any { area ->
        TextNorm.fold(area.name)
            .split(" ")
            .filter { it.length >= 4 }
            .any { foldedMessage.contains(it) }
    }

    /**
     * What each hand of the assistant is, in one line of Persian. The settings screen turns
     * this into the "tool power" report next to the token meter; the chat uses the labels.
     */
    val toolInfo: Map<String, Pair<String, String>> = linkedMapOf(
        "office_snapshot" to ("آمار دفتر" to "یک نگاه به کل دفتر: فایل‌ها، تازه‌ها، فرصت‌ها و پروژه‌های داغ"),
        "search_files" to ("جست‌وجوی فایل" to "فیلتر ترکیبی روی پروژه، قیمت، متراژ، آماده/پیش‌فروش و متن آگهی"),
        "file_detail" to ("جزئیات فایل" to "یک فایل کامل: قیمت، متر، وضعیت، مالکی بودن و شمارهٔ تماس"),
        "hot_files" to ("فایل‌های داغ" to "رتبه‌بندی داغی: تازگی + شتاب منطقه + عمق بازار"),
        "opportunities" to ("فرصت‌های قیمتی" to "فایل‌های زیر میانهٔ بازار به ترتیب فاصله از قیمت"),
        "personal_files" to ("تشخیص فایل شخصی" to "امتیاز مالکی/بدون‌واسطه از روی متن، نام فروشنده و تکرار شماره"),
        "price_analysis" to ("تحلیل قیمت" to "میانه، چرک‌نویس ۲۵/۷۵، کم و زیاد، پراکندگی و روند منطقه"),
        "area_rules" to ("قواعد پروژه‌ها" to "قواعد تطبیق پروژه‌ها با کلیدواژه‌ها و وضعیت هر پروژه"),
        "area_report" to ("گزارش پروژه" to "یک پروژه: فایل‌ها، میانهٔ قیمت، روند، داغی و فایل‌های نزدیک"),
        "find_buyers" to ("درخواست خریدار" to "خریدارهای ثبت‌شده با بودجه، متراژ و شمارهٔ تماس"),
        "customers" to ("مشتریان" to "پروندهٔ مشتری‌ها، یادداشت‌ها و آخرین تماس‌ها"),
        "followups" to ("پیگیری‌ها" to "یادآوری‌های باز، انجام‌شده و عقب‌افتاده"),
        "token_usage" to ("مصرف توکن" to "مصرف امروز/هفته/کل، سقف، مدل فعال و فراخوانی ابزارها"),
        "show_files" to ("اعمال فیلتر روی صفحه" to "فهرست فایل‌ها را روی همان چیزی که خواستی فیلتر می‌کند"),
        "open_page" to ("رفتن به صفحه" to "خانە، فایل‌ها، دستیار، پروژه‌ها، مشتریان یا پیگیری‌ها را باز می‌کند"),
        "run_scan" to ("اسکن دیوار و شیپور" to "جست‌وجوی تازه روی همان موتور قبلی؛ دیتابیس را به‌روز می‌کند"),
        "save_rule" to ("ثبت قاعدهٔ پروژه" to "پروژه با نام، محله، کلیدواژه‌ها و رنگ می‌سازد یا ویرایش می‌کند"),
        "delete_rule" to ("حذف قاعده" to "با تأیید صریح کاربر حذف می‌کند"),
        "set_file_status" to ("تغییر وضعیت فایل" to "آماده، پیش‌فروش، فروخته/رفیع، بسته"),
        "save_customer" to ("ثبت مشتری" to "مشتری با نام، شماره، بودجه و یادداشت"),
        "add_followup" to ("ثبت یادآوری" to "پیگیری با تاریخ و ساعت فارسی"),
        "complete_followup" to ("انجام پیگیری" to "یادآوری را بسته علامت می‌زند")
    )

    fun toolLabel(name: String): String = toolInfo[name]?.first ?: name

    /** A terse map so the model can self-correct when it guesses a tool name. */
    val catalog: List<String> get() = listOf(
        "office_snapshot", "search_files", "file_detail", "hot_files", "opportunities",
        "personal_files", "price_analysis", "area_rules", "area_report", "find_buyers",
        "customers", "followups", "token_usage", "show_files", "open_page", "run_scan",
        "save_rule", "delete_rule", "set_file_status", "save_customer", "add_followup",
        "complete_followup"
    )

    // ---------------------------------------------------------------- execute

    suspend fun execute(name: String, argsJson: String, allowWrites: Boolean): String {
        val args = runCatching { JSONObject(argsJson.ifBlank { "{}" }) }.getOrDefault(JSONObject())
        if (!allowWrites && name in WRITE_TOOLS) {
            return errorJson("اجازهٔ تغییر در تنظیمات خاموش است. کاربر می‌تواند «دسترسی نوشتن» را روشن کند.")
        }
        rawChars = 0
        val answer = runCatching {
            when (name) {
                "office_snapshot" -> officeSnapshot()
                "search_files" -> searchFiles(args)
                "file_detail" -> fileDetail(args)
                "hot_files" -> hotFiles(args)
                "opportunities" -> opportunities(args)
                "personal_files" -> personalFiles(args)
                "price_analysis" -> priceAnalysis(args)
                "area_rules" -> areaRules()
                "area_report" -> areaReport(args)
                "find_buyers" -> findBuyers(args)
                "customers" -> customers(args)
                "followups" -> followups(args)
                "token_usage" -> tokenUsage()
                "show_files" -> showFiles(args)
                "open_page" -> openPage(args)
                "run_scan" -> { runScan(); okJson("اسکن آغاز شد؛ نتیجه تا چند لحظه در لیست فایل‌هاست") }
                "save_rule" -> saveRule(args)
                "delete_rule" -> deleteRule(args)
                "set_file_status" -> setFileStatus(args)
                "save_customer" -> saveCustomerTool(args)
                "add_followup" -> addFollowup(args)
                "complete_followup" -> completeFollowup(args)
                else -> errorJson("ابزار «$name» وجود ندارد. فهرست: " + catalog.joinToString(", "))
            }
        }.getOrElse { errorJson("خطا در «$name»: " + (it.message ?: "نامشخص")) }
        val saved = (rawChars - answer.length).coerceAtLeast(0) / 4
        turnSaved += saved
        onToolRun(name, saved)
        return answer
    }

    // ------------------------------------------------------------- read tools

    private fun officeSnapshot(): String {
        val rows = allRows()
        val areasNow = areaList()
        val st = stats()
        val now = System.currentTimeMillis()
        val fresh = rows.count { now - it.listing.firstSeen < 7 * day }
        val buyers = rows.count { it.listing.isBuyerRequest }
        val deals = rows.count { it.fair?.label?.isOpportunity == true }
        val unfiled = rows.count { it.listing.areaId == null && !it.listing.isBuyerRequest }
        val personal = rows.count { personalScore(it.listing, rows).first >= 65 }
        val hot = st.values.count { it.status == HotStatus.HOT }
        val o = JSONObject()
        o.put("rules_total", areasNow.size)
        o.put("rules_active", areasNow.count { it.isActive })
        o.put("files", rows.size)
        o.put("files_new_7d", fresh)
        o.put("buyer_requests", buyers)
        o.put("below_market", deals)
        o.put("unfiled", unfiled)
        o.put("owner_direct_likely", personal)
        o.put("projects_hot", hot)
        o.put("top_projects", JSONArray().apply {
            st.entries.sortedByDescending { it.value.hotScore }.take(5).forEach { (id, s) ->
                put(
                    JSONObject()
                        .put("name", areasNow.firstOrNull { it.id == id }?.name ?: "-")
                        .put("files", s.count)
                        .put("median_per_meter", s.medianPerMeter ?: 0)
                        .put("trend", s.trendPercent.toInt())
                        .put("hot", s.status.name.lowercase())
                )
            }
        })
        return o.toString()
    }
    private suspend fun searchFiles(args: JSONObject): String {
        val limit = args.optInt("limit", 10).coerceIn(1, 25)
        val rows = filterRows(args)
        charge(rows)
        val top = rows.take(limit)
        showCards(top)
        val arr = JSONArray()
        top.forEach { arr.put(brief(it)) }
        return JSONObject()
            .put("count", rows.size)
            .put("shown", arr.length())
            .put("note", "فایل‌های دقیق و تطبیق‌یافته؛ برای فایل‌های نزدیک از include_near استفاده کن")
            .put("files", arr)
            .toString()
    }
    private suspend fun fileDetail(args: JSONObject): String {
        val id = args.optLong("id")
        val row = allRows().firstOrNull { it.listing.id == id }
            ?: return errorJson("فایل $id پیدا نشد")
        val l = row.listing
        val (score, why) = personalScore(l, allRows())
        charge(listOf(row))
        showCards(listOf(row))
        return JSONObject()
            .put("id", l.id)
            .put("title", cut(l.title, 120))
            .put("project", l.areaName)
            .put("district", l.district ?: "")
            .put("price_toman", l.priceTotal ?: JSONObject.NULL)
            .put("per_meter", l.pricePerMeter ?: JSONObject.NULL)
            .put("meter", l.meter ?: JSONObject.NULL)
            .put("rooms", l.rooms ?: JSONObject.NULL)
            .put("year", l.yearBuilt ?: JSONObject.NULL)
            .put("floor", l.floor ?: JSONObject.NULL)
            .put("is_ready", l.isReady)
            .put("is_presale", l.isPreSale)
            .put("is_buyer", l.isBuyerRequest)
            .put("status", l.status)
            .put("seller", l.sellerName ?: "")
            .put("phone", FormatPhone.of(l.phone))
            .put("verdict", row.fair?.label?.name ?: "UNKNOWN")
            .put("diff_percent", row.fair?.diffPercent?.toInt() ?: 0)
            .put("hot", row.hot)
            .put("days_seen", ((System.currentTimeMillis() - l.firstSeen) / day).toInt())
            .put("owner_direct_score", score)
            .put("owner_direct_reason", why)
            .put("match", cut(l.matchHint, 90))
            .put("url", l.url)
            .put("description", cut(l.description, 700))
            .toString()
    }
    private suspend fun hotFiles(args: JSONObject): String {
        val limit = args.optInt("limit", 12).coerceIn(1, 25)
        val rows = filterRows(args).sortedByDescending { it.hot }
        charge(rows)
        val top = rows.take(limit)
        showCards(top)
        return JSONObject()
            .put("files", JSONArray().apply { top.forEach { put(brief(it)) } })
            .put("hint", "hot = تازه‌بودن + شتاب منطقه + عمق بازار (۰ تا ۱۰۰)")
            .toString()
    }
    private suspend fun opportunities(args: JSONObject): String {
        val limit = args.optInt("limit", 10).coerceIn(1, 25)
        val rows = allRows()
            .filter { !it.listing.isBuyerRequest && it.fair?.label?.isOpportunity == true }
            .sortedBy { it.fair?.diffPercent ?: 0.0 }
        charge(rows)
        val top = rows.take(limit)
        showCards(top)
        return JSONObject()
            .put("count", rows.size)
            .put("files", JSONArray().apply { top.forEach { put(brief(it)) } })
            .toString()
    }

    /** «تشخیص فایل شخصی»: files that look like they come from the owner, not an agency. */
    private suspend fun personalFiles(args: JSONObject): String {
        val limit = args.optInt("limit", 12).coerceIn(1, 25)
        val rows = allRows().filter { !it.listing.isBuyerRequest }
        val scored = rows.map { it to personalScore(it.listing, rows) }
            .filter { it.second.first >= 45 }
            .sortedByDescending { it.second.first }
        charge(rows)
        showCards(scored.take(limit).map { it.first })
        return JSONObject()
            .put("method", "مالک/شخصی/بدون‌واسطه در متن + نبود نام مشاوره املاک + شمارهٔ کم‌تکرار")
            .put("count", scored.size)
            .put("files", JSONArray().apply {
                scored.take(limit).forEach { (row, pair) ->
                    put(
                        brief(row)
                            .put("owner_score", pair.first)
                            .put("why", pair.second)
                    )
                }
            })
            .toString()
    }
    private suspend fun priceAnalysis(args: JSONObject): String {
        val area = resolveArea(args)
        val rows = if (area == null) allRows() else allRows().filter { it.listing.areaId == area.id }
        val perMeters = rows.mapNotNull { it.listing.pricePerMeter }.filter { it > 0 }.sorted()
        val totals = rows.mapNotNull { it.listing.priceTotal }.filter { it > 0 }.sorted()
        if (perMeters.isEmpty() && totals.isEmpty()) return errorJson("قیمت عددی برای این محدوده نیست")
        val st = area?.id?.let { stats()[it] }
        return JSONObject()
            .put("scope", area?.name ?: "همهٔ فایل‌ها")
            .put("files", rows.size)
            .put("priced", perMeters.size)
            .put("median_per_meter", PriceEngine.median(perMeters) ?: 0)
            .put("p25_per_meter", percentile(perMeters, 0.25) ?: 0)
            .put("p75_per_meter", percentile(perMeters, 0.75) ?: 0)
            .put("min_per_meter", perMeters.firstOrNull() ?: 0)
            .put("max_per_meter", perMeters.lastOrNull() ?: 0)
            .put("median_total", PriceEngine.median(totals) ?: 0)
            .put("min_total", totals.firstOrNull() ?: 0)
            .put("max_total", totals.lastOrNull() ?: 0)
            .put("spread_percent", spread(perMeters))
            .put("area_median", st?.medianPerMeter ?: 0)
            .put("trend_percent", st?.trendPercent?.toInt() ?: 0)
            .put("market_state", if (st == null) "unknown" else st.status.name.lowercase())
            .put(
                "labels", JSONObject().apply {
                    put("gold", rows.count { it.fair?.label == FairLabel.GOLD })
                    put("below", rows.count { it.fair?.label == FairLabel.BELOW })
                    put("fair", rows.count { it.fair?.label == FairLabel.FAIR })
                    put("above", rows.count { it.fair?.label == FairLabel.ABOVE })
                    put("high", rows.count { it.fair?.label == FairLabel.HIGH })
                }
            )
            .put(
                "cheapest", JSONArray().apply {
                    rows.filter { it.listing.pricePerMeter != null }
                        .sortedBy { it.listing.pricePerMeter ?: Long.MAX_VALUE }
                        .take(3).forEach { put(brief(it)) }
                }
            )
            .toString()
    }

    private fun areaRules(): String {
        val st = stats()
        return JSONObject()
            .put(
                "rules", JSONArray().apply {
                    areaList().forEach { a ->
                        val s = st[a.id]
                        put(
                            JSONObject()
                                .put("id", a.id)
                                .put("name", a.name)
                                .put("project", AreaRule.headline(a.project))
                                .put("locality", AreaRule.headline(a.locality))
                                .put("only_ready", a.onlyReady)
                                .put("active", a.isActive)
                                .put("keywords", TextNorm.keywordsFromJson(a.keywords).take(6))
                                .put("files", s?.count ?: 0)
                                .put("median_per_meter", s?.medianPerMeter ?: 0)
                                .put("new_7d", s?.newLast7d ?: 0)
                                .put("hot", s?.status?.name?.lowercase() ?: "cold")
                        )
                    }
                }
            )
            .toString()
    }
    private suspend fun areaReport(args: JSONObject): String {
        val area = resolveArea(args) ?: return errorJson("پروژه پیدا نشد؛ از area_rules فهرست را ببین")
        val s = stats()[area.id] ?: AreaStats.empty(area.id, area.name)
        val rows = allRows().filter { it.listing.areaId == area.id }
        val near = runCatching { areas.nearMisses(area.id) }.getOrDefault(emptyList())
        charge(rows)
        showCards(rows.sortedByDescending { r -> r.hot }.take(6))
        return JSONObject()
            .put("id", area.id)
            .put("name", area.name)
            .put("rule", AreaRule.explain(area))
            .put("files", s.count)
            .put("median_per_meter", s.medianPerMeter ?: 0)
            .put("median_total", s.medianTotal ?: 0)
            .put("min_total", s.minTotal ?: 0)
            .put("max_total", s.maxTotal ?: 0)
            .put("new_7d", s.newLast7d)
            .put("prev_7d", s.newPrev7d)
            .put("trend_percent", s.trendPercent.toInt())
            .put("hot_score", s.hotScore)
            .put("market_state", s.status.name.lowercase())
            .put("near_miss", near.size)
            .put("owner_direct", rows.count { personalScore(it.listing, allRows()).first >= 65 })
            .put("top", JSONArray().apply { rows.sortedByDescending { r -> r.hot }.take(6).forEach { put(brief(it)) } })
            .toString()
    }
    private suspend fun findBuyers(args: JSONObject): String {
        val limit = args.optInt("limit", 10).coerceIn(1, 20)
        val q = TextNorm.fold(args.optString("query"))
        val rows = allRows().filter { it.listing.isBuyerRequest }
            .filter { q.isBlank() || TextNorm.fold(it.listing.title + " " + it.listing.description).contains(q) }
        charge(rows)
        return JSONObject()
            .put("count", rows.size)
            .put("buyers", JSONArray().apply {
                rows.take(limit).forEach { r ->
                    val l = r.listing
                    put(
                        JSONObject()
                            .put("id", l.id)
                            .put("title", cut(l.title, 90))
                            .put("project", l.areaName)
                            .put("district", l.district ?: "")
                            .put("budget", l.priceTotal ?: JSONObject.NULL)
                            .put("meter", l.meter ?: JSONObject.NULL)
                            .put("phone", FormatPhone.of(l.phone))
                            .put("days", ((System.currentTimeMillis() - l.firstSeen) / day).toInt())
                            .put("url", l.url)
                    )
                }
            })
            .toString()
    }

    private suspend fun customers(args: JSONObject): String {
        val limit = args.optInt("limit", 12).coerceIn(1, 30)
        val type = args.optString("type").takeIf { it.isNotBlank() && it != "all" }
        val q = TextNorm.fold(args.optString("query"))
        val all = crm.customers().filter { type == null || it.type == type }
            .filter { q.isBlank() || TextNorm.fold(it.name + " " + it.phone + " " + it.areaName + " " + it.notes).contains(q) }
        return JSONObject()
            .put("count", all.size)
            .put("customers", JSONArray().apply {
                all.take(limit).forEach { c ->
                    put(
                        JSONObject()
                            .put("id", c.id)
                            .put("name", c.name)
                            .put("phone", FormatPhone.of(c.phone))
                            .put("type", c.type)
                            .put("status", c.status)
                            .put("area", c.areaName)
                            .put("budget", c.budgetMax ?: c.budgetMin ?: JSONObject.NULL)
                            .put("follow_up", c.followUpAt?.let { formatDate(it) } ?: "")
                            .put("notes", cut(c.notes, 90))
                    )
                }
            })
            .toString()
    }

    private suspend fun followups(args: JSONObject): String {
        val scope = args.optString("scope", "open")
        val now = System.currentTimeMillis()
        val all = crm.pendingReminders(0L).let { list ->
            when (scope) {
                "overdue" -> list.filter { it.at < now }
                "today" -> list.filter { formatDate(it.at) == formatDate(now) }
                else -> list
            }
        }.sortedBy { it.at }
        val names = crm.customers().associate { it.id to it.name }
        return JSONObject()
            .put("count", all.size)
            .put("overdue", all.count { it.at < now })
            .put("items", JSONArray().apply {
                all.take(20).forEach { r ->
                    put(
                        JSONObject()
                            .put("id", r.id)
                            .put("customer", r.customerId?.let { names[it] } ?: "")
                            .put("note", cut(r.note, 80))
                            .put("when", formatDate(r.at) + " " + formatTime(r.at))
                            .put("overdue", r.at < now)
                    )
                }
            })
            .toString()
    }

    private fun tokenUsage(): String {
        val u = usageNow()
        val c = configNow()
        return JSONObject()
            .put("today", u.today)
            .put("last7days", u.week)
            .put("total", u.total)
            .put("requests", u.requests)
            .put("daily_limit", c.dailyTokenLimit)
            .put("left_today", u.budgetLeft(c.dailyTokenLimit))
            .put("percent_of_limit", ((100f * u.today / c.dailyTokenLimit.coerceAtLeast(1))).toInt())
            .put("model", c.modelId)
            .put("provider", c.provider.label)
            .put("by_model", JSONObject().apply { c.let { u.byModel.forEach { (k, v) -> put(k, v) } } })
            .toString()
    }

    // ------------------------------------------------------------ write tools
    private suspend fun showFiles(args: JSONObject): String {
        val f = currentFilter(args)
        applyFilter(f)
        val shown = currentRows().size
        return JSONObject()
            .put("ok", true)
            .put("screen", "فایل‌ها")
            .put("files_on_screen", shown)
            .put("applied", describeFilter(f))
            .toString()
    }

    private fun openPage(args: JSONObject): String {
        val page = args.optString("page", "home")
        val areaId = args.optLong("area_id").takeIf { it > 0L }
        val route = when (page) {
            "files", "فایل", "فایل‌ها" -> "files"
            "areas", "پروژه", "پروژه‌ها", "rules" -> "areas"
            "crm", "customer", "مشتری", "مشتریان" -> "crm"
            "follow", "reminders", "پیگیری" -> "reminders"
            "assistant", "chat", "دستیار" -> "assistant"
            else -> "dash"
        }
        openScreen(route, areaId)
        return okJson("رفتم به «$page»")
    }

    private suspend fun saveRule(args: JSONObject): String {
        val id = args.optLong("area_id")
        val existing = if (id > 0L) areas.byId(id) else null
        val name = args.optString("name").ifBlank { existing?.name ?: "" }
        if (name.isBlank()) return errorJson("نام لیست لازم است")
        val project = args.optString("project", existing?.project ?: "")
        val locality = args.optString("locality", existing?.locality ?: "")
        val keywords = args.optString("keywords", "")
        val onlyReady = if (args.has("only_ready")) args.optBoolean("only_ready") else existing?.onlyReady ?: false
        val color = args.optString("color", existing?.colorHex ?: "#14B8A6")
        val active = if (args.has("active")) args.optBoolean("active") else existing?.isActive ?: true
        if (existing != null) {
            editRule(existing, name, project, locality, keywords, onlyReady, color, active)
            return okJson("قاعدهٔ «$name» به‌روز شد")
        }
        addRule(name, project, locality, keywords, onlyReady, color, active)
        return JSONObject()
            .put("ok", true)
            .put("message", "«$name» اضافه شد")
            .put("rule", AreaRule.explain(AreaEntity(name = name, project = project, locality = locality, onlyReady = onlyReady)))
            .toString()
    }

    private suspend fun deleteRule(args: JSONObject): String {
        val id = args.optLong("area_id")
        val area = areas.byId(id) ?: return errorJson("پروژه با شناسهٔ $id نیست")
        if (!args.optBoolean("confirm", false)) {
            return errorJson("برای حذف «${area.name}» باید confirm=true بفرست. فایل‌های آن بی‌صاحب می‌مانند.")
        }
        removeRule(area)
        return okJson("«${area.name}» حذف شد")
    }

    private fun setFileStatus(args: JSONObject): String {
        val id = args.optLong("id")
        val status = args.optString("status", "active")
        if (id <= 0L) return errorJson("شناسهٔ فایل لازم است")
        setListingStatus(id, status)
        return okJson("وضعیت فایل $id شد «$status»")
    }
    private suspend fun saveCustomerTool(args: JSONObject): String {
        val name = args.optString("name").trim()
        val phone = TextNorm.normalizePhone(args.optString("phone"))
        if (name.isBlank() || phone.length < 10) return errorJson("نام و شمارهٔ معتبر (۱۰ رقم) لازم است")
        val area = resolveArea(args)
        val budget = args.optLong("budget_toman").takeIf { it > 0L }
        val days = args.optInt("follow_up_days", -1)
        val whenMs = if (days >= 0) System.currentTimeMillis() + days * day else null
        val customer = CustomerEntity(
            name = name,
            phone = phone,
            type = args.optString("type", "buyer"),
            areaId = area?.id,
            areaName = area?.name ?: args.optString("area_name", ""),
            budgetMin = args.optLong("budget_min_toman").takeIf { it > 0L },
            budgetMax = budget,
            notes = args.optString("notes", ""),
            status = args.optString("status", "new"),
            followUpAt = whenMs
        )
        saveCustomer(customer, args.optString("notes", "ثبت با دستیار"), whenMs)
        return JSONObject()
            .put("ok", true)
            .put("message", "$name ثبت شد")
            .put("phone", FormatPhone.of(phone))
            .put("follow_up", whenMs?.let { formatDate(it) } ?: "")
            .toString()
    }

    private suspend fun addFollowup(args: JSONObject): String {
        val note = args.optString("note").trim()
        if (note.isBlank()) return errorJson("متن یادآوری لازم است")
        val hours = args.optLong("in_hours", -1L)
        val daysIn = args.optInt("in_days", -1)
        val at = when {
            hours >= 0L -> System.currentTimeMillis() + hours * 3_600_000L
            daysIn >= 0 -> System.currentTimeMillis() + daysIn * day
            else -> System.currentTimeMillis() + day
        }
        val customerId = args.optLong("customer_id").takeIf { it > 0L }
            ?: args.optString("customer_phone").takeIf { it.isNotBlank() }
            ?.let { crm.customerByPhone(TextNorm.normalizePhone(it))?.id }
        addReminder(customerId, note, at)
        return okJson("یادآوری «${cut(note, 40)}» برای ${formatDate(at)} ${formatTime(at)} ثبت شد")
    }

    private suspend fun completeFollowup(args: JSONObject): String {
        val id = args.optLong("id")
        if (id <= 0L) return errorJson("شناسهٔ یادآوری لازم است")
        finishReminder(id)
        return okJson("یادآوری انجام‌شده علامت خورد")
    }

    // ------------------------------------------------------------- row helpers

    /** Shared filter used by search_files / hot_files / opportunities. */
    private suspend fun filterRows(args: JSONObject): List<ListingRow> {
        val rows = allRows()
        val area = resolveArea(args)
        val q = TextNorm.fold(args.optString("query"))
        val maxPrice = args.optLong("max_price_toman").takeIf { it > 0L }
        val minPrice = args.optLong("min_price_toman").takeIf { it > 0L }
        val wantBuyers = args.optString("kind", "all")
        val readyOnly = args.optBoolean("ready", false)
        val preSaleOnly = args.optBoolean("presale", false)
        val ownerOnly = args.optBoolean("owner_direct", false)
        val includeNear = args.optBoolean("include_near", false)

        return rows
            .filter { l ->
                when {
                    area == null -> true
                    l.listing.areaId == area.id -> true
                    includeNear -> l.listing.areaId == null && l.listing.nearMissAreaId == area.id
                    else -> false
                }
            }
            .filter {
                when (wantBuyers) {
                    "buyers" -> it.listing.isBuyerRequest
                    "files" -> !it.listing.isBuyerRequest
                    else -> true
                }
            }
            .filter { !readyOnly || it.listing.isReady }
            .filter { !preSaleOnly || it.listing.isPreSale }
            .filter { !ownerOnly || personalScore(it.listing, rows).first >= 60 }
            .filter { l ->
                val p = l.listing.priceTotal ?: 0L
                (minPrice == null || p >= minPrice) && (maxPrice == null || p <= maxPrice)
            }
            .filter { q.isBlank() || TextNorm.matchesAll(rowText(it), q) }
            .let { list ->
                when (args.optString("sort", "hot")) {
                    "new" -> list.sortedByDescending { it.listing.firstSeen }
                    "cheap" -> list.filter { it.listing.priceTotal != null }.sortedBy { it.listing.priceTotal }
                    "expensive" -> list.filter { it.listing.priceTotal != null }.sortedByDescending { it.listing.priceTotal }
                    "per_meter" -> list.filter { it.listing.pricePerMeter != null }.sortedBy { it.listing.pricePerMeter }
                    "big" -> list.filter { it.listing.meter != null }.sortedByDescending { it.listing.meter }
                    else -> list.sortedByDescending { it.hot }
                }
            }
    }

    /** Compact row: eight fields, ~40 tokens. Never send an ad body to the model. */
    private fun brief(row: ListingRow): JSONObject {
        val l = row.listing
        return JSONObject()
            .put("id", l.id)
            .put("t", cut(l.title, 70))
            .put("project", l.areaName.ifBlank { "-" })
            .put("district", l.district ?: "")
            .put("price", l.priceTotal ?: JSONObject.NULL)
            .put("per_meter", l.pricePerMeter ?: JSONObject.NULL)
            .put("meter", l.meter ?: JSONObject.NULL)
            .put("rooms", l.rooms ?: JSONObject.NULL)
            .put("ready", l.isReady)
            .put("presale", l.isPreSale)
            .put("verdict", row.fair?.label?.name ?: "UNKNOWN")
            .put("diff", row.fair?.diffPercent?.toInt() ?: 0)
            .put("hot", row.hot)
            .put("days", ((System.currentTimeMillis() - l.firstSeen) / day).toInt())
    }

    /**
     * Owner-direct heuristic, run locally: an explicit «شخصی/مالک» signal is strong, an
     * agency word in the title kills it, and a phone shared by many ads is an agency marker.
     */
    private fun personalScore(l: ListingEntity, rows: List<ListingRow>): Pair<Int, String> {
        val text = TextNorm.fold(l.title + " " + l.description)
        var score = 40
        val reasons = ArrayList<String>(3)
        // Both sides are folded, so «بدون‌واسطه» in an ad and «بدون واسطه» in a query match alike.
        val ownerWords = listOf(
            "شخصی", "مالک", "خود مالک", "خودمالک", "از مالک", "بدون واسطه", "بی واسطه",
            "بدون کمیسیون", "بدون حق کمیسیون", "کمیسیون ندارد", "مستقیم از", "فایل شخصی",
            "amlak shakhsi", "owner"
        )
        val agencyWords = listOf(
            "املاک", "آژانس", "مشاور", "نمایندگی", "شرکت", "کارگزاری", "سرایه", "گروه",
            "موسسه", "بانک", "دفتر", "لیدر", "تماس با دفتر", "کد رهگیری دفتر"
        )
        val owner = ownerWords.map { TextNorm.fold(it) }
        val agency = agencyWords.map { TextNorm.fold(it) }
        val ownerHits = owner.filter { text.contains(it) }
        val agencyHits = agency.filter {
            text.contains(it) || TextNorm.fold(l.sellerName ?: "").contains(it)
        }
        if (ownerHits.isNotEmpty()) {
            score += if (agencyHits.isEmpty()) 45 else 28
            reasons += "اشارهٔ صریح به «" + ownerHits.first() + "» در متن آگهی"
        }
        if (agencyHits.isNotEmpty()) {
            // An agency name in the *title* is decisive; one buried in the body less so.
            val inTitle = agencyWords.any { TextNorm.fold(l.title).contains(it) }
            score -= if (inTitle) 55 else 40
            reasons += "نشانهٔ دفتر املاک («" + agencyHits.first() + "»)"
        }
        val phone = l.phone
        val shared = if (phone.isNullOrBlank()) 0 else rows.count { it.listing.phone == phone }
        when {
            phone.isNullOrBlank() -> reasons += "شماره‌ای ثبت نشده"
            shared >= 4 -> {
                score -= 20
                reasons += "این شماره روی $shared آگهی است (احتمال دفتر)"
            }

            shared <= 2 -> {
                score += 12
                reasons += "شماره فقط روی $shared آگهی هست"
            }
        }
        if (l.sellerName.isNullOrBlank()) score += 4 else reasons += "نام فروشنده: ${l.sellerName}"
        return score.coerceIn(5, 96) to reasons.joinToString(" · ")
    }
    private suspend fun currentFilter(args: JSONObject): ListingFilter {
        val area = resolveArea(args)
        val base = ListingFilter()
        return base.copy(
            areaId = area?.id,
            query = args.optString("query", ""),
            readyOnly = args.optBoolean("ready", false),
            preSaleOnly = args.optBoolean("presale", false),
            buyersOnly = args.optString("kind") == "buyers",
            offersOnly = args.optString("kind") == "files",
            opportunityOnly = args.optBoolean("opportunity", false),
            withNearMiss = args.optBoolean("include_near", false),
            minPrice = args.optLong("min_price_toman").takeIf { it > 0L },
            maxPrice = args.optLong("max_price_toman").takeIf { it > 0L },
            sort = when (args.optString("sort", "hot")) {
                "new" -> RowSort.NEW
                "cheap" -> RowSort.PRICE_LOW
                "expensive" -> RowSort.PRICE_HIGH
                "big" -> RowSort.METER
                else -> RowSort.HOT
            }
        )
    }

    private fun describeFilter(f: ListingFilter): String {
        val bits = ArrayList<String>()
        if (f.areaId != null) bits += "پروژه#" + f.areaId
        if (f.query.isNotBlank()) bits += "متن: " + f.query
        if (f.readyOnly) bits += "فقط آماده"
        if (f.preSaleOnly) bits += "فقط پیش‌فروش"
        if (f.buyersOnly) bits += "فقط درخواست خرید"
        if (f.offersOnly) bits += "فقط فایل‌ها"
        if (f.opportunityOnly) bits += "فرصت قیمتی"
        if (f.withNearMiss) bits += "با نزدیک‌ها"
        if (f.minPrice != null) bits += "حداقل " + f.minPrice
        if (f.maxPrice != null) bits += "حداکثر " + f.maxPrice
        bits += "مرتب: " + f.sort.label
        return bits.joinToString(" · ")
    }

    private suspend fun resolveArea(args: JSONObject): AreaEntity? {
        val id = args.optLong("area_id")
        if (id > 0L) return areas.byId(id)
        val name = TextNorm.fold(args.optString("project").ifBlank { args.optString("area") })
        if (name.isBlank()) return null
        return areaList().firstOrNull { TextNorm.fold(it.name).contains(name) }
            ?: areaList().firstOrNull { TextNorm.fold(it.project + " " + it.locality).contains(name) }
    }

    private fun rowText(row: ListingRow): String {
        val l = row.listing
        return l.title + " " + l.description + " " + l.areaName + " " + (l.district ?: "") + " " + (l.sellerName ?: "")
    }

    private fun percentile(sorted: List<Long>, p: Double): Long? {
        if (sorted.isEmpty()) return null
        val idx = ((sorted.size - 1) * p).toInt().coerceIn(0, sorted.size - 1)
        return sorted[idx]
    }

    private fun spread(values: List<Long>): Int {
        if (values.size < 3) return 0
        val lo = percentile(values, 0.10) ?: return 0
        val hi = percentile(values, 0.90) ?: return 0
        if (lo <= 0) return 0
        return (((hi - lo) * 100.0) / lo).toInt()
    }

    private fun cut(text: String, max: Int): String =
        if (text.length <= max) text else text.substring(0, max) + "…"

    private fun containsAny(haystack: String, vararg needles: String): Boolean =
        needles.any { it.isNotBlank() && haystack.contains(TextNorm.fold(it)) }

    private fun formatDate(ms: Long): String = ir.morvarid.desk.core.Jalali.formatMillis(ms)

    private fun formatTime(ms: Long): String =
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(ms))

    private fun okJson(message: String): String = JSONObject().put("ok", true).put("message", message).toString()

    private fun errorJson(message: String): String =
        JSONObject().put("ok", false).put("error", message).toString()

    // --------------------------------------------------------------- schemas

    private val officeSnapshot = ToolSchema(
        name = "office_snapshot",
        description = "آمار کلی دفتر: تعداد پروژه‌ها، فایل‌ها، تازه‌ها، فرصت‌ها، فایل‌های بی‌صاحب و ۵ پروژهٔ برتر. اولین ابزار هر سؤال کلی.",
        required = emptyList()
    )

    private val searchFiles = ToolSchema(
        name = "search_files",
        description = "جست‌وجوی فایل‌ها با فیلتر. خروجی کوتاه است؛ برای متن کامل یک فایل از file_detail استفاده کن.",
        properties = mapOf(
            "query" to ("string" to "عبارت ساده در متن آگهی"),
            "project" to ("string" to "نام پروژه یا محلهٔ watched"),
            "area_id" to ("integer" to "شناسهٔ پروژه از area_rules"),
            "kind" to ("string" to "all | files | buyers"),
            "ready" to ("boolean" to "فقط آمادهٔ تحویل"),
            "presale" to ("boolean" to "فقط پیش‌فروش"),
            "owner_direct" to ("boolean" to "فقط فایل‌های شخصی/مالکی"),
            "include_near" to ("boolean" to "نزدیک‌ها هم بیایند"),
            "min_price_toman" to ("integer" to "کف قیمت کل به تومان"),
            "max_price_toman" to ("integer" to "سقف قیمت کل به تومان"),
            "sort" to ("string" to "hot | new | cheap | expensive | per_meter | big"),
            "limit" to ("integer" to "چند ردیف، پیش‌فرض ۱۰")
        )
    )

    private val fileDetail = ToolSchema(
        name = "file_detail",
        description = "همهٔ اطلاعات یک فایل با شناسه، شامل توضیح آگهی و امتیاز فایل شخصی.",
        properties = mapOf("id" to ("integer" to "شناسهٔ فایل"))
    )

    private val hotFiles = ToolSchema(
        name = "hot_files",
        description = "داغ‌ترین فایل‌ها (تازگی + شتاب منطقه + عمق بازار).",
        properties = mapOf(
            "project" to ("string" to "محدود به یک پروژه"),
            "limit" to ("integer" to "پیش‌فرض ۱۲")
        )
    )

    private val opportunities = ToolSchema(
        name = "opportunities",
        description = "فایل‌های زیر میانهٔ بازار، مرتب از بیشترین تخفیف. برچسب GOLD و BELOW.",
        properties = mapOf("limit" to ("integer" to "پیش‌فرض ۱۰"))
    )

    private val personalFiles = ToolSchema(
        name = "personal_files",
        description = "تشخیص فایل شخصی/مالکی در برابر دفتر املاک، با امتیاز و دلیل.",
        properties = mapOf("limit" to ("integer" to "پیش‌فرض ۱۲"))
    )

    private val priceAnalysis = ToolSchema(
        name = "price_analysis",
        description = "تحلیل قیمت: میانه، چرک‌مد، کم و زیاد، پراکندگی، روند و برچسب‌ها برای یک پروژه یا کل دفتر.",
        properties = mapOf(
            "area_id" to ("integer" to "شناسهٔ پروژه"),
            "project" to ("string" to "نام پروژه یا محله")
        )
    )

    private val areaRules = ToolSchema(
        name = "area_rules",
        description = "فهرست پروژه‌ها با قاعدهٔ تطبیق، کلیدواژه‌ها و آمار هر کدام."
    )

    private val areaReport = ToolSchema(
        name = "area_report",
        description = "گزارش کامل یک پروژه: قاعده، قیمت، روند، نزدیک‌ها، فایل‌های شخصی و تاپ‌ها.",
        properties = mapOf("area_id" to ("integer" to "شناسهٔ پروژه"))
    )

    private val findBuyers = ToolSchema(
        name = "find_buyers",
        description = "درخواست‌های خرید (آگهی خریدار) با شماره تماس و بودجه.",
        properties = mapOf(
            "query" to ("string" to "نام پروژه یا محله"),
            "limit" to ("integer" to "پیش‌فرض ۱۰")
        )
    )

    private val customers = ToolSchema(
        name = "customers",
        description = "فهرست مشتریان با فیلتر نوع و جست‌وجو.",
        properties = mapOf(
            "query" to ("string" to "نام، شماره، منطقه یا یادداشت"),
            "type" to ("string" to "all | buyer | seller | both"),
            "limit" to ("integer" to "پیش‌فرض ۱۲")
        )
    )

    private val followups = ToolSchema(
        name = "followups",
        description = "پیگیری‌ها: باز، گذشته از موعد، یا امروز.",
        properties = mapOf("scope" to ("string" to "open | overdue | today"))
    )

    private val tokenUsage = ToolSchema(
        name = "token_usage",
        description = "مصرف توکن امروز، هفته، کل و سقف روزانه."
    )

    private val showFiles = ToolSchema(
        name = "show_files",
        description = "همین فیلترها را روی صفحهٔ فایل‌ها اعمال کن تا کاربر نتیجه را ببیند.",
        properties = searchFiles.properties
    )

    private val openPage = ToolSchema(
        name = "open_page",
        description = "رفتن به یک بخش از برنامه.",
        properties = mapOf(
            "page" to ("string" to "home | files | areas | crm | follow | assistant"),
            "area_id" to ("integer" to "برای باز کردن لیست یک پروژه")
        ),
        required = listOf("page")
    )

    private val runScanTool = ToolSchema(
        name = "run_scan",
        description = "شروع یک اسکن فوری دیوار و شیپور با قواعد فعلی (هستهٔ جست‌وجو دست‌نخورده)."
    )

    private val saveRule = ToolSchema(
        name = "save_rule",
        description = "ساخت یا ویرایش قاعدهٔ یک پروژه. املاهای نام پروژه را با | جدا کن. اگر area_id بدهی ویرایش می‌شود.",
        properties = mapOf(
            "area_id" to ("integer" to "برای ویرایش"),
            "name" to ("string" to "عنوان لیست"),
            "project" to ("string" to "نام پروژه/ساختمان، با | بین املا"),
            "locality" to ("string" to "محله؛ خالی یعنی فقط نام پروژه"),
            "keywords" to ("string" to "کلیدواژه‌های کمکی، جدا با ویرگول"),
            "only_ready" to ("boolean" to "فقط واحدهای آمادهٔ تحویل"),
            "color" to ("string" to "#RRGGBB"),
            "active" to ("boolean" to "پایش فعال")
        ),
        required = listOf("name")
    )

    private val deleteRule = ToolSchema(
        name = "delete_rule",
        description = "حذف یک قاعده. حتماً اول از کاربر تأیید بگیر و confirm=true بفرست.",
        properties = mapOf(
            "area_id" to ("integer" to "شناسهٔ پروژه"),
            "confirm" to ("boolean" to "تأیید کاربر")
        ),
        required = listOf("area_id")
    )

    private val setFileStatus = ToolSchema(
        name = "set_file_status",
        description = "تغییر وضعیت فایل: active | contacted | visited | deal | sold | rented | parked",
        properties = mapOf(
            "id" to ("integer" to "شناسهٔ فایل"),
            "status" to ("string" to "وضعیت جدید")
        ),
        required = listOf("id", "status")
    )

    private val saveCustomerTool = ToolSchema(
        name = "save_customer",
        description = "ثبت مشتری/فروشنده با شماره، نوع، بودجه و پیگیری.",
        properties = mapOf(
            "name" to ("string" to "نام و نام خانوادگی"),
            "phone" to ("string" to "شمارهٔ تماس"),
            "type" to ("string" to "buyer | seller | both"),
            "area_id" to ("integer" to "پروژهٔ مورد نظر"),
            "area_name" to ("string" to "نام منطقه"),
            "budget_min_toman" to ("integer" to "کف بودجه"),
            "budget_toman" to ("integer" to "سقف بودجه"),
            "notes" to ("string" to "توضیح"),
            "status" to ("string" to "new | contacting | negotiating | visited | closed | lost"),
            "follow_up_days" to ("integer" to "چند روز دیگر یادآوری شود؛ نده یعنی نمی‌خواهی")
        ),
        required = listOf("name", "phone")
    )

    private val addFollowup = ToolSchema(
        name = "add_followup",
        description = "یادآوری پیگیری برای یک مشتری.",
        properties = mapOf(
            "note" to ("string" to "چه کاری"),
            "customer_id" to ("integer" to "شناسهٔ مشتری"),
            "customer_phone" to ("string" to "یا شمارهٔ مشتری"),
            "in_hours" to ("integer" to "چند ساعت دیگر"),
            "in_days" to ("integer" to "چند روز دیگر")
        ),
        required = listOf("note")
    )

    private val completeFollowup = ToolSchema(
        name = "complete_followup",
        description = "انجام‌شده علامت زدن یک یادآوری.",
        properties = mapOf("id" to ("integer" to "شناسهٔ یادآوری")),
        required = listOf("id")
    )

    companion object {
        private val WRITE_TOOLS = setOf(
            "show_files", "run_scan", "save_rule", "delete_rule",
            "set_file_status", "save_customer", "add_followup", "complete_followup"
        )
    }
}

/** Phones are shown to the model in the shape a human reads. */
private object FormatPhone {
    fun of(phone: String?): String = phone?.takeIf { it.isNotBlank() } ?: "-"
}
