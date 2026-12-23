package com.daniel.finanzas.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.daniel.finanzas.MainViewModel
import finanzas.core.*
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

private const val DAY = 86_400_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MovementForm(vm: MainViewModel, old: Movement?, today: LocalDate, draft: Movement? = null, onClose: () -> Unit) {
    val data = vm.data
    var kind by rememberSaveable { mutableStateOf(old?.kind ?: draft?.kind ?: Kind.EXPENSE) }
    var amount by rememberSaveable { mutableStateOf((old ?: draft)?.amount?.editable() ?: "") }
    var day by rememberSaveable { mutableStateOf((old?.date ?: draft?.date ?: today).toEpochDay()) }
    var category by rememberSaveable { mutableStateOf(old?.category ?: draft?.category ?: "") }
    var method by rememberSaveable { mutableStateOf(old?.method ?: draft?.method ?: METHODS[0]) }
    var note by rememberSaveable { mutableStateOf(old?.note ?: draft?.note ?: "") }
    var project by rememberSaveable { mutableStateOf(old?.project ?: "") }
    var chosen by rememberSaveable { mutableStateOf(old?.cycle?.toString() ?: "") }
    var picking by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    val date = LocalDate.ofEpochDay(day)
    val categories = if (kind == Kind.INCOME) INCOME_TYPES else data.expenseCategories()
    val cycle = if (chosen.isNotEmpty()) YearMonth.parse(chosen) else if (category == SALARY) defaultCycle(date, category, data.config.payDay)
        else data.cycleOf(date)
    val cents = parseCents(amount)

    BackHandler(onBack = onClose)
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(if (old == null) "Nuevo movimiento" else "Editar movimiento", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(kind == Kind.EXPENSE, { kind = Kind.EXPENSE; category = "" }, { Text("Gasto") })
                FilterChip(kind == Kind.INCOME, {
                    kind = Kind.INCOME; category = ""; method = "Transferencia bancaria"; project = ""
                }, { Text("Ingreso") })
            }
            Field("Importe (€)", amount, { amount = it }, number = true)
            OutlinedButton({ picking = true }, Modifier.fillMaxWidth()) { Text("Fecha: ${date.pretty()}") }
            Picker(if (kind == Kind.INCOME) "Tipo de ingreso" else "Categoría", category, categories) {
                category = it
                // Solo en movimientos nuevos: al editar se respeta el método guardado.
                if (old == null && kind == Kind.EXPENSE) {
                    method = if (it == GIFTS) CUSHION else draft?.method ?: defaultMethod(it)
                }
            }
            Picker("Método", method, if (kind == Kind.INCOME) METHODS - CUSHION else METHODS) { method = it }
            if (kind == Kind.EXPENSE && data.projects.isNotEmpty()) {
                Picker("Viaje / proyecto", project, listOf("") + data.projects.map { it.name }) { project = it }
            }
            Field("Concepto / notas", note, { note = it })
            if (kind == Kind.INCOME) {
                Text("Cuenta en el ciclo")
                CycleSelector(data, cycle) { chosen = it.toString() }
            }
            Button(
                onClick = {
                    val natural = if (category == SALARY) defaultCycle(date, category, data.config.payDay) else data.cycleOf(date)
                    val override = cycle.takeIf { kind == Kind.INCOME && it != natural }
                    vm.saveMovement(
                        Movement(
                            old?.id ?: UUID.randomUUID().toString(), date, kind, category, cents!!, method,
                            note.trim(), project, override,
                        )
                    )
                    onClose()
                },
                enabled = cents != null && cents > 0 && category.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Guardar") }
            TextButton(onClose, Modifier.fillMaxWidth()) { Text("Cancelar") }
            if (old != null) TextButton({ deleting = true }, Modifier.fillMaxWidth()) {
                Text("Borrar", color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (picking) {
        val state = rememberDatePickerState(initialSelectedDateMillis = day * DAY)
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton({
                    state.selectedDateMillis?.let { day = it / DAY }
                    picking = false
                }) { Text("Aceptar") }
            },
        ) { DatePicker(state) }
    }
    if (deleting && old != null) {
        Confirm("¿Borrar este movimiento?", { deleting = false }) { vm.deleteMovement(old.id); onClose() }
    }
}
