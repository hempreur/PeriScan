package com.periscang20.app.ui.inventory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.periscang20.app.ui.common.ConfirmDialog
import com.periscang20.app.ui.common.EmptyState
import com.periscang20.app.ui.common.Formats
import com.periscang20.app.ui.common.AppTopBar
import com.periscang20.app.ui.common.LoadingBox
import com.periscang20.app.ui.common.appViewModel
import com.periscang20.app.ui.theme.BrandColors

@Composable
fun InventoryListScreen(
    onBack: () -> Unit,
    onCreate: () -> Unit,
    onEdit: (String) -> Unit,
    onOpen: (String) -> Unit,
    onOpenedAsActive: () -> Unit,
) {
    val vm = appViewModel { c, _ -> InventoryListViewModel(c) }
    val s by vm.state.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    var confirmDelete by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmComplete by rememberSaveable { mutableStateOf<String?>(null) }
    var showArchived by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.messages.collect { snack.showSnackbar(it) } }

    Scaffold(
        topBar = { AppTopBar("Historique des inventaires", onBack = onBack) },
        snackbarHost = { SnackbarHost(snack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = onCreate, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Nouvel inventaire") })
        },
    ) { padding ->
        if (s.loading) { LoadingBox(); return@Scaffold }
        val rows = if (showArchived) s.archived else s.current
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                Row(Modifier.fillMaxWidth().widthIn(max = 640.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !showArchived, onClick = { showArchived = false }, label = { Text("Inventaires (${s.current.size})", maxLines = 1) },
                        leadingIcon = { Icon(Icons.Filled.History, null) })
                    FilterChip(selected = showArchived, onClick = { showArchived = true }, label = { Text("Archivés (${s.archived.size})", maxLines = 1) },
                        leadingIcon = { Icon(Icons.Filled.Archive, null) })
                }
            }
            if (rows.isEmpty()) {
                item {
                    EmptyState(
                        Icons.Filled.History,
                        if (showArchived) "Aucun inventaire archivé" else "Aucun inventaire",
                        if (showArchived) "Les inventaires archivés restent consultables ici." else "Créez votre premier inventaire.",
                    )
                }
            }
            items(rows, key = { it.inventory.id }) { row ->
                InventoryCard(
                    row = row,
                    onOpen = { onOpen(row.inventory.id) },
                    onActivate = { vm.setActive(row.inventory.id); onOpenedAsActive() },
                    onEdit = { onEdit(row.inventory.id) },
                    onComplete = { confirmComplete = row.inventory.id },
                    onReopen = { vm.reopen(row.inventory.id) },
                    onArchive = { vm.archive(row.inventory.id, !row.inventory.archived) },
                    onDelete = { confirmDelete = row.inventory.id },
                )
            }
        }
    }

    confirmDelete?.let { id ->
        val name = (s.current + s.archived).firstOrNull { it.inventory.id == id }
        ConfirmDialog(
            title = "Supprimer l'inventaire ?",
            message = "« ${name?.inventory?.name} » et ses ${name?.productCount ?: 0} produit(s) seront définitivement supprimés, photos comprises. Cette action est irréversible.",
            confirmLabel = "Supprimer",
            destructive = true,
            onConfirm = { vm.delete(id); confirmDelete = null },
            onDismiss = { confirmDelete = null },
        )
    }
    confirmComplete?.let { id ->
        ConfirmDialog(
            title = "Terminer l'inventaire ?",
            message = "L'inventaire passera en lecture seule pour éviter toute modification accidentelle. Vous pourrez le rouvrir explicitement.",
            confirmLabel = "Terminer",
            onConfirm = { vm.complete(id); confirmComplete = null },
            onDismiss = { confirmComplete = null },
        )
    }
}

@Composable
private fun InventoryCard(
    row: InventoryRow,
    onOpen: () -> Unit,
    onActivate: () -> Unit,
    onEdit: () -> Unit,
    onComplete: () -> Unit,
    onReopen: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    val inv = row.inventory
    var menu by remember { mutableStateOf(false) }
    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (row.isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(inv.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Période ${Formats.period(inv.periodStart, inv.periodEnd)}", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "${Formats.productsLower(row.productCount)} · créé le ${Formats.dateTime(inv.createdAt)} · modifié le ${Formats.dateTime(inv.updatedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            inv.archived -> "ARCHIVÉ"
                            inv.isCompleted -> "TERMINÉ"
                            else -> "EN COURS"
                        },
                        color = if (inv.isCompleted || inv.archived) BrandColors.Grey else BrandColors.GreenDark,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelMedium,
                    )
                    if (row.isActive) {
                        Spacer(Modifier.width(8.dp))
                        Text("• ACTIF", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Actions") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Consulter les produits") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.List, null) },
                    onClick = { menu = false; onOpen() })
                if (!inv.archived) {
                    DropdownMenuItem(text = { Text("Définir comme inventaire actif") }, leadingIcon = { Icon(Icons.Filled.PlayArrow, null) },
                        onClick = { menu = false; onActivate() })
                }
                DropdownMenuItem(text = { Text("Renommer / modifier la période") }, leadingIcon = { Icon(Icons.Filled.Edit, null) },
                    onClick = { menu = false; onEdit() })
                if (inv.isCompleted) {
                    DropdownMenuItem(text = { Text("Rouvrir l'inventaire") }, leadingIcon = { Icon(Icons.Filled.LockOpen, null) },
                        onClick = { menu = false; onReopen() })
                } else {
                    DropdownMenuItem(text = { Text("Terminer l'inventaire") }, leadingIcon = { Icon(Icons.Filled.CheckCircle, null) },
                        onClick = { menu = false; onComplete() })
                }
                DropdownMenuItem(
                    text = { Text(if (inv.archived) "Désarchiver" else "Archiver") },
                    leadingIcon = { Icon(if (inv.archived) Icons.Filled.Unarchive else Icons.Filled.Archive, null) },
                    onClick = { menu = false; onArchive() },
                )
                DropdownMenuItem(
                    text = { Text("Supprimer…", color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                    onClick = { menu = false; onDelete() },
                )
            }
        }
    }
}
