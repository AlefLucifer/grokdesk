package ir.morvarid.desk.ui.screens

import androidx.compose.foundation.layout.Arrangement
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.morvarid.desk.analytics.FairLabel
import ir.morvarid.desk.analytics.PriceEngine
import ir.morvarid.desk.data.db.ListingEntity
import ir.morvarid.desk.ui.components.EmptyState
import ir.morvarid.desk.ui.components.GlassCard
import ir.morvarid.desk.ui.components.LabeledValue
import ir.morvarid.desk.ui.components.Pill
import ir.morvarid.desk.ui.components.PriceLine
import ir.morvarid.desk.ui.theme.Format
import ir.morvarid.desk.ui.theme.LocalExtras
import ir.morvarid.desk.vm.DeskViewModel
import ir.morvarid.desk.vm.ListingRow

@Composable
fun ListingsScreen(
    vm: DeskViewModel,
    areaId: Long?,
    onOpenListing: (Long) -> Unit
) {
    val areas = vm.areas.collectAsStateWithLifecycle().value
    val areaName = areaId?.takeIf { it > 0 }?.let { id -> areas.firstOrNull { it.id == id }?.name }
    var buyersOnly by remember { mutableStateOf(false) }
    var fairOnly by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }


    var sortMode by remember { mutableStateOf(0) }   // 0 = hot, 1 = newest, 2 = price desc
    var minPrice by remember { mutableStateOf("") }
    var maxPrice by remember { mutableStateOf("") }

    val all = vm.rows(areaId = areaId, buyersOnly = buyersOnly, hotFirst = sortMode == 0)
        .let { list ->
            when (sortMode) {
                1 -> list.sortedByDescending { it.listing.firstSeen }
                2 -> list.sortedByDescending { it.listing.priceTotal ?: 0L }
                else -> list
            }
        }
        .let { list ->
            val min = ir.morvarid.desk.core.TextNorm.parseToman(minPrice)
            val max = ir.morvarid.desk.core.TextNorm.parseToman(maxPrice)
            if (min == null && max == null) list
            else list.filter { r ->
                val p = r.listing.priceTotal ?: 0L
                (min == null || p >= min) && (max == null || p <= max)
            }
        }
    val rows = remember(all, query, fairOnly) {
        val searched = if (query.isBlank()) all else all.filter { r ->
            ir.morvarid.desk.core.TextNorm.matches(
                r.listing.title + " " + r.listing.areaName + " " + (r.listing.district ?: ""),
                query
            )
        }
        if (!fairOnly) searched else searched.filter {
            it.fair?.label == FairLabel.GOLD || it.fair?.label == FairLabel.BELOW
        }
    }
    val extras = LocalExtras.current

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("جست‌وجو در فایل‌ها") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = buyersOnly, onClick = { buyersOnly = !buyersOnly }, label = { Text("خریدارها") })
            FilterChip(selected = fairOnly, onClick = { fairOnly = !fairOnly }, label = { Text("فرصت قیمتی") })
            FilterChip(selected = sortMode == 1, onClick = { sortMode = if (sortMode == 1) 0 else 1 }, label = { Text("جدیدترین") })
            FilterChip(selected = sortMode == 2, onClick = { sortMode = if (sortMode == 2) 0 else 2 }, label = { Text("گران‌ترین") })
        }
        if (areaName != null) {
            Text(
                areaName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        if (rows.isEmpty()) {
            EmptyState("فایلی یافت نشد", "فیلترها را تغییر دهید یا اسکن کنید.")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Text(
                        "${Format.count(rows.size)} فایل" +
                            if (sortMode == 0) " · مرتب بر اساس داغی" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = extras.secondaryText
                    )
                }
                items(rows, key = { it.listing.id }) { row ->
                    ListingCard(row = row, onClick = { onOpenListing(row.listing.id) })
                }
            }
        }
    }
}

