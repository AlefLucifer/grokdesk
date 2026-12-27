package ir.morvarid.desk.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import ir.morvarid.desk.AppContainer
import ir.morvarid.desk.ui.screens.AreasScreen
import ir.morvarid.desk.ui.screens.CrmScreen
import ir.morvarid.desk.ui.screens.DashboardScreen
import ir.morvarid.desk.ui.screens.ListingDetailScreen
import ir.morvarid.desk.ui.screens.ListingsScreen
import ir.morvarid.desk.ui.screens.SettingsScreen
import ir.morvarid.desk.vm.DeskViewModel
import ir.morvarid.desk.vm.DeskViewModelFactory

private data class Tab(val route: String, val label: String, val filled: ImageVector, val outlined: ImageVector)

private val TABS = listOf(
    Tab("dashboard", "داشبورد", Icons.Filled.Home, Icons.Outlined.Home),
    Tab("areas", "مناطق", Icons.Filled.LocationOn, Icons.Outlined.LocationOn),
    Tab("listings?areaId=-1", "فایل‌ها", Icons.Filled.People, Icons.Outlined.People),
    Tab("crm", "مشتریان", Icons.Filled.People, Icons.Outlined.People),
    Tab("settings", "تنظیمات", Icons.Filled.Settings, Icons.Outlined.Settings)
)

/**
 * Root of the Compose tree: owns the ViewModel, resolves the theme from settings,
 * and hosts the bottom navigation plus the snackbar used for every action feedback.
 */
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
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val toast by vm.toast.collectAsStateWithLifecycle()
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    LaunchedEffect(toast) {
        toast?.let {
            snackbar.showSnackbar(it)
            vm.consumeToast()
        }
    }

    val extras = LocalExtras.current

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = extras.card) {
                TABS.forEach { tab ->
                    val key = tab.route.substringBefore("?")
                    val selected = currentRoute == tab.route ||
                        (tab.route.endsWith("areaId=-1") && currentRoute == "listings?areaId={areaId}")
                    NavigationBarItem(
                        selected = selected,
                        onClick = { nav.goTo(tab.route) },
                        icon = {
                            Icon(
                                if (selected) tab.filled else tab.outlined,
                                contentDescription = tab.label
                            )
                        },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding)) {
            NavHost(navController = nav, startDestination = "dashboard") {
                composable("dashboard") {
                    DashboardScreen(
                        vm = vm,
                        onOpenArea = { id -> nav.goTo(if (id <= 0L) "listings?areaId=-1" else "listings?areaId=$id") },
                        onOpenListing = { id -> nav.goTo("listing/$id") }
                    )
                }
                composable("areas") {
                    AreasScreen(
                        vm = vm,
                        onOpenArea = { id -> nav.goTo("listings?areaId=$id") }
                    )
                }
                composable("crm") { CrmScreen(vm) }
                composable("settings") { SettingsScreen(vm) }
                composable(
                    route = "listings?areaId={areaId}",
                    arguments = listOf(navArgument("areaId") {
                        type = NavType.StringType
                        defaultValue = "-1"
                    })
                ) { entry ->
                    val raw = entry.arguments?.getString("areaId")?.toLongOrNull() ?: -1L
                    ListingsScreen(
                        vm = vm,
                        areaId = raw.takeIf { it > 0L },
                        onOpenListing = { id -> nav.goTo("listing/$id") }
                    )
                }
                composable(
                    route = "listing/{listingId}",
                    arguments = listOf(navArgument("listingId") { type = NavType.LongType })
                ) { entry ->
                    ListingDetailScreen(vm = vm, listingId = entry.arguments?.getLong("listingId") ?: -1L)
                }
            }
        }
    }
}

/** Bottom tabs must survive being tapped twice without stacking duplicates. */
private fun NavHostController.goTo(route: String) {
    navigate(route) {
        launchSingleTop = true
        restoreState = true
    }
}
