package com.marvarid.advisors.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.marvarid.advisors.data.AppRepository
import com.marvarid.advisors.data.AuthService
import com.marvarid.advisors.domain.Account
import com.marvarid.advisors.domain.AppState
import com.marvarid.advisors.domain.Role
import com.marvarid.advisors.domain.Stage
import com.marvarid.advisors.domain.OwnerVerdict
import com.marvarid.advisors.domain.TargetCatalog
import com.marvarid.advisors.notify.DeepLink
import com.marvarid.advisors.notify.Notifications
import com.marvarid.advisors.notify.OpenKind
import com.marvarid.advisors.text.PersianText
import com.marvarid.advisors.work.MonitorWorker
import androidx.compose.ui.platform.LocalContext

const val DAILY_CONTRACT_GOAL = 10

sealed class Route {
    data object Tabs : Route()
    data class ListingDetail(val id: String) : Route()
    data object ListingNew : Route()
    data class CustomerDetail(val id: String) : Route()
    data object CustomerNew : Route()
}

enum class Tab(val label: String, val icon: ImageVector) {
    HOME("خانه", Icons.Filled.Home),
    LISTINGS("آگهی‌ها", Icons.Filled.List),
    CUSTOMERS("مشتریان", Icons.Filled.Person),
    ADMIN("مدیریت", Icons.Filled.Check),
    SETTINGS("تنظیمات", Icons.Filled.Settings),
}

@Composable
fun Root(repo: AppRepository, auth: AuthService) {
    val state by repo.state.collectAsState()
    val account = state.sessionAccountId?.let { sid ->
        state.accounts.firstOrNull { it.id == sid && it.active }
    }
    if (account == null) {
        LoginScreen(auth)
    } else {
        AppShell(repo, auth, account)
    }
}

