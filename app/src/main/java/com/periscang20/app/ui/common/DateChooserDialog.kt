package com.periscang20.app.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate

/**
 * Dialogue de choix d'une date avec le calendrier de période. La validation est
 * explicite (bouton « Valider ») : aucune date n'est retenue sans confirmation.
 */
@Composable
fun DateChooserDialog(
    title: String,
    initial: LocalDate?,
    periodStart: LocalDate,
    periodEnd: LocalDate,
    today: LocalDate,
    onConfirm: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    var picked by rememberSaveable { mutableStateOf(initial?.toEpochDay()) }
    val date = picked?.let { LocalDate.ofEpochDay(it) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PeriodCalendar(
                    selected = date,
                    periodStart = periodStart,
                    periodEnd = periodEnd,
                    today = today,
                    onSelect = { picked = it.toEpochDay() },
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (date == null) "Touchez une date." else "Sélection : ${Formats.dayLong(date)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { date?.let(onConfirm) }, enabled = date != null) {
                Text("Valider", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
