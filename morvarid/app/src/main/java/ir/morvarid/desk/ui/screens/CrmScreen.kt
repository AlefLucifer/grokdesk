package ir.morvarid.desk.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.morvarid.desk.core.Jalali
import ir.morvarid.desk.core.TextNorm
import ir.morvarid.desk.data.db.CustomerEntity
import ir.morvarid.desk.data.db.ReminderEntity
import ir.morvarid.desk.ui.components.EmptyState
import ir.morvarid.desk.ui.components.GlassCard
import ir.morvarid.desk.ui.components.LabeledValue
import ir.morvarid.desk.ui.components.Pill
import ir.morvarid.desk.ui.components.SectionHeader
import ir.morvarid.desk.ui.theme.Format
import ir.morvarid.desk.ui.theme.LocalExtras
import ir.morvarid.desk.vm.DeskViewModel

private val CUSTOMER_TYPES = listOf("buyer" to "خریدار", "seller" to "فروشنده", "both" to "هر دو")
private val CUSTOMER_STATUS = listOf(
    "new" to "جدید", "contacting" to "در حال تماس", "negotiating" to "مذاکره",
    "visited" to "بازدید شده", "closed" to "بسته شده", "lost" to "از دست رفته"
)

@Composable
fun CrmScreen(vm: DeskViewModel) {
    val customers = vm.customers.collectAsStateWithLifecycle().value
    val reminders = vm.reminders.collectAsStateWithLifecycle().value
    val extras = LocalExtras.current
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CustomerEntity?>(null) }
    var openCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    var typeFilter by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val context = LocalContext.current

    val filtered = customers
        .filter { typeFilter == null || it.type == typeFilter }
        .filter {
            query.isBlank() || TextNorm.matches(it.name + " " + it.phone + " " + it.areaName + " " + it.notes, query)
        }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader("مشتریان", trailing = {
                TextButton(onClick = { showAdd = true }) { Text("ثبت مشتری") }
            })
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("جست‌وجوی مشتری") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("buyer" to "خریدار", "seller" to "فروشنده", "both" to "هر دو").forEach { (key, label) ->
                    androidx.compose.material3.FilterChip(
                        selected = typeFilter == key,
                        onClick = { typeFilter = if (typeFilter == key) null else key },
                        label = { Text(label) }
                    )
                }
            }
        }
        item {
            Text(
                "${Format.count(customers.size)} مشتری · ${Format.count(reminders.size)} یادآوری فعال",
                style = MaterialTheme.typography.labelMedium,
                color = extras.secondaryText
            )
        }
        if (reminders.isNotEmpty()) {
            item {
                GlassCard {
                    Column {
                        Text("یادآوری‌های پیگیری", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        reminders.take(4).forEach { r ->
                            val name = r.customerId?.let { id -> customers.firstOrNull { it.id == id }?.name }
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clickable { vm.completeReminder(r.id) },
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        name ?: "یادآوری",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (r.note.isNotBlank()) {
                                        Text(
                                            r.note,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = extras.secondaryText
                                        )
                                    }
                                }
                                Text(
                                    Jalali.relative(r.at),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = extras.amber
                                )
                            }
                        }
                    }
                }
            }
        }
        if (filtered.isEmpty()) {
            item { EmptyState("مشتری‌ای نیست", "اولین مشتری را ثبت کنید.") }
        }
        items(filtered, key = { it.id }) { customer ->
            GlassCard(onClick = { openCustomer = customer }) {
                Column {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            customer.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Pill(
                            when (customer.type) {
                                "buyer" -> "خریدار"
                                "seller" -> "فروشنده"
                                else -> "هر دو"
                            },
                            extras.sky
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(Format.phone(customer.phone), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        listOfNotNull(
                            customer.areaName.ifBlank { null },
                            customer.status.toLabel(),
                            customer.followUpAt?.let { "پیگیری: ${Jalali.relative(it)}" }
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium,
                        color = extras.secondaryText
                    )
                    if (customer.notes.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            customer.notes.take(100),
                            style = MaterialTheme.typography.labelMedium,
                            color = extras.secondaryText,
                            maxLines = 2
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { editing = customer }) { Text("ویرایش") }
                        TextButton(onClick = { dial(context, customer.phone) }) { Text("تماس") }
                    }
                }
            }
        }
    }

    if (showAdd) {
        CustomerDialog(
            title = "ثبت مشتری جدید",
            onDismiss = { showAdd = false },
            onSave = { c, followUp ->
                vm.saveCustomer(c)
                if (followUp != null && followUp > 0) vm.addReminder(c.id, "پیگیری اولیه", followUp)
                showAdd = false
            }
        )
    }

    editing?.let { customer ->
        CustomerDialog(
            title = "ویرایش ${customer.name}",
            initial = customer,
            onDismiss = { editing = null },
            onSave = { c, followUp ->
                vm.saveCustomer(c.copy(id = customer.id, createdAt = customer.createdAt))
                if (followUp != null && followUp > 0) vm.addReminder(customer.id, "پیگیری", followUp)
                editing = null
            }
        )
    }

    openCustomer?.let { customer ->
        CustomerDetailDialog(
            vm = vm,
            customer = customer,
            onDismiss = { openCustomer = null },
            onCall = { dial(context, customer.phone) }
        )
    }
}

