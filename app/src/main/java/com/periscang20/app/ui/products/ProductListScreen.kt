package com.periscang20.app.ui.products

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.periscang20.app.domain.model.ExpiryStatus
import com.periscang20.app.domain.model.Handling
import com.periscang20.app.ui.common.ConfirmDialog
import com.periscang20.app.ui.common.EmptyState
import com.periscang20.app.ui.common.Formats
import com.periscang20.app.ui.common.AppTopBar
import com.periscang20.app.ui.common.LoadingBox
import com.periscang20.app.ui.common.StatusBadge
import com.periscang20.app.ui.common.StatusDot
import com.periscang20.app.ui.common.appViewModel
import com.periscang20.app.ui.theme.BrandColors
import kotlinx.coroutines.launch

@Composable
fun ProductListScreen(
    onBack: () -> Unit,
    onProduct: (String) -> Unit,
    onScan: (String) -> Unit,
    onReport: (String) -> Unit,
) {
    val vm = appViewModel { c, h -> ProductListViewModel(c, h) }
    val s by vm.state.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var pendingDelete by remember { mutableStateOf<ProductItem?>(null) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var dateMenu by remember { mutableStateOf(false) }

    val container = com.periscang20.app.ui.common.appContainer()
    LaunchedEffect(Unit) { container.scanner.scans.collect { vm.setQuery(it.code) } }
    LaunchedEffect(Unit) {
        vm.messages.collect { msg ->
            when (msg) {
                is UiMessage.Deleted -> scope.launch {
                    val r = snack.showSnackbar(
                        "« ${msg.product.name} » supprimé.", actionLabel = "ANNULER", duration = SnackbarDuration.Long,
                    )
                    if (r == SnackbarResult.ActionPerformed) vm.undoDelete(msg.product) else vm.finalizeDelete(msg.product)
                }
                is UiMessage.Error -> scope.launch { snack.showSnackbar(msg.text) }
            }
        }
    }

    val inv = s.inventory
    Scaffold(
        topBar = {
            AppTopBar(
                title = "Produits",
                subtitle = inv?.let { "${it.name} · ${Formats.productsLower(s.totalCount)}" },
                onBack = onBack,
                actions = {
                    IconButton(onClick = { showFilters = !showFilters }) { Icon(Icons.Filled.FilterList, "Filtres") }
                    if (inv != null) IconButton(onClick = { onReport(inv.id) }) { Icon(Icons.Filled.PictureAsPdf, "Générer le PDF") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
        floatingActionButton = {
            if (inv != null && !inv.isCompleted) {
                ExtendedFloatingActionButton(
                    onClick = { onScan(inv.id) },
                    icon = { Icon(Icons.Filled.DocumentScanner, null) },
                    text = { Text("SCANNER", fontWeight = FontWeight.Bold) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }
        },
    ) { padding ->
        if (s.loading) { LoadingBox(); return@Scaffold }
        if (inv == null) {
            EmptyState(Icons.Filled.Inventory2, "Inventaire introuvable", "Cet inventaire a peut-être été supprimé.")
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                OutlinedTextField(
                    value = s.filters.query,
                    onValueChange = vm::setQuery,
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    trailingIcon = {
                        if (s.filters.query.isNotEmpty()) IconButton(onClick = { vm.setQuery("") }) { Icon(Icons.Filled.Clear, "Effacer") }
                    },
                    placeholder = { Text("Rechercher par nom…") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
                )
            }
            if (showFilters || s.filters.active) {
                item {
                    Column(Modifier.fillMaxWidth().widthIn(max = 720.dp).padding(top = 6.dp)) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ExpiryStatus.entries.forEach { st ->
                                FilterChip(
                                    selected = st in s.filters.statuses,
                                    onClick = { vm.toggleStatus(st) },
                                    label = { Text(st.label) },
                                    leadingIcon = { StatusDot(st, 10.dp) },
                                )
                            }
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                FilterChip(
                                    selected = s.filters.date != null,
                                    onClick = { dateMenu = true },
                                    label = { Text(s.filters.date?.let { "DLC ${Formats.date(it)}" } ?: "Filtrer par DLC") },
                                )
                                DropdownMenu(expanded = dateMenu, onDismissRequest = { dateMenu = false }) {
                                    DropdownMenuItem(text = { Text("Toutes les dates") }, onClick = { vm.setDate(null); dateMenu = false })
                                    s.availableDates.forEach { d ->
                                        DropdownMenuItem(text = { Text(Formats.date(d)) }, onClick = { vm.setDate(d); dateMenu = false })
                                    }
                                }
                            }
                            Handling.entries.forEach { h ->
                                FilterChip(
                                    selected = s.filters.handling == h,
                                    onClick = { vm.setHandling(if (s.filters.handling == h) null else h) },
                                    label = { Text(h.label) },
                                )
                            }
                            if (s.filters.active) TextButton(onClick = vm::clearFilters) { Text("Réinitialiser") }
                        }
                        if (s.filters.active) {
                            Text(
                                "${s.shownCount} sur ${s.totalCount} produit(s) affiché(s)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (s.groups.isEmpty()) {
                item {
                    EmptyState(
                        Icons.Filled.Inventory2,
                        if (s.totalCount == 0) "Aucun produit" else "Aucun résultat",
                        if (s.totalCount == 0) "Scannez votre premier produit pour remplir cet inventaire." else "Aucun produit ne correspond aux filtres.",
                    )
                }
            }
            s.groups.forEach { (date, items) ->
                item(key = "h_${date.toEpochDay()}") {
                    val st = items.first().status
                    val outside = !inv.contains(date)
                    Row(
                        Modifier.fillMaxWidth().widthIn(max = 720.dp).padding(top = 14.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusDot(st, 14.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${Formats.longUpper(date)} – ${Formats.products(items.size)}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.weight(1f),
                        )
                        if (outside) Text("Hors période", color = BrandColors.Orange, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
                items(items, key = { it.product.id }) { item ->
                    ProductRow(
                        item = item,
                        canDelete = !inv.isCompleted,
                        onClick = { onProduct(item.product.id) },
                        onDelete = { pendingDelete = item },
                    )
                }
            }
        }
    }

    pendingDelete?.let { item ->
        ConfirmDialog(
            title = "Supprimer ce produit ?",
            message = "« ${item.product.name} » (DLC ${Formats.date(item.product.expiryDate)}, scan n°${item.product.scanOrder}) sera supprimé. Vous pourrez annuler juste après.",
            confirmLabel = "Supprimer",
            destructive = true,
            onConfirm = { vm.delete(item.product); pendingDelete = null },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
private fun ProductRow(item: ProductItem, canDelete: Boolean, onClick: () -> Unit, onDelete: () -> Unit) {
    val p = item.product
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp).padding(vertical = 3.dp),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(Modifier.height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
            Spacer(
                Modifier.width(6.dp).fillMaxHeight()
                    .background(BrandColors.status(item.status), RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp)),
            )
            Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(p.name.ifBlank { "(sans nom)" }, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                listOfNotNull(p.shelf?.let { "Rayon $it" }, p.priceCents?.let { com.periscang20.app.ui.common.Prices.format(it) })
                    .takeIf { it.isNotEmpty() }
                    ?.let { Text(it.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusBadge(item.status, compact = true)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Scan n°${p.scanOrder} · ${Formats.dateTime(p.scannedAt)}" + if (p.handling != Handling.TO_CHECK) " · ${p.handling.label}" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (canDelete) IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Supprimer", tint = MaterialTheme.colorScheme.error) }
        }
    }
}
