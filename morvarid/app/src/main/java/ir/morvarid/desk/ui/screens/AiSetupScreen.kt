package ir.morvarid.desk.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.morvarid.desk.ai.AiModel
import ir.morvarid.desk.ai.AiProvider
import ir.morvarid.desk.core.TextNorm
import ir.morvarid.desk.ui.components.GlassCard
import ir.morvarid.desk.ui.components.Pill
import ir.morvarid.desk.ui.components.SectionHeader
import ir.morvarid.desk.ui.theme.Format
import ir.morvarid.desk.ui.theme.LocalExtras
import ir.morvarid.desk.vm.DeskViewModel

/**
 * Assistant setup: gateways, keys, the model list and the switches that decide how much the
 * assistant may touch.
 *
 * The key never leaves the phone in the clear — it is sealed with an Android Keystore key —
 * and every control that costs tokens is written next to what it costs, so quality and spend
 * are traded deliberately instead of being discovered on a bill.
 */
@Composable
fun AiSetupScreen(vm: DeskViewModel) {
    val cfg by vm.aiConfig.collectAsStateWithLifecycle()
    val usage by vm.aiUsage.collectAsStateWithLifecycle()
    val models by vm.aiModels.collectAsStateWithLifecycle()
    val extras = LocalExtras.current
    var showKeyFor by remember { mutableStateOf<String?>(null) }
    var showAddProvider by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var noticeIsError by remember { mutableStateOf(false) }

    fun report(err: String?, ok: String) {
        notice = err ?: ok
        noticeIsError = err != null
    }

    // Pull the catalogue whenever the active provider already has a key and nothing is loaded.
    LaunchedEffect(cfg.providerId, cfg.providers.size) {
        if (vm.aiHasKey(cfg.providerId) && models.isEmpty()) {
            busy = true
            vm.aiRefreshModels(cfg.providerId) { count, err ->
                busy = false
                report(err, Format.count(count) + " مدل خوانده شد")
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                "هستهٔ هوش مصنوعی",
                subtitle = "یک نشانی سازگار با OpenAI کافی است",
                trailing = { Switch(checked = cfg.enabled, onCheckedChange = { vm.aiSetEnabled(it) }) }
            )
        }
        item {
            GlassCard {
                Column {
                    Text(
                        if (cfg.enabled) "دستیار روشن است" else "دستیار خاموش است",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "به‌جز خلاصهٔ پرسش و نتیجهٔ ابزارها، متن خام آگهی‌ها ارسال نمی‌شود؛ " +
                            "جست‌وجو، دسته‌بندی و محاسبهٔ قیمت روی گوشی انجام می‌شود. " +
                            "کلید API با Keystore همین گوشی رمزنگاری می‌شود.",
                        style = MaterialTheme.typography.labelMedium,
                        color = extras.secondaryText
                    )
                }
            }
        }

        // ---- providers ------------------------------------------------------
        item { SectionHeader("سرویس‌دهنده‌ها", accent = extras.teal) }
        items(cfg.providers, key = { "p-" + it.id }) { provider ->
            ProviderRow(
                provider = provider,
                selected = provider.id == cfg.providerId,
                hasKey = vm.aiHasKey(provider.id),
                onSelect = { vm.aiSetProvider(provider.id) },
                onKey = { showKeyFor = provider.id },
                onTest = {
                    busy = true
                    vm.aiRefreshModels(provider.id) { count, err ->
                        busy = false
                        report(err, Format.count(count) + " مدل در " + provider.label)
                    }
                },
                onDelete = { vm.aiRemoveProvider(provider.id) }
            )
        }
        item {
            ActionLine("افزودن سرویس دیگر (نشانی API + کلید)") { showAddProvider = true }
        }

        // ---- model ----------------------------------------------------------
        item {
            SectionHeader(
                "مدل",
                subtitle = if (models.isEmpty()) "با کلید درست، فهرست مدل‌ها می‌آید"
                else "بر پایهٔ مصرف توکن، زیاد به کم · " + Format.count(models.size) + " مدل",
                trailing = {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else IconButton(onClick = {
                        busy = true
                        vm.aiRefreshModels { count, err ->
                            busy = false
                            report(err, Format.count(count) + " مدل")
                        }
                    }) { Icon(Icons.Rounded.Refresh, contentDescription = "خواندن مدل‌ها") }
                }
            )
        }
        if (notice.isNotBlank()) {
            item {
                Text(
                    notice,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (noticeIsError) extras.rose else extras.mint
                )
            }
        }
        if (models.isEmpty()) {
            item {
                GlassCard {
                    Text(
                        "هنوز مدلی بارگذاری نشده. کلید را وارد کن و دکمهٔ بازخوانی را بزن.",
                        style = MaterialTheme.typography.labelMedium,
                        color = extras.secondaryText
                    )
                }
            }
        } else {
            // Most-consumed models first, so the one actually driving the office stays in reach;
            // models never used keep the catalogue order underneath them.
            val ranked = models.sortedWith(
                compareByDescending<AiModel> { usage.byModel[it.id] ?: 0 }.thenBy { it.id }
            )
            items(ranked.take(60), key = { "m-" + it.id }) { model ->
                val spent = usage.byModel[model.id] ?: 0
                val chosen = model.id == cfg.modelId
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (chosen) extras.teal.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable { vm.aiSetModel(model.id) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = if (chosen) extras.teal else extras.secondaryText.copy(alpha = 0.4f),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(model.id, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        val note = if (spent > 0) {
                            Format.count(spent) + " توکن مصرف شده" +
                                (if (model.priceNote.isNotBlank()) " · " + model.priceNote else "")
                        } else model.priceNote
                        if (note.isNotBlank()) {
                            Text(note, style = MaterialTheme.typography.labelSmall, color = extras.secondaryText)
                        }
                    }
                    if (spent > 0) {
                        Pill(Format.count(spent), if (chosen) extras.teal else extras.gold)
                    }
                }
            }
        }

        // ---- spend ----------------------------------------------------------
        item { SectionHeader("مصرف و سقف توکن", accent = extras.gold) }
        item {
            val fraction = if (cfg.dailyTokenLimit <= 0) 0f
            else (usage.today.toFloat() / cfg.dailyTokenLimit).coerceIn(0f, 1f)
            val animated by animateFloatAsState(fraction, label = "usage")
            GlassCard {
                Column {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("امروز", style = MaterialTheme.typography.labelMedium, color = extras.secondaryText)
                        Text(
                            Format.count(usage.today) + " / " + Format.count(cfg.dailyTokenLimit),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (fraction > 0.85f) extras.rose else extras.mint
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(extras.card.copy(alpha = 0.9f))
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(animated.coerceAtLeast(0.02f))
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (fraction > 0.85f) extras.rose else extras.teal)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "هفته: " + Format.count(usage.week),
                            style = MaterialTheme.typography.labelSmall,
                            color = extras.secondaryText
                        )
                        Text(
                            "کل: " + Format.count(usage.total),
                            style = MaterialTheme.typography.labelSmall,
                            color = extras.secondaryText
                        )
                        Text(
                            "درخواست: " + Format.count(usage.requests),
                            style = MaterialTheme.typography.labelSmall,
                            color = extras.secondaryText
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    SliderLine(
                        label = "سقف روزانه",
                        text = Format.count(cfg.dailyTokenLimit) + " توکن",
                        value = cfg.dailyTokenLimit.toFloat(),
                        range = 10_000f..1_000_000f,
                        steps = 19
                    ) { vm.aiSetDailyLimit(it.toInt()) }
                    SliderLine(
                        label = "حداکثر طول پاسخ",
                        text = Format.count(cfg.maxReplyTokens) + " توکن",
                        value = cfg.maxReplyTokens.toFloat(),
                        range = 150f..2_500f,
                        steps = 14
                    ) { vm.aiSetMaxTokens(it.toInt()) }
                    SliderLine(
                        label = "خلاقیت مدل",
                        text = oneDecimal(cfg.temperature),
                        value = cfg.temperature.toFloat(),
                        range = 0f..1f,
                        steps = 9
                    ) { vm.aiSetTemperature(it.toDouble()) }
                    SliderLine(
                        label = "تاریخهٔ گفت‌وگو",
                        text = Format.count(cfg.historyTurns) + " پیام",
                        value = cfg.historyTurns.toFloat(),
                        range = 1f..20f,
                        steps = 18
                    ) { vm.aiSetHistoryTurns(it.toInt()) }
                    Text(
                        "هر پرسش معمولی حدود ۵۰۰ تا ۱٬۵۰۰ توکن مصرف می‌کند؛ سقف روزانه پر شود، " +
                            "دستیار کار را متوقف می‌کند و به تو اطلاع می‌دهد.",
                        style = MaterialTheme.typography.labelSmall,
                        color = extras.secondaryText
                    )
                }
            }
        }

        // ---- tool power -----------------------------------------------------
        item {
            SectionHeader(
                "قدرت ابزارها",
                subtitle = "کارهای که روی گوشی انجام می‌شود، نه در مدل",
                accent = extras.teal
            )
        }
        item {
            val powers = vm.aiToolPower()
            GlassCard {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill(Format.count(usage.toolCalls) + " فراخوانی ابزار", extras.teal)
                        Pill(Format.count(usage.savedTokens) + " توکن خام فیلتر شد", extras.gold)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "هرچه ابزارها بیشتر کار کنند، توکن کمتری خرج می‌شود. این شمارش از شروع " +
                            "استفاده ثبت می‌شود و با «صفر کردن شمارش مصرف» پاک می‌شود.",
                        style = MaterialTheme.typography.labelSmall,
                        color = extras.secondaryText
                    )
                    Spacer(Modifier.height(8.dp))
                    powers.forEach { ToolPowerRow(it) }
                }
            }
        }

        // ---- permissions ----------------------------------------------------
        item { SectionHeader("دسترسی‌ها", accent = extras.rose) }
        item {
            GlassCard {
                Column {
                    ToggleLine(
                        "اجازهٔ تغییر دادن داده",
                        "با روشن بودن، دستیار می‌تواند قاعدهٔ پروژه بسازد، فیلتر صفحه را عوض کند، " +
                            "مشتری و یادآوری ثبت کند و وضعیت فایل را تغییر دهد.",
                        cfg.allowWrites
                    ) { vm.aiSetAllowWrites(it) }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "با خاموش کردن، ابزارهای نوشتن اصلاً به مدل معرفی نمی‌شوند؛ " +
                            "دستیار فقط می‌خواند و پیشنهاد می‌دهد.",
                        style = MaterialTheme.typography.labelSmall,
                        color = extras.secondaryText
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.weight(1f)) {
                            ActionLine("صفر کردن شمارش مصرف") { vm.aiResetLedger() }
                        }
                        Box(Modifier.weight(1f)) {
                            ActionLine("پاک کردن گفت‌وگو") { vm.clearChat() }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    showKeyFor?.let { pid ->
        val provider = cfg.providers.firstOrNull { it.id == pid }
        KeyDialog(
            provider = provider,
            preview = vm.aiKeyPreview(pid),
            onDismiss = { showKeyFor = null },
            onSave = { key ->
                vm.aiSaveKey(pid, key)
                showKeyFor = null
                busy = true
                vm.aiRefreshModels(pid) { count, err ->
                    busy = false
                    notice = err ?: (Format.count(count) + " مدل خوانده شد")
                    noticeIsError = err != null
                }
            }
        )
    }

    if (showAddProvider) {
        AddProviderDialog(
            onDismiss = { showAddProvider = false },
            onSave = { label, url ->
                vm.aiAddProvider(label, url)
                showAddProvider = false
            }
        )
    }
}

@Composable
private fun ToolPowerRow(power: DeskViewModel.ToolPower) {
    val extras = LocalExtras.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            Modifier
                .padding(top = 4.dp)
                .size(7.dp)
                .clip(CircleShape)
                .background(if (power.neverUsed) extras.secondaryText.copy(alpha = 0.35f) else extras.teal)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                power.label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (power.neverUsed) FontWeight.Medium else FontWeight.Bold
            )
            Text(
                power.detail,
                style = MaterialTheme.typography.labelSmall,
                color = extras.secondaryText
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (power.neverUsed) "بی‌کاربرد" else Format.count(power.calls),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = if (power.neverUsed) extras.secondaryText else extras.gold
        )
    }
}

