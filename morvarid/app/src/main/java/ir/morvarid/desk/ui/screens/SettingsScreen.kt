package ir.morvarid.desk.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.morvarid.desk.ui.components.GlassCard
import ir.morvarid.desk.ui.components.LabeledValue
import ir.morvarid.desk.ui.components.Pill
import ir.morvarid.desk.ui.components.SectionHeader
import ir.morvarid.desk.ui.theme.Format
import ir.morvarid.desk.ui.theme.LocalExtras
import ir.morvarid.desk.vm.DeskViewModel

@Composable
fun SettingsScreen(vm: DeskViewModel, onOpenAssistant: () -> Unit = {}) {
    val settings = vm.settings.collectAsStateWithLifecycle().value
    val aiConfig = vm.aiConfig.collectAsStateWithLifecycle().value
    val aiUsage = vm.aiUsage.collectAsStateWithLifecycle().value
    val sync = vm.sync.collectAsStateWithLifecycle().value
    val areas = vm.areas.collectAsStateWithLifecycle().value
    val listings = vm.listings.collectAsStateWithLifecycle().value
    val customers = vm.customers.collectAsStateWithLifecycle().value
    val extras = LocalExtras.current

    var consultant by remember(settings.consultantName) { mutableStateOf(settings.consultantName) }
    var office by remember(settings.officeName) { mutableStateOf(settings.officeName) }

    val context = LocalContext.current
    val overlayGranted = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M ||
        android.provider.Settings.canDrawOverlays(context)
    val requestOverlay: () -> Unit = {
        runCatching {
            context.startActivity(
                android.content.Intent(
                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
    val openNotificationSettings: () -> Unit = {
        runCatching {
            context.startActivity(
                Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader("دستیار هوشمند")
        }
        item {
            GlassCard(onClick = onOpenAssistant, accent = extras.gold) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (aiConfig.enabled) "دستیار روشن است" else "دستیار خاموش است",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                aiConfig.provider.label +
                                    (if (aiConfig.modelId.isBlank()) " · مدل انتخاب نشده" else " · " + aiConfig.modelId),
                                style = MaterialTheme.typography.labelMedium,
                                color = extras.secondaryText
                            )
                        }
                        Pill(
                            Format.count(aiUsage.today) + " توکن امروز",
                            if (aiUsage.today > aiConfig.dailyTokenLimit) extras.rose else extras.teal
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "کلید API را وارد کن (FreeModel، AnyModel یا هر سرویس OpenAI-ساز)، " +
                            "مدل را انتخاب کن و سقف مصرف روزانه را تعیین کن.",
                        style = MaterialTheme.typography.labelSmall,
                        color = extras.secondaryText
                    )
                }
            }
        }
        item {
            SectionHeader("پروفایل مشاور")
        }
        item {
            GlassCard {
                Column {
                    OutlinedTextField(
                        value = consultant,
                        onValueChange = { consultant = it },
                        label = { Text("نام مشاور") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = office,
                        onValueChange = { office = it },
                        label = { Text("نام دفتر") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = { vm.setConsultant(consultant, office) }) { Text("ذخیره") }
                }
            }
        }

        item { SectionHeader("پایش خودکار") }
        item {
            GlassCard {
                Column {
                    ToggleRow(
                        title = "پایش پس‌زمینه",
                        subtitle = "هر ${Format.count(settings.scrapeIntervalMin)} دقیقه دیوار و شیپور را بررسی کن",
                        checked = settings.scoutEnabled,
                        onChange = { vm.toggleScout(it) }
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "فاصلهٔ اسکن: ${Format.count(settings.scrapeIntervalMin)} دقیقه",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = settings.scrapeIntervalMin.toFloat(),
                        onValueChange = { vm.setInterval(it.toInt()) },
                        valueRange = 5f..60f,
                        steps = 10
                    )
                    Spacer(Modifier.height(6.dp))
                    ToggleRow(
                        title = "شروع خودکار",
                        subtitle = "بعد از روشن شدن گوشی پایش ادامه یابد",
                        checked = settings.autoStart,
                        onChange = { vm.toggleAutoStart(it) }
                    )
                }
            }
        }

        item { SectionHeader("اعلان‌ها و حباب تماس") }
        item {
            GlassCard {
                Column {
                    ToggleRow(
                        title = "حباب شیشه‌ای تماس",
                        subtitle = "نام و پروندهٔ مشتری هنگام زنگ خوردن",
                        checked = settings.overlayEnabled,
                        onChange = { vm.toggleOverlay(it) }
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "صدای اختصاصی فایل جدید در کانال «فایل‌های جدید» تنظیم شده است.",
                        style = MaterialTheme.typography.labelMedium,
                        color = extras.secondaryText
                    )
                    Spacer(Modifier.height(6.dp))
                    if (!overlayGranted) {
                        OutlinedButton(onClick = { requestOverlay() }) {
                            Text("اجازهٔ نمایش روی صفحه را بدهید")
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    OutlinedButton(onClick = { openNotificationSettings() }) {
                        Text("تنظیم صدای اعلان‌ها")
                    }
                }
            }
        }

        item { SectionHeader("ظاهر") }
        item {
            GlassCard {
                Column {
                    Text("حالت رنگی", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("dark" to "تیره", "light" to "روشن", "system" to "خودکار").forEach { (key, label) ->
                            androidx.compose.material3.FilterChip(
                                selected = settings.themeMode == key,
                                onClick = { vm.setThemeMode(key) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        }

        item { SectionHeader("داده‌ها") }
        item {
            GlassCard {
                Column {
                    ToggleRow(
                        title = "دادهٔ نمونه",
                        subtitle = "برای آشنایی با داشبورد؛ با یک دکمه پاک می‌شود",
                        checked = settings.sampleData,
                        onChange = { vm.toggleSampleData(it) }
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        LabeledValue("منطقه‌ها", Format.count(areas.size))
                        LabeledValue("فایل‌ها", Format.count(listings.size))
                        LabeledValue("مشتریان", Format.count(customers.size))
                    }
                }
            }
        }

        item { SectionHeader("همگام‌سازی ابری") }
        item {
            GlassCard {
                Column {
                    ToggleRow(
                        title = "همگام‌سازی با Supabase",
                        subtitle = "پشتیبان از فایل‌ها، مناطق و مشتریان",
                        checked = settings.cloudSync,
                        onChange = { vm.toggleCloudSync(it) }
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { vm.syncNow() }, enabled = settings.cloudSync) { Text("همگام‌سازی اکنون") }
                    sync?.let {
                        Text(
                            if (it.ok) "آخرین همگام‌سازی موفق: ${Format.count(it.rows)} ردیف"
                            else "خطا: ${it.error ?: ""}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (it.ok) extras.mint else extras.rose
                        )
                    }
                }
            }
        }

        item { SectionHeader("درباره") }
        item {
            GlassCard {
                Column {
                    Text("مروارید — اپ مشاور املاک", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "نسخهٔ ۱٫۰ · دیوار و شیپور به‌صورت عمومی و با سرعت آرام پایش می‌شوند.",
                        style = MaterialTheme.typography.labelMedium,
                        color = extras.secondaryText
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.labelMedium, color = LocalExtras.current.secondaryText)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
