package ir.morvarid.desk.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.morvarid.desk.ai.ChatMessage
import ir.morvarid.desk.ui.components.ListingCard
import ir.morvarid.desk.ui.components.Pill
import ir.morvarid.desk.ui.theme.Format
import ir.morvarid.desk.ui.theme.LocalExtras
import ir.morvarid.desk.vm.DeskViewModel

/**
 * The assistant page: a working console, not a demo chat. Messages are glass bubbles that
 * slide in, the run trace shows which local skills were used and what they cost, and the
 * composer keeps the budget visible so the user always knows what the month will look like.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantScreen(
    vm: DeskViewModel,
    onOpenSetup: () -> Unit,
    onOpenListing: (Long) -> Unit = {},
    onOpenFiles: () -> Unit = {}
) {
    val messages by vm.chatMessages.collectAsStateWithLifecycle()
    val activity by vm.agentActivity.collectAsStateWithLifecycle()
    val cfg by vm.aiConfig.collectAsStateWithLifecycle()
    val usage by vm.aiUsage.collectAsStateWithLifecycle()
    val cards by vm.agentCards.collectAsStateWithLifecycle()
    val extras = LocalExtras.current
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }

    LaunchedEffect(messages.size, activity.label) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    val ready = cfg.enabled && cfg.modelId.isNotBlank()

    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        // ---- status strip -------------------------------------------------
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(listOf(extras.teal.copy(alpha = 0.9f), extras.gold.copy(alpha = 0.8f)))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (ready) "دستیار مروارید · " + cfg.modelId else "دستیار آماده نیست",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    if (ready) {
                        cfg.provider.label + " · " + Format.count(usage.today) + " توکن امروز" +
                            " · " + Format.count(usage.toolCalls) + " فراخوانی ابزار"
                    } else "کلید و مدل را در تنظیمات دستیار وارد کن",
                    style = MaterialTheme.typography.labelMedium,
                    color = extras.secondaryText
                )
            }
            IconButton(onClick = onOpenSetup) {
                Icon(Icons.Rounded.Tune, contentDescription = "تنظیمات دستیار", tint = extras.gold)
            }
        }

        BudgetBar(
            used = usage.today,
            limit = cfg.dailyTokenLimit,
            modifier = Modifier.padding(horizontal = 14.dp)
        )

        // ---- transcript ---------------------------------------------------
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty()) {
                item { EmptyBrief(ready, onOpenSetup) }
            }
            items(messages, key = { it.at.toString() + it.role }) { m ->
                MessageBubble(m, cfg.allowWrites)
            }
            if (activity.busy) {
                item { ThinkingLine(activity) }
            }
        }

        // ---- what the assistant found -------------------------------------
        // The model no longer recites file lists: the skills hand the ids over and the office
        // renders the same cards it uses everywhere else.
        AnimatedVisibility(visible = cards.isNotEmpty() && !activity.busy) {
            val rows = remember(cards) { cards.mapNotNull { vm.rowFor(it) }.take(4) }
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                if (rows.isNotEmpty()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Pill(Format.count(cards.size) + " فایل این گفت‌وگو", extras.gold)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = onOpenFiles) { Text("دیدن همه در فایل‌ها") }
                    }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 330.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        rows.forEach { row ->
                            ListingCard(row = row, onClick = { onOpenListing(row.listing.id) }, showProject = true)
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }
        }

        // ---- suggestions --------------------------------------------------
        AnimatedVisibility(visible = !activity.busy) {
            SuggestionRow(
                onPick = { vm.sendChat(it) },
                enabled = ready
            )
        }

        // ---- composer -----------------------------------------------------
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(max = 130.dp),
                placeholder = { Text("بگو چه کاری انجام دهد…") },
                shape = RoundedCornerShape(18.dp),
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                colors = androidx.compose.material3.TextFieldDefaults.outlinedTextFieldColors(
                    containerColor = extras.card.copy(alpha = 0.72f),
                    focusedBorderColor = extras.teal,
                    unfocusedBorderColor = extras.secondaryText.copy(alpha = 0.25f)
                )
            )
            Spacer(Modifier.width(8.dp))
            val canSend = input.isNotBlank() && !activity.busy
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(sendFill(activity.busy, canSend, extras))
                    .clickable {
                        if (activity.busy) vm.stopAgent()
                        else if (canSend) {
                            vm.sendChat(input)
                            input = ""
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (activity.busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = extras.rose
                    )
                } else {
                    Icon(
                        if (canSend) Icons.AutoMirrored.Rounded.Send else Icons.Rounded.Close,
                        contentDescription = "ارسال",
                        tint = if (canSend) Color.Black else extras.secondaryText
                    )
                }
            }
        }
    }
}

/** Fill of the send control: rose while a run is live, a gold-teal gradient when ready. */
@Composable
private fun sendFill(busy: Boolean, canSend: Boolean, extras: ir.morvarid.desk.ui.theme.MorvaridExtras): Brush = when {
    busy -> Brush.linearGradient(listOf(extras.rose.copy(alpha = 0.28f), extras.rose.copy(alpha = 0.10f)))
    canSend -> Brush.linearGradient(listOf(extras.teal, extras.gold))
    else -> Brush.linearGradient(
        listOf(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        )
    )
}

