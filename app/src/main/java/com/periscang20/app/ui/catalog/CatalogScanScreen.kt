package com.periscang20.app.ui.catalog

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.periscang20.app.domain.model.DateType
import com.periscang20.app.ocr.LabelAnalyzer
import com.periscang20.app.ui.common.AppTopBar
import com.periscang20.app.ui.common.BigButton
import com.periscang20.app.ui.common.ConfirmDialog
import com.periscang20.app.ui.common.WarningBanner
import com.periscang20.app.ui.common.appViewModel
import com.periscang20.app.ui.scan.CameraPane
import com.periscang20.app.ui.scan.PermissionPane
import com.periscang20.app.ui.scan.ScanPhase
import com.periscang20.app.ui.theme.BrandColors
import kotlinx.coroutines.launch

/** Scan des étiquettes en rayon pour constituer (ou compléter) la base produits. */
@Composable
fun CatalogScanScreen(onClose: () -> Unit) {
    val vm = appViewModel { c, h -> CatalogScanViewModel(c, h) }
    val s by vm.state.collectAsStateWithLifecycle()
    val count by vm.catalogCount.collectAsStateWithLifecycle()
    val autoDetect by vm.autoDetect.collectAsStateWithLifecycle()
    val hardwareMode by vm.hardwareMode.collectAsStateWithLifecycle()
    val container = com.periscang20.app.ui.common.appContainer()
    LaunchedEffect(Unit) { container.scanner.scans.collect { vm.onHardwareBarcode(it.code) } }
    val context = LocalContext.current
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var confirmExit by remember { mutableStateOf(false) }

    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var asked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasPermission = it; asked = true }
    LaunchedEffect(Unit) { if (!hasPermission && !asked) launcher.launch(Manifest.permission.CAMERA) }
    LaunchedEffect(Unit) { vm.messages.collect { m -> scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(m) } } }

    val inValidation = s.phase == ScanPhase.VALIDATION
    BackHandler(enabled = inValidation) { confirmExit = true }

    Scaffold(
        topBar = {
            AppTopBar(
                title = "Constituer la base",
                subtitle = "$count produit(s) dans la base",
                onBack = { if (inValidation) confirmExit = true else onClose() },
                actions = {
                    if (s.sessionCount > 0) {
                        Badge(containerColor = BrandColors.Green, contentColor = Color.White) {
                            Text("+${s.sessionCount}", fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (inValidation) {
                CatalogValidation(vm, s)
            } else {
                if (hardwareMode && !s.useCamera) {
                    com.periscang20.app.ui.scan.ScannerWaitPane(
                        title = "Appuyez sur la gâchette de scan",
                        message = "Visez le code-barres de l'étiquette de prix à ajouter à la base.",
                        counterText = "${s.sessionCount} étiquette(s) ajoutée(s) · $count dans la base",
                        onCamera = { vm.setUseCamera(true) },
                        onManual = vm::manualEntry,
                        stopLabel = "TERMINER",
                        onStop = onClose,
                    )
                } else if (hasPermission) {
                    CameraPane(
                        canCapture = s.phase == ScanPhase.CAMERA,
                        autoDetect = autoDetect,
                        liveCode = s.liveCode,
                        counterText = "${s.sessionCount} étiquette(s) ajoutée(s) · $count dans la base",
                        hint = "Scannez l'étiquette de prix du produit",
                        stopLabel = when {
                            s.mergeIntoDraft -> "ANNULER LA PHOTO"
                            hardwareMode -> "REVENIR AU SCANNER"
                            else -> "TERMINER"
                        },
                        autoCaptureEvents = vm.autoCapture,
                        onToggleAutoDetect = { vm.setAutoDetect(!autoDetect) },
                        onLiveBarcode = vm::onLiveBarcode,
                        onCaptured = vm::onCaptured,
                        onCaptureFailed = vm::onCaptureFailed,
                        onManual = vm::manualEntry,
                        onStop = {
                            when {
                                s.mergeIntoDraft -> vm.cancelPhotoForDraft()
                                hardwareMode -> vm.setUseCamera(false)
                                else -> onClose()
                            }
                        },
                    )
                } else {
                    PermissionPane(
                        permanentlyDenied = asked,
                        onRequest = { launcher.launch(Manifest.permission.CAMERA) },
                        onOpenSettings = {
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                        },
                        onManual = vm::manualEntry,
                    )
                }
                if (s.phase == ScanPhase.PROCESSING) {
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = Color.White)
                            Spacer(Modifier.size(12.dp))
                            Text("Lecture de l'étiquette…", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (confirmExit) {
        ConfirmDialog(
            title = "Quitter sans ajouter ?",
            message = "L'étiquette en cours ne sera pas ajoutée. Les fiches déjà ajoutées sont conservées.",
            confirmLabel = "Quitter",
            destructive = true,
            onConfirm = { confirmExit = false; vm.cancel(); onClose() },
            onDismiss = { confirmExit = false },
        )
    }
}

@Composable
private fun CatalogValidation(vm: CatalogScanViewModel, s: CatalogScanState) {
    val d = s.draft
    val shelves by vm.shelves.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    var showOcr by rememberSaveable { mutableStateOf(false) }
    var confirmDuplicate by remember { mutableStateOf(false) }
    val w = Modifier.fillMaxWidth().widthIn(max = 720.dp)

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(w, verticalAlignment = Alignment.CenterVertically) {
            Text("NOUVELLE FICHE PRODUIT", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            IconButton(onClick = vm::cancel) { Icon(Icons.Filled.Refresh, "Recommencer le scan") }
        }
        s.errorText?.let { Column(w) { WarningBanner(it, color = MaterialTheme.colorScheme.error) } }
        if (s.referenceCode != null && s.referenceCode == s.draft.barcode) s.referenceInfo?.let { info ->
            Column(w, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                s.referenceName?.let { n ->
                    androidx.compose.material3.AssistChip(onClick = vm::useReferenceName, label = { Text("Utiliser « $n »", maxLines = 2) })
                }
            }
        }

        if (s.duplicates.isNotEmpty()) {
            Card(w, colors = CardDefaults.cardColors(containerColor = BrandColors.Orange.copy(alpha = 0.12f))) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Déjà dans la base ?", fontWeight = FontWeight.Bold, color = BrandColors.Orange)
                    s.duplicates.take(3).forEach { m ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(m.item.name, fontWeight = FontWeight.SemiBold)
                                Text(
                                    listOfNotNull(m.item.shelf?.let { "Rayon $it" }, "ressemblance ${m.percent} %").joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            TextButton(onClick = { vm.updateExisting(m.item) }, enabled = !s.saving) { Text("Mettre à jour") }
                        }
                    }
                    OutlinedButton(onClick = vm::skipDuplicate, modifier = Modifier.fillMaxWidth()) { Text("Ignorer cette étiquette (déjà enregistrée)") }
                }
            }
        }

        OutlinedTextField(
            value = d.name,
            onValueChange = vm::setName,
            label = { Text("Nom du produit") },
            placeholder = { Text(if (!d.nameDetected) "Non détecté : saisissez le nom" else "") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { vm.checkDuplicates(); focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Down) }),
            modifier = w,
        )
        if (!s.photographed) {
            OutlinedButton(onClick = vm::photographLabelForDraft, modifier = w.heightIn(min = 52.dp)) {
                Icon(androidx.compose.material.icons.Icons.Filled.CameraAlt, null); Spacer(Modifier.width(8.dp))
                Text(if (d.name.isBlank()) "PHOTOGRAPHIER L'ÉTIQUETTE (nom, prix)" else "Photographier l'étiquette", fontWeight = FontWeight.Bold)
            }
        }
        val otherNames = s.nameCandidates.filter { LabelAnalyzer.normalize(it).trim() != LabelAnalyzer.normalize(d.name).trim() }
        if (otherNames.isNotEmpty()) {
            Column(w) {
                Text("Autres lignes lues (touchez pour utiliser comme nom) :", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    otherNames.forEach { n ->
                        androidx.compose.material3.AssistChip(onClick = { vm.setName(n); vm.checkDuplicates() }, label = { Text(n, maxLines = 1) })
                    }
                }
            }
        }
        OutlinedTextField(
            value = d.shelf,
            onValueChange = vm::setShelf,
            label = { Text("Rayon (ex. Frais 1, Crèmerie, Boucherie LS)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            modifier = w,
        )
        if (shelves.isNotEmpty()) {
            Row(w.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                shelves.forEach { sh -> FilterChip(selected = d.shelf == sh, onClick = { vm.setShelf(sh) }, label = { Text(sh) }) }
            }
        }
        Row(w, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = d.priceText, onValueChange = vm::setPrice, label = { Text("Prix (€)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = d.internalCode, onValueChange = vm::setInternalCode, label = { Text("Code ident.") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus(); vm.checkDuplicates() }),
                modifier = Modifier.weight(1f),
            )
        }
        OutlinedTextField(
            value = d.barcode, onValueChange = vm::setBarcode, label = { Text("Code-barres") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus(); vm.checkDuplicates() }),
            supportingText = {
                Text(
                    when {
                        d.barcode.isBlank() -> "Non lu : rapprochez l'étiquette ou saisissez-le."
                        com.periscang20.app.ocr.Ean.isValid(d.barcode) -> "Code-barres valide."
                        else -> "Code lu (clé de contrôle EAN non vérifiable)."
                    },
                )
            },
            modifier = w,
        )
        d.unitPrice?.let { Text("Prix à l'unité : $it", style = MaterialTheme.typography.bodySmall, modifier = w) }
        Text("Date habituellement indiquée", style = MaterialTheme.typography.labelLarge, modifier = w)
        Row(w, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(DateType.DLC, DateType.DDM).forEach { t ->
                FilterChip(selected = d.dateType == t, onClick = { vm.setDateType(t) }, label = { Text(t.label) })
            }
        }
        TextButton(onClick = { showOcr = !showOcr }, modifier = w) {
            Text(if (showOcr) "Masquer le texte de l'étiquette" else "Afficher / corriger le texte de l'étiquette")
        }
        if (showOcr) {
            OutlinedTextField(
                value = d.ocrText, onValueChange = vm::setOcr, label = { Text("Texte OCR (sert à la reconnaissance)") },
                minLines = 3, textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), modifier = w,
            )
        }
        BigButton(
            text = "AJOUTER ET SCANNER LA SUIVANTE",
            icon = Icons.Filled.LibraryAdd,
            enabled = !s.saving && d.name.isNotBlank(),
            onClick = { focus.clearFocus(); if (s.duplicates.isNotEmpty()) confirmDuplicate = true else vm.save() },
            modifier = w,
            height = 68.dp,
        )
        TextButton(onClick = vm::cancel, modifier = w) {
            Icon(Icons.Filled.Close, null); Spacer(Modifier.width(6.dp)); Text("Annuler cette étiquette")
        }
    }

    if (confirmDuplicate) {
        ConfirmDialog(
            title = "Créer une nouvelle fiche ?",
            message = "Un produit très proche existe déjà dans la base. Ajouter quand même une fiche séparée ?",
            confirmLabel = "Ajouter quand même",
            onConfirm = { confirmDuplicate = false; vm.save() },
            onDismiss = { confirmDuplicate = false },
        )
    }
}
