package com.periscang20.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.periscang20.app.ui.theme.BrandColors
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/**
 * Calendrier mensuel mettant en évidence la période de l'inventaire.
 * Toutes les dates restent sélectionnables (y compris hors période ou passées) :
 * la période guide la saisie mais ne bloque jamais une DLC réelle.
 */
@Composable
fun PeriodCalendar(
    selected: LocalDate?,
    periodStart: LocalDate,
    periodEnd: LocalDate,
    today: LocalDate,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val initial = YearMonth.from(selected ?: periodStart)
    var monthKey by rememberSaveable { mutableStateOf(initial.year * 12 + initial.monthValue - 1) }
    val month = YearMonth.of(monthKey / 12, monthKey % 12 + 1)

    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = { monthKey-- }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Mois précédent") }
            Text(
                Formats.month(month.atDay(1)),
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            IconButton(onClick = { monthKey++ }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Mois suivant") }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("L", "M", "M", "J", "V", "S", "D").forEach {
                Text(
                    it, modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val first = month.atDay(1)
        val offset = first.dayOfWeek.value - DayOfWeek.MONDAY.value
        val days = month.lengthOfMonth()
        val rows = (offset + days + 6) / 7
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (c in 0 until 7) {
                    val dayNum = r * 7 + c - offset + 1
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(vertical = 2.dp), contentAlignment = Alignment.Center) {
                        if (dayNum in 1..days) {
                            val date = month.atDay(dayNum)
                            DayCell(
                                date = date,
                                inPeriod = !date.isBefore(periodStart) && !date.isAfter(periodEnd),
                                isStart = date == periodStart,
                                isEnd = date == periodEnd,
                                selected = date == selected,
                                today = date == today,
                                past = date.isBefore(today),
                                onClick = { onSelect(date) },
                            )
                        }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(BrandColors.GreenLight))
                Spacer(Modifier.width(6.dp))
                Text("Période d'inventaire", style = MaterialTheme.typography.labelMedium)
            }
            TextButton(onClick = {
                val p = YearMonth.from(periodStart); monthKey = p.year * 12 + p.monthValue - 1
            }) { Text("Aller à la période") }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    inPeriod: Boolean,
    isStart: Boolean,
    isEnd: Boolean,
    selected: Boolean,
    today: Boolean,
    past: Boolean,
    onClick: () -> Unit,
) {
    val bandShape = when {
        isStart && isEnd -> RoundedCornerShape(50)
        isStart -> RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50)
        isEnd -> RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50)
        else -> RoundedCornerShape(0)
    }
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1.15f)
            .then(if (inPeriod) Modifier.background(BrandColors.GreenLight, bandShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .then(if (selected) Modifier.background(MaterialTheme.colorScheme.primary) else Modifier)
                .then(if (today && !selected) Modifier.border(2.dp, BrandColors.Orange, CircleShape) else Modifier)
                .clickable(onClick = onClick)
                .semantics {
                    contentDescription = Formats.dayLong(date) +
                        (if (inPeriod) ", dans la période" else ", hors période") +
                        (if (selected) ", sélectionnée" else "")
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                date.dayOfMonth.toString(),
                fontWeight = if (selected || today || inPeriod) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    selected -> MaterialTheme.colorScheme.onPrimary
                    inPeriod -> Color0B2E0F
                    past -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }
}

private val Color0B2E0F = androidx.compose.ui.graphics.Color(0xFF0B2E0F)
