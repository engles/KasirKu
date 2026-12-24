package com.example.ui.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.model.StoreProfile
import com.example.ui.components.PinLockOverlay
import com.example.ui.screens.*
import com.example.ui.viewmodel.PosViewModel
import com.example.ui.viewmodel.UiState
import com.example.util.PinSecurityHelper

object KasirRoutes {
    const val TAB_KASIR = "tab_kasir"
    const val TAB_TRANSAKSI = "tab_transaksi"
    const val TAB_KELOLA = "tab_kelola"
    const val TAB_LAPORAN = "tab_laporan"

    const val PRODUCT_TX = "product_tx/{type}?history={history}"
    const val FINANCIAL_TX = "financial_tx/{type}"
    const val PRODUCT_CATALOG = "product_catalog/{tab}"
    const val CONTACTS = "contacts/{tab}"
    const val FINANCE = "finance/{tab}"
    const val REPORTS = "reports/{tab}"
    const val SETTINGS = "settings"
    const val BACKUP_RESTORE = "backup_restore"

    fun productTx(type: String, showHistory: Boolean = false) = "product_tx/$type?history=$showHistory"
    fun financialTx(type: String) = "financial_tx/$type"
    fun productCatalog(tab: String) = "product_catalog/$tab"
    fun contacts(tab: String) = "contacts/$tab"
    fun finance(tab: String) = "finance/$tab"
    fun reports(tab: String) = "reports/$tab"
}

