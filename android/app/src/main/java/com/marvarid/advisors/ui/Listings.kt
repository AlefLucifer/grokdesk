package com.marvarid.advisors.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.marvarid.advisors.data.AppRepository
import com.marvarid.advisors.data.Ingest
import com.marvarid.advisors.domain.Account
import com.marvarid.advisors.domain.AppState
import com.marvarid.advisors.domain.CommissionCalculator
import com.marvarid.advisors.domain.ContactScript
import com.marvarid.advisors.domain.ContractChecklist
import com.marvarid.advisors.domain.Customer
import com.marvarid.advisors.domain.CustomerProfile
import com.marvarid.advisors.domain.DealType
import com.marvarid.advisors.domain.Listing
import com.marvarid.advisors.domain.ListingAnalyzer
import com.marvarid.advisors.domain.ListingFacts
import com.marvarid.advisors.domain.ListingSource
import com.marvarid.advisors.domain.Matcher
import com.marvarid.advisors.domain.OwnerVerdict
import com.marvarid.advisors.domain.Report
import com.marvarid.advisors.domain.Stage
import com.marvarid.advisors.notify.OpenKind
import com.marvarid.advisors.notify.ReminderScheduler
import com.marvarid.advisors.text.PersianText

private const val HOUR = 3_600_000L

fun Customer.toProfile() = CustomerProfile(dealType, budgetToman, marginPercent, minArea, projects)
fun Listing.toFacts() = ListingFacts(dealType, priceToman, area, project)

fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(send, "ارسال از طریق"))
}

fun dial(context: Context, phone: String) {
    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
}

@Composable
fun DetailHeader(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت") }
        Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1)
    }
}

// ----------------------------------------------------------------------------
// List
// ----------------------------------------------------------------------------

@Composable
fun ListingsTab(state: AppState, onOpen: (String) -> Unit) {
    var verdict by remember { mutableStateOf("PERSONAL") }
    var deal by remember { mutableStateOf<DealType?>(null) }
    var tagFilter by remember { mutableStateOf<String?>(null) }
    var project by remember { mutableStateOf<String?>(null) }

    val tags = state.listings.map { it.createdByTag }.distinct()
    val shown = state.listings
        .filter { l ->
            val verdictOk = when (verdict) {
                "ARCHIVED" -> l.stage == Stage.ARCHIVED
                "ALL" -> l.stage != Stage.ARCHIVED
                "UNCERTAIN" -> l.stage != Stage.ARCHIVED && l.verdict == OwnerVerdict.UNCERTAIN
                else -> l.stage != Stage.ARCHIVED && l.verdict == OwnerVerdict.PERSONAL
            }
            verdictOk &&
                (deal == null || l.dealType == deal) &&
                (tagFilter == null || l.createdByTag == tagFilter) &&
                (project == null || l.project == project)
        }
        .sortedByDescending { it.createdAt }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterRow(
            options = listOf("PERSONAL" to "شخصی تاییدشده", "UNCERTAIN" to "نامشخص", "ALL" to "همه", "ARCHIVED" to "بایگانی"),
            selected = verdict,
            onSelect = { verdict = it ?: "PERSONAL" },
        )
        FilterRow(
            options = listOf<Pair<DealType?, String>>(null to "همه معاملات") + DealType.entries.map { it to it.label },
            selected = deal,
            onSelect = { deal = it },
        )
        FilterRow(
            options = listOf<Pair<String?, String>>(null to "همه تگ‌ها") + tags.map { it to it },
            selected = tagFilter,
            onSelect = { tagFilter = it },
        )
        FilterRow(options = projectFilterOptions(), selected = project, onSelect = { project = it })

        if (shown.isEmpty()) {
            Text("آگهی‌ای با این فیلتر پیدا نشد.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp))
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.id }) { listing ->
                ListingCard(listing, onClick = { onOpen(listing.id) })
            }
        }
    }
}

