package com.marvarid.advisors.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.marvarid.advisors.data.AppRepository
import com.marvarid.advisors.domain.Account
import com.marvarid.advisors.domain.AppState
import com.marvarid.advisors.domain.ContactScript
import com.marvarid.advisors.domain.Customer
import com.marvarid.advisors.domain.DealType
import com.marvarid.advisors.domain.Matcher
import com.marvarid.advisors.domain.Stage
import com.marvarid.advisors.domain.TargetCatalog
import com.marvarid.advisors.notify.OpenKind
import com.marvarid.advisors.notify.ReminderScheduler
import com.marvarid.advisors.text.PersianText

private val PHONE_REGEX = Regex("^09\\d{9}$")

@Composable
fun CustomersTab(state: AppState, onOpen: (String) -> Unit) {
    var stageFilter by remember { mutableStateOf<Stage?>(null) }
    val shown = state.customers
        .filter { stageFilter == null || it.stage == stageFilter }
        .sortedByDescending { it.updatedAt }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterRow(
            options = listOf<Pair<Stage?, String>>(null to "همه مراحل") + Stage.entries.map { it to it.label },
            selected = stageFilter,
            onSelect = { stageFilter = it },
        )
        if (shown.isEmpty()) {
            Text("مشتری‌ای ثبت نشده است. با دکمه + اولین متقاضی را ثبت کنید.", modifier = Modifier.padding(8.dp))
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.id }) { c ->
                SectionCard(Modifier.clickable { onOpen(c.id) }) {
                    Text(c.fullName, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${c.dealType.label} · بودجه: ${formatToman(c.budgetToman)} · متراژ حداقل: ${formatPlain(c.minArea)}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "${c.stage.label} · ثبت‌کننده: ${c.createdByTag}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun CustomerNewScreen(
    repo: AppRepository,
    account: Account,
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
) {
    var fullName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var deal by remember { mutableStateOf(DealType.SALE) }
    var budgetMillions by remember { mutableStateOf("") }
    var margin by remember { mutableStateOf("10") }
    var minArea by remember { mutableStateOf("") }
    val projects = remember { mutableStateOf(setOf<String>()) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        DetailHeader("ثبت مشتری", onBack)
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(fullName, { fullName = it }, label = { Text("نام و نام خانوادگی") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                phone, { phone = it; error = null },
                label = { Text("شماره موبایل (09...)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
            )
            Text("نوع معامله", style = MaterialTheme.typography.titleSmall)
            FilterRow(options = DealType.entries.map { it to it.label }, selected = deal, onSelect = { deal = it ?: deal })
            OutlinedTextField(
                budgetMillions, { budgetMillions = it },
                label = { Text("سقف بودجه / رهن (میلیون تومان)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    margin, { margin = it },
                    label = { Text("حاشیه مذاکره ٪") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    minArea, { minArea = it },
                    label = { Text("حداقل متراژ") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
            }
            Text("پروژه‌های مدنظر (چند انتخابی؛ خالی = همه)", style = MaterialTheme.typography.titleSmall)
            TargetCatalog.defaults.forEach { p ->
                val selected = projects.value.contains(p.name)
                TextButton(
                    onClick = {
                        projects.value = if (selected) projects.value - p.name else projects.value + p.name
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text((if (selected) "✓ " else "○ ") + p.name, style = MaterialTheme.typography.bodyMedium)
                }
            }
            OutlinedTextField(notes, { notes = it }, label = { Text("توضیحات کامل") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = {
                    val normalizedPhone = PersianText.normalize(phone).replace(" ", "").replace("-", "")
                    val budget = parseNumber(budgetMillions)?.let { (it * 1_000_000).toLong() }
                    val marginValue = parseNumber(margin)?.toInt()
                    val areaValue = parseNumber(minArea)?.toInt()
                    error = when {
                        fullName.trim().length < 3 -> "نام کامل مشتری را وارد کنید"
                        !PHONE_REGEX.matches(normalizedPhone) -> "شماره موبایل معتبر نیست (مثال: 09121234567)"
                        budgetMillions.isNotBlank() && budget == null -> "بودجه نامعتبر است"
                        marginValue == null || marginValue !in 0..50 -> "حاشیه مذاکره باید بین ۰ تا ۵۰ باشد"
                        minArea.isNotBlank() && areaValue == null -> "متراژ نامعتبر است"
                        else -> null
                    }
                    if (error != null) return@Button

                    val now = System.currentTimeMillis()
                    val customer = Customer(
                        id = repo.newId(),
                        fullName = fullName.trim(),
                        phone = normalizedPhone,
                        notes = notes.trim(),
                        projects = projects.value.toList(),
                        dealType = deal,
                        budgetToman = budget,
                        marginPercent = marginValue ?: 0,
                        minArea = areaValue,
                        stage = Stage.NEW,
                        followUpAt = null,
                        createdByTag = account.tag,
                        createdAt = now,
                        updatedAt = now,
                    )
                    repo.update { it.copy(customers = it.customers + customer) }
                    onSaved(customer.id)
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("ذخیره مشتری") }
        }
    }
}

@Composable
fun CustomerDetailScreen(
    repo: AppRepository,
    account: Account,
    customerId: String,
    onBack: () -> Unit,
    onOpenListing: (String) -> Unit,
) {
    val state by repo.state.collectAsState()
    val context = LocalContext.current
    val customer = state.customers.firstOrNull { it.id == customerId }

    Column(Modifier.fillMaxSize()) {
        DetailHeader("پرونده مشتری", onBack)
        if (customer == null) {
            Text("این مشتری پیدا نشد.", modifier = Modifier.padding(16.dp))
            return@Column
        }
        fun patch(transform: (Customer) -> Customer) {
            repo.update { s -> s.copy(customers = s.customers.map { if (it.id == customer.id) transform(it) else it }) }
        }

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionCard {
                Text(customer.fullName, style = MaterialTheme.typography.titleMedium)
                Text("ثبت‌کننده: ${customer.createdByTag} · ${formatDateTime(customer.createdAt)}", style = MaterialTheme.typography.bodySmall)
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                FactLine("شماره", PersianText.toPersianDigits(customer.phone))
                FactLine("نوع معامله", customer.dealType.label)
                FactLine("سقف بودجه", formatToman(customer.budgetToman))
                FactLine("حاشیه مذاکره", formatPlain(customer.marginPercent, "٪"))
                FactLine("حداقل متراژ", customer.minArea?.let { "${formatPlain(it)} متر" } ?: "مهم نیست")
                FactLine("پروژه‌ها", if (customer.projects.isEmpty()) "همه" else customer.projects.joinToString("، ") { it.take(18) })
                Button(onClick = { dial(context, customer.phone) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text("تماس با مشتری")
                }
                OutlinedButton(
                    onClick = { shareText(context, "شماره مشتری: ${customer.phone}\n${customer.fullName}") },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("ارسال شماره برای همکار") }
            }

            SectionCard {
                Text("مرحله قیف فروش", style = MaterialTheme.typography.titleSmall)
                StageChips(customer.stage) { s -> patch { it.copy(stage = s, updatedAt = System.currentTimeMillis()) } }
                Text("یادآور تماس", style = MaterialTheme.typography.titleSmall)
                FilterRow(
                    options = listOf<Pair<Long?, String>>(
                        3_600_000L to "۱ ساعت دیگر",
                        86_400_000L to "فردا",
                        259_200_000L to "۳ روز دیگر",
                    ),
                    selected = null,
                    onSelect = { ms ->
                        if (ms != null) {
                            val at = System.currentTimeMillis() + ms
                            patch { it.copy(followUpAt = at, updatedAt = System.currentTimeMillis()) }
                            ReminderScheduler.schedule(context, OpenKind.CUSTOMER, customer.id, at, "تماس با ${customer.fullName}")
                        }
                    },
                )
                customer.followUpAt?.let { Text("یادآور: ${formatDateTime(it)}", style = MaterialTheme.typography.bodySmall) }
            }

            NotesCard(customer = customer, onSave = { text -> patch { it.copy(notes = text, updatedAt = System.currentTimeMillis()) } })

            SectionCard {
                Text("فایل‌های مطابق", style = MaterialTheme.typography.titleSmall)
                val profile = customer.let { c -> c.toProfile() }
                val matches = state.listings
                    .filter { it.stage != Stage.ARCHIVED }
                    .map { it to Matcher.score(profile, it.toFacts()) }
                    .filter { it.second.eligible }
                    .sortedByDescending { it.second.percent }
                if (matches.isEmpty()) {
                    Text("فایلی که با شرایط این مشتری بخواند پیدا نشد.", style = MaterialTheme.typography.bodySmall)
                }
                matches.forEach { (listing, result) ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f).clickable { onOpenListing(listing.id) }) {
                            Text("${listing.title} — ${formatPlain(result.percent, "٪")}", style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                            Text("${formatToman(listing.priceToman)} · ${listing.project ?: "بدون پروژه مشخص"}", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = {
                            shareText(
                                context,
                                ContactScript.customerPitch(customer.fullName, account.tag, listing.title, listing.priceToman, listing.area),
                            )
                        }) { Text("معرفی") }
                    }
                    HorizontalDivider()
                }
            }

            OutlinedButton(
                onClick = {
                    repo.update { s -> s.copy(customers = s.customers.filterNot { it.id == customer.id }) }
                    onBack()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("حذف پرونده مشتری") }
        }
    }
}

@Composable
private fun NotesCard(customer: Customer, onSave: (String) -> Unit) {
    var text by remember(customer.id, customer.notes) { mutableStateOf(customer.notes) }
    SectionCard {
        Text("توضیحات و یادداشت‌ها", style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(text, { text = it }, minLines = 3, modifier = Modifier.fillMaxWidth())
        Button(onClick = { onSave(text.trim()) }, modifier = Modifier.fillMaxWidth()) { Text("ذخیره یادداشت") }
    }
}
