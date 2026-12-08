package com.periscang20.app.ui.reference

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.periscang20.app.reference.ColumnRole
import com.periscang20.app.reference.ReferenceSource
import com.periscang20.app.ui.common.AppTopBar
import com.periscang20.app.ui.common.ConfirmDialog
import com.periscang20.app.ui.common.Formats
import com.periscang20.app.ui.common.appViewModel
import java.time.Instant

/**
 * Bases de référence : pack Open Food Facts (France, produits frais), recherche en ligne,
 * import de fichiers du magasin ou GS1. Les doublons sont écartés par code-barres.
 */
@Composable
fun ReferenceScreen(onBack: () -> Unit) {
    val vm = appViewModel { c, _ -> ReferenceViewModel(c) }
    val s by vm.state.collectAsStateWithLifecycle()
    val sources by vm.sources.collectAsStateWithLifecycle()
    val total by vm.total.collectAsStateWithLifecycle()
    val online by vm.onlineLookup.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snack = remember { SnackbarHostState() }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "fichier"
            vm.openFile(context.contentResolver, uri, name)
        }
    }
    LaunchedEffect(s.message) { s.message?.let { snack.showSnackbar(it); vm.consumeMessage() } }

    Scaffold(
        topBar = { AppTopBar("Bases de référence", subtitle = "$total produit(s) de référence", onBack = onBack) },
        snackbarHost = { SnackbarHost(snack) },
    ) { padding ->
        val w = Modifier.fillMaxWidth().widthIn(max = 720.dp)
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "Quand un code-barres n'est pas encore dans la base produits, PeriScan propose son nom à partir de ces bases. " +
                    "Un même code-barres n'est gardé qu'une fois : données du magasin, puis fichier GS1, puis Open Food Facts.",
                style = MaterialTheme.typography.bodyMedium, modifier = w,
            )
            if (s.busy) {
                Card(modifier = w) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(s.progress ?: "Traitement…", fontWeight = FontWeight.SemiBold)
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        TextButton(onClick = { vm.cancel() }) { Text("Annuler") }
                    }
                }
            }

            SectionCard("Tester un code-barres", w) {
                var input by remember { mutableStateOf("") }
                Text("Scannez une étiquette avec la gâchette ou saisissez le code : PeriScan indique où il le trouve.",
                    style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.OutlinedTextField(
                        value = input, onValueChange = { input = it.take(40) }, singleLine = true,
                        label = { Text("Code-barres") }, modifier = Modifier.weight(1f),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                    )
                    Button(onClick = { vm.testCode(input) }, enabled = input.isNotBlank()) { Text("Tester") }
                }
                s.test?.let { t ->
                    t.lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    if (t.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }

            SectionCard("Open Food Facts – France – produits frais", w) {
                val off = sources.firstOrNull { it.source == ReferenceSource.OPEN_FOOD_FACTS.name }
                Text(
                    if (off == null) "Pas encore téléchargé. Le pack (produits vendus en France, catégories périssables, " +
                        "sans doublon) est mis à jour chaque mois. Connexion Wi-Fi conseillée."
                    else "${off.count} produits · version du ${off.version} · chargé le ${Formats.dateTime(Instant.ofEpochMilli(off.importedAt))}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(onClick = vm::downloadOpenFoodFacts, enabled = !s.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Icon(Icons.Filled.CloudDownload, null); Spacer(Modifier.width(8.dp))
                    Text(if (off == null) "TÉLÉCHARGER LE PACK" else "METTRE À JOUR", fontWeight = FontWeight.Bold)
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Recherche en ligne", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Si un code est introuvable sur le téléphone et qu'une connexion est disponible, interroge Open Food Facts.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = online, onCheckedChange = { vm.setOnlineLookup(it) })
                }
                Text(
                    "Données Open Food Facts sous licence ODbL 1.0 – © contributeurs Open Food Facts (openfoodfacts.org).",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard("Importer un fichier (magasin, GS1, autre)", w) {
                Text(
                    "Fichier CSV exporté de la caisse, de la centrale ou d'Excel (« Enregistrer sous → CSV »). " +
                        "Les colonnes (code-barres, libellé, prix, code article, rayon…) sont reconnues automatiquement. " +
                        "Les données du magasin créent ou complètent aussi les fiches de la base produits.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(
                    onClick = { picker.launch(arrayOf("text/*", "text/csv", "text/comma-separated-values", "application/vnd.ms-excel", "*/*")) },
                    enabled = !s.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) { Icon(Icons.Filled.UploadFile, null); Spacer(Modifier.width(8.dp)); Text("Choisir un fichier CSV") }
            }

            if (sources.isNotEmpty()) {
                SectionCard("Sources chargées", w) {
                    sources.forEach { src ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(src.label, fontWeight = FontWeight.SemiBold)
                                Text("${src.count} produits · ${src.version}", style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { confirmDelete = src.source }, enabled = !s.busy) {
                                Icon(Icons.Filled.Delete, "Supprimer ${src.label}", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    s.pending?.let { p -> MappingDialog(p, vm) }
    confirmDelete?.let { src ->
        ConfirmDialog(
            title = "Supprimer cette source ?",
            message = "Les produits de référence de cette source seront retirés. La base produits du magasin et les contrôles ne sont pas modifiés.",
            confirmLabel = "Supprimer",
            destructive = true,
            onConfirm = { vm.deleteSource(src); confirmDelete = null },
            onDismiss = { confirmDelete = null },
        )
    }
}

@Composable
private fun SectionCard(title: String, modifier: Modifier, content: @Composable () -> Unit) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title.uppercase(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

/** Vérification des colonnes reconnues avant l'import. */
@Composable
private fun MappingDialog(p: PendingImport, vm: ReferenceViewModel) {
    AlertDialog(
        onDismissRequest = vm::dismissImport,
        title = { Text("Importer « ${p.fileName} »") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${p.table.rows.size} lignes · séparateur « ${if (p.table.delimiter == '\t') "tabulation" else p.table.delimiter} » · ${p.table.charset}",
                    style = MaterialTheme.typography.bodySmall)
                Text("Type de données", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FileKind.entries.forEach { k -> FilterChip(selected = p.kind == k, onClick = { vm.setKind(k) }, label = { Text(k.label) }) }
                }
                Text("Colonnes", style = MaterialTheme.typography.labelLarge)
                p.table.header.forEachIndexed { i, h ->
                    val example = p.table.rows.firstOrNull()?.getOrNull(i).orEmpty()
                    ColumnRow(h, example, p.mapping[i]) { vm.setRole(i, it) }
                }
            }
        },
        confirmButton = { TextButton(onClick = vm::runImport) { Text("Importer", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = vm::dismissImport) { Text("Annuler") } },
    )
}

@Composable
private fun ColumnRow(header: String, example: String, role: ColumnRole, onRole: (ColumnRole) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(header.ifBlank { "(sans titre)" }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(example, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column {
            OutlinedButton(onClick = { open = true }) {
                Text(role.label, maxLines = 1, color = if (role == ColumnRole.IGNORE) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                ColumnRole.entries.forEach { r -> DropdownMenuItem(text = { Text(r.label) }, onClick = { onRole(r); open = false }) }
            }
        }
    }
}
