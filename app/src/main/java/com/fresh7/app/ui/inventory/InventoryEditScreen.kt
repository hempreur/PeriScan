package com.fresh7.app.ui.inventory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fresh7.app.ui.common.BigButton
import com.fresh7.app.ui.common.DateChooserDialog
import com.fresh7.app.ui.common.Formats
import com.fresh7.app.ui.common.Fresh7TopBar
import com.fresh7.app.ui.common.LoadingBox
import com.fresh7.app.ui.common.PeriodCalendar
import com.fresh7.app.ui.common.WarningBanner
import com.fresh7.app.ui.common.fresh7ViewModel
import com.fresh7.app.ui.theme.Fresh7Colors
import java.time.LocalDate
import java.time.temporal.ChronoUnit

@Composable
fun InventoryEditScreen(onDone: () -> Unit) {
    val vm = fresh7ViewModel { c, h -> InventoryEditViewModel(c, h) }
    val s by vm.state.collectAsStateWithLifecycle()
    var picker by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(s.done) { if (s.done) onDone() }

    Scaffold(
        topBar = { Fresh7TopBar(if (s.isNew) "Nouvel inventaire" else "Modifier l'inventaire", onBack = onDone) },
    ) { padding ->
        if (s.loading) { LoadingBox(); return@Scaffold }
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val w = Modifier.fillMaxWidth().widthIn(max = 640.dp)
            if (s.locked) {
                Column(w) { WarningBanner("Cet inventaire est terminé. Vous pouvez modifier son nom et sa période ; les produits restent protégés.") }
            }
            OutlinedTextField(
                value = s.name,
                onValueChange = vm::setName,
                label = { Text("Nom de l'inventaire") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
                modifier = w,
            )
            Text("PÉRIODE DE GESTION", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = w)
            Row(w, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { picker = "start" }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                    Icon(Icons.Filled.CalendarMonth, null)
                    Column(Modifier.padding(start = 8.dp)) {
                        Text("Début", style = MaterialTheme.typography.labelSmall)
                        Text(Formats.date(s.start), fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedButton(onClick = { picker = "end" }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                    Icon(Icons.Filled.CalendarMonth, null)
                    Column(Modifier.padding(start = 8.dp)) {
                        Text("Fin", style = MaterialTheme.typography.labelSmall)
                        Text(Formats.date(s.end), fontWeight = FontWeight.Bold)
                    }
                }
            }
            val days = ChronoUnit.DAYS.between(s.start, s.end) + 1
            Row(w, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Durée :", style = MaterialTheme.typography.bodyMedium)
                listOf(3L, 7L, 14L, 30L).forEach { d ->
                    FilterChip(selected = days == d, onClick = { vm.setDuration(d) }, label = { Text("$d j") })
                }
            }
            Text(
                "Période ${Formats.period(s.start, s.end)} ($days jour${if (days > 1) "s" else ""})",
                color = Fresh7Colors.Green, fontWeight = FontWeight.SemiBold, modifier = w,
            )
            Column(w) {
                PeriodCalendar(
                    selected = null,
                    periodStart = s.start,
                    periodEnd = s.end,
                    today = LocalDate.now(),
                    onSelect = { d -> if (d.isBefore(s.start)) vm.setStartKeepEnd(d) else vm.setEnd(d) },
                )
                Text(
                    "Touchez une date pour ajuster la période. La période guide la saisie des DLC mais n'empêche jamais d'enregistrer une date extérieure.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            s.error?.let { Column(w) { WarningBanner(it, color = MaterialTheme.colorScheme.error) } }
            BigButton(
                if (s.isNew) "CRÉER L'INVENTAIRE" else "ENREGISTRER",
                Icons.Filled.Check,
                onClick = vm::save,
                enabled = !s.saving,
                modifier = w,
            )
        }
    }

    when (picker) {
        "start" -> DateChooserDialog(
            "Date de début", s.start, s.start, s.end, LocalDate.now(),
            onConfirm = { vm.setStart(it); picker = null }, onDismiss = { picker = null },
        )
        "end" -> DateChooserDialog(
            "Date de fin", s.end, s.start, s.end, LocalDate.now(),
            onConfirm = { vm.setEnd(it); picker = null }, onDismiss = { picker = null },
        )
    }
}