@Composable
private fun ListingCard(listing: Listing, onClick: () -> Unit) {
    SectionCard(Modifier.clickable(onClick = onClick)) {
        Text(listing.title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
        Spacer(Modifier.height(4.dp))
        Text(
            listOfNotNull(
                listing.dealType.label,
                listing.area?.let { "${formatPlain(it)} متر" },
                listing.rooms?.let { "${formatPlain(it)} خوابه" },
                listing.priceToman?.let { formatToman(it) },
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "${listing.verdict.label} · ${listing.stage.label} · ثبت‌کننده: ${listing.createdByTag}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ----------------------------------------------------------------------------
// Manual entry with live analysis preview
// ----------------------------------------------------------------------------

@Composable
fun ListingNewScreen(
    repo: AppRepository,
    account: Account,
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val state by repo.state.collectAsState()
    var title by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var dealOverride by remember { mutableStateOf<DealType?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val analysis = remember(title, text, state.agencyPhones) {
        ListingAnalyzer.analyze(title, text, false, state.agencyPhones)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        DetailHeader("ثبت آگهی دستی", onBack)
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text("عنوان (اختیاری)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                text, { text = it; error = null },
                label = { Text("متن کامل آگهی") },
                minLines = 5,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                url, { url = it },
                label = { Text("نشانی آگهی (اختیاری)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            Text("نوع معامله", style = MaterialTheme.typography.titleSmall)
            FilterRow(
                options = listOf<Pair<DealType?, String>>(null to "تشخیص خودکار") + DealType.entries.map { it to it.label },
                selected = dealOverride,
                onSelect = { dealOverride = it },
            )

            SectionCard {
                Text("نتیجه تحلیل خودکار", style = MaterialTheme.typography.titleSmall)
                Text("وضعیت مالک: ${analysis.verdict.label}", style = MaterialTheme.typography.bodyMedium)
                Text("معامله: ${(dealOverride ?: analysis.dealType).label} · پروژه: ${analysis.project ?: "تشخیص داده نشد"}", style = MaterialTheme.typography.bodyMedium)
                Text("متراژ: ${formatPlain(analysis.area)} · خواب: ${formatPlain(analysis.rooms)} · طبقه: ${formatPlain(analysis.floor)}", style = MaterialTheme.typography.bodyMedium)
                Text("قیمت: ${formatToman(analysis.priceToman)}", style = MaterialTheme.typography.bodyMedium)
                Text("موبایل: ${analysis.mobile?.let { PersianText.toPersianDigits(it) } ?: "نامشخص"}", style = MaterialTheme.typography.bodyMedium)
                analysis.reasons.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            }

            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = {
                    if (text.trim().length < 20) {
                        error = "متن آگهی را کامل وارد کنید (حداقل ۲۰ کاراکتر)"
                        return@Button
                    }
                    val id = repo.newId()
                    val now = System.currentTimeMillis()
                    val finalAnalysis = Ingest.applyDealOverride(analysis, dealOverride)
                    val listing = Ingest.buildListing(
                        id = id,
                        title = title.trim(),
                        text = text.trim(),
                        url = url.trim().takeIf { it.startsWith("http") },
                        source = ListingSource.MANUAL,
                        fingerprint = ListingAnalyzer.fingerprint(id, PersianText.normalize(title + "\n" + text)),
                        analysis = finalAnalysis,
                        tag = account.tag,
                        now = now,
                    )
                    repo.update { it.copy(listings = it.listings + listing) }
                    onSaved(id)
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("ذخیره آگهی") }
        }
    }
}

// ----------------------------------------------------------------------------
// Detail + toolbox
// ----------------------------------------------------------------------------

@Composable
fun ListingDetailScreen(
    repo: AppRepository,
    account: Account,
    listingId: String,
    onBack: () -> Unit,
) {
    val state by repo.state.collectAsState()
    val context = LocalContext.current
    val listing = state.listings.firstOrNull { it.id == listingId }

    Column(Modifier.fillMaxSize()) {
        DetailHeader("جزئیات آگهی", onBack)
        if (listing == null) {
            Text("این آگهی پیدا نشد یا حذف شده است.", modifier = Modifier.padding(16.dp))
            return@Column
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionCard {
                Text(listing.title, style = MaterialTheme.typography.titleMedium)
                Text("${listing.verdict.label} · ${listing.source.label} · ثبت‌کننده: ${listing.createdByTag}", style = MaterialTheme.typography.bodySmall)
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                FactLine("نوع معامله", listing.dealType.label)
                FactLine("پروژه", listing.project ?: "نامشخص")
                FactLine("متراژ", listing.area?.let { "${formatPlain(it)} متر" } ?: "نامشخص")
                FactLine("تعداد خواب", formatPlain(listing.rooms))
                FactLine("طبقه", formatPlain(listing.floor))
                FactLine("قیمت کل", formatToman(listing.priceToman))
                if (listing.depositToman != null) FactLine("ودیعه", formatToman(listing.depositToman))
                if (listing.rentToman != null) FactLine("اجاره ماهانه", formatToman(listing.rentToman))
                FactLine("تماس مالک", listing.phone?.let { PersianText.toPersianDigits(it) } ?: "ثبت نشده")
                FactLine("تاریخ ثبت", formatDateTime(listing.createdAt))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    listing.phone?.let { phone ->
                        Button(onClick = { dial(context, phone) }, modifier = Modifier.weight(1f)) { Text("تماس با مالک") }
                    }
                    listing.url?.let { link ->
                        OutlinedButton(
                            onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) },
                            modifier = Modifier.weight(1f),
                        ) { Text("باز کردن آگهی") }
                    }
                }
            }

            SectionCard {
                Text("مرحله پیگیری", style = MaterialTheme.typography.titleSmall)
                StageChips(listing.stage) { newStage ->
                    repo.update { s ->
                        s.copy(listings = s.listings.map {
                            if (it.id == listing.id) it.copy(stage = newStage, updatedAt = System.currentTimeMillis()) else it
                        })
                    }
                }
                Text("یادآور تماس", style = MaterialTheme.typography.titleSmall)
                FilterRow(
                    options = listOf<Pair<Long?, String>>(
                        HOUR to "۱ ساعت دیگر",
                        24 * HOUR to "فردا",
                        72 * HOUR to "۳ روز دیگر",
                        null to "بدون یادآور",
                    ),
                    selected = null,
                    onSelect = { hours ->
                        val at = hours?.let { System.currentTimeMillis() + it }
                        repo.update { s ->
                            s.copy(listings = s.listings.map {
                                if (it.id == listing.id) it.copy(followUpAt = at, updatedAt = System.currentTimeMillis()) else it
                            })
                        }
                        if (at != null) {
                            ReminderScheduler.schedule(context, OpenKind.LISTING, listing.id, at, "پیگیری: ${listing.title}")
                        }
                    },
                )
                listing.followUpAt?.let { Text("یادآور: ${formatDateTime(it)}", style = MaterialTheme.typography.bodySmall) }
            }

            ReportCard(listing = listing, account = account, repo = repo)

            ToolboxCard(state = state, listing = listing, account = account)
        }
    }
}

@Composable
private fun ReportCard(listing: Listing, account: Account, repo: AppRepository) {
    var reportText by remember { mutableStateOf("") }
    SectionCard {
        Text("گزارش پیگیری", style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(reportText, { reportText = it }, label = { Text("شرح تماس یا جلسه") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
        Button(
            onClick = {
                val t = reportText.trim()
                if (t.isEmpty()) return@Button
                val report = Report(repo.newId(), t, System.currentTimeMillis(), account.tag)
                repo.update { s ->
                    s.copy(listings = s.listings.map {
                        if (it.id == listing.id) it.copy(reports = it.reports + report, updatedAt = report.at) else it
                    })
                }
                reportText = ""
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("ثبت گزارش") }
        listing.reports.sortedByDescending { it.at }.forEach { r ->
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text("${r.byTag} · ${formatDateTime(r.at)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
            Text(r.text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ToolboxCard(state: AppState, listing: Listing, account: Account) {
    val context = LocalContext.current
    val matches = state.customers
        .filter { it.stage != Stage.ARCHIVED }
        .map { it to Matcher.score(it.toProfile(), listing.toFacts()) }
        .filter { it.second.eligible }
        .sortedByDescending { it.second.percent }

    SectionCard {
        Text("جعبه‌ابزار بستن قرارداد", style = MaterialTheme.typography.titleMedium)

        Text("تطبیق با مشتریان", style = MaterialTheme.typography.titleSmall)
        if (matches.isEmpty()) {
            Text("مشتری مطابقی پیدا نشد. بودجه، متراژ و نوع معامله مشتری را بررسی کنید.", style = MaterialTheme.typography.bodySmall)
        }
        matches.forEach { (customer, result) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("${customer.fullName} — ${formatPlain(result.percent, "٪")}", style = MaterialTheme.typography.bodyLarge)
                    Text(result.reasons.joinToString("، "), style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = {
                    shareText(
                        context,
                        ContactScript.customerPitch(customer.fullName, account.tag, listing.title, listing.priceToman, listing.area),
                    )
                }) { Text("معرفی") }
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text("اسکریپت تماس اول با مالک", style = MaterialTheme.typography.titleSmall)
        val script = ContactScript.firstCall(account.tag, listing.project, listing.dealType)
        Text(script, style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(onClick = { shareText(context, script) }, modifier = Modifier.fillMaxWidth()) { Text("ارسال متن اسکریپت") }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        CommissionBlock(listing)

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text("چک‌لیست ۵ مرحله‌ای قرارداد", style = MaterialTheme.typography.titleSmall)
        val checked = remember(listing.id) { mutableStateListOf<Int>() }
        ContractChecklist.steps.forEachIndexed { index, step ->
            Row(verticalAlignment = Alignment.Top) {
                Checkbox(
                    checked = checked.contains(index),
                    onCheckedChange = { on -> if (on) checked.add(index) else checked.remove(index) },
                )
                Text(step, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(top = 12.dp))
            }
        }
    }
}

@Composable
private fun CommissionBlock(listing: Listing) {
    var valueMillions by remember(listing.id) { mutableStateOf(listing.priceToman?.let { (it / 1_000_000).toString() } ?: "") }
    var rate by remember(listing.id) { mutableStateOf(CommissionCalculator.DEFAULT_RATE_PERCENT.toString()) }
    var share by remember(listing.id) { mutableStateOf("50") }

    Text("محاسبه‌گر کمیسیون (تعرفه اتحادیه + ${CommissionCalculator.VAT_PERCENT.toInt()}٪ ارزش افزوده)", style = MaterialTheme.typography.titleSmall)
    Text("نرخ را طبق آخرین تعرفه اتحادیه املاک تهران وارد کنید؛ این عدد ثابت در برنامه نیست.", style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(valueMillions, { valueMillions = it }, label = { Text("مبلغ معامله (میلیون تومان)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(rate, { rate = it }, label = { Text("نرخ کل ٪") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
        OutlinedTextField(share, { share = it }, label = { Text("سهم شما ٪") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
    }

    val value = parseNumber(valueMillions)
    val rateValue = parseNumber(rate)
    val shareValue = parseNumber(share)
    if (value != null && rateValue != null && shareValue != null) {
        runCatching {
            CommissionCalculator.calculate((value * 1_000_000).toLong(), rateValue, shareValue)
        }.onSuccess { r ->
            Text("کمیسیون (بدون مالیات): ${formatToman(r.commissionToman)}", style = MaterialTheme.typography.bodyMedium)
            Text("ارزش افزوده: ${formatToman(r.vatToman)}", style = MaterialTheme.typography.bodyMedium)
            Text("جمع کل دریافتی از طرفین: ${formatToman(r.totalToman)}", style = MaterialTheme.typography.bodyMedium)
            Text("سهم تخمینی شما: ${formatToman(r.advisorShareToman)}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        }.onFailure { Text(it.message ?: "ورودی نامعتبر", color = MaterialTheme.colorScheme.error) }
    } else {
        Text("مقادیر عددی را وارد کنید.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun FactLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1.4f))
    }
}
