package ir.morvarid.desk.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.morvarid.desk.analytics.HotStatus
import ir.morvarid.desk.analytics.PriceEngine
import ir.morvarid.desk.ui.components.GlassCard
import ir.morvarid.desk.ui.components.LabeledValue
import ir.morvarid.desk.ui.components.ListingCard
import ir.morvarid.desk.ui.components.Pill
import ir.morvarid.desk.ui.components.SectionHeader
import ir.morvarid.desk.ui.components.StatTile
import ir.morvarid.desk.ui.theme.Format
import ir.morvarid.desk.ui.theme.LocalExtras
import ir.morvarid.desk.vm.DeskViewModel

/**
 * The morning screen: what the office owns, what moved, and what to act on.
 * Blocks are ordered by decision value — numbers, then hot projects, then price
 * opportunities, then the newest files — and every block is titled and separated.
 */
@Composable
fun DashboardScreen(
    vm: DeskViewModel,
    onOpenArea: (Long) -> Unit,
    onOpenListing: (Long) -> Unit,
    onOpenAssistant: () -> Unit = {}
) {
    val areas by vm.areas.collectAsStateWithLifecycle()
    val stats by vm.areaStats.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val scanning by vm.scanning.collectAsStateWithLifecycle()
    val report by vm.lastReport.collectAsStateWithLifecycle()
    val extras = LocalExtras.current
    val context = LocalContext.current

    val aiConfig by vm.aiConfig.collectAsStateWithLifecycle()
    val aiUsage by vm.aiUsage.collectAsStateWithLifecycle()
    val hot = vm.topHot(6)
    val fresh = vm.topNew(5)
    val deals = vm.opportunities(4)
    val unassigned = vm.unassignedCount()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ---- office header -------------------------------------------------
        item {
            GlassCard {
                Column {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                settings.officeName.ifBlank { "دفتر مروارید" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                (settings.consultantName.ifBlank { null }?.plus(" · ") ?: "") +
                                    "پایش دیوار و شیپور هر ${Format.count(settings.scrapeIntervalMin)} دقیقه",
                                style = MaterialTheme.typography.labelMedium,
                                color = extras.secondaryText
                            )
                        }
                        Pill(
                            if (settings.scoutEnabled) "پایش روشن" else "پایش خاموش",
                            if (settings.scoutEnabled) extras.mint else extras.rose
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        report?.let {
                            "آخرین اسکن: ${Format.count(it.added)} فایل جدید از ${Format.count(it.queries)} جست‌وجو · " +
                                if (it.errors > 0) "${Format.count(it.errors)} خطا" else "بدون خطا"
                        } ?: "هنوز اسکنی در این نشست انجام نشده؛ اگر پایش روشن است تا ${Format.count(settings.scrapeIntervalMin)} دقیقهٔ دیگر فایل‌ها می‌آید.",
                        style = MaterialTheme.typography.labelMedium,
                        color = extras.secondaryText
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { vm.scanNow() }, modifier = Modifier.weight(1f)) {
                            Text(if (scanning) "در حال اسکن…" else "اسکن اکنون")
                        }
                        OutlinedButton(onClick = {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(
                                        android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS
                                    ).putExtra(
                                        android.provider.Settings.EXTRA_APP_PACKAGE,
                                        context.packageName
                                    ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }) { Text("صدا") }
                    }
                }
            }
        }

        // ---- assistant ------------------------------------------------------
        item {
            val spent = aiUsage.today
            val limit = aiConfig.dailyTokenLimit
            val fraction = if (limit <= 0) 0f else (spent.toFloat() / limit).coerceIn(0f, 1f)
            GlassCard(onClick = onOpenAssistant, accent = if (aiConfig.enabled) extras.gold else null) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(
                                    androidx.compose.ui.graphics.Brush.linearGradient(
                                        listOf(extras.teal.copy(alpha = 0.9f), extras.gold.copy(alpha = 0.85f))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("AI", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold, color = Color(0xFF04121A))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (aiConfig.enabled) "دستیار دفتر آماده است" else "دستیار دفتر را روشن کن",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                if (aiConfig.enabled) {
                                    "مدل " + (aiConfig.modelId.ifBlank { "انتخاب‌نشده" }) + " روی " + aiConfig.provider.label
                                } else "برای جست‌وجو، تحلیل و تغییرات با دستور فارسی",
                                style = MaterialTheme.typography.labelMedium,
                                color = extras.secondaryText
                            )
                        }
                        Pill(
                            if (aiConfig.allowWrites) "همه‌کاره" else "فقط خواندن",
                            if (aiConfig.allowWrites) extras.mint else extras.sky
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "مصرف توکن امروز",
                            style = MaterialTheme.typography.labelMedium,
                            color = extras.secondaryText,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            Format.count(spent) + " / " + Format.count(limit),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (fraction > 0.85f) extras.rose else extras.teal
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(extras.card.copy(alpha = 0.9f))
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(fraction.coerceAtLeast(0.015f))
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(
                                    androidx.compose.ui.graphics.Brush.horizontalGradient(
                                        listOf(extras.teal, if (fraction > 0.85f) extras.rose else extras.gold)
                                    )
                                )
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "کل مصرف " + Format.count(aiUsage.total) + " توکن در " + Format.count(aiUsage.requests) +
                            " درخواست · " + Format.count(aiUsage.budgetLeft(limit)) + " توکن تا سقف امروز باقی مانده",
                        style = MaterialTheme.typography.labelSmall,
                        color = extras.secondaryText
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Pill(Format.count(aiUsage.toolCalls) + " ابزار", extras.teal)
                        Pill(Format.count(aiUsage.savedTokens) + " توکن ذخیره", extras.gold)
                        Spacer(Modifier.weight(1f))
                        val top = vm.aiToolPower().firstOrNull { !it.neverUsed }
                        if (top != null) {
                            Text(
                                "پرکاربرد: " + top.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = extras.secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // ---- numbers -------------------------------------------------------
        item {
            val total = stats.values.sumOf { it.count }
            val hotAreas = stats.values.count { it.status == HotStatus.HOT }
            val new7d = stats.values.sumOf { it.newLast7d }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("کل فایل‌ها", Format.count(total), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                StatTile("پروژه داغ", Format.count(hotAreas), extras.rose, Modifier.weight(1f))
                StatTile("تازهٔ هفته", Format.count(new7d), extras.amber, Modifier.weight(1f))
                StatTile("پروژه", Format.count(areas.size), extras.sky, Modifier.weight(1f))
            }
        }

        // ---- classification alert -----------------------------------------
        if (unassigned > 0) {
            item {
                GlassCard(onClick = { onOpenArea(-1L) }) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Pill("بررسی", extras.amber)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${Format.count(unassigned)} فایل به هیچ پروژه‌ای نچسبید",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "این‌ها آگهی‌های مرتبط‌اند اما نام پروژه یا محلهٔ قاعده در متنشان نبود. در «مناطق ← قاعده» می‌توانید املا را اضافه کنید.",
                            style = MaterialTheme.typography.labelMedium,
                            color = extras.secondaryText
                        )
                    }
                }
            }
        }

        // ---- hot projects --------------------------------------------------
        item {
            SectionHeader("پروژه‌های داغ", trailing = {
                Text(
                    "همه",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { onOpenArea(-1L) }
                )
            })
        }
        if (areas.isEmpty()) {
            item {
                GlassCard {
                    Text(
                        "هنوز پروژه‌ای ثبت نشده. از زبانهٔ «مناطق» اولین پروژه را با نام ساختمان و محله اضافه کنید.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        } else {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(areas.sortedBy { it.sortOrder }, key = { it.id }) { area ->
                        val s = stats[area.id]
                        val accent = runCatching { Color(android.graphics.Color.parseColor(area.colorHex)) }
                            .getOrDefault(extras.teal)
                        GlassCard(
                            modifier = Modifier.width(190.dp),
                            onClick = { onOpenArea(area.id) }
                        ) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Pill(
                                        when (s?.status) {
                                            HotStatus.HOT -> "داغ"
                                            HotStatus.WARM -> "پایدار"
                                            HotStatus.COLD -> "کند"
                                            null -> "—"
                                        },
                                        when (s?.status) {
                                            HotStatus.HOT -> extras.rose
                                            HotStatus.WARM -> extras.amber
                                            else -> accent
                                        }
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        Format.count(s?.count ?: 0),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = accent
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    area.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    s?.medianPerMeter?.let { Format.compact(it) + " ت/م" }
                                        ?: "بدون معیار قیمت",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = extras.secondaryText
                                )
                            }
                        }
                    }
                }
            }
        }

        // ---- price opportunities ------------------------------------------
        if (deals.isNotEmpty()) {
            item { SectionHeader("فرصت‌های قیمتی", trailing = {
                Text(
                    "زیر میانهٔ منطقه",
                    style = MaterialTheme.typography.labelMedium,
                    color = extras.secondaryText
                )
            }) }
            items(deals, key = { "deal-" + it.listing.id }) { row ->
                ListingCard(
                    row = row,
                    showProject = true,
                    accentHex = areas.firstOrNull { it.id == row.listing.areaId }?.colorHex ?: "#E8C47A",
                    onClick = { onOpenListing(row.listing.id) }
                )
                Spacer(Modifier.height(10.dp))
            }
        }

        // ---- hot files -----------------------------------------------------
        item { SectionHeader("فایل‌های داغ", trailing = {
            TextButton(onClick = { onOpenArea(-1L) }) { Text("لیست کامل") }
        }) }
        if (hot.isEmpty()) {
            item {
                GlassCard {
                    Text(
                        "فایلی در پایگاه نیست. «اسکن اکنون» را بزنید یا چند دقیقه صبر کنید.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        } else {
            items(hot.take(4), key = { "hot-" + it.listing.id }) { row ->
                ListingCard(
                    row = row,
                    showProject = true,
                    accentHex = areas.firstOrNull { it.id == row.listing.areaId }?.colorHex ?: "#14B8A6",
                    onClick = { onOpenListing(row.listing.id) }
                )
                Spacer(Modifier.height(10.dp))
            }
        }

        // ---- newest --------------------------------------------------------
        if (fresh.size > 4) {
            item { SectionHeader("تازه‌ترین‌ها", subtitle = "همین هفته") }
            items(fresh.drop(4).take(4), key = { "new-" + it.listing.id }) { row ->
                ListingCard(
                    row = row,
                    showProject = true,
                    accentHex = areas.firstOrNull { it.id == row.listing.areaId }?.colorHex ?: "#0EA5E9",
                    onClick = { onOpenListing(row.listing.id) }
                )
                Spacer(Modifier.height(10.dp))
            }
        }

        // ---- rule recap ----------------------------------------------------
        item {
            GlassCard {
                Column {
                    Text(
                        "چطور فایل‌ها جدا می‌شوند",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    LabeledValue(
                        "تطبیق دقیق",
                        "نام پروژه و محله هر دو در آگهی آمده باشد"
                    )
                    Spacer(Modifier.height(6.dp))
                    LabeledValue("نزدیک‌ها", "نیمی از قاعده پیدا شد — برای بررسی نگه داشته می‌شود")
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "میانگین ${PriceEngine.hotText(HotStatus.HOT)} بر اساس تازه‌بودن، شتاب آگهی‌ها و عمق منطقه",
                        style = MaterialTheme.typography.labelMedium,
                        color = extras.secondaryText
                    )
                }
            }
        }
    }
}