@Composable
private fun ProviderRow(
    provider: AiProvider,
    selected: Boolean,
    hasKey: Boolean,
    onSelect: () -> Unit,
    onKey: () -> Unit,
    onTest: () -> Unit,
    onDelete: () -> Unit
) {
    val extras = LocalExtras.current
    GlassCard(onClick = onSelect, accent = if (selected) extras.teal else null) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (selected) extras.teal else extras.secondaryText.copy(alpha = 0.4f))
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(provider.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                    Text(
                        provider.baseUrl,
                        style = MaterialTheme.typography.labelSmall,
                        color = extras.secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Pill(
                    if (hasKey) "کلید دارد" else "بی‌کلید",
                    if (hasKey) extras.mint else extras.rose
                )
            }
            if (provider.note.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(provider.note, style = MaterialTheme.typography.labelSmall, color = extras.secondaryText)
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onKey) { Text(if (hasKey) "تعویض کلید" else "کلید API") }
                TextButton(onClick = onTest) { Text("خواندن مدل‌ها") }
                Spacer(Modifier.weight(1f))
                if (!provider.builtin) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.Delete, contentDescription = "حذف", tint = extras.rose)
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyDialog(
    provider: AiProvider?,
    preview: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var value by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("کلید API — " + (provider?.label ?: "")) },
        text = {
            Column {
                if (preview.isNotBlank()) {
                    Text(
                        "ذخیره‌شده: " + preview,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    label = { Text("کلید را اینجا بگذارید") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "کلید فقط روی همین گوشی و رمزنگاری‌شده می‌ماند و ارسال نمی‌شود مگر به همان سرویس. " +
                        "برای پاک کردن، فیلد را خالی بگذار و ذخیره کن.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(value.trim()) }) { Text("ذخیره") } },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = {
                    value = clipboard.getText()?.text?.trim().orEmpty()
                }) { Text("چسباندن") }
                TextButton(onClick = onDismiss) { Text("انصراف") }
            }
        }
    )
}