@Composable
fun KasirAppShell(
    viewModel: PosViewModel
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val registerState by viewModel.registerState.collectAsStateWithLifecycle()
    val storeState by viewModel.storeProfileState.collectAsStateWithLifecycle()
    val operatorsState by viewModel.operatorsState.collectAsStateWithLifecycle()
    val store = (storeState as? UiState.Success)?.data ?: StoreProfile()
    val operators = (operatorsState as? UiState.Success)?.data.orEmpty()
    val activeOp = registerState.activeOperator?.let { sel ->
        operators.firstOrNull { it.id == sel.id } ?: sel
    } ?: operators.firstOrNull { it.active }

    LaunchedEffect(Unit) {
        viewModel.syncCurrentDevice(context)
    }

    LaunchedEffect(registerState.statusMessage) {
        val msg = registerState.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    if (store.pinEnabled && !registerState.isUnlocked && operatorsState is UiState.Loading) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
        return
    }

    if (PinSecurityHelper.shouldLockApp(store, operators, registerState.isUnlocked)) {
        PinLockOverlay(
            operators = operators,
            activeOperator = activeOp,
            store = store,
            onUnlock = { unlockedOp ->
                if (unlockedOp != null) {
                    viewModel.selectOperator(unlockedOp)
                }
                viewModel.setUnlocked(true)
            }
        )
        return
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val topTabs = listOf(
        Triple(KasirRoutes.TAB_KASIR, "Kasir", Icons.Filled.PointOfSale),
        Triple(KasirRoutes.TAB_TRANSAKSI, "Transaksi", Icons.Filled.ReceiptLong),
        Triple(KasirRoutes.TAB_KELOLA, "Kelola", Icons.Filled.Category),
        Triple(KasirRoutes.TAB_LAPORAN, "Laporan", Icons.Filled.Assessment)
    )
    val showBottomBar = currentRoute in topTabs.map { it.first }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 680.dp

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (showBottomBar && !isWideScreen) {
                    NavigationBar {
                        topTabs.forEach { (route, label, icon) ->
                            NavigationBarItem(
                                selected = currentRoute == route,
                                onClick = {
                                    navController.navigate(route) {
                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("nav_$route")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showBottomBar && isWideScreen) {
                    NavigationRail {
                        topTabs.forEach { (route, label, icon) ->
                            NavigationRailItem(
                                selected = currentRoute == route,
                                onClick = {
                                    navController.navigate(route) {
                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = KasirRoutes.TAB_KASIR,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                ) {
                    composable(KasirRoutes.TAB_KASIR) {
                        PosRegisterScreen(
                            viewModel = viewModel,
                            onNavigateToProducts = { navController.navigate(KasirRoutes.productCatalog("PRODUK")) },
                            onNavigateToSalesHistory = { navController.navigate(KasirRoutes.productTx("PENJUALAN", showHistory = true)) }
                        )
                    }
                    composable(KasirRoutes.TAB_TRANSAKSI) {
                        TransactionsHubScreen(
                            viewModel = viewModel,
                            onOpenPenjualan = {
                                navController.navigate(KasirRoutes.TAB_KASIR) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            onOpenProductTx = { type -> navController.navigate(KasirRoutes.productTx(type)) },
                            onOpenFinancialTx = { type -> navController.navigate(KasirRoutes.financialTx(type)) }
                        )
                    }
                    composable(KasirRoutes.TAB_KELOLA) {
                        ManageHubScreen(
                            viewModel = viewModel,
                            onOpenProductCatalog = { tab -> navController.navigate(KasirRoutes.productCatalog(tab)) },
                            onOpenContacts = { tab -> navController.navigate(KasirRoutes.contacts(tab)) },
                            onOpenFinance = { tab -> navController.navigate(KasirRoutes.finance(tab)) }
                        )
                    }
                    composable(KasirRoutes.TAB_LAPORAN) {
                        ReportsAndSettingsHubScreen(
                            viewModel = viewModel,
                            onOpenReports = { tab -> navController.navigate(KasirRoutes.reports(tab)) },
                            onOpenSettings = { navController.navigate(KasirRoutes.SETTINGS) },
                            onOpenBackupRestore = { navController.navigate(KasirRoutes.BACKUP_RESTORE) }
                        )
                    }
                    composable(
                        route = KasirRoutes.PRODUCT_TX,
                        arguments = listOf(
                            navArgument("type") { type = NavType.StringType },
                            navArgument("history") {
                                type = NavType.BoolType
                                defaultValue = false
                            }
                        )
                    ) { backStack ->
                        val type = backStack.arguments?.getString("type") ?: "PENJUALAN"
                        val showHistory = backStack.arguments?.getBoolean("history") ?: false
                        ProductSupplyReturnScreen(
                            initialTxType = type,
                            initialShowHistory = showHistory,
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(
                        route = KasirRoutes.FINANCIAL_TX,
                        arguments = listOf(navArgument("type") { type = NavType.StringType })
                    ) { backStack ->
                        val type = backStack.arguments?.getString("type") ?: "PENGELUARAN_UMUM"
                        FinancialTransactionsScreen(
                            initialTab = type,
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(
                        route = KasirRoutes.PRODUCT_CATALOG,
                        arguments = listOf(navArgument("tab") { type = NavType.StringType })
                    ) { backStack ->
                        val tab = backStack.arguments?.getString("tab") ?: "PRODUK"
                        ProductCatalogScreen(
                            initialTab = tab,
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(
                        route = KasirRoutes.CONTACTS,
                        arguments = listOf(navArgument("tab") { type = NavType.StringType })
                    ) { backStack ->
                        val tab = backStack.arguments?.getString("tab") ?: "CUSTOMER"
                        ContactsAndOperatorsScreen(
                            initialTab = tab,
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(
                        route = KasirRoutes.FINANCE,
                        arguments = listOf(navArgument("tab") { type = NavType.StringType })
                    ) { backStack ->
                        val tab = backStack.arguments?.getString("tab") ?: "CASHBOX"
                        FinanceCashboxScreen(
                            initialTab = tab,
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(
                        route = KasirRoutes.REPORTS,
                        arguments = listOf(navArgument("tab") { type = NavType.StringType })
                    ) { backStack ->
                        val tab = backStack.arguments?.getString("tab") ?: "HARIAN"
                        ReportsScreen(
                            initialTab = tab,
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(KasirRoutes.SETTINGS) {
                        SettingsScreen(
                            viewModel = viewModel,
                            onOpenBackupRestore = { navController.navigate(KasirRoutes.BACKUP_RESTORE) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(KasirRoutes.BACKUP_RESTORE) {
                        BackupRestoreScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
