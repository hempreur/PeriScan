package com.periscang20.app.ui.scan

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.periscang20.app.domain.model.DateType
import com.periscang20.app.ocr.LabelAnalyzer
import com.periscang20.app.ui.common.BigButton
import com.periscang20.app.ui.common.ConfirmDialog
import com.periscang20.app.ui.common.DateChooserDialog
import com.periscang20.app.ui.common.Formats
import com.periscang20.app.ui.common.WarningBanner
import com.periscang20.app.ui.theme.BrandColors
import com.periscang20.app.ui.catalog.CatalogPickerDialog
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Écran de validation après un scan. En mode rapide, la vérification est simplifiée
 * (texte OCR replié) ; la DLC doit toujours être explicitement présente avant l'enregistrement.
 */
@Composable
fun ValidationPanel(
    state: ScanUiState,
    today: LocalDate,
    reuseLastDlcEnabled: Boolean,
    vm: ScanViewModel,
) {
    val inv = state.inventory ?: return
    val d = state.draft
    val label = state.label
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var showOcr by rememberSaveable { mutableStateOf(!state.rapidMode) }
    var confirmWarnings by remember { mutableStateOf<List<String>?>(null) }
    var pickCatalog by rememberSaveable { mutableStateOf(false) }
    val catalogItems by vm.catalogItems.collectAsState()
    val focus = LocalFocusManager.current
    val w = Modifier.fillMaxWidth().widthIn(max = 720.dp)

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(w, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("VALIDATION", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Scan n°${state.nextScanOrder} · ${Formats.dateTime(d.scannedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = vm::cancelDraft) { Icon(Icons.Filled.Refresh, "Recommencer le scan") }
        }

        state.errorText?.let { Column(w) { WarningBanner(it, color = MaterialTheme.colorScheme.error) } }
        state.referenceInfo?.let { info ->
            Column(w, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                state.referenceName?.let { n ->
                    androidx.compose.material3.AssistChip(onClick = vm::useReferenceName, label = { Text("Utiliser « $n »", maxLines = 2) })
                }
            }
        }

        // ---------------------------------------------------------------- Nom
        OutlinedTextField(
            value = d.name,
            onValueChange = vm::setName,
            label = { Text("Nom du produit") },
            placeholder = { Text(if (label?.name == null) "Non détecté : saisissez le nom" else "") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            modifier = w,
        )
        // ------------------------------------------------------- Base produits
        Card(w, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("BASE PRODUITS", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                val linked = d.catalogId?.let { id -> catalogItems.firstOrNull { it.id == id } }
                val match = state.matches.firstOrNull { it.item.id == d.catalogId }
                if (d.catalogId != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Verified, null, tint = BrandColors.GreenDark)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            (if (match != null) "Reconnu (${match.percent} %) : " else "Produit de la base : ") + (linked?.name ?: d.name),
                            fontWeight = FontWeight.SemiBold, color = BrandColors.GreenDark, modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = vm::detachCatalogItem) { Text("Retirer") }
                    }
                } else {
                    Text(
                        if (catalogItems.isEmpty()) "Base produits vide : ce produit peut y être ajouté."
                        else "Produit non reconnu dans la base.",
                        color = BrandColors.Orange, fontWeight = FontWeight.SemiBold,
                    )
                }
                val others = state.matches.filter { it.item.id != d.catalogId }
                if (others.isNotEmpty()) {
                    Text("Suggestions :", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        others.forEach { m ->
                            AssistChip(onClick = { vm.chooseCatalogItem(m.item) }, label = { Text("${m.item.name} · ${m.percent} %", maxLines = 1) })
                        }
                    }
                }
                OutlinedButton(onClick = { pickCatalog = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Search, null); Spacer(Modifier.width(6.dp)); Text("Choisir dans la base")
                }
                OutlinedTextField(
                    value = d.shelf,
                    onValueChange = vm::setShelf,
                    label = { Text("Rayon (facultatif)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (d.catalogId == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = d.addToCatalog, onCheckedChange = vm::setAddToCatalog)
                        Text("Ajouter ce produit à la base", modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // Étiquette pas encore photographiée (scan à la gâchette) : photo pour lire nom et prix.
        if (label == null) {
            OutlinedButton(onClick = vm::photographLabelForDraft, modifier = w.heightIn(min = 52.dp)) {
                Icon(Icons.Filled.CameraAlt, null); Spacer(Modifier.width(8.dp))
                Text(if (d.name.isBlank()) "PHOTOGRAPHIER L'ÉTIQUETTE (nom, prix)" else "Photographier l'étiquette", fontWeight = FontWeight.Bold)
            }
        }
        val otherNames = label?.nameCandidates.orEmpty()
            .filter { LabelAnalyzer.normalize(it).trim() != LabelAnalyzer.normalize(d.name).trim() }
        if (otherNames.isNotEmpty()) {
            Column(w) {
                Text("Autres lignes lues (touchez pour utiliser comme nom) :", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    otherNames.forEach { n -> AssistChip(onClick = { vm.setName(n) }, label = { Text(n, maxLines = 1) }) }
                }
            }
        }

        val last = state.lastProduct
        if (last != null && last.name != d.name) {
            Row(w) {
                AssistChip(onClick = vm::reuseLastName, label = { Text("Nom précédent : ${last.name}", maxLines = 1) },
                    leadingIcon = { Icon(Icons.Filled.History, null) })
            }
        }

        // ------------------------------------------------- Étiquette de prix
        Card(w, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ÉTIQUETTE DE PRIX", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = d.priceText, onValueChange = vm::setPrice, label = { Text("Prix (€)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = d.internalCode, onValueChange = vm::setInternalCode, label = { Text("Code ident.") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = d.barcode, onValueChange = vm::setBarcode, label = { Text("Code-barres") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    supportingText = {
                        Text(
                            when {
                                d.barcode.isBlank() -> "Non lu : rapprochez l'étiquette ou saisissez-le."
                                com.periscang20.app.ocr.Ean.isValid(d.barcode) -> "Code-barres valide."
                                else -> "Code lu (clé de contrôle EAN non vérifiable)."
                            },
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                d.unitPrice?.let { Text("Prix à l'unité : $it", style = MaterialTheme.typography.bodySmall) }
            }
        }

        // ---------------------------------------------------------------- DLC
        Card(w, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("DATE LIMITE (DLC)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                val date = d.date
                if (date != null) {
                    Text(Formats.date(date), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                    Text(
                        when (d.dateSource) {
                            ScanViewModel.SOURCE_OCR -> "Proposée automatiquement — vérifiez-la."
                            ScanViewModel.SOURCE_LAST -> "Dernière DLC reprise."
                            else -> "Choisie manuellement."
                        } + " " + Formats.dayLong(date),
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Text("Aucune DLC sélectionnée", style = MaterialTheme.typography.titleMedium, color = BrandColors.Orange, fontWeight = FontWeight.Bold)
                }

                // Dates de la période (sélection en un geste)
                val periodDays = ChronoUnit.DAYS.between(inv.periodStart, inv.periodEnd) + 1
                if (periodDays in 1..31) {
                    Text("Période ${Formats.period(inv.periodStart, inv.periodEnd)} :", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        var day = inv.periodStart
                        while (!day.isAfter(inv.periodEnd)) {
                            val dd = day
                            FilterChip(
                                selected = d.date == dd,
                                onClick = { vm.selectDate(dd, null, ScanViewModel.SOURCE_USER) },
                                label = { Text(Formats.date(dd).substring(0, 5)) },
                            )
                            day = day.plusDays(1)
                        }
                    }
                }

                if (reuseLastDlcEnabled && last != null) {
                    Button(onClick = vm::reuseLastDlc, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                        Icon(Icons.Filled.History, null); Spacer(Modifier.width(8.dp))
                        Text("REPRENDRE LA DERNIÈRE DLC · ${Formats.date(last.expiryDate)}", fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedButton(onClick = { pickDate = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Icon(Icons.Filled.CalendarMonth, null); Spacer(Modifier.width(6.dp)); Text("Choisir dans le calendrier")
                }

                Text("Type de date", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(DateType.DLC, DateType.DDM, DateType.UNKNOWN).forEach { t ->
                        FilterChip(selected = d.dateType == t, onClick = { vm.setDateType(t) }, label = { Text(t.label) })
                    }
                }

                d.date?.let { date ->
                    if (date.isBefore(today)) WarningBanner("Attention : cette DLC est déjà dépassée.", color = BrandColors.Red)
                    if (!inv.contains(date)) WarningBanner("Cette DLC est en dehors de la période de l'inventaire. Elle sera enregistrée telle quelle.")
                }
            }
        }

        // ---------------------------------------------------------- Texte OCR
        TextButton(onClick = { showOcr = !showOcr }, modifier = w) {
            Text(if (showOcr) "Masquer le texte OCR et le commentaire" else "Afficher / corriger le texte OCR, ajouter un commentaire")
        }
        if (showOcr) {
            OutlinedTextField(
                value = d.ocrText,
                onValueChange = vm::setOcrText,
                label = { Text("Texte OCR reconnu") },
                minLines = 3,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                modifier = w,
            )
            OutlinedTextField(
                value = d.comment,
                onValueChange = vm::setComment,
                label = { Text("Commentaire (facultatif)") },
                modifier = w,
            )
        }

        Spacer(Modifier.height(4.dp))
        BigButton(
            text = if (state.rapidMode) "VALIDER ET SCANNER LE SUIVANT" else "CONFIRMER L'ENREGISTREMENT",
            icon = Icons.Filled.Check,
            enabled = !state.saving && d.date != null && d.name.isNotBlank(),
            onClick = {
                focus.clearFocus()
                val warnings = vm.warningsFor(d)
                if (warnings.isEmpty()) vm.save() else confirmWarnings = warnings
            },
            modifier = w,
            height = 68.dp,
        )
        TextButton(onClick = vm::cancelDraft, modifier = w) {
            Icon(Icons.Filled.Close, null); Spacer(Modifier.width(6.dp)); Text("Annuler ce scan")
        }
    }

    if (pickCatalog) {
        CatalogPickerDialog(
            items = catalogItems,
            onPick = { vm.chooseCatalogItem(it); pickCatalog = false },
            onDismiss = { pickCatalog = false },
        )
    }
    if (pickDate) {
        DateChooserDialog(
            title = "Sélectionner la DLC",
            initial = d.date,
            periodStart = inv.periodStart,
            periodEnd = inv.periodEnd,
            today = today,
            onConfirm = { vm.selectDate(it, null, ScanViewModel.SOURCE_USER); pickDate = false },
            onDismiss = { pickDate = false },
        )
    }
    confirmWarnings?.let { list ->
        ConfirmDialog(
            title = "Confirmer cette DLC ?",
            message = list.joinToString("\n") + "\n\nLa date ne sera jamais modifiée automatiquement.",
            confirmLabel = "Enregistrer quand même",
            onConfirm = { confirmWarnings = null; vm.save() },
            onDismiss = { confirmWarnings = null },
            dismissLabel = "Corriger",
        )
    }
}

