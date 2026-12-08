package com.periscang20.app.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.periscang20.app.domain.ExpiryStatusCalculator
import com.periscang20.app.ui.common.BigButton
import com.periscang20.app.ui.common.EmptyState
import com.periscang20.app.ui.common.Formats
import com.periscang20.app.ui.common.BrandHeader
import androidx.compose.ui.unit.sp
import com.periscang20.app.ui.common.LoadingBox
import com.periscang20.app.ui.common.StatTile
import com.periscang20.app.ui.common.StatusDot
import com.periscang20.app.ui.common.appViewModel
import com.periscang20.app.ui.theme.BrandColors
import androidx.compose.runtime.collectAsState
import com.periscang20.app.ui.common.appContainer

@Composable
fun DashboardScreen(
    onScan: (String) -> Unit,
    onScanCode: (String, String) -> Unit,
    onProducts: (String) -> Unit,
    onReport: (String) -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    onCreateInventory: () -> Unit,
    onEditInventory: (String) -> Unit,
    onCatalog: () -> Unit,
    onCatalogScan: () -> Unit,
) {
    val vm = appViewModel { c, _ -> DashboardViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    val today by appContainer().today.collectAsState()
    val catalogCount by vm.catalogCount.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val container = appContainer()
    val currentState by androidx.compose.runtime.rememberUpdatedState(state)
    // Un scan depuis le tableau de bord ouvre directement le contrôle de ce produit.
    LaunchedEffect(Unit) {
        container.scanner.scans.collect { input ->
            val inv = currentState.inventory
            when {
                inv == null -> android.widget.Toast.makeText(context, "Créez d'abord un inventaire pour contrôler les DLC.", android.widget.Toast.LENGTH_LONG).show()
                inv.isCompleted -> android.widget.Toast.makeText(context, "L'inventaire actif est terminé : rouvrez-le ou créez-en un.", android.widget.Toast.LENGTH_LONG).show()
                else -> onScanCode(inv.id, input.code)
            }
        }
    }

    Scaffold { padding ->
        if (state.loading) {
            LoadingBox(); return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                Row(Modifier.fillMaxWidth().widthIn(max = 640.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        BrandHeader(logoHeight = 40.dp, titleSize = 26.sp)
                        Text(
                            state.serviceName.ifBlank { "Contrôle des produits périssables" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "Paramètres") }
                }
            }

            val inv = state.inventory
            if (inv == null) {
                item {
                    EmptyState(
                        icon = Icons.Filled.Inventory2,
                        title = if (state.hasAnyInventory) "Aucun inventaire actif" else "Bienvenue dans PeriScanG20",
                        message = if (catalogCount == 0) {
                            "Étape 1 : constituez la base produits en scannant une fois les étiquettes des rayons.\n" +
                                "Étape 2 : créez un inventaire pour contrôler les DLC."
                        } else {
                            "Créez un inventaire et sa période de gestion pour commencer le contrôle des DLC."
                        },
                    )
                }
                item { CatalogCard(catalogCount, onCatalogScan, onCatalog, Modifier.widthIn(max = 640.dp)) }
                item {
                    BigButton(
                        "CRÉER UN INVENTAIRE", Icons.Filled.Add, onCreateInventory, Modifier.widthIn(max = 640.dp),
                        primary = catalogCount != 0,
                    )
                }
                if (state.hasAnyInventory) {
                    item { BigButton("HISTORIQUE DES INVENTAIRES", Icons.Filled.History, onHistory, Modifier.widthIn(max = 640.dp), primary = false) }
                }
                return@LazyColumn
            }

            item {
                Card(
                    Modifier.fillMaxWidth().widthIn(max = 640.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("INVENTAIRE ACTIF", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f))
                                Text(inv.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                            }
                            IconButton(onClick = { onEditInventory(inv.id) }) {
                                Icon(Icons.Filled.Edit, "Modifier l'inventaire", tint = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CalendarMonth, null, tint = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Période ${Formats.period(inv.periodStart, inv.periodEnd)}",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (inv.isCompleted) {
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Lock, null, tint = MaterialTheme.colorScheme.onPrimary)
                                Spacer(Modifier.width(8.dp))
                                Text("Inventaire terminé (lecture seule)", color = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                    }
                }
            }

            item {
                BigButton(
                    if (inv.isCompleted) "INVENTAIRE TERMINÉ" else "SCANNER UN PRODUIT",
                    Icons.Filled.DocumentScanner,
                    onClick = { onScan(inv.id) },
                    enabled = !inv.isCompleted,
                    height = 84.dp,
                    modifier = Modifier.widthIn(max = 640.dp),
                )
            }

            item {
                val s = state.stats
                Column(Modifier.fillMaxWidth().widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatTile("Produits scannés", s.total.toString(), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                        StatTile("DLC différentes", s.distinctDates.toString(), BrandColors.Grey, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatTile("Dépassées", s.expired.toString(), BrandColors.Red, Modifier.weight(1f))
                        StatTile("Aujourd'hui", s.today.toString(), BrandColors.Yellow, Modifier.weight(1f))
                        StatTile("Proches", s.soon.toString(), BrandColors.Orange, Modifier.weight(1f))
                    }
                }
            }

            item {
                Column(Modifier.fillMaxWidth().widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("LISTE DES PRODUITS", Icons.AutoMirrored.Filled.List, { onProducts(inv.id) }, primary = false)
                    BigButton("GÉNÉRER LE PDF", Icons.Filled.PictureAsPdf, { onReport(inv.id) }, primary = false)
                    BigButton("HISTORIQUE DES INVENTAIRES", Icons.Filled.History, onHistory, primary = false)
                    CatalogCard(catalogCount, onCatalogScan, onCatalog)
                }
            }

            if (state.stats.perDate.isNotEmpty()) {
                item {
                    Text(
                        "PRODUITS PAR DLC",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
                    )
                }
                items(state.stats.perDate, key = { it.first.toEpochDay() }) { (date, count) ->
                    val status = ExpiryStatusCalculator.status(date, today, state.nearDays)
                    Card(
                        modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp).heightIn(min = 52.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        onClick = { onProducts(inv.id) },
                    ) {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            StatusDot(status)
                            Spacer(Modifier.width(12.dp))
                            Text(Formats.date(date), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text(Formats.productsLower(count), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

/** Bloc « Base produits » : constitution initiale puis ajout d'étiquettes à tout moment. */
@Composable
private fun CatalogCard(count: Int, onScan: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = BrandColors.GreenPale),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.LibraryBooks, null, tint = BrandColors.GreenDark)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("BASE PRODUITS", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = BrandColors.GreenDark)
                    Text(
                        when {
                            count < 0 -> "…"
                            count == 0 -> "Vide : scannez les étiquettes des rayons"
                            else -> "$count produit(s) référencé(s)"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onScan,
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandColors.GreenDark),
                ) { Text(if (count == 0) "CONSTITUER LA BASE" else "AJOUTER DES ÉTIQUETTES", fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
                if (count > 0) {
                    OutlinedButton(onClick = onOpen, modifier = Modifier.heightIn(min = 52.dp)) { Text("VOIR") }
                }
            }
        }
    }
}
