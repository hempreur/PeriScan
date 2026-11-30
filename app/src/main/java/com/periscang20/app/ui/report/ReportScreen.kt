package com.periscang20.app.ui.report

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.periscang20.app.pdf.PdfActions
import com.periscang20.app.ui.common.Formats
import com.periscang20.app.ui.common.AppTopBar
import com.periscang20.app.ui.common.LoadingBox
import com.periscang20.app.ui.common.WarningBanner
import com.periscang20.app.ui.common.appViewModel
import kotlinx.coroutines.launch

@Composable
fun ReportScreen(onBack: () -> Unit) {
    val vm = appViewModel { c, h -> ReportViewModel(c, h) }
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) vm.saveTo(context.contentResolver, uri)
    }
    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) vm.exportCsv(context.contentResolver, uri)
    }

    LaunchedEffect(s.message) { s.message?.let { snack.showSnackbar(it); vm.consumeMessage() } }

    val subject = s.inventory?.let { "Rapport PeriScanG20 – ${it.name} (${Formats.period(it.periodStart, it.periodEnd)})" } ?: "Rapport PeriScanG20"

    Scaffold(
        topBar = {
            AppTopBar(
                "Rapport PDF",
                subtitle = s.inventory?.let { "${it.name} · ${Formats.productsLower(s.productCount)} · ${s.pageCount} page(s)" },
                onBack = onBack,
                actions = { IconButton(onClick = vm::generate, enabled = !s.generating) { Icon(Icons.Filled.Refresh, "Régénérer") } },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { padding ->
        if (s.generating) { LoadingBox("Génération du rapport…"); return@Scaffold }
        val file = s.file
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (file == null) {
                item { WarningBanner(s.message ?: "Le rapport n'a pas pu être généré.", color = MaterialTheme.colorScheme.error) }
                item { Button(onClick = vm::generate) { Text("Réessayer") } }
                return@LazyColumn
            }
            item {
                Column(Modifier.fillMaxWidth().widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { PdfActions.share(context, file, subject) }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                            Icon(Icons.Filled.Share, null); Text("  Partager")
                        }
                        Button(onClick = {
                            val ok = PdfActions.email(context, file, subject, "Veuillez trouver ci-joint le rapport de contrôle PeriScanG20.")
                            if (!ok) scope.launch { snack.showSnackbar("Aucune application de messagerie installée.") }
                        }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                            Icon(Icons.Filled.Email, null); Text("  E-mail")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { PdfActions.print(context, file, file.nameWithoutExtension) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Print, null); Text("  Imprimer")
                        }
                        FilledTonalButton(onClick = {
                            if (!PdfActions.open(context, file)) scope.launch { snack.showSnackbar("Aucune application ne peut ouvrir les PDF.") }
                        }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, null); Text("  Ouvrir")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { savePdf.launch(vm.suggestedName()) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Download, null); Text("  Enregistrer", maxLines = 1)
                        }
                        FilledTonalButton(onClick = { saveCsv.launch(vm.csvName()) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.TableChart, null); Text("  CSV", maxLines = 1)
                        }
                    }
                    Text(
                        "Fichier : ${file.name} — conservé dans l'application.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        if (s.pageCount > s.previews.size) "APERÇU (${s.previews.size} premières pages sur ${s.pageCount})" else "APERÇU",
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    )
                }
            }
            itemsIndexed(s.previews) { i, bmp ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        bmp.asImageBitmap(),
                        contentDescription = "Page ${i + 1}",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp).border(1.dp, MaterialTheme.colorScheme.outline),
                    )
                    Text("Page ${i + 1} / ${s.pageCount}", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
