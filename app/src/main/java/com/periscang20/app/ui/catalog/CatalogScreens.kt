package com.periscang20.app.ui.catalog

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TableChart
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.periscang20.app.domain.model.DateType
import com.periscang20.app.ui.common.AppTopBar
import com.periscang20.app.ui.common.BigButton
import com.periscang20.app.ui.common.ConfirmDialog
import com.periscang20.app.ui.common.EmptyState
import com.periscang20.app.ui.common.Formats
import com.periscang20.app.ui.common.LoadingBox
import com.periscang20.app.ui.common.appViewModel
import com.periscang20.app.ui.products.rememberImage
import com.periscang20.app.ui.theme.BrandColors

@Composable
fun CatalogListScreen(
    onBack: () -> Unit,
    onScan: () -> Unit,
    onItem: (String) -> Unit,
    onAddManual: () -> Unit,
) {
    val vm = appViewModel { c, _ -> CatalogListViewModel(c) }
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snack = remember { SnackbarHostState() }
    var menu by remember { mutableStateOf(false) }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) vm.exportCsv(context.contentResolver, uri)
    }
    LaunchedEffect(Unit) { vm.messages.collect { snack.showSnackbar(it) } }
    val container = com.periscang20.app.ui.common.appContainer()
    LaunchedEffect(Unit) { container.scanner.scans.collect { vm.setQuery(it.code) } }

    Scaffold(
        topBar = {
            AppTopBar(
                "Base produits",
                subtitle = "${s.total} fiche(s) · ${s.groups.count { it.first != CatalogListViewModel.NO_SHELF }} rayon(s)",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Plus d'actions") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Ajouter un produit manuellement") }, leadingIcon = { Icon(Icons.Filled.Add, null) },
                            onClick = { menu = false; onAddManual() })
                        DropdownMenuItem(text = { Text("Exporter la base (CSV)") }, leadingIcon = { Icon(Icons.Filled.TableChart, null) },
                            onClick = { menu = false; csv.launch("PeriScanG20_base_produits_${Formats.fileStamp()}.csv") })
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onScan,
                icon = { Icon(Icons.Filled.DocumentScanner, null) },
                text = { Text("SCANNER DES ÉTIQUETTES", fontWeight = FontWeight.Bold) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { padding ->
        if (s.loading) { LoadingBox(); return@Scaffold }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                OutlinedTextField(
                    value = s.query, onValueChange = vm::setQuery,
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    trailingIcon = { if (s.query.isNotEmpty()) IconButton(onClick = { vm.setQuery("") }) { Icon(Icons.Filled.Clear, "Effacer") } },
                    placeholder = { Text("Rechercher un produit ou un rayon…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
                )
            }
            if (s.total == 0) {
                item {
                    EmptyState(
                        Icons.Filled.Inventory2,
                        "La base produits est vide",
                        "Passez dans les rayons et scannez une fois chaque étiquette de produit périssable. " +
                            "Les produits seront ensuite reconnus automatiquement lors des contrôles de DLC.",
                    )
                }
            } else if (s.groups.isEmpty()) {
                item { EmptyState(Icons.Filled.Search, "Aucun résultat", "Aucune fiche ne correspond à la recherche.") }
            }
            s.groups.forEach { (shelf, items) ->
                item(key = "h_$shelf") {
                    Text(
                        "${shelf.uppercase()} – ${items.size}",
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp).padding(top = 14.dp, bottom = 6.dp),
                    )
                }
                items(items, key = { it.id }) { item ->
                    Card(
                        onClick = { onItem(item.id) },
                        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp).padding(vertical = 3.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(item.name, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(
                                    item.priceCents?.let { com.periscang20.app.ui.common.Prices.format(it) },
                                    item.barcode,
                                    item.internalCode?.let { "Code $it" },
                                    "${item.timesScanned} contrôle(s)",
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CatalogItemScreen(onDone: () -> Unit) {
    val vm = appViewModel { c, h -> CatalogItemViewModel(c, h) }
    val s by vm.state.collectAsStateWithLifecycle()
    val shelves by vm.shelves.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(s.done) { if (s.done) onDone() }
    LaunchedEffect(s.message) { s.message?.let { snack.showSnackbar(it) } }

    Scaffold(
        topBar = {
            AppTopBar(
                if (s.isNew) "Nouveau produit" else "Fiche produit",
                subtitle = s.item?.let { "Créée le ${Formats.dateTime(it.createdAt)} · ${it.timesScanned} scan(s)" },
                onBack = onDone,
                actions = { if (s.item != null) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Supprimer") } },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { padding ->
        if (s.loading) { LoadingBox(); return@Scaffold }
        val w = Modifier.fillMaxWidth().widthIn(max = 720.dp)
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            s.photoFile?.let { f ->
                rememberImage(f, 1024)?.let { img ->
                    Image(img, "Étiquette de référence", contentScale = ContentScale.Crop, modifier = w.heightIn(max = 200.dp).clip(RoundedCornerShape(14.dp)))
                }
            }
            OutlinedTextField(
                s.name, vm::setName, label = { Text("Nom du produit") }, singleLine = true, modifier = w,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            Row(w, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    s.priceText, vm::setPrice, label = { Text("Prix (€)") }, singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                )
                OutlinedTextField(
                    s.internalCode, vm::setInternalCode, label = { Text("Code ident.") }, singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                )
            }
            OutlinedTextField(
                s.barcode, vm::setBarcode, label = { Text("Code-barres") }, singleLine = true, modifier = w,
                keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
            )
            OutlinedTextField(
                s.shelf, vm::setShelf, label = { Text("Rayon") }, singleLine = true, modifier = w,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            if (shelves.isNotEmpty()) {
                Row(w.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    shelves.forEach { sh -> FilterChip(selected = s.shelf == sh, onClick = { vm.setShelf(sh) }, label = { Text(sh) }) }
                }
            }
            Text("Date habituellement indiquée", style = MaterialTheme.typography.labelLarge, modifier = w)
            Row(w, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(DateType.DLC, DateType.DDM).forEach { t ->
                    FilterChip(selected = s.dateType == t, onClick = { vm.setDateType(t) }, label = { Text(t.label) })
                }
            }
            OutlinedTextField(
                s.ocrText, vm::setOcr, label = { Text("Texte de l'étiquette (reconnaissance)") }, minLines = 3, modifier = w,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                supportingText = { Text("Plus ce texte est proche de l'étiquette réelle, meilleure est la reconnaissance.") },
            )
            BigButton("ENREGISTRER", Icons.Filled.Check, vm::save, enabled = !s.saving && s.name.isNotBlank(), modifier = w)
            if (s.item != null) {
                Text(
                    "Les produits déjà scannés conservent leur nom si cette fiche est supprimée.",
                    style = MaterialTheme.typography.bodySmall, color = BrandColors.Grey, modifier = w,
                )
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Supprimer cette fiche ?",
            message = "« ${s.name} » sera retiré de la base produits. Les contrôles de DLC déjà enregistrés ne sont pas modifiés.",
            confirmLabel = "Supprimer",
            destructive = true,
            onConfirm = { confirmDelete = false; vm.delete() },
            onDismiss = { confirmDelete = false },
        )
    }
}