@Composable
private fun BudgetBar(used: Int, limit: Int, modifier: Modifier = Modifier) {
    val extras = LocalExtras.current
    val fraction = if (limit <= 0) 0f else (used.toFloat() / limit).coerceIn(0f, 1f)
    val animated by animateFloatAsState(fraction, spring(dampingRatio = 0.7f), label = "budget")
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "مصرف توکن امروز",
                style = MaterialTheme.typography.labelMedium,
                color = extras.secondaryText
            )
            Text(
                Format.count(used) + " / " + Format.count(limit),
                style = MaterialTheme.typography.labelMedium,
                color = if (fraction > 0.85f) extras.rose else extras.mint
            )
        }
        Spacer(Modifier.height(5.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(extras.card.copy(alpha = 0.9f))
        ) {
            Box(
                Modifier
                    .fillMaxWidth(animated.coerceAtLeast(0.02f))
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(extras.teal, if (fraction > 0.85f) extras.rose else extras.gold)
                        )
                    )
            )
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage, allowWrites: Boolean) {
    val extras = LocalExtras.current
    val visible = remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible.value = true }
    AnimatedVisibility(
        visible = visible.value,
        enter = fadeIn(tween(240)) + slideInVertically(tween(260)) { 24 },
        exit = fadeOut()
    ) {
        when (message.role) {
            "user" -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Box(
                    Modifier
                        .widthIn(max = 320.dp)
                        .clip(
                            RoundedCornerShape(
                                topStart = 18.dp,
                                topEnd = 6.dp,
                                bottomStart = 18.dp,
                                bottomEnd = 18.dp
                            )
                        )
                        .background(
                            Brush.linearGradient(
                                listOf(extras.teal.copy(alpha = 0.92f), Color(0xFF0D9488))
                            )
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(
                        message.text,
                        color = Color(0xFF04121A),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            "system-note" -> Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(extras.rose.copy(alpha = 0.12f))
                    .border(0.7.dp, extras.rose.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    message.text,
                    style = MaterialTheme.typography.labelMedium,
                    color = extras.rose,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            else -> Column(Modifier.fillMaxWidth()) {
                if (message.tools.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        message.tools.take(5).forEach { t ->
                            Pill(t, extras.gold.copy(alpha = 0.18f), contentColor = extras.gold)
                        }
                        if (message.tools.size > 5) Pill("+${message.tools.size - 5}", extras.card, contentColor = extras.secondaryText)
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                    Box(
                        Modifier
                            .widthIn(max = 360.dp)
                            .clip(
                                RoundedCornerShape(
                                    topStart = 6.dp,
                                    topEnd = 18.dp,
                                    bottomStart = 18.dp,
                                    bottomEnd = 18.dp
                                )
                            )
                            .background(
                                Brush.linearGradient(
                                    listOf(MaterialTheme.colorScheme.surface.copy(alpha = 0.96f), extras.card.copy(alpha = 0.86f))
                                )
                            )
                            .border(0.7.dp, extras.teal.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
                            .padding(horizontal = 14.dp, vertical = 11.dp)
                    ) {
                        Text(
                            message.text.ifBlank { "…" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 22.sp
                        )
                    }
                }
                if (message.tokens > 0) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        Format.count(message.tokens) + " توکن · " + Format.clock(message.at) +
                            if (!allowWrites) " · فقط خواندن" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = extras.secondaryText,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ThinkingLine(activity: ir.morvarid.desk.ai.AgentActivity) {
    val extras = LocalExtras.current
    val transition = rememberInfiniteTransition(label = "thinking")
    val glow by transition.animateFloat(
        0.35f,
        1f,
        infiniteRepeatable(tween(760), RepeatMode.Reverse),
        label = "glow"
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(3) { i ->
            val dotGlow by transition.animateFloat(
                0.2f,
                1f,
                infiniteRepeatable(tween(620, delayMillis = i * 140), RepeatMode.Reverse),
                label = "dot$i"
            )
            Box(
                Modifier
                    .size(7.dp)
                    .padding(end = 3.dp)
                    .clip(CircleShape)
                    .background(extras.teal.copy(alpha = dotGlow))
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            activity.label.ifBlank { "در حال فکر کردن…" },
            style = MaterialTheme.typography.labelMedium,
            color = extras.teal.copy(alpha = glow)
        )
        if (activity.tools.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Text(
                Format.count(activity.tools.size) + " ابزار",
                style = MaterialTheme.typography.labelSmall,
                color = extras.secondaryText
            )
        }
        if (activity.savedThisTurn > 0) {
            Spacer(Modifier.width(6.dp))
            Text(
                "· " + Format.count(activity.savedThisTurn) + " توکن محلی",
                style = MaterialTheme.typography.labelSmall,
                color = extras.gold
            )
        }
    }
}


@Composable
private fun SuggestionRow(onPick: (String) -> Unit, enabled: Boolean) {
    val items = remember {
        listOf(
            "فایل‌های داغ امروز را بگو",
            "فرصت‌های زیر قیمت کوهک",
            "فقط فایل‌های شخصی رونیکا پالاس",
            "قیمت هر متر در تهرانسر چند است؟",
            "روی صفحه فقط آماده‌ها را نشان بده",
            "چند توکن امروز مصرف شد؟"
        )
    }
    androidx.compose.foundation.lazy.LazyRow(
        contentPadding = PaddingValues(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(items) { text ->
            val extras = LocalExtras.current
            Box(
                Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(extras.card.copy(alpha = 0.85f))
                    .border(0.7.dp, extras.teal.copy(alpha = if (enabled) 0.28f else 0.10f), RoundedCornerShape(14.dp))
                    .clickable(enabled = enabled) { onPick(text) }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else extras.secondaryText,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun EmptyBrief(ready: Boolean, onOpenSetup: () -> Unit) {
    val extras = LocalExtras.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "دستیار دفتر",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "بگو چه بگردَد، چه چیزی را دسته‌بندی کند یا چه یادداشتی برای مشتری بگذارد.\n" +
                "همهٔ محاسبات روی گوشی انجام می‌شود و فقط نتیجهٔ خلاصه به مدل می‌رود.",
            style = MaterialTheme.typography.bodyMedium,
            color = extras.secondaryText,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        Spacer(Modifier.height(14.dp))
        if (!ready) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(extras.gold.copy(alpha = 0.14f))
                    .clickable { onOpenSetup() }
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text("وارد کردن کلید API و انتخاب مدل", color = extras.gold, fontWeight = FontWeight.Bold)
            }
        }
    }
}
