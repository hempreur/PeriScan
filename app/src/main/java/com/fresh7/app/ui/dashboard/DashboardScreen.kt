package com.fresh7.app.ui.dashboard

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
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fresh7.app.domain.ExpiryStatusCalculator
import com.fresh7.app.ui.common.BigButton
import com.fresh7.app.ui.common.EmptyState
import com.fresh7.app.ui.common.Formats
import com.fresh7.app.ui.common.Fresh7Logo
import com.fresh7.app.ui.common.LoadingBox
import com.fresh7.app.ui.common.StatTile
import com.fresh7.app.ui.common.StatusDot
import com.fresh7.app.ui.common.fresh7ViewModel
import com.fresh7.app.ui.theme.Fresh7Colors
import androidx.compose.runtime.collectAsState
import com.fresh7.app.ui.common.appContainer

@Composable
fun DashboardScreen(
    onScan: (String) -> Unit,
    onProducts: (String) -> Unit,
    onReport: (String) -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    onCreateInventory: () -> Unit,
    onEditInventory: (String) -> Unit,
) {
    val vm = fresh7ViewModel { c, _ -> DashboardViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    val today by appContainer().today.collectAsState()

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
                    Fresh7Logo(size = 48.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("FRESH7", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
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
                        title = if (state.hasAnyInventory) "Aucun inventaire actif" else "Bienvenue dans FRESH7",
                        message = "Créez un inventaire et sa période de gestion pour commencer à scanner vos produits.",
                    )
                }
                item { BigButton("CRÉER UN INVENTAIRE", Icons.Filled.Add, onCreateInventory, Modifier.widthIn(max = 640.dp)) }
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
                        StatTile("DLC différentes", s.distinctDates.toString(), Fresh7Colors.Grey, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatTile("DLC dépassées", s.expired.toString(), Fresh7Colors.Red, Modifier.weight(1f))
                        StatTile("Aujourd'hui", s.today.toString(), Fresh7Colors.Yellow, Modifier.weight(1f))
                        StatTile("DLC proches (≤ ${state.nearDays} j)", s.soon.toString(), Fresh7Colors.Orange, Modifier.weight(1f))
                    }
                }
            }

            item {
                Column(Modifier.fillMaxWidth().widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("LISTE DES PRODUITS", Icons.AutoMirrored.Filled.List, { onProducts(inv.id) }, primary = false)
                    BigButton("GÉNÉRER LE PDF", Icons.Filled.PictureAsPdf, { onReport(inv.id) }, primary = false)
                    BigButton("HISTORIQUE DES INVENTAIRES", Icons.Filled.History, onHistory, primary = false)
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