@Composable
fun LoginScreen(auth: AuthService) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        BrandHeader("ورود به سامانه داخلی آژانس")
        Column(
            Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("نام کاربری") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("رمز عبور") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            Button(
                onClick = {
                    when (val result = auth.login(username, password)) {
                        is AuthService.LoginResult.Success -> {
                            error = null
                            password = ""
                        }
                        is AuthService.LoginResult.Failure -> error = result.reason
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("ورود") }
            Text(
                "دسترسی مدیر و مشاوران از همین فرم انجام می‌شود؛ نقش شما از حساب تعیین می‌شود.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun AppShell(repo: AppRepository, auth: AuthService, account: Account) {
    val state by repo.state.collectAsState()
    val pending by DeepLink.pending.collectAsState()
    var route by remember { mutableStateOf<Route>(Route.Tabs) }
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }

    val tabs = remember(account.role) {
        if (account.role == Role.ADMIN) Tab.entries.toList() else Tab.entries.filter { it != Tab.ADMIN }
    }
    val tab = tabs.getOrElse(tabIndex) { Tab.HOME }

    LaunchedEffect(pending) {
        val target = pending ?: return@LaunchedEffect
        route = when (target.kind) {
            OpenKind.LISTING -> Route.ListingDetail(target.id)
            OpenKind.CUSTOMER -> Route.CustomerDetail(target.id)
        }
        DeepLink.consume()
    }
    BackHandler(enabled = route != Route.Tabs) { route = Route.Tabs }

    when (val r = route) {
        Route.Tabs -> Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                NavigationBar(containerColor = Color.White) {
                    tabs.forEachIndexed { index, t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tabIndex = index },
                            icon = { Icon(t.icon, contentDescription = t.label) },
                            label = { Text(t.label, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
            },
            floatingActionButton = {
                when (tab) {
                    Tab.LISTINGS -> FloatingActionButton(
                        onClick = { route = Route.ListingNew },
                        containerColor = MaterialTheme.colorScheme.secondary,
                    ) { Icon(Icons.Filled.Add, contentDescription = "ثبت آگهی") }
                    Tab.CUSTOMERS -> FloatingActionButton(
                        onClick = { route = Route.CustomerNew },
                        containerColor = MaterialTheme.colorScheme.secondary,
                    ) { Icon(Icons.Filled.Add, contentDescription = "ثبت مشتری") }
                    else -> Unit
                }
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize()) {
                BrandHeader(subtitle = "${account.fullName} · تگ: ${account.tag}")
                when (tab) {
                    Tab.HOME -> HomeTab(
                        state = state,
                        account = account,
                        onNewListing = { route = Route.ListingNew },
                        onNewCustomer = { route = Route.CustomerNew },
                        onOpenListing = { route = Route.ListingDetail(it) },
                        onOpenCustomer = { route = Route.CustomerDetail(it) },
                    )
                    Tab.LISTINGS -> ListingsTab(state = state, onOpen = { route = Route.ListingDetail(it) })
                    Tab.CUSTOMERS -> CustomersTab(state = state, onOpen = { route = Route.CustomerDetail(it) })
                    Tab.ADMIN -> AdminTab(repo = repo, auth = auth, account = account)
                    Tab.SETTINGS -> SettingsTab(repo = repo, auth = auth, account = account)
                }
            }
        }
        is Route.ListingDetail -> ListingDetailScreen(
            repo = repo,
            account = account,
            listingId = r.id,
            onBack = { route = Route.Tabs },
        )
        Route.ListingNew -> ListingNewScreen(
            repo = repo,
            account = account,
            onBack = { route = Route.Tabs },
            onSaved = { route = Route.ListingDetail(it) },
        )
        is Route.CustomerDetail -> CustomerDetailScreen(
            repo = repo,
            account = account,
            customerId = r.id,
            onBack = { route = Route.Tabs },
            onOpenListing = { route = Route.ListingDetail(it) },
        )
        Route.CustomerNew -> CustomerNewScreen(
            repo = repo,
            account = account,
            onBack = { route = Route.Tabs },
            onSaved = { route = Route.CustomerDetail(it) },
        )
    }
}

@Composable
private fun HomeTab(
    state: AppState,
    account: Account,
    onNewListing: () -> Unit,
    onNewCustomer: () -> Unit,
    onOpenListing: (String) -> Unit,
    onOpenCustomer: (String) -> Unit,
) {
    val now = System.currentTimeMillis()
    val today = startOfToday(now)
    val contractsToday = state.listings.count { it.stage == Stage.CONTRACT_SIGNED && it.updatedAt >= today } +
        state.customers.count { it.stage == Stage.CONTRACT_SIGNED && it.updatedAt >= today }
    val myContracts = state.listings.count {
        it.stage == Stage.CONTRACT_SIGNED && it.updatedAt >= today && it.createdByTag == account.tag
    } + state.customers.count {
        it.stage == Stage.CONTRACT_SIGNED && it.updatedAt >= today && it.createdByTag == account.tag
    }
    val personal = state.listings.count { it.verdict == OwnerVerdict.PERSONAL }
    val newToday = state.listings.count { it.createdAt >= today }
    val dueListings = state.listings
        .filter { it.followUpAt != null && it.stage != Stage.ARCHIVED && it.followUpAt!! <= now + 86_400_000L }
        .sortedBy { it.followUpAt }
    val dueCustomers = state.customers
        .filter { it.followUpAt != null && it.stage != Stage.ARCHIVED && it.followUpAt!! <= now + 86_400_000L }
        .sortedBy { it.followUpAt }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard {
            Text("هدف امروز: $DAILY_CONTRACT_GOAL قرارداد", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { (contractsToday.toFloat() / DAILY_CONTRACT_GOAL).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "امروز تیم: ${formatPlain(contractsToday)} · ثبت‌شده توسط شما: ${formatPlain(myContracts)}",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            StatTile("آگهی شخصی", formatPlain(personal), Modifier.weight(1f))
            StatTile("جدید امروز", formatPlain(newToday), Modifier.weight(1f))
            StatTile("مشتری", formatPlain(state.customers.size), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = onNewListing, modifier = Modifier.weight(1f)) { Text("ثبت آگهی دستی") }
            OutlinedButton(onClick = onNewCustomer, modifier = Modifier.weight(1f)) { Text("ثبت مشتری") }
        }
        SectionCard {
            Text("پیگیری‌های ۲۴ ساعت آینده", style = MaterialTheme.typography.titleMedium)
            if (dueListings.isEmpty() && dueCustomers.isEmpty()) {
                Text("موردی برای امروز ثبت نشده است.", style = MaterialTheme.typography.bodyMedium)
            }
            dueListings.take(10).forEach { l ->
                FollowUpRow("آگهی: ${l.title}", l.followUpAt!!) { onOpenListing(l.id) }
            }
            dueCustomers.take(10).forEach { c ->
                FollowUpRow("مشتری: ${c.fullName}", c.followUpAt!!) { onOpenCustomer(c.id) }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .background(MaterialTheme.colorScheme.surface, androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FollowUpRow(title: String, at: Long, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
        Text(formatDateTime(at), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
    }
    HorizontalDivider()
}

@Composable
private fun SettingsTab(repo: AppRepository, auth: AuthService, account: Account) {
    val state by repo.state.collectAsState()
    val context = LocalContext.current
    var feedInput by remember { mutableStateOf("") }
    var feedError by remember { mutableStateOf<String?>(null) }
    var agencyInput by remember(state.agencyPhones) { mutableStateOf(state.agencyPhones.joinToString(", ")) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard {
            Text("هشدار صوتی", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("اعلان فوری آگهی شخصی جدید", modifier = Modifier.weight(1f))
                Switch(
                    checked = state.alertsEnabled,
                    onCheckedChange = { on -> repo.update { it.copy(alertsEnabled = on) } },
                )
            }
            OutlinedButton(onClick = { Notifications.playTestChime(context) }, modifier = Modifier.fillMaxWidth()) {
                Text("پخش تست صدای زنگ")
            }
        }

        SectionCard {
            Text("منابع پایش آگهی", style = MaterialTheme.typography.titleMedium)
            Text(
                "هر منبع یک نشانی https است که فهرست آگهی‌ها را به‌صورت JSON برمی‌گرداند. " +
                    "پایش هر ۱۵ دقیقه (حداقل زمان‌بندی اندروید) و اجرای فوری با دکمه زیر انجام می‌شود.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(
                value = feedInput,
                onValueChange = { feedInput = it; feedError = null },
                label = { Text("نشانی منبع (https://...)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            feedError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = {
                    val url = feedInput.trim()
                    when {
                        !url.startsWith("https://") -> feedError = "نشانی باید با https:// شروع شود"
                        state.feedUrls.contains(url) -> feedError = "این منبع قبلاً اضافه شده"
                        else -> {
                            repo.update { it.copy(feedUrls = it.feedUrls + url) }
                            feedInput = ""
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("افزودن منبع") }
            state.feedUrls.forEach { url ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(url, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    TextButton(onClick = { repo.update { it.copy(feedUrls = it.feedUrls - url) } }) {
                        Icon(Icons.Filled.Delete, contentDescription = "حذف منبع")
                    }
                }
            }
            OutlinedButton(
                onClick = { MonitorWorker.runNow(context) },
                enabled = state.feedUrls.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("اجرای فوری پایش") }
        }

        SectionCard {
            Text("شماره‌های دفتر املاک (برای رد خودکار)", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = agencyInput,
                onValueChange = { agencyInput = it },
                label = { Text("با کاما جدا کنید") },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    val phones = agencyInput.split(',', '،')
                        .map { PersianText.normalize(it).filter(Char::isDigit) }
                        .filter { it.length >= 7 }
                        .distinct()
                    repo.update { it.copy(agencyPhones = phones) }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("ذخیره شماره‌ها") }
        }

        OutlinedButton(
            onClick = { auth.logout() },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("خروج از حساب") }
    }
}

@Composable
private fun AdminTab(repo: AppRepository, auth: AuthService, account: Account) {
    val state by repo.state.collectAsState()
    var fullName by remember { mutableStateOf("") }
    var tag by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard {
            Text("ساخت حساب مشاور", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(fullName, { fullName = it }, label = { Text("نام و نام خانوادگی صاحب اکانت") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(tag, { tag = it }, label = { Text("تگ اسمی نمایشی") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(username, { username = it }, label = { Text("نام کاربری") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(password, { password = it }, label = { Text("رمز عبور (حداقل ۶ کاراکتر)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
            message?.let { Text(it, color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
            Button(
                onClick = {
                    val result = auth.createAdvisor(account, fullName, tag, username, password)
                    result.onSuccess {
                        message = "حساب «${it.tag}» ساخته شد"
                        isError = false
                        fullName = ""; tag = ""; username = ""; password = ""
                    }.onFailure {
                        message = it.message ?: "خطای ناشناخته"
                        isError = true
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("ساخت حساب") }
        }

        SectionCard {
            Text("مشاوران و دسترسی", style = MaterialTheme.typography.titleMedium)
            state.accounts.filter { it.role == Role.ADVISOR }.forEach { acc ->
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text("${acc.fullName} · تگ: ${acc.tag}", style = MaterialTheme.typography.bodyLarge)
                    Text("نام کاربری: ${acc.username}", style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("فعال", modifier = Modifier.weight(1f))
                        Switch(
                            checked = acc.active,
                            onCheckedChange = { auth.setActive(account, acc.id, it) },
                        )
                        TextButton(onClick = { auth.deleteAdvisor(account, acc.id) }) { Text("حذف") }
                    }
                }
                HorizontalDivider()
            }
            if (state.accounts.none { it.role == Role.ADVISOR }) {
                Text("هنوز مشاوری ثبت نشده است.", style = MaterialTheme.typography.bodyMedium)
            }
        }

        SectionCard {
            Text("آمار عملکرد هر تگ", style = MaterialTheme.typography.titleMedium)
            val tags = (state.accounts.map { it.tag } + state.listings.map { it.createdByTag } + state.customers.map { it.createdByTag })
                .distinct()
            tags.forEach { t ->
                val files = state.listings.count { it.createdByTag == t }
                val clients = state.customers.count { it.createdByTag == t }
                val contracts = state.listings.count { it.createdByTag == t && it.stage == Stage.CONTRACT_SIGNED } +
                    state.customers.count { it.createdByTag == t && it.stage == Stage.CONTRACT_SIGNED }
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(t, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "فایل‌ها: ${formatPlain(files)} · مشتری‌ها: ${formatPlain(clients)} · قراردادها: ${formatPlain(contracts)}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

/** Shared filter chips row. Options are (value, label); a null value means "همه". */
@Composable
fun <T> FilterRow(options: List<Pair<T?, String>>, selected: T?, onSelect: (T?) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        options.forEach { (value, label) ->
            val active = value == selected
            Button(
                onClick = { onSelect(value) },
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) { Text(label, style = MaterialTheme.typography.labelMedium) }
        }
    }
}

/** Project names as filter options (null = all). */
fun projectFilterOptions(): List<Pair<String?, String>> =
    listOf<Pair<String?, String>>(null to "همه پروژه‌ها") +
        TargetCatalog.defaults.map { it.name to it.name.take(22) }

@Composable
fun StageChips(current: Stage, onChange: (Stage) -> Unit) {
    FilterRow(
        options = Stage.entries.map { it to it.label },
        selected = current,
        onSelect = { it?.let(onChange) },
    )
}