@Composable
fun ListingDetailScreen(vm: DeskViewModel, listingId: Long, onBack: () -> Unit = {}) {
    val listings = vm.listings.collectAsStateWithLifecycle().value
    val listing = remember(listings, listingId) { listings.firstOrNull { it.id == listingId } }
    val extras = LocalExtras.current
    val context = androidx.compose.ui.platform.LocalContext.current

    if (listing == null) {
        EmptyState("فایل نیست", "این فایل حذف شده است.")
        return
    }
    val areaId = listing.areaId
    val stats = vm.areaStats.collectAsStateWithLifecycle().value[areaId]
    val fair = if (listing.isBuyerRequest) PriceEngine.fairForBuyerRequest(listing, stats ?: blankStats(listing))
    else PriceEngine.fairFor(listing, stats ?: blankStats(listing))

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.TextButton(onClick = onBack) { Text("بازگشت به فایل‌ها") }
                androidx.compose.material3.TextButton(
                    onClick = { openUrl(context, listing.url ?: listingDivarUrl(listing)) }
                ) { Text("باز کردن منبع") }
            }
        }
        item {
            GlassCard {
                Column {
                    Text(
                        listing.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(10.dp))
                    PriceLine(total = listing.priceTotal, perMeter = listing.pricePerMeter)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (listing.isBuyerRequest) Pill("درخواست خرید", extras.sky)
                        if (listing.isPreSale) Pill("پیش فروش", extras.gold)
                        if (listing.isSample) Pill("نمونه", extras.secondaryText)
                    }
                }
            }
        }
        item {
            GlassCard {
                Column {
                    Text("قیمت‌گذاری منصفانه", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        LabeledValue("حکم", fair.label.text)
                        LabeledValue("فاصله", PriceEngine.deltaText(fair.diffPercent))
                        LabeledValue("قیمت منصفانه", fair.fairPrice?.let { Format.compact(it) } ?: "—")
                    }
                    Spacer(Modifier.height(8.dp))
                    LabeledValue("میانگین منطقه", stats?.medianPerMeter?.let { Format.compact(it) + " ت/م" } ?: "—")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        fairAdvice(fair.label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = extras.secondaryText
                    )
                }
            }
        }
        item {
            GlassCard {
                Column {
                    Text("مشخصات", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        LabeledValue("متراژ", Format.meter(listing.meter))
                        LabeledValue("اتاق", Format.rooms(listing.rooms))
                        LabeledValue("سال ساخت", listing.yearBuilt?.let { Format.faDigits(it.toString()) } ?: "—")
                    }
                    Spacer(Modifier.height(10.dp))
                    LabeledValue("منطقه", listing.areaName.ifBlank { "—" })
                    Spacer(Modifier.height(8.dp))
                    LabeledValue("محله", listing.district ?: "—")
                    Spacer(Modifier.height(8.dp))
                    LabeledValue("تلفن", Format.phone(listing.phone))
                    Spacer(Modifier.height(8.dp))
                    LabeledValue("منبع", if (listing.source == "divar") "دیوار" else "شیپور")
                    Spacer(Modifier.height(8.dp))
                    LabeledValue("زمان", Format.time(listing.firstSeen))
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedButton(
                    onClick = { vm.markListingStatus(listing.id, "sold") },
                    modifier = Modifier.weight(1f)
                ) { Text("فروخته شد") }
                androidx.compose.material3.OutlinedButton(
                    onClick = { vm.markListingStatus(listing.id, "archived") },
                    modifier = Modifier.weight(1f)
                ) { Text("بایگانی") }
            }
        }
        listing.url?.let { url ->
            item {
                androidx.compose.material3.OutlinedButton(
                    onClick = { openUrl(context, url) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("باز کردن در سایت منبع") }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedButton(
                    onClick = { vm.saveListingAsCustomer(listing) },
                    modifier = Modifier.weight(1f)
                ) { Text("ثبت در CRM") }
            }
        }
    }
}

private fun openUrl(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

private fun fairAdvice(label: FairLabel): String = when (label) {
    FairLabel.GOLD -> "قیمت خیلی پایین میانگین منطقه است؛ ارائهٔ داغ کنید و سریع ببندید."
    FairLabel.BELOW -> "کمی زیر قیمت منصفانه است؛ برای خریدار با بودجهٔ محدود جذاب است."
    FairLabel.FAIR -> "قیمت با میانگین منطقه هم‌راستاست؛ بدون تخفیف هم حرف می‌زند."
    FairLabel.ABOVE -> "کمی بالاتر از منصفانه است؛ به خریدار فاصله را با امکانات توجیه کنید."
    FairLabel.HIGH -> "خیلی بالاتر از میانگین منطقه است؛ احتمال ماندن فایل زیاد است."
    FairLabel.UNKNOWN -> "دادهٔ کافی برای حکم قیمت در این منطقه نیست."
}

private fun listingDivarUrl(l: ir.morvarid.desk.data.db.ListingEntity): String {
    val src = if (l.source == "sheypoor") "https://www.sheypoor.com/v/" else "https://divar.ir/v/"
    return src + l.sourceId
}

private fun blankStats(listing: ListingEntity) =
    ir.morvarid.desk.analytics.AreaStats.empty(listing.areaId ?: 0L, listing.areaName)
