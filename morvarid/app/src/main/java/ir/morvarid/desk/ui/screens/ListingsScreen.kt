package ir.morvarid.desk.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.morvarid.desk.analytics.FairLabel
import ir.morvarid.desk.analytics.PriceEngine
import ir.morvarid.desk.core.TextNorm
import ir.morvarid.desk.data.db.ListingEntity
import ir.morvarid.desk.ui.components.EmptyState
import ir.morvarid.desk.ui.components.GlassCard
import ir.morvarid.desk.ui.components.LabeledValue
import ir.morvarid.desk.ui.components.ListingCard
import ir.morvarid.desk.ui.components.Pill
import ir.morvarid.desk.ui.components.PriceLine
import ir.morvarid.desk.ui.theme.Format
import ir.morvarid.desk.ui.theme.LocalExtras
import ir.morvarid.desk.vm.DeskViewModel
import ir.morvarid.desk.vm.ListingRow
import ir.morvarid.desk.vm.RowGroup
import ir.morvarid.desk.vm.RowSort

/**
 * The file list. Everything is grouped under its own project heading so the screen reads
 * as a classified book rather than one long stream, and the filter bar is always visible:
 * «فقط رونیکا پالاس تهرانسر» or «فقط واحدهای آماده» is one tap away.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ListingsScreen(vm: DeskViewModel, areaId: Long?, onOpenListing: (Long) -> Unit) {
    val filter by vm.filter.collectAsStateWithLifecycle()
    val areas = vm.areas.collectAsStateWithLifecycle().value
    val groups = remember(vm.filteredRows()) { vm.rowGroups() }
    var showSheet by remember { mutableStateOf(false) }
    val extras = LocalExtras.current

    LaunchedEffect(areaId) { vm.focusArea(areaId?.takeIf { it > 0L }) }

    val current = areaId?.takeIf { it > 0L }?.let { id -> areas.firstOrNull { it.id == id } }

    Column(Modifier.fillMaxSize()) {
        // ---- header -----------------------------------------------------
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        current?.name ?: "همه فایل‌ها",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        groups.sumOf { it.rows.size }.let {
                            Format.count(it) + " فایل" +
                                (if (current != null) " · تطبیق دقیق پروژه" else "")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = extras.secondaryText
                    )
                }
                OutlinedButton(onClick = { showSheet = true }) {
                    Text(if (filter.activeCount == 0) "فیلترها" else "فیلترها · ${Format.count(filter.activeCount)}")
                }
            }
            Spacer(Modifier.height(10.dp))
            QuickFilterRow(vm)
            if (filter.summary().isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    filter.summary(),
                    style = MaterialTheme.typography.labelMedium,
                    color = extras.teal
                )
            }
        }

        // ---- groups -----------------------------------------------------
        if (groups.all { it.rows.isEmpty() }) {
            EmptyState(
                "فایلی با این فیلترها نیست",
                if (current != null) "دکمهٔ «اسکن» یا فیلترها را تغییر دهید."
                else "اولین اسکن را بزنید یا محله اضافه کنید."
            )
            return@Column
        }

        val listState = rememberLazyListState()
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)
        ) {
            groups.filter { it.rows.isNotEmpty() }.forEach { group ->
                stickyHeader(key = "head-${group.title}") {
                    GroupHeading(group)
                }
                items(group.rows, key = { it.listing.id }) { r ->
                    ListingCard(
                        row = r,
                        showProject = current == null,
                        onClick = { onOpenListing(r.listing.id) }
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }

    if (showSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) { FilterSheet(vm) { showSheet = false } }
    }
}

@Composable
private fun QuickFilterRow(vm: DeskViewModel) {
    val f by vm.filter.collectAsStateWithLifecycle()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = f.readyOnly,
            onClick = { vm.patchFilter { it.copy(readyOnly = !it.readyOnly) } },
            label = { Text("آماده") }
        )
        FilterChip(
            selected = f.preSaleOnly,
            onClick = { vm.patchFilter { it.copy(preSaleOnly = !it.preSaleOnly) } },
            label = { Text("پیش‌فروش") }
        )
        FilterChip(
            selected = f.opportunityOnly,
            onClick = { vm.patchFilter { it.copy(opportunityOnly = !it.opportunityOnly) } },
            label = { Text("فرصت قیمتی") }
        )
        FilterChip(
            selected = f.buyersOnly,
            onClick = { vm.patchFilter { it.copy(buyersOnly = !it.buyersOnly, offersOnly = false) } },
            label = { Text("خریدار") }
        )
    }
}

@Composable
private fun GroupHeading(group: RowGroup) {
    val extras = LocalExtras.current
    val accent = runCatching { Color(android.graphics.Color.parseColor(group.accentHex)) }
        .getOrDefault(extras.teal)
    SurfaceHeader {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .width(3.dp)
                    .height(20.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (group.isNearMiss) extras.secondaryText else accent)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    group.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (group.isNearMiss) {
                    Text(
                        "قاعدهٔ پروژه را کامل نداشتند",
                        style = MaterialTheme.typography.labelMedium,
                        color = extras.secondaryText
                    )
                }
            }
            Pill(Format.count(group.rows.size), if (group.isNearMiss) extras.secondaryText else accent)
        }
    }
}

@Composable
private fun SurfaceHeader(content: @Composable () -> Unit) {
    val extras = LocalExtras.current
    // A sticky header must be a single layout node: the block plus its hairline live
    // inside one Column.
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.97f))
                .padding(top = 6.dp, bottom = 2.dp)
        ) { content() }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(extras.card.copy(alpha = 0.9f))
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterSheet(vm: DeskViewModel, onDone: () -> Unit) {
    val f by vm.filter.collectAsStateWithLifecycle()
    val areas = vm.areas.collectAsStateWithLifecycle().value
    val extras = LocalExtras.current
    var minText by remember(f.minPrice) { mutableStateOf(f.minPrice?.toString() ?: "") }
    var maxText by remember(f.maxPrice) { mutableStateOf(f.maxPrice?.toString() ?: "") }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 28.dp)
    ) {
        Text("مرتب‌سازی", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        val sorts = listOf(RowSort.HOT, RowSort.NEW, RowSort.PRICE_HIGH, RowSort.PRICE_LOW, RowSort.METER)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            sorts.subList(0, 3).forEach { s ->
                FilterChip(
                    selected = f.sort == s,
                    onClick = { vm.patchFilter { it.copy(sort = s) } },
                    label = { Text(s.label) }
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            sorts.subList(3, sorts.size).forEach { s ->
                FilterChip(
                    selected = f.sort == s,
                    onClick = { vm.patchFilter { it.copy(sort = s) } },
                    label = { Text(s.label) }
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Text("وضعیت فایل", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = f.readyOnly,
                onClick = { vm.patchFilter { it.copy(readyOnly = !it.readyOnly) } },
                label = { Text("فقط آمادهٔ تحویل") }
            )
            FilterChip(
                selected = f.preSaleOnly,
                onClick = { vm.patchFilter { it.copy(preSaleOnly = !it.preSaleOnly) } },
                label = { Text("فقط پیش‌فروش") }
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = f.offersOnly,
                onClick = { vm.patchFilter { it.copy(offersOnly = !it.offersOnly, buyersOnly = false) } },
                label = { Text("فایل فروش") }
            )
            FilterChip(
                selected = f.buyersOnly,
                onClick = { vm.patchFilter { it.copy(buyersOnly = !it.buyersOnly, offersOnly = false) } },
                label = { Text("درخواست خرید") }
            )
            FilterChip(
                selected = f.opportunityOnly,
                onClick = { vm.patchFilter { it.copy(opportunityOnly = !it.opportunityOnly) } },
                label = { Text("فرصت قیمتی") }
            )
        }
        Spacer(Modifier.height(8.dp))
        FilterChip(
            selected = f.withNearMiss,
            onClick = { vm.patchFilter { it.copy(withNearMiss = !it.withNearMiss) } },
            label = { Text("نمایش نزدیک‌ها (قاعده کامل نبود)") }
        )

        Spacer(Modifier.height(14.dp))
        Text("پروژه", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = f.areaId == null,
                onClick = { vm.patchFilter { it.copy(areaId = null, withNearMiss = false) } },
                label = { Text("همه") }
            )
        }
        areas.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { area ->
                    FilterChip(
                        selected = f.areaId == area.id,
                        onClick = { vm.patchFilter { it.copy(areaId = area.id, withNearMiss = true) } },
                        label = { Text(area.name.take(18), maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        Spacer(Modifier.height(14.dp))
        Text("قیمت (تومان)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = minText,
                onValueChange = { minText = it },
                label = { Text("حداقل") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = maxText,
                onValueChange = { maxText = it },
                label = { Text("حداکثر") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = {
                vm.patchFilter {
                    it.copy(
                        minPrice = TextNorm.parseToman(minText),
                        maxPrice = TextNorm.parseToman(maxText)
                    )
                }
                onDone()
            }, modifier = Modifier.weight(1f)) { Text("اعمال") }
            TextButton(onClick = {
                minText = ""
                maxText = ""
                vm.clearFilters()
                onDone()
            }) { Text("پاک کردن", color = extras.rose) }
        }
    }
}

/** Detail page: pricing verdict, facts, and the two actions a consultant needs. */
@Composable
fun ListingDetailScreen(vm: DeskViewModel, listingId: Long, onBack: () -> Unit = {}) {
    val listings = vm.listings.collectAsStateWithLifecycle().value
    val listing = remember(listings, listingId) { listings.firstOrNull { it.id == listingId } }
    val extras = LocalExtras.current
    val context = LocalContext.current

    if (listing == null) {
        EmptyState("فایل نیست", "این فایل حذف شده است.")
        return
    }
    val stats = vm.areaStats.collectAsStateWithLifecycle().value[listing.areaId]
    val blank = ir.morvarid.desk.analytics.AreaStats.empty(listing.areaId ?: 0L, listing.areaName)
    val fair = if (listing.isBuyerRequest) PriceEngine.fairForBuyerRequest(listing, stats ?: blank)
    else PriceEngine.fairFor(listing, stats ?: blank)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                Text("بازگشت به فایل‌ها")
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
                    Spacer(Modifier.height(4.dp))
                    Text(
                        listing.areaName.ifBlank { "بدون پروژه" } +
                            (listing.district?.let { " · $it" } ?: ""),
                        style = MaterialTheme.typography.labelMedium,
                        color = extras.secondaryText
                    )
                    Spacer(Modifier.height(12.dp))
                    PriceLine(total = listing.priceTotal, perMeter = listing.pricePerMeter)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (listing.isBuyerRequest) Pill("درخواست خرید", extras.sky)
                        if (listing.isReady) Pill("آمادهٔ تحویل", extras.mint)
                        if (listing.isPreSale) Pill("پیش‌فروش", extras.gold)
                        if (listing.isSample) Pill("نمونه", extras.secondaryText)
                    }
                    if (listing.matchHint.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "تطبیق: ${listing.matchHint}",
                            style = MaterialTheme.typography.labelMedium,
                            color = extras.amber
                        )
                    }
                }
            }
        }
        item {
            GlassCard {
                Column {
                    Text("قیمت منصفانه", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        LabeledValue("حکم", fair.label.text)
                        LabeledValue("فاصله", PriceEngine.deltaText(fair.diffPercent))
                        LabeledValue("منصفانه", fair.fairPrice?.let { Format.compact(it) } ?: "—")
                    }
                    Spacer(Modifier.height(10.dp))
                    LabeledValue(
                        "معیار منطقه",
                        stats?.medianPerMeter?.let { Format.compact(it) + " ت/م" } ?: "داده کم"
                    )
                    Spacer(Modifier.height(10.dp))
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
                        LabeledValue("سال", listing.yearBuilt?.let { Format.faDigits(it.toString()) } ?: "—")
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        LabeledValue("منبع", if (listing.source == "divar") "دیوار" else "شیپور")
                        LabeledValue("زمان", Format.time(listing.firstSeen))
                        LabeledValue("وضعیت", if (listing.status == "active") "فعال" else listing.status)
                    }
                    Spacer(Modifier.height(12.dp))
                    LabeledValue("تلفن", Format.phone(listing.phone))
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { vm.markListingStatus(listing.id, "sold") },
                    modifier = Modifier.weight(1f)
                ) { Text("فروخته شد") }
                OutlinedButton(
                    onClick = { vm.markListingStatus(listing.id, "archived") },
                    modifier = Modifier.weight(1f)
                ) { Text("بایگانی") }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { vm.saveListingAsCustomer(listing) },
                    modifier = Modifier.weight(1f)
                ) { Text("ثبت در CRM") }
                listing.url?.let { url ->
                    OutlinedButton(
                        onClick = { openUrl(context, url) },
                        modifier = Modifier.weight(1f)
                    ) { Text("منبع") }
                }
            }
        }
    }
}

private fun fairAdvice(label: FairLabel): String = when (label) {
    FairLabel.GOLD -> "زیر معیار منطقه است؛ اول به خریداران آمادهٔ همین محله زنگ بزنید."
    FairLabel.BELOW -> "کمی زیر قیمت منصفانه؛ برای مشتری با بودجهٔ محدود جذاب است."
    FairLabel.FAIR -> "هم‌راستا با میانهٔ منطقه؛ بدون تخفیف هم حرف می‌زند."
    FairLabel.ABOVE -> "کمی بالاتر از منصفانه؛ فاصله را با امکانات توجیه کنید."
    FairLabel.HIGH -> "خیلی بالاتر از میانهٔ منطقه؛ احتمال ماندن فایل زیاد است."
    FairLabel.UNKNOWN -> "دادهٔ این منطقه کم است؛ بعد از اسکن‌های بعدی حکم دقیق‌تر می‌شود."
}

private fun openUrl(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(
            android.content.Intent(
                android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse(url)
            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
