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
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import com.periscang20.app.ui.theme.BrandColors
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MenuAnchorType
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onReference: () -> Unit = {}) {
    val vm = appViewModel { c, _ -> SettingsViewModel(c) }
    val s by vm.settings.collectAsStateWithLifecycle()
    val b by vm.backup.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snack = remember { SnackbarHostState() }
    var newUser by rememberSaveable { mutableStateOf("") }
    var usersMenu by remember { mutableStateOf(false) }
    var confirmRemoveUser by rememberSaveable { mutableStateOf<String?>(null) }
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
                // Utilisateur courant : choix dans la liste enregistrée.
                ExposedDropdownMenuBox(expanded = usersMenu, onExpandedChange = { if (s.users.isNotEmpty()) usersMenu = it }) {
                    OutlinedTextField(
                        value = s.serviceName.ifBlank { if (s.users.isEmpty()) "Aucun utilisateur enregistré" else "Choisir un utilisateur" },
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Utilisateur actuel") },
                        leadingIcon = { Icon(Icons.Filled.Person, null) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = usersMenu) },
                        supportingText = { Text("Affiché sur le tableau de bord et dans les rapports PDF.") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
                    )
                    ExposedDropdownMenu(expanded = usersMenu, onDismissRequest = { usersMenu = false }) {
                        s.users.forEach { u ->
                            DropdownMenuItem(
                                text = { Text(u, fontWeight = if (u == s.serviceName) FontWeight.Bold else FontWeight.Normal) },
                                leadingIcon = { if (u == s.serviceName) Icon(Icons.Filled.Check, null) },
                                onClick = { vm.selectUser(u); usersMenu = false },
                                contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                            )
                        }
                    }
                }
                // Ajout d'un utilisateur
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newUser,
                        onValueChange = { newUser = it.take(60) },
                        label = { Text("Nouvel utilisateur") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { if (newUser.isNotBlank()) { vm.addUser(newUser); newUser = "" } }),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = { vm.addUser(newUser); newUser = "" },
                        enabled = newUser.isNotBlank(),
                        modifier = Modifier.heightIn(min = 56.dp),
                    ) { Icon(Icons.Filled.PersonAdd, "Ajouter l'utilisateur") }
                }
                // Liste des utilisateurs enregistrés (retrait possible)
                if (s.users.isNotEmpty()) {
                    Text("Utilisateurs enregistrés (${s.users.size})", style = MaterialTheme.typography.labelLarge)
                    s.users.forEach { u ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (u == s.serviceName) Icons.Filled.CheckCircle else Icons.Filled.Person, null,
                                tint = if (u == s.serviceName) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                u, modifier = Modifier.weight(1f),
                                fontWeight = if (u == s.serviceName) FontWeight.Bold else FontWeight.Normal,
                            )
                            if (u != s.serviceName) TextButton(onClick = { vm.selectUser(u) }) { Text("Choisir") }
                            IconButton(onClick = { confirmRemoveUser = u }) {
                                Icon(Icons.Filled.Delete, "Retirer $u", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            Section("Bases de référence produits", w) {
                Text(
                    "Open Food Facts (pack France – produits frais), fichiers du magasin ou GS1 : propose le nom d'un produit " +
                        "à partir de son code-barres, sans doublon.",
                    style = MaterialTheme.typography.bodySmall,
                )
                FilledTonalButton(onClick = onReference, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text("Gérer les bases de référence")
                }
            }

            Section("Lecteur de codes-barres", w) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (vm.honeywellAvailable) Icons.Filled.CheckCircle else Icons.Filled.Info, null,
                        tint = if (vm.honeywellAvailable) BrandColors.GreenDark else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (vm.honeywellAvailable) "Scanner intégré Honeywell détecté : la gâchette lit les étiquettes."
                        else "Aucun scanner intégré détecté : la caméra lit les étiquettes.",
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    com.periscang20.app.scanner.ScannerMode.entries.forEach { m ->
                        FilterChip(selected = s.scannerMode == m, onClick = { vm.setScannerMode(m) }, label = { Text(m.label, maxLines = 1) })
                    }
                }
                Text(
                    "Automatique : scanner intégré s'il existe, sinon caméra. Dans les deux cas, la caméra reste disponible " +
                        "pour photographier une étiquette (lecture du nom et du prix).",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SwitchRow(
                    "Lecteurs en mode clavier",
                    "Accepte les codes « tapés » par un lecteur Bluetooth ou un scanner en mode clavier.",
                    s.keyboardWedge, vm::setKeyboardWedge,
                )
            }

            Section("Mode launcher (écran d'accueil)", w) {
                KioskSection(vm, s.kioskMode, s.hideSystemBars, s.kioskPinHash != null)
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
    confirmRemoveUser?.let { u ->
        ConfirmDialog(
            title = "Retirer cet utilisateur ?",
            message = "« $u » sera retiré de la liste. Les inventaires et rapports déjà créés ne sont pas modifiés.",
            confirmLabel = "Retirer",
            destructive = true,
            onConfirm = { vm.removeUser(u); confirmRemoveUser = null },
            onDismiss = { confirmRemoveUser = null },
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

/**
 * Réglages du mode launcher : PeriScan devient l'écran d'accueil (démarrage avec le
 * téléphone, bouton Accueil), barres Android masquées, retour au launcher Android protégé
 * par un code de sortie facultatif.
 */
@Composable
private fun KioskSection(vm: SettingsViewModel, kioskMode: Boolean, hideBars: Boolean, hasPin: Boolean) {
    val context = LocalContext.current
    val status by vm.kiosk.collectAsStateWithLifecycle()
    val homeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { vm.refreshKioskStatus() }
    var unlocked by rememberSaveable { mutableStateOf(false) }
    var pinDialog by rememberSaveable { mutableStateOf<String?>(null) } // "unlock", "set", "leave"
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) vm.refreshKioskStatus() }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    val canEdit = !kioskMode || !hasPin || unlocked
    fun launch(intent: android.content.Intent) = runCatching { homeLauncher.launch(intent) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (kioskMode && status.isDefaultHome) Icons.Filled.CheckCircle else Icons.Filled.Info, null,
            tint = if (kioskMode && status.isDefaultHome) BrandColors.GreenDark else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            when {
                kioskMode && status.isDefaultHome -> "Actif : PeriScan est l'écran d'accueil et démarre avec le téléphone."
                kioskMode -> "Activé, mais PeriScan n'est pas encore choisi comme écran d'accueil."
                else -> "Désactivé : le launcher Android est utilisé."
            },
            fontWeight = FontWeight.SemiBold,
        )
    }
    if (!kioskMode) {
        Text(
            "PeriScan remplacera l'écran d'accueil du téléphone : l'application s'ouvre au démarrage, le bouton Accueil y ramène " +
                "et les autres applications ne sont plus proposées. Android vous demandera de confirmer le choix de l'écran d'accueil.",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(onClick = { launch(vm.enableKiosk()) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Icon(Icons.Filled.Home, null); Spacer(Modifier.width(8.dp)); Text("ACTIVER LE MODE LAUNCHER", fontWeight = FontWeight.Bold)
        }
        return
    }
    if (!canEdit) {
        OutlinedButton(onClick = { pinDialog = "unlock" }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Icon(Icons.Filled.Lock, null); Spacer(Modifier.width(8.dp)); Text("Déverrouiller ces réglages (code)")
        }
    } else {
        if (!status.isDefaultHome) {
            Button(onClick = { launch(vm.defaultHomeIntent()) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("Choisir PeriScan comme écran d'accueil")
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Masquer l'interface Android", fontWeight = FontWeight.SemiBold)
                Text(
                    "Barres de notifications et de navigation cachées (un glissement depuis le bord les affiche quelques secondes).",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(hideBars, vm::setHideSystemBars)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (hasPin) "Code de sortie : défini" else "Code de sortie : aucun", modifier = Modifier.weight(1f))
            TextButton(onClick = { pinDialog = "set" }) { Text(if (hasPin) "Modifier" else "Définir") }
            if (hasPin) TextButton(onClick = { vm.setPin(null) }) { Text("Supprimer") }
        }
        OutlinedButton(
            onClick = { confirmLeave = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) {
            Icon(Icons.AutoMirrored.Filled.ExitToApp, null, tint = MaterialTheme.colorScheme.error)
            Spacer(Modifier.width(8.dp))
            Text("REVENIR AU LAUNCHER ANDROID", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
        }
    }

    if (confirmLeave) {
        ConfirmDialog(
            title = "Revenir au launcher Android ?",
            message = "PeriScan ne sera plus l'écran d'accueil et ne démarrera plus avec le téléphone. Les données sont conservées.",
            confirmLabel = "Revenir à Android",
            onConfirm = { confirmLeave = false; unlocked = false; vm.disableKiosk(context as? android.app.Activity) },
            onDismiss = { confirmLeave = false },
        )
    }
    pinDialog?.let { mode ->
        PinDialog(
            title = if (mode == "set") "Nouveau code de sortie (4 à 8 chiffres)" else "Code de sortie",
            onDismiss = { pinDialog = null },
            onSubmit = { pin ->
                when (mode) {
                    "set" -> if (com.periscang20.app.kiosk.KioskManager.isValidPin(pin)) { vm.setPin(pin); pinDialog = null; null }
                        else "Le code doit contenir 4 à 8 chiffres."
                    else -> if (vm.checkPin(pin)) { unlocked = true; pinDialog = null; null } else "Code incorrect."
                }
            },
        )
    }
}

/** Saisie d'un code numérique masqué. [onSubmit] retourne un message d'erreur ou null. */
@Composable
private fun PinDialog(title: String, onDismiss: () -> Unit, onSubmit: (String) -> String?) {
    var pin by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = pin,
                onValueChange = { v -> pin = v.filter { it.isDigit() }.take(8); error = null },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                isError = error != null,
                supportingText = { error?.let { Text(it) } },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { error = onSubmit(pin) }) { Text("Valider", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