@Composable
private fun AddProviderDialog(
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var label by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("سرویس‌دهندهٔ تازه") },
        text = {
            Column {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("نام، مثلاً OpenRouter") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("نشانی API") },
                    supportingText = { Text("مثال: https://openrouter.ai/api/v1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "هر سرویسی که شکل OpenAI را دارد کار می‌کند: فهرست مدل‌ها، chat/completions " +
                        "و فراخوانی ابزار. بعد از افزودن، کلید همان سرویس را وارد کن.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (url.isNotBlank()) onSave(label.trim(), url.trim()) }) { Text("افزودن") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } }
    )
}

@Composable
private fun SliderLine(
    label: String,
    text: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit
) {
    val extras = LocalExtras.current
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = extras.secondaryText)
        Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
    }
    Slider(value = value, onValueChange = onChange, valueRange = range, steps = steps)
}

@Composable
private fun ToggleLine(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    val extras = LocalExtras.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = extras.secondaryText)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ActionLine(text: String, onClick: () -> Unit) {
    val extras = LocalExtras.current
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(extras.card.copy(alpha = 0.85f))
            .border(0.7.dp, extras.teal.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = extras.teal)
    }
}

/** One decimal, Persian digits — no locale formatting machinery. */
private fun oneDecimal(value: Double): String {
    val tenths = kotlin.math.round(value * 10.0).toInt()
    return TextNorm.faDigits((tenths / 10).toString() + "." + (tenths % 10).toString())
}
