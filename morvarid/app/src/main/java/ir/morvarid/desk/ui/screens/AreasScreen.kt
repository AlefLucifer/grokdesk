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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.morvarid.desk.analytics.HotStatus
import ir.morvarid.desk.data.db.AreaEntity
import ir.morvarid.desk.ui.components.EmptyState
import ir.morvarid.desk.ui.components.GlassCard
import ir.morvarid.desk.ui.components.Pill
import ir.morvarid.desk.ui.components.SectionHeader
import ir.morvarid.desk.ui.theme.Format
import ir.morvarid.desk.ui.theme.LocalExtras
import ir.morvarid.desk.vm.DeskViewModel

private val AREA_COLORS = listOf("#14B8A6", "#0EA5E9", "#8B5CF6", "#F59E0B", "#EF4444", "#10B981", "#EC4899")

@Composable
fun AreasScreen(
    vm: DeskViewModel,
    onOpenArea: (Long) -> Unit
) {
    val areas = vm.areas.collectAsStateWithLifecycle().value
    val stats = vm.areaStats.collectAsStateWithLifecycle().value
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AreaEntity?>(null) }
    val extras = LocalExtras.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader("مناطق پایش‌شده", trailing = {
                TextButton(onClick = { showAdd = true }) { Text("افزودن محله") }
            })
        }
        item {
            Text(
                "برای هر محله چند کلیدواژهٔ هم‌معنی بنویسید تا فایل‌های دیوار و شیپور درست دسته‌بندی شوند.",
                style = MaterialTheme.typography.labelMedium,
                color = extras.secondaryText
            )
        }
        if (areas.isEmpty()) {
            item { EmptyState("منطقه‌ای نیست", "«افزودن محله» را بزنید.") }
        }
        items(areas, key = { it.id }) { area ->
            val s = stats[area.id]
            GlassCard {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                area.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${Format.count(s?.count ?: 0)} فایل · " +
                                    (s?.medianPerMeter?.let { Format.compact(it) + " ت/م" } ?: "بدون معیار"),
                                style = MaterialTheme.typography.labelMedium,
                                color = extras.secondaryText
                            )
                        }
                        TextButton(onClick = { editing = area }) { Text("ویرایش") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                else -> extras.teal
                            }
                        )
                        if (area.isActive) Pill("پایش فعال", extras.mint) else Pill("متوقف", extras.rose)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        ir.morvarid.desk.core.TextNorm.keywordsFromJson(area.keywords).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium,
                        color = extras.secondaryText,
                        maxLines = 2
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { onOpenArea(area.id) }) { Text("فایل‌ها") }
                        TextButton(onClick = { vm.deleteArea(area) }) { Text("حذف") }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AreaDialog(
            title = "افزودن محلهٔ جدید",
            initialName = "",
            initialKeywords = "",
            confirm = "افزودن",
            onDismiss = { showAdd = false },
            onConfirm = { name, kws, active, color ->
                vm.addArea(name, kws, color)
                showAdd = false
            }
        )
    }

    editing?.let { area ->
        AreaDialog(
            title = "ویرایش ${area.name}",
            initialName = area.name,
            initialKeywords = ir.morvarid.desk.core.TextNorm.keywordsFromJson(area.keywords)
                .joinToString("، "),
            initialActive = area.isActive,
            initialColor = area.colorHex,
            confirm = "ذخیره",
            onDismiss = { editing = null },
            onConfirm = { name, kws, active, color ->
                vm.updateArea(area.copy(name = name, colorHex = color), kws, active)
                editing = null
            }
        )
    }
}

@Composable
private fun AreaDialog(
    title: String,
    initialName: String,
    initialKeywords: String,
    confirm: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, keywords: String, active: Boolean, color: String) -> Unit,
    initialActive: Boolean = true,
    initialColor: String = AREA_COLORS[0]
) {
    var name by remember { mutableStateOf(initialName) }
    var keywords by remember { mutableStateOf(initialKeywords) }
    var active by remember { mutableStateOf(initialActive) }
    var color by remember { mutableStateOf(initialColor) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("نام محله") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = keywords,
                    onValueChange = { keywords = it },
                    label = { Text("کلیدواژه‌ها (با ویرگول جدا کنید)") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = active, onCheckedChange = { active = it })
                    Spacer(Modifier.padding(4.dp))
                    Text("پایش فعال", style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AREA_COLORS.forEach { hex ->
                        Box(
                            Modifier
                                .size(28.dp)
                                .background(Color(android.graphics.Color.parseColor(hex)), CircleShape)
                                .clickable { color = hex }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim(), keywords, active, color) },
                enabled = name.isNotBlank() && keywords.isNotBlank()
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } }
    )
}
