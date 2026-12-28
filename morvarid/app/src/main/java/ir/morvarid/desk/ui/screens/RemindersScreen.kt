package ir.morvarid.desk.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.morvarid.desk.core.Jalali
import ir.morvarid.desk.data.db.ReminderEntity
import ir.morvarid.desk.ui.components.EmptyState
import ir.morvarid.desk.ui.components.GlassCard
import ir.morvarid.desk.ui.components.Pill
import ir.morvarid.desk.ui.components.SectionHeader
import ir.morvarid.desk.ui.theme.Format
import ir.morvarid.desk.ui.theme.LocalExtras
import ir.morvarid.desk.vm.DeskViewModel
import java.util.Calendar

/**
 * The follow-up desk: everything owed to a client, grouped by urgency —
 * overdue first, then today, then what is coming — with a quick way to add a note.
 */
@Composable
fun RemindersScreen(vm: DeskViewModel) {
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val customers by vm.customers.collectAsStateWithLifecycle()
    val extras = LocalExtras.current
    var showAdd by remember { mutableStateOf(false) }
    var showDone by remember { mutableStateOf(false) }

    val now = remember(reminders) { System.currentTimeMillis() }
    val live = reminders.filter { !it.done }
    val overdue = live.filter { it.at < now }
    val upcoming = live.filter { it.at >= now }
    val todayLabel = Jalali.formatMillis(now)
    val today = upcoming.filter { Jalali.formatMillis(it.at) == todayLabel }
    val soon = upcoming.filter { Jalali.formatMillis(it.at) != todayLabel }
    val done = reminders.filter { it.done }.sortedByDescending { it.at }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SectionHeader(
                "پیگیری‌ها",
                subtitle = "${Format.count(live.size)} کار باز · ${Format.count(overdue.size)} عقب‌افتاده",
                accent = if (overdue.isNotEmpty()) extras.rose else extras.teal,
                trailing = {
                    TextButton(onClick = { showAdd = true }) { Text("یادآوری جدید") }
                }
            )
        }

        if (live.isEmpty()) {
            item {
                EmptyState(
                    "پیگیری باز ندارید",
                    "از کارت مشتری یا فایل، یادآوری بگذارید تا صدا و نوار اعلان به‌موقع یادآوری کند."
                )
            }
        }
        if (overdue.isNotEmpty()) {
            item { GroupTitle("عقب افتاده", extras.rose) }
            items(overdue, key = { "old-" + it.id }) { r ->
                ReminderRow(vm, r, customers.firstOrNull { c -> c.id == r.customerId }?.name, extras.rose)
            }
        }
        if (today.isNotEmpty()) {
            item { GroupTitle("امروز", extras.amber) }
            items(today, key = { "today-" + it.id }) { r ->
                ReminderRow(vm, r, customers.firstOrNull { c -> c.id == r.customerId }?.name, extras.amber)
            }
        }
        if (soon.isNotEmpty()) {
            item { GroupTitle("پیش رو", extras.teal) }
            items(soon.take(30), key = { "soon-" + it.id }) { r ->
                ReminderRow(vm, r, customers.firstOrNull { c -> c.id == r.customerId }?.name, extras.teal)
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { showDone = !showDone }) {
                    Text(if (showDone) "پنهان کردن انجام‌شده‌ها" else "نمایش ${Format.count(done.size)} انجام‌شده")
                }
            }
        }
        if (showDone) {
            items(done.take(40), key = { "done-" + it.id }) { r ->
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Pill("انجام شد", extras.mint)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                r.note.ifBlank { "پیگیری" },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                Jalali.formatMillis(r.at),
                                style = MaterialTheme.typography.labelMedium,
                                color = extras.secondaryText
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddReminderDialog(
            onDismiss = { showAdd = false },
            onSave = { note, days ->
                val cal = Calendar.getInstance()
                cal.add(Calendar.DAY_OF_YEAR, days)
                vm.addReminder(null, note, cal.timeInMillis)
                showAdd = false
            }
        )
    }
}

@Composable
private fun GroupTitle(text: String, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(2.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
private fun ReminderRow(
    vm: DeskViewModel,
    reminder: ReminderEntity,
    customerName: String?,
    accent: androidx.compose.ui.graphics.Color
) {
    val extras = LocalExtras.current
    GlassCard(onClick = { vm.completeReminder(reminder.id) }) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Pill(
                if (reminder.at < System.currentTimeMillis()) "گذشته" else Jalali.relative(reminder.at),
                accent
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    reminder.note.ifBlank { "پیگیری مشتری" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    (customerName?.let { "$it · " } ?: "") +
                        Jalali.formatMillis(reminder.at) + " · " + Format.clock(reminder.at),
                    style = MaterialTheme.typography.labelMedium,
                    color = extras.secondaryText
                )
            }
            Text(
                "انجام",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { vm.completeReminder(reminder.id) }
            )
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun AddReminderDialog(onDismiss: () -> Unit, onSave: (String, Int) -> Unit) {
    var note by remember { mutableStateOf("") }
    var days by remember { mutableStateOf(1) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("یادآوری پیگیری") },
        text = {
            Column {
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("چه کاری؟") },
                    placeholder = { Text("تماس با آقای رضایی دربارهٔ واحد ۱۲۰") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "امروز", 1 to "فردا", 3 to "سه‌روز", 7 to "هفته").forEach { (d, label) ->
                        Pill(
                            text = label,
                            color = if (days == d) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.clickable { days = d }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (note.isNotBlank()) onSave(note.trim(), days)
            }) { Text("ثبت") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } }
    )
}
