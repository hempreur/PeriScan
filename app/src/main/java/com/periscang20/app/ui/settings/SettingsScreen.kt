package com.periscang20.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.periscang20.app.BuildConfig
import com.periscang20.app.backup.ImportMode
import com.periscang20.app.data.settings.ThemeMode
import com.periscang20.app.ui.common.ConfirmDialog
import com.periscang20.app.ui.common.Formats
import com.periscang20.app.ui.common.BrandHeader
import androidx.compose.ui.unit.sp
import com.periscang20.app.ui.common.AppTopBar
import com.periscang20.app.ui.common.appViewModel

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val vm = appViewModel { c, _ -> SettingsViewModel(c) }
    val s by vm.settings.collectAsStateWithLifecycle()
    val b by vm.backup.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snack = remember { SnackbarHostState() }
    var serviceName by rememberSaveable(s.serviceName) { mutableStateOf(s.serviceName) }
    var includePhotos by rememberSaveable { mutableStateOf(true) }
    var confirmReplace by rememberSaveable { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.export(context.contentResolver, uri, includePhotos)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.inspect(context.contentResolver, uri)
    }

    LaunchedEffect(b.message) { b.message?.let { snack.showSnackbar(it); vm.consumeMessage() } }

    Scaffold(topBar = { AppTopBar("Paramètres", onBack = onBack) }, snackbarHost = { SnackbarHost(snack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val w = Modifier.fillMaxWidth().widthIn(max = 720.dp)

            Row(w, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    BrandHeader(logoHeight = 40.dp, titleSize = 26.sp)
                    Text("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · données stockées uniquement sur ce téléphone",
                        style = MaterialTheme.typography.bodySmall)
                }
            }

            Section("Service", w) {
                OutlinedTextField(
                    serviceName, { serviceName = it.take(60) },
                    label = { Text("Nom de l'utilisateur ou du service") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text("Affiché sur le tableau de bord et dans les rapports PDF.") },
                )
                if (serviceName != s.serviceName) {
                    TextButton(onClick = { vm.setServiceName(serviceName) }) { Text("Enregistrer le nom") }
                }
            }

            Section("Alertes DLC", w) {
                Text("Une DLC est « proche » si elle arrive dans les ${s.nearDays} prochain(s) jour(s).")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2, 3, 5, 7).forEach { d ->
                        FilterChip(selected = s.nearDays == d, onClick = { vm.setNearDays(d) }, label = { Text("$d j", maxLines = 1) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { vm.setNearDays(s.nearDays - 1) }, enabled = s.nearDays > 0) { Text("−") }
                    Text("${s.nearDays} jour(s)", fontWeight = FontWeight.Bold)
                    TextButton(onClick = { vm.setNearDays(s.nearDays + 1) }, enabled = s.nearDays < 60) { Text("+") }
                }
            }

            Section("Scan", w) {
                SwitchRow("Mode scan rapide par défaut", "Après validation, la caméra se rouvre pour le produit suivant.", s.rapidScan, vm::setRapidScan)
                SwitchRow("Détection automatique", "Capture automatique quand une DLC est lue de façon stable.", s.autoDetect, vm::setAutoDetect)
                SwitchRow("Enregistrer les photos des étiquettes", "Stockées localement, utiles pour vérifier une DLC.", s.savePhotos, vm::setSavePhotos)
                SwitchRow("Proposer l'ajout à la base produits", "Lors d'un contrôle, un produit non reconnu peut être ajouté à la base.", s.offerAddToCatalog, vm::setOfferAddToCatalog)
                SwitchRow("Bouton « Reprendre la dernière DLC »", "Réutiliser en un geste la DLC du dernier produit scanné.", s.reuseLastDlc, vm::setReuseLastDlc)
            }

            Section("Affichage", w) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ThemeMode.entries.forEach { m ->
                        FilterChip(selected = s.themeMode == m, onClick = { vm.setTheme(m) }, label = { Text(m.label) })
                    }
                }
                SwitchRow("Grands caractères", "Agrandit les textes de l'application.", s.largeText, vm::setLargeText)
            }

            Section("Sauvegarde et restauration", w) {
                Text(
                    "Exportez la base produits et tous les inventaires dans un fichier .zip (JSON + photos) pour les conserver ou les transférer vers un autre téléphone. " +
                        "Les sauvegardes ne sont jamais supprimées automatiquement.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(includePhotos, { includePhotos = it })
                    Text("Inclure les photos")
                }
                if (b.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { exportLauncher.launch("PeriScanG20_sauvegarde_${Formats.fileStamp()}.zip") },
                        enabled = !b.busy, modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    ) { Icon(Icons.Filled.Backup, null); Text("  Exporter") }
                    FilledTonalButton(
                        onClick = { importLauncher.launch(arrayOf("application/zip", "application/json", "application/octet-stream", "*/*")) },
                        enabled = !b.busy, modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    ) { Icon(Icons.Filled.Restore, null); Text("  Importer") }
                }
            }
        }
    }

    b.preview?.let { p ->
        AlertDialog(
            onDismissRequest = vm::cancelImport,
            title = { Text(if (p.isValid) "Importer cette sauvegarde ?" else "Sauvegarde invalide") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (p.isValid) {
                        Text("${p.inventoryCount} inventaire(s), ${p.productCount} produit(s), ${p.catalogCount} fiche(s) de la base produits, ${p.photoCount} photo(s).")
                        if (p.file.exportedAt.isNotBlank()) Text("Créée le ${p.file.exportedAt.take(16).replace('T', ' ')} (UTC).", style = MaterialTheme.typography.bodySmall)
                        if (p.conflictingInventoryIds.isNotEmpty()) {
                            Text("${p.conflictingInventoryIds.size} inventaire(s) existent déjà sur ce téléphone : ils seront ignorés en cas de fusion.", fontWeight = FontWeight.SemiBold)
                        }
                        Text("FUSIONNER ajoute les inventaires absents. REMPLACER efface toutes les données actuelles.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        p.errors.take(12).forEach { Text("• $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                        if (p.errors.size > 12) Text("… et ${p.errors.size - 12} autre(s) erreur(s).")
                        Text("Aucune donnée n'a été modifiée.")
                    }
                    p.warnings.take(6).forEach { Text("⚠ $it", style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                if (p.isValid) {
                    Row {
                        TextButton(onClick = { confirmReplace = true }) { Text("Remplacer", color = MaterialTheme.colorScheme.error) }
                        TextButton(onClick = { vm.apply(ImportMode.MERGE) }) { Text("Fusionner", fontWeight = FontWeight.Bold) }
                    }
                }
            },
            dismissButton = { TextButton(onClick = vm::cancelImport) { Text(if (p.isValid) "Annuler" else "Fermer") } },
        )
    }
    if (confirmReplace) {
        ConfirmDialog(
            title = "Remplacer toutes les données ?",
            message = "Tous les inventaires et produits actuels de ce téléphone seront remplacés par le contenu de la sauvegarde. Pensez à exporter une sauvegarde avant si nécessaire.",
            confirmLabel = "Remplacer",
            destructive = true,
            onConfirm = { confirmReplace = false; vm.apply(ImportMode.REPLACE) },
            onDismiss = { confirmReplace = false },
        )
    }
}

@Composable
private fun Section(title: String, modifier: Modifier, content: @Composable () -> Unit) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title.uppercase(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            HorizontalDivider()
            content()
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onChange)
    }
}