@Composable
private fun CustomerDetailDialog(
    vm: DeskViewModel,
    customer: CustomerEntity,
    onDismiss: () -> Unit,
    onCall: () -> Unit
) {
    val extras = LocalExtras.current
    val listings = vm.listings.collectAsStateWithLifecycle().value
    val mine = remember(listings, customer.phone) {
        listings.filter { it.phone == customer.phone }
    }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(customer.name, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                LabeledValue("تلفن", Format.phone(customer.phone))
                Spacer(Modifier.height(6.dp))
                LabeledValue(
                    "نقش",
                    when (customer.type) {
                        "buyer" -> "خریدار"
                        "seller" -> "فروشنده"
                        else -> "هر دو"
                    }
                )
                Spacer(Modifier.height(6.dp))
                LabeledValue("وضعیت", customer.status.toLabel())
                Spacer(Modifier.height(6.dp))
                LabeledValue("منطقه", customer.areaName.ifBlank { "—" })
                if (customer.notes.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(customer.notes, style = MaterialTheme.typography.bodyMedium)
                }
                if (mine.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "${Format.count(mine.size)} فایل با این شماره",
                        style = MaterialTheme.typography.labelMedium,
                        color = extras.secondaryText
                    )
                    mine.take(3).forEach { l ->
                        Text(
                            "· ${l.title.take(60)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = extras.secondaryText
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("یادداشت سریع") },
                    minLines = 1,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.saveCustomer(customer.copy(notes = note.ifBlank { customer.notes }))
                onDismiss()
            }) { Text("ذخیره") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onCall) { Text("تماس") }
                TextButton(onClick = onDismiss) { Text("بستن") }
            }
        }
    )
}

@Composable
private fun CustomerDialog(
    title: String,
    onDismiss: () -> Unit,
    onSave: (CustomerEntity, Long?) -> Unit,
    initial: CustomerEntity? = null
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var phone by remember { mutableStateOf(initial?.phone ?: "") }
    var type by remember { mutableStateOf(initial?.type ?: "buyer") }
    var area by remember { mutableStateOf(initial?.areaName ?: "") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var status by remember { mutableStateOf(initial?.status ?: "new") }
    var followUpHours by remember { mutableStateOf("") }

    val normalized = TextNorm.normalizePhone(phone)
    val phoneOk = normalized.length == 11 && normalized.startsWith("09")
    val valid = name.isNotBlank() && phoneOk

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("نام") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = phone, onValueChange = { phone = it },
                    label = { Text("تلفن (۰۹xxxxxxxxx)") }, singleLine = true,
                    isError = phone.isNotBlank() && !phoneOk,
                    supportingText = {
                        if (phone.isNotBlank() && !phoneOk) Text("شمارهٔ معتبر نیست")
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CUSTOMER_TYPES.forEach { (key, label) ->
                        androidx.compose.material3.FilterChip(
                            selected = type == key,
                            onClick = { type = key },
                            label = { Text(label) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = area, onValueChange = { area = it },
                    label = { Text("منطقه") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = notes, onValueChange = { notes = it },
                    label = { Text("یادداشت") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
                Spacer(Modifier.height(8.dp))
                CUSTOMER_STATUS.chunked(3).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowItems.forEach { (key, label) ->
                            androidx.compose.material3.FilterChip(
                                selected = status == key,
                                onClick = { status = key },
                                label = { Text(label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = followUpHours, onValueChange = { followUpHours = it },
                    label = { Text("پیگیری بعدی (ساعت از اکنون)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    val follow = followUpHours.trim().toLongOrNull()?.let {
                        if (it > 0) System.currentTimeMillis() + it * 3600_000L else null
                    }
                    onSave(
                        CustomerEntity(
                            name = name.trim(),
                            phone = normalized,
                            type = type,
                            areaName = area.trim(),
                            notes = notes.trim(),
                            status = status,
                            followUpAt = follow,
                            createdAt = initial?.createdAt ?: System.currentTimeMillis(),
                            updatedAt = System.currentTimeMillis()
                        ),
                        follow
                    )
                }
            ) { Text("ذخیره") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } }
    )
}

private fun String.toLabel(): String =
    CUSTOMER_STATUS.firstOrNull { it.first == this }?.second ?: "—"

/** Opens the system dialer; ACTION_DIAL needs no permission. */
private fun dial(context: android.content.Context, phone: String) {
    val normalized = TextNorm.normalizePhone(phone).ifBlank { phone }
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:${android.net.Uri.encode(normalized)}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
