package com.daniel.finanzas.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import finanzas.core.cycleEnd
import finanzas.core.cycleStart
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortDate = DateTimeFormatter.ofPattern("d MMM yy", Locale("es", "ES"))
fun LocalDate.pretty(): String = format(shortDate)
fun YearMonth.label(): String = "%d/%02d".format(year, monthValue)
fun YearMonth.range(payDay: Int) = "${cycleStart(this, payDay).pretty()} → ${cycleEnd(this, payDay).pretty()}"

/** Importe en céntimos como texto editable. */
fun Long.editable(): String {
    val abs = Math.abs(this)
    return (if (this < 0) "-" else "") + "${abs / 100},${(abs % 100).toString().padStart(2, '0')}"
}

@Composable
fun CycleSelector(cycle: YearMonth, payDay: Int, onChange: (YearMonth) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ onChange(cycle.minusMonths(1)) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Ciclo anterior")
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(cycle.label(), fontWeight = FontWeight.Bold)
            Text(cycle.range(payDay), style = MaterialTheme.typography.bodySmall)
        }
        IconButton({ onChange(cycle.plusMonths(1)) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Ciclo siguiente")
        }
    }
}

@Composable
fun Stat(title: String, value: String, modifier: Modifier = Modifier) {
    ElevatedCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
            Text(value, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun Line(left: String, right: String, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        val weight = if (bold) FontWeight.Bold else FontWeight.Normal
        Text(left, Modifier.weight(1f), fontWeight = weight)
        Text(right, fontWeight = weight)
    }
}

@Composable
fun Field(label: String, value: String, onChange: (String) -> Unit, number: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text),
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Picker(label: String, value: String, options: List<String>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(open, { open = it }) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(open, { open = false }) {
            options.forEach {
                DropdownMenuItem(text = { Text(it.ifEmpty { "Ninguno" }) }, onClick = { onPick(it); open = false })
            }
        }
    }
}

@Composable
fun Confirm(text: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(text) },
        confirmButton = { TextButton({ onConfirm(); onDismiss() }) { Text("Confirmar") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
}
