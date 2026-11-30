package com.periscang20.app.ui.products

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.periscang20.app.domain.ExpiryStatusCalculator
import com.periscang20.app.domain.model.DateType
import com.periscang20.app.domain.model.Handling
import com.periscang20.app.ui.common.BigButton
import com.periscang20.app.ui.common.ConfirmDialog
import com.periscang20.app.ui.common.DateChooserDialog
import com.periscang20.app.ui.common.EmptyState
import com.periscang20.app.ui.common.Formats
import com.periscang20.app.ui.common.AppTopBar
import com.periscang20.app.ui.common.LoadingBox
import com.periscang20.app.ui.common.StatusBadge
import com.periscang20.app.ui.common.WarningBanner
import com.periscang20.app.ui.common.appContainer
import com.periscang20.app.ui.common.appViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ProductDetailScreen(onBack: () -> Unit) {
    val vm = appViewModel { c, h -> ProductDetailViewModel(c, h) }
    val s by vm.state.collectAsStateWithLifecycle()
    val container = appContainer()
    val today by container.today.collectAsState()
    val settings by container.settings.settings.collectAsState(initial = com.periscang20.app.data.settings.AppSettings())
    val snack = remember { SnackbarHostState() }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var zoomPhoto by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(s.message) { s.message?.let { snack.showSnackbar(it); vm.consumeMessage() } }
    LaunchedEffect(s.deleted) { if (s.deleted) onBack() }

    Scaffold(
        topBar = {
            AppTopBar(
                "Détail du produit",
                subtitle = s.product?.let { "Scan n°${it.scanOrder}" },
                onBack = onBack,
                actions = {
                    if (s.product != null && !s.readOnly) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Supprimer") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { padding ->
        if (s.loading) { LoadingBox(); return@Scaffold }
        val p = s.product
        val inv = s.inventory
        if (p == null || inv == null) {
            EmptyState(Icons.Filled.Inventory2, "Produit introuvable", "Ce produit a peut-être été supprimé.")
            return@Scaffold
        }
        val w = Modifier.fillMaxWidth().widthIn(max = 720.dp)
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (s.readOnly) Column(w) { WarningBanner("Inventaire terminé : consultation seule. Rouvrez l'inventaire depuis l'historique pour modifier ce produit.") }

            val expiry = s.expiry ?: p.expiryDate
            val status = ExpiryStatusCalculator.status(expiry, today, settings.nearDays)
            Card(w, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusBadge(status)
                    Text("Inventaire : ${inv.name}", style = MaterialTheme.typography.bodyMedium)
                    Text("Scanné le ${Formats.dateTime(p.scannedAt)} · ordre de scan n°${p.scanOrder}", style = MaterialTheme.typography.bodySmall)
                    Text("Enregistré le ${Formats.dateTime(p.createdAt)}", style = MaterialTheme.typography.bodySmall)
                    listOfNotNull(
                        p.priceCents?.let { "Prix : ${com.periscang20.app.ui.common.Prices.format(it)}" },
                        p.barcode?.let { "Code-barres : $it" },
                        p.internalCode?.let { "Code ident. : $it" },
                    ).forEach { Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) }
                }
            }

            s.photoFile?.let { file ->
                val bmp = rememberImage(file, 1024)
                if (bmp != null) {
                    Image(
                        bmp, "Photo de l'étiquette", contentScale = ContentScale.Crop,
                        modifier = w.heightIn(max = 220.dp).clip(RoundedCornerShape(14.dp)).clickable { zoomPhoto = true },
                    )
                }
            }

            OutlinedTextField(
                s.name, vm::setName, label = { Text("Nom du produit") }, enabled = !s.readOnly, modifier = w,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            OutlinedButton(onClick = { pickDate = true }, enabled = !s.readOnly, modifier = w.heightIn(min = 56.dp)) {
                Icon(Icons.Filled.CalendarMonth, null)
                Text("  DLC : ${Formats.date(expiry)}", fontWeight = FontWeight.Bold)
            }
            if (!inv.contains(expiry)) Column(w) { WarningBanner("DLC en dehors de la période ${Formats.period(inv.periodStart, inv.periodEnd)}.") }

            Text("Type de date", style = MaterialTheme.typography.labelLarge, modifier = w)
            Row(w, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(DateType.DLC, DateType.DDM, DateType.UNKNOWN).forEach { t ->
                    FilterChip(selected = s.dateType == t, onClick = { if (!s.readOnly) vm.setDateType(t) }, label = { Text(t.label) })
                }
            }
            Text("État de traitement", style = MaterialTheme.typography.labelLarge, modifier = w)
            Row(w, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Handling.entries.forEach { h ->
                    FilterChip(selected = s.handling == h, onClick = { if (!s.readOnly) vm.setHandling(h) }, label = { Text(h.label) })
                }
            }
            OutlinedTextField(s.shelf, vm::setShelf, label = { Text("Rayon") }, enabled = !s.readOnly, singleLine = true, modifier = w)
            OutlinedTextField(s.comment, vm::setComment, label = { Text("Commentaire (facultatif)") }, enabled = !s.readOnly, modifier = w, minLines = 2)
            OutlinedTextField(
                s.ocrText, vm::setOcr, label = { Text("Texte OCR original") }, enabled = !s.readOnly, modifier = w, minLines = 3,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            )
            if (!s.readOnly) {
                BigButton("ENREGISTRER", Icons.Filled.Check, vm::save, enabled = s.dirty && !s.saving, modifier = w)
            }
            BigButton("RETOUR À LA LISTE", Icons.AutoMirrored.Filled.List, onBack, primary = false, modifier = w)
        }

        if (pickDate) {
            DateChooserDialog(
                "Choisir la DLC", s.expiry, inv.periodStart, inv.periodEnd, today,
                onConfirm = { vm.setExpiry(it); pickDate = false }, onDismiss = { pickDate = false },
            )
        }
        if (zoomPhoto && s.photoFile != null) {
            Dialog(onDismissRequest = { zoomPhoto = false }) {
                val big = rememberImage(s.photoFile!!, 2048)
                Box(Modifier.clickable { zoomPhoto = false }) {
                    if (big != null) Image(big, "Photo de l'étiquette", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Supprimer ce produit ?",
            message = "Le produit et sa photo seront supprimés. Les numéros d'ordre des autres produits ne changent pas.",
            confirmLabel = "Supprimer",
            destructive = true,
            onConfirm = { confirmDelete = false; vm.delete() },
            onDismiss = { confirmDelete = false },
        )
    }
}

/** Charge une image locale en arrière-plan, sous-échantillonnée. */
@Composable
fun rememberImage(file: File, maxSide: Int): ImageBitmap? {
    val state = produceState<ImageBitmap?>(null, file.path, maxSide) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull()
        }
    }
    return state.value
}
