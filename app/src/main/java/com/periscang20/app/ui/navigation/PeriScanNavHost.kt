package com.periscang20.app.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.periscang20.app.ui.catalog.CatalogItemScreen
import com.periscang20.app.ui.catalog.CatalogListScreen
import com.periscang20.app.ui.catalog.CatalogScanScreen
import com.periscang20.app.ui.dashboard.DashboardScreen
import com.periscang20.app.ui.inventory.InventoryEditScreen
import com.periscang20.app.ui.inventory.InventoryListScreen
import com.periscang20.app.ui.products.ProductDetailScreen
import com.periscang20.app.ui.products.ProductListScreen
import com.periscang20.app.ui.report.ReportScreen
import com.periscang20.app.ui.scan.ScanScreen
import com.periscang20.app.ui.settings.SettingsScreen

@Composable
fun PeriScanNavHost(homePresses: Flow<Unit> = emptyFlow(), kioskMode: Boolean = false) {
    val nav = rememberNavController()
    // Mode launcher : le bouton Accueil ramène au tableau de bord.
    LaunchedEffect(nav) { homePresses.collect { nav.popBackStack(Routes.DASHBOARD, inclusive = false) } }
    val back: () -> Unit = { nav.popBackStack() }

    NavHost(navController = nav, startDestination = Routes.DASHBOARD) {
        composable(Routes.DASHBOARD) {
            // En mode launcher, le bouton Retour ne quitte pas l'écran d'accueil.
            BackHandler(enabled = kioskMode) {}
            DashboardScreen(
                onScan = { nav.navigate(Routes.scan(it)) },
                onScanCode = { id, code -> nav.navigate(Routes.scan(id, code)) },
                onProducts = { nav.navigate(Routes.products(it)) },
                onReport = { nav.navigate(Routes.report(it)) },
                onHistory = { nav.navigate(Routes.INVENTORIES) },
                onSettings = { nav.navigate(Routes.SETTINGS) },
                onCreateInventory = { nav.navigate(Routes.inventoryEdit()) },
                onEditInventory = { nav.navigate(Routes.inventoryEdit(it)) },
                onCatalog = { nav.navigate(Routes.CATALOG) },
                onCatalogScan = { nav.navigate(Routes.CATALOG_SCAN) },
            )
        }
        composable(Routes.CATALOG) {
            CatalogListScreen(
                onBack = back,
                onScan = { nav.navigate(Routes.CATALOG_SCAN) },
                onItem = { nav.navigate(Routes.catalogItem(it)) },
                onAddManual = { nav.navigate(Routes.catalogItem()) },
            )
        }
        composable(Routes.CATALOG_SCAN) {
            CatalogScanScreen(onClose = back)
        }
        composable(
            Routes.CATALOG_ITEM,
            arguments = listOf(navArgument(Routes.ARG_ID) { type = NavType.StringType; nullable = true; defaultValue = null }),
        ) {
            CatalogItemScreen(onDone = back)
        }
        composable(Routes.INVENTORIES) {
            InventoryListScreen(
                onBack = back,
                onCreate = { nav.navigate(Routes.inventoryEdit()) },
                onEdit = { nav.navigate(Routes.inventoryEdit(it)) },
                onOpen = { nav.navigate(Routes.products(it)) },
                onOpenedAsActive = { nav.popBackStack(Routes.DASHBOARD, inclusive = false) },
            )
        }
        composable(
            Routes.INVENTORY_EDIT,
            arguments = listOf(navArgument(Routes.ARG_ID) { type = NavType.StringType; nullable = true; defaultValue = null }),
        ) {
            InventoryEditScreen(onDone = back)
        }
        composable(
            Routes.PRODUCTS,
            arguments = listOf(navArgument(Routes.ARG_INVENTORY) { type = NavType.StringType }),
        ) {
            ProductListScreen(
                onBack = back,
                onProduct = { nav.navigate(Routes.product(it)) },
                onScan = { nav.navigate(Routes.scan(it)) },
                onReport = { nav.navigate(Routes.report(it)) },
            )
        }
        composable(
            Routes.PRODUCT,
            arguments = listOf(navArgument(Routes.ARG_PRODUCT) { type = NavType.StringType }),
        ) {
            ProductDetailScreen(onBack = back)
        }
        composable(
            Routes.SCAN,
            arguments = listOf(
                navArgument(Routes.ARG_INVENTORY) { type = NavType.StringType },
                navArgument(Routes.ARG_CODE) { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) {
            ScanScreen(onClose = back)
        }
        composable(
            Routes.REPORT,
            arguments = listOf(navArgument(Routes.ARG_INVENTORY) { type = NavType.StringType }),
        ) {
            ReportScreen(onBack = back)
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(onBack = back, onReference = { nav.navigate(Routes.REFERENCE) })
        }
        composable(Routes.REFERENCE) {
            com.periscang20.app.ui.reference.ReferenceScreen(onBack = back)
        }
    }
}
