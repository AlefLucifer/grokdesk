package ir.morvarid.desk.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.morvarid.desk.analytics.HotStatus
import ir.morvarid.desk.ui.components.EmptyState
import ir.morvarid.desk.ui.components.GlassCard
import ir.morvarid.desk.ui.components.Pill
import ir.morvarid.desk.ui.components.PriceLine
import ir.morvarid.desk.ui.components.SectionHeader
import ir.morvarid.desk.ui.components.StatTile
import ir.morvarid.desk.ui.theme.Format
import ir.morvarid.desk.ui.theme.LocalExtras
import ir.morvarid.desk.vm.DeskViewModel
import ir.morvarid.desk.vm.ListingRow

@Composable
fun DashboardScreen(
    vm: DeskViewModel,
    onOpenArea: (Long) -> Unit,
    onOpenListing: (Long) -> Unit
) {
    val areas = vm.areas.collectAsStateWithLifecycle().value
    val statsMap = vm.areaStats.collectAsStateWithLifecycle().value
    val rows = vm.rows(hotFirst = true)
    val settings = vm.settings.collectAsStateWithLifecycle().value
    val scanning = vm.scanning.collectAsStateWithLifecycle().value
    val report = vm.lastReport.collectAsStateWithLifecycle().value
    val extras = LocalExtras.current
    val context = androidx.compose.ui.platform.LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard {
                Column {
                    Text(
                        settings.officeName.ifBlank { "دفتر مروارید" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "پایش زندهٔ دیوار و شیپور · ${Format.count(areas.count { it.isActive })} منطقه",
                        style = MaterialTheme.typography.labelMedium,
                        color = extras.secondaryText
                    )
                }
            }
        }

        item {
            val total = rows.size
            val hot = statsMap.values.count { it.status == HotStatus.HOT }
            val new7d = statsMap.values.sumOf { it.newLast7d }
            val buyers = rows.count { it.listing.isBuyerRequest }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("فایل‌ها", Format.count(total), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                StatTile("منطقهٔ داغ", Format.count(hot), extras.rose, Modifier.weight(1f))
                StatTile("تازه هفته", Format.count(new7d), extras.amber, Modifier.weight(1f))
                StatTile("خریدار", Format.count(buyers), extras.sky, Modifier.weight(1f))
            }
        }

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
                                        "پایش خودکار",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        report?.let {
                                            "${Format.count(it.added)} فایل جدید از ${Format.count(it.queries)} جست‌وجو · " +
                                                if (it.errors > 0) "${Format.count(it.errors)} خطا" else "بدون خطا"
                                        } ?: "هر ${Format.count(settings.scrapeIntervalMin)} دقیقه دیوار و شیپور بررسی می‌شود",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = extras.secondaryText
                                    )
                                }
                                androidx.compose.material3.Button(
                                    onClick = { vm.scanNow() },
                                    enabled = !scanning
                                ) {
                                    Text(if (scanning) "در حال اسکن…" else "اسکن اکنون")
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Pill(
                                    if (settings.scoutEnabled) "پایش روشن" else "پایش خاموش",
                                    if (settings.scoutEnabled) extras.mint else extras.rose
                                )
                                if (report != null && !report.ok) Pill("محدودیت منبع", extras.amber)
                                androidx.compose.material3.TextButton(onClick = {
                                    runCatching {
                                        context.startActivity(
                                            android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                                        )
                                    }
                                }) { Text("تنظیم صدا") }
                            }
                        }
                    }
                }

        item {
            SectionHeader("مناطق پایش‌شده", trailing = {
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
                EmptyState(
                    "هنوز منطقه‌ای ثبت نشده",
                    "از زبانهٔ مناطق اولین محله را اضافه کنید."
                )
            }
        } else {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(areas, key = { it.id }) { area ->
                        val stats = statsMap[area.id]
                        GlassCard(
                            modifier = Modifier.width(210.dp),
                            onClick = { onOpenArea(area.id) }
                        ) {
                            Column {
                                Text(
                                    area.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Pill(
                                        PriceEngineStatusText(stats?.status),
                                        when (stats?.status) {
                                            HotStatus.HOT -> extras.rose
                                            HotStatus.WARM -> extras.amber
                                            else -> extras.teal
                                        }
                                    )
                                    stats?.medianPerMeter?.let {
                                        Pill(Format.compact(it), MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "${Format.count(stats?.count ?: 0)} فایل",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = extras.secondaryText
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionHeader("فایل‌های داغ", trailing = {
                Text(
                    "همه",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { onOpenArea(-1L) }
                )
            })
        }

        if (rows.isEmpty()) {
            item { EmptyState("فایلی نیست", "اولین اسکن را اجرا کنید یا صبر کنید تا پایش کار کند.") }
        } else {
            items(rows.take(8), key = { it.listing.id }) { row ->
                ListingCard(row = row, onClick = { onOpenListing(row.listing.id) })
            }
        }
    }
}

@Composable
private fun ListingCard(row: ListingRow, onClick: () -> Unit) {
    val extras = LocalExtras.current
    val l = row.listing
    GlassCard(onClick = onClick) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    l.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (row.hot >= 60) Pill("داغ", extras.rose)
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                PriceLine(total = l.priceTotal, perMeter = l.pricePerMeter, compact = true)
                Column(horizontalAlignment = Alignment.End) {
                    l.areaName.ifBlank { null }?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelMedium,
                            color = extras.secondaryText
                        )
                    }
                    Text(
                        Format.time(l.firstSeen),
                        style = MaterialTheme.typography.labelMedium,
                        color = extras.secondaryText
                    )
                }
            }
            row.fair?.label?.takeIf { it != ir.morvarid.desk.analytics.FairLabel.UNKNOWN }?.let { label ->
                Spacer(Modifier.height(8.dp))
                Pill(
                    text = label.text,
                    color = when (label) {
                        ir.morvarid.desk.analytics.FairLabel.GOLD -> extras.gold
                        ir.morvarid.desk.analytics.FairLabel.BELOW -> extras.mint
                        ir.morvarid.desk.analytics.FairLabel.FAIR -> extras.teal
                        ir.morvarid.desk.analytics.FairLabel.ABOVE -> extras.amber
                        else -> extras.rose
                    }
                )
            }
            if (l.isBuyerRequest) {
                Spacer(Modifier.height(6.dp))
                Pill("درخواست خرید", extras.sky)
            }
            if (l.isPreSale) {
                Spacer(Modifier.height(6.dp))
                Pill("پیش فروش", extras.gold)
            }
        }
    }
}

private fun PriceEngineStatusText(status: HotStatus?): String = when (status) {
    HotStatus.HOT -> "داغ"
    HotStatus.WARM -> "پایدار"
    HotStatus.COLD -> "کند"
    null -> "—"
}
