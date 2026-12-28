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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.morvarid.desk.analytics.HotStatus
import ir.morvarid.desk.core.AreaRule
import ir.morvarid.desk.data.db.AreaEntity
import ir.morvarid.desk.ui.components.EmptyState
import ir.morvarid.desk.ui.components.GlassCard
import ir.morvarid.desk.ui.components.LabeledValue
import ir.morvarid.desk.ui.components.Pill
import ir.morvarid.desk.ui.components.SectionHeader
import ir.morvarid.desk.ui.theme.Format
import ir.morvarid.desk.ui.theme.LocalExtras
import ir.morvarid.desk.vm.DeskViewModel

private val AREA_COLORS =
    listOf("#14B8A6", "#0EA5E9", "#8B5CF6", "#F59E0B", "#EF4444", "#10B981", "#EC4899", "#A855F7")

/**
 * Watched projects and their match rules. Each card states *how* it matches — building
 * name, locality, ready-only — because a rule the consultant can read is a rule they can fix.
 */
@Composable
fun AreasScreen(vm: DeskViewModel, onOpenArea: (Long) -> Unit) {
    val areas = vm.areas.collectAsStateWithLifecycle().value
    val stats = vm.areaStats.collectAsStateWithLifecycle().value
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AreaEntity?>(null) }
    val extras = LocalExtras.current

    val active = areas.count { it.isActive }
    val totalFiles = stats.values.sumOf { it.count }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader("پروژه‌های پایش‌شده", trailing = {
                TextButton(onClick = { showAdd = true }) { Text("افزودن") }
            })
        }
        item {
            GlassCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    LabeledValue("پروژه", Format.count(areas.size))
                    LabeledValue("فعال", Format.count(active))
                    LabeledValue("فایل تطبیق‌یافته", Format.count(totalFiles))
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "فایل فقط زمانی وارد لیست پروژه می‌شود که نام پروژه و محلهٔ آن در آگهی آمده باشد. «نزدیک‌ها» جدا نگه داشته می‌شوند.",
                    style = MaterialTheme.typography.labelMedium,
                    color = extras.secondaryText
                )
            }
        }
        if (areas.isEmpty()) {
            item { EmptyState("منطقه‌ای ثبت نشده", "«افزودن» را بزنید.") }
        }
        items(areas, key = { it.id }) { area ->
            AreaCard(
                area = area,
                count = stats[area.id]?.count ?: 0,
                median = stats[area.id]?.medianPerMeter,
                status = stats[area.id]?.status,
                onOpen = { onOpenArea(area.id) },
                onEdit = { editing = area },
                onDelete = { vm.deleteArea(area) }
            )
        }
    }

    if (showAdd) {
        AreaDialog(
            title = "افزودن پروژهٔ جدید",
            confirm = "افزودن",
            onDismiss = { showAdd = false },
            onConfirm = { name, project, locality, kws, onlyReady, color, on ->
                vm.addArea(name, kws, color, project, locality, onlyReady, on)
                showAdd = false
            }
        )
    }

    editing?.let { area ->
        AreaDialog(
            title = "ویرایش ${area.name}",
            initial = area,
            confirm = "ذخیره",
            onDismiss = { editing = null },
            onConfirm = { name, project, locality, kws, onlyReady, color, on ->
                vm.updateArea(area, name, project, locality, kws, onlyReady, color, on)
                editing = null
            }
        )
    }
}

@Composable
private fun AreaCard(
    area: AreaEntity,
    count: Int,
    median: Long?,
    status: HotStatus?,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val extras = LocalExtras.current
    val accent = runCatching { Color(android.graphics.Color.parseColor(area.colorHex)) }
        .getOrDefault(extras.teal)

    GlassCard(onClick = onOpen) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .width(3.dp)
                        .height(26.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accent)
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        area.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2
                    )
                    Text(
                        Format.count(count) + " فایل" +
                            (median?.let { " · " + Format.compact(it) + " ت/م" } ?: ""),
                        style = MaterialTheme.typography.labelMedium,
                        color = extras.secondaryText
                    )
                }
                Pill(
                    when (status) {
                        HotStatus.HOT -> "داغ"
                        HotStatus.WARM -> "پایدار"
                        HotStatus.COLD -> "کند"
                        null -> "—"
                    },
                    when (status) {
                        HotStatus.HOT -> extras.rose
                        HotStatus.WARM -> extras.amber
                        else -> accent
                    }
                )
            }

            Spacer(Modifier.height(10.dp))

            // The rule, readable at a glance.
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (area.project.isNotBlank()) Pill("پروژه: ${AreaRule.headline(area.project)}", accent)
                if (area.locality.isNotBlank()) Pill("محله: ${AreaRule.headline(area.locality)}", extras.sky)
                if (area.onlyReady) Pill("فقط آماده", extras.mint)
                if (!area.isActive) Pill("متوقف", extras.rose)
            }

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onOpen) { Text("فایل‌های این پروژه") }
                TextButton(onClick = onEdit) { Text("قاعده") }
                TextButton(onClick = onDelete) { Text("حذف", color = extras.rose) }
            }
        }
    }
}

@Composable
private fun AreaDialog(
    title: String,
    confirm: String,
    onDismiss: () -> Unit,
    onConfirm: (
        name: String, project: String, locality: String, keywords: String,
        onlyReady: Boolean, color: String, active: Boolean
    ) -> Unit,
    initial: AreaEntity? = null
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var project by remember { mutableStateOf(initial?.project ?: "") }
    var locality by remember { mutableStateOf(initial?.locality ?: "") }
    var keywords by remember {
        mutableStateOf(
            ir.morvarid.desk.core.TextNorm.keywordsFromJson(initial?.keywords ?: "[]").joinToString("، ")
        )
    }
    var onlyReady by remember { mutableStateOf(initial?.onlyReady ?: false) }
    var color by remember { mutableStateOf(initial?.colorHex ?: AREA_COLORS[0]) }
    var active by remember { mutableStateOf(initial?.isActive ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("عنوان این لیست") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = project, onValueChange = { project = it },
                    label = { Text("نام پروژه/ساختمان (باید در آگهی باشد)") },
                    supportingText = { Text("املا را با | جدا کنید: رونیکا پالاس|رونیکا پلاس") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = locality, onValueChange = { locality = it },
                    label = { Text("محله (باید در آگهی باشد)") },
                    supportingText = { Text("خالی بگذارید اگر فقط نام پروژه مهم است") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = keywords, onValueChange = { keywords = it },
                    label = { Text("کلیدواژه‌های کمکی") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = onlyReady, onCheckedChange = { onlyReady = it })
                    Spacer(Modifier.width(8.dp))
                    Text("فقط واحدهای آمادهٔ تحویل", style = MaterialTheme.typography.labelMedium)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = active, onCheckedChange = { active = it })
                    Spacer(Modifier.width(8.dp))
                    Text("پایش فعال", style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AREA_COLORS.forEach { hex ->
                        Box(
                            Modifier
                                .size(26.dp)
                                .background(Color(android.graphics.Color.parseColor(hex)), CircleShape)
                                .clickable { color = hex }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        name.trim(), project.trim(), locality.trim(), keywords,
                        onlyReady, color, active
                    )
                },
                enabled = name.isNotBlank()
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } }
    )
}
