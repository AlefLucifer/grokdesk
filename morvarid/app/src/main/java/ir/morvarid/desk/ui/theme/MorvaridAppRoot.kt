package ir.morvarid.desk.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.List
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.morvarid.desk.AppContainer
import ir.morvarid.desk.vm.DeskViewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import ir.morvarid.desk.ui.components.AuroraBackground
import ir.morvarid.desk.ui.components.MorvaridNavBar
import ir.morvarid.desk.ui.components.NavTab
import ir.morvarid.desk.ui.screens.AreasScreen
import ir.morvarid.desk.ui.screens.AiSetupScreen
import ir.morvarid.desk.ui.screens.AssistantScreen
import ir.morvarid.desk.ui.screens.CrmScreen
import ir.morvarid.desk.ui.screens.DashboardScreen
import ir.morvarid.desk.ui.screens.ListingDetailScreen
import ir.morvarid.desk.ui.screens.ListingsScreen
import ir.morvarid.desk.ui.screens.RemindersScreen
import ir.morvarid.desk.ui.screens.SettingsScreen
import ir.morvarid.desk.vm.DeskViewModel

/**
 * Application shell: five tabs, one screen each, plus detail routes.
 *
 * Selection is carried by the travelling lamp in [MorvaridNavBar] — the active tab is
 * the one that is lit — so the top bar only names the page and offers a way back.
 */
private data class TabSpec(
    val key: String,
    val label: String,
    val route: String,
    val icon: ImageVector
)

private val Tabs = listOf(
    TabSpec("dash", "خانه", "dash", Icons.Rounded.Home),
    TabSpec("files", "فایل‌ها", "files", Icons.Rounded.List),
    TabSpec("assistant", "دستیار", "assistant", Icons.Rounded.AutoAwesome),
    TabSpec("areas", "پروژه‌ها", "areas", Icons.Rounded.LocationOn),
    TabSpec("crm", "مشتریان", "crm", Icons.Rounded.Person),
    TabSpec("follow", "پیگیری", "reminders", Icons.Rounded.Notifications)
)

/** Root of the Compose tree: owns the ViewModel and resolves the theme from settings. */
@Composable
fun MorvaridAppRoot(container: AppContainer) {
    val vm: DeskViewModel = viewModel(factory = DeskViewModelFactory(container))
    val themeMode by vm.themeMode.collectAsStateWithLifecycle()
    val dark = when (themeMode) {
        "light" -> false
        "system" -> isSystemInDarkTheme()
        else -> true
    }
    MorvaridTheme(dark = dark) { AppShell(vm) }
}

