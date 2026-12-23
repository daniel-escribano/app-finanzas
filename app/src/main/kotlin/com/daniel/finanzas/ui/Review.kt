package com.daniel.finanzas.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.daniel.finanzas.MainViewModel
import finanzas.core.*
import java.time.LocalDate
import java.util.UUID

private const val MILLIS_PER_DAY = 86_400_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(vm: MainViewModel, onClose: () -> Unit, onAdd: (Movement) -> Unit, onEdit: (Movement) -> Unit) {
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) vm.loadBank(it)
    }
    val data = vm.data
    val start = data.startOf(data.config.start)
    val firstExpense = data.movements.filter { it.kind == Kind.EXPENSE }.minOfOrNull { it.date }
    var chosen by rememberSaveable { mutableStateOf<Long?>(null) }
    var picking by remember { mutableStateOf(false) }
    val since = chosen?.let(LocalDate::ofEpochDay) ?: minOf(start, firstExpense ?: start)

    BackHandler(onBack = onClose)
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClose) { Text("Volver") }
                Button({ open.launch(arrayOf("*/*")) }) { Text("Elegir CSV") }
            }
            val file = vm.bank
            if (file == null) {
                Text("En Trade Republic: Extractos → Exportar transacciones. Guarda el CSV y ábrelo aquí.")
                return@Column
            }
            val r = data.review(file, since)
            OutlinedButton({ picking = true }, Modifier.fillMaxWidth()) { Text("Revisar desde: ${since.pretty()}") }
            Text("El fichero llega hasta ${file.to?.pretty() ?: "—"}. Coinciden ${r.matched} gastos.")
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (file.unreadable.isNotEmpty()) item {
                    Text(
                        "No he podido leer las líneas ${file.unreadable.take(20).joinToString()} " +
                            "(${file.unreadable.size} en total). Revísalas a mano.",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (r.salaries.isEmpty() && r.missing.isEmpty() && r.differentAmount.isEmpty() && r.notInBank.isEmpty()) {
                    item { Text("Sin errores en este rango.") }
                }
                section("Nóminas sin apuntar (toca para añadir)", r.salaries.size)
                items(r.salaries) { row ->
                    Flag(row.name, row.date.pretty(), formatCents(row.amount)) {
                        onAdd(
                            Movement(
                                UUID.randomUUID().toString(), row.date, Kind.INCOME, SALARY, row.amount,
                                "Transferencia bancaria", row.name,
                            )
                        )
                    }
                }
                section("Faltan en la app (toca para añadir)", r.missing.size)
                items(r.missing) { row ->
                    Flag(row.name, "${row.date.pretty()} · ${if (row.card) "Tarjeta" else "Transferencia"}", formatCents(-row.amount)) {
                        onAdd(
                            Movement(
                                UUID.randomUUID().toString(), row.date, Kind.EXPENSE, data.guessCategory(row), -row.amount,
                                if (row.card) "Tarjeta" else "Transferencia bancaria", row.name,
                            )
                        )
                    }
                }
                section("Importe distinto (toca para corregir)", r.differentAmount.size)
                items(r.differentAmount) { (row, app) ->
                    Flag(
                        row.name, "${row.date.pretty()} · banco ${formatCents(-row.amount)}",
                        "app ${formatCents(app.amount)}",
                    ) { onEdit(app) }
                }
                section("En la app pero no en el banco", r.notInBank.size)
                items(r.notInBank) { m ->
                    Flag(m.category, "${m.date.pretty()} · ${m.method} ${m.note}", formatCents(m.amount)) { onEdit(m) }
                }
                section("Devoluciones a la tarjeta (revísalas)", r.refunds.size)
                items(r.refunds) { row -> Flag(row.name, row.date.pretty(), formatCents(row.amount)) {} }
            }
        }
    }
    if (picking) {
        val state = rememberDatePickerState(initialSelectedDateMillis = since.toEpochDay() * MILLIS_PER_DAY)
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton({
                    state.selectedDateMillis?.let { chosen = it / MILLIS_PER_DAY }
                    picking = false
                }) { Text("Aceptar") }
            },
        ) { DatePicker(state) }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(title: String, count: Int) {
    if (count > 0) item { Text("$title: $count", style = MaterialTheme.typography.titleMedium) }
}

@Composable
private fun Flag(title: String, detail: String, amount: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(12.dp)) {
            Line(title.ifEmpty { "Sin nombre" }, amount, bold = true)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}
