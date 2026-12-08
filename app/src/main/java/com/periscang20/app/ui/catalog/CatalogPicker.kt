package com.periscang20.app.ui.catalog

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.periscang20.app.domain.model.CatalogItem
import com.periscang20.app.ocr.LabelAnalyzer

/** Filtre la base produits par nom ou rayon (sans tenir compte des accents ni de la casse). */
fun filterCatalog(items: List<CatalogItem>, query: String): List<CatalogItem> {
    val q = LabelAnalyzer.normalize(query.trim())
    if (q.isEmpty()) return items
    val words = q.split(' ').filter { it.isNotBlank() }
    return items.filter { item ->
        val hay = LabelAnalyzer.normalize(item.name + " " + item.shelf.orEmpty() + " " + item.barcode.orEmpty() + " " + item.internalCode.orEmpty())
        words.all { hay.contains(it) }
    }
}

/** Sélecteur de produit dans la base (recherche instantanée). */
@Composable
fun CatalogPickerDialog(items: List<CatalogItem>, onPick: (CatalogItem) -> Unit, onDismiss: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(items, query) { filterCatalog(items, query) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choisir dans la base produits") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    placeholder = { Text("Nom ou rayon…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (items.isEmpty()) {
                    Text(
                        "La base produits est vide. Utilisez « Constituer la base » pour scanner les étiquettes des rayons.",
                        modifier = Modifier.padding(top = 12.dp),
                    )
                } else if (filtered.isEmpty()) {
                    Text("Aucun produit ne correspond.", modifier = Modifier.padding(top = 12.dp))
                }
                LazyColumn(Modifier.heightIn(max = 380.dp).padding(top = 8.dp)) {
                    items(filtered, key = { it.id }) { item ->
                        Column(
                            Modifier.fillMaxWidth().clickable { onPick(item) }.heightIn(min = 52.dp).padding(vertical = 8.dp),
                        ) {
                            Text(item.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                listOfNotNull(item.shelf?.let { "Rayon $it" }, item.defaultDateType.label).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
    )
}