@Composable
private fun AppShell(vm: DeskViewModel) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: "dash"
    val extras = LocalExtras.current
    val toast by vm.toast.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val areas by vm.areas.collectAsStateWithLifecycle()

    val activeKey = when {
        currentRoute == "dash" || currentRoute.startsWith("listing") -> "dash"


        currentRoute.startsWith("files") -> "files"
        currentRoute.startsWith("assistant") || currentRoute == "ai" -> "assistant"
        currentRoute.startsWith("areas") -> "areas"
        currentRoute.startsWith("crm") -> "crm"
        else -> "follow"
    }

    val areaArg = backStack?.arguments?.getLong("areaId")
    val isDetail = currentRoute.startsWith("listing") || currentRoute.startsWith("settings") ||
        currentRoute == "ai"

    val headerTitle = when {
        currentRoute == "assistant" -> "دستیار دفتر"
        currentRoute == "ai" -> "تنظیمات دستیار"
        currentRoute.startsWith("listing") -> "فایل"
        currentRoute.startsWith("settings") -> "تنظیمات"
        areaArg != null -> areas.firstOrNull { it.id == areaArg }?.name ?: "فایل‌های پروژه"

        else -> Tabs.first { it.key == activeKey }.label
    }

    val pendingFollowUps = remember(reminders) { reminders.count { !it.done } }
    val navCommand by vm.navCommand.collectAsStateWithLifecycle()

    // The assistant can move the user around the app when it acts on a request.
    LaunchedEffect(navCommand) {
        navCommand?.let { cmd ->
            if (cmd.areaId != null && cmd.route == "files") vm.focusArea(cmd.areaId)
            navController.navigate(if (cmd.route == "files" && cmd.areaId != null) "files/${cmd.areaId}" else cmd.route) {
                launchSingleTop = true
            }
            vm.consumeNavCommand()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(Modifier.padding(top = 6.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isDetail) {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "بازگشت")
                        }
                    }
                    Text(
                        headerTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = if (isDetail) 2.dp else 8.dp)
                    )
                    if (!isDetail) {
                        IconButton(onClick = { navController.navigate("settings") }) {
                            Icon(Icons.Rounded.Settings, contentDescription = "تنظیمات")
                        }
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            MorvaridNavBar(
                tabs = Tabs.map { NavTab(it.key, it.label, it.icon, it.icon) },
                selectedKey = activeKey,
                badge = { key -> if (key == "follow") pendingFollowUps else 0 },
                lampColor = extras.gold,
                onSelect = { key ->
                    val tab = Tabs.first { it.key == key }
                    if (key == "dash") vm.clearFilters()
                    navController.navigate(tab.route) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            )
        }
    ) { innerPadding ->
      AuroraBackground {
        NavHost(
            navController = navController,
            startDestination = "dash",
            enterTransition = {
                fadeIn(tween(200)) + slideInVertically(tween(260)) { it / 14 }
            },
            exitTransition = { fadeOut(tween(140)) },
            popEnterTransition = { fadeIn(tween(200)) },
            popExitTransition = {
                fadeOut(tween(140)) + slideOutVertically(tween(240)) { it / 14 }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        bottom = innerPadding.calculateBottomPadding()
                    )
                )
        ) {
            composable("dash") {
                DashboardScreen(
                    vm = vm,
                    onOpenAssistant = { navController.navigate("assistant") },
                    onOpenArea = { id ->
                        if (id < 0) {
                            vm.focusArea(null)
                            navController.navigate("files")
                        } else {
                            vm.focusArea(id)
                            navController.navigate("files/$id")
                        }
                    },
                    onOpenListing = { navController.navigate("listing/$it") }
                )
            }

            composable("files") {
                ListingsScreen(vm, areaId = null, onOpenListing = { navController.navigate("listing/$it") })
            }

            composable(
                "files/{areaId}",
                arguments = listOf(navArgument("areaId") { type = NavType.LongType })
            ) { entry ->
                ListingsScreen(
                    vm,
                    areaId = entry.arguments?.getLong("areaId"),
                    onOpenListing = { navController.navigate("listing/$it") }
                )
            }

            composable(
                "listing/{listingId}",
                arguments = listOf(navArgument("listingId") { type = NavType.LongType })
            ) { entry ->
                ListingDetailScreen(
                    vm,
                    entry.arguments?.getLong("listingId") ?: 0L,
                    onBack = { navController.popBackStack() }
                )
            }

            composable("areas") {
                AreasScreen(
                    vm,
                    onOpenArea = { id ->
                        vm.focusArea(id)
                        navController.navigate("files/$id")
                    }
                )
            }

            composable("crm") { CrmScreen(vm) }

            composable("reminders") {
                RemindersScreen(vm)
            }

            composable("settings") {
                SettingsScreen(vm, onOpenAssistant = { navController.navigate("ai") })
            }

            composable("assistant") {
                AssistantScreen(
                    vm,
                    onOpenSetup = { navController.navigate("ai") },
                    onOpenListing = { id -> navController.navigate("listing/$id") },
                    onOpenFiles = { navController.navigate("files") }
                )
            }

            composable("ai") {
                AiSetupScreen(vm)
            }
        }
      }
    }

    LaunchedEffect(toast) {
        toast?.let {
            snackbar.showSnackbar(it)
            vm.consumeToast()
        }
    }
}
