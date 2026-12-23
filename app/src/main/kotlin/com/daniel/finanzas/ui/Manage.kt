package com.daniel.finanzas.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.daniel.finanzas.MainViewModel
import finanzas.core.*
import java.time.LocalDate

@Composable
fun Trips(vm: MainViewModel, today: LocalDate) {
    val data = vm.data
    val totals = data.projectTotals()
    var editing by remember { mutableStateOf<Project?>(null) }
    var adding by remember { mutableStateOf(false) }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("Presupuesto activo", formatCents(totals.active), Modifier.weight(1f))
            Stat("Gastado real", formatCents(totals.spent), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("Comprometido", formatCents(totals.committed), Modifier.weight(1f))
            Stat("Saldo libre", formatCents(data.overview(today).balance - totals.committed), Modifier.weight(1f))
        }
        data.projects.forEach { p ->
            val spent = data.spentOn(p.name)
            Card(Modifier.fillMaxWidth().clickable { editing = p }) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Line(p.name, p.state, bold = true)
                    Line("${formatCents(spent)} de ${formatCents(p.budget)}", "Quedan ${formatCents(p.budget - spent)}")
                    if (p.budget > 0) LinearProgressIndicator(
                        progress = { (spent.toFloat() / p.budget).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (p.note.isNotEmpty()) Text(p.note)
                }
            }
        }
        Button({ adding = true }, Modifier.fillMaxWidth()) { Text("Nuevo viaje o proyecto") }
    }
    if (adding || editing != null) ProjectDialog(vm, editing) { adding = false; editing = null }
}

@Composable
private fun ProjectDialog(vm: MainViewModel, old: Project?, onClose: () -> Unit) {
    var name by remember { mutableStateOf(old?.name ?: "") }
    var budget by remember { mutableStateOf(old?.budget?.editable() ?: "") }
    var state by remember { mutableStateOf(old?.state ?: PROJECT_STATES[0]) }
    var note by remember { mutableStateOf(old?.note ?: "") }
    var deleting by remember { mutableStateOf(false) }
    val cents = parseCents(budget)
    val taken = vm.data.projects.any { it.name == name.trim() && it.name != old?.name }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (old == null) "Nuevo proyecto" else "Editar proyecto") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Nombre", name, { name = it })
                Field("Presupuesto (€)", budget, { budget = it }, number = true)
                Picker("Estado", state, PROJECT_STATES) { state = it }
                Field("Notas", note, { note = it })
                if (old != null) TextButton({ deleting = true }) { Text("Borrar", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                { vm.saveProject(old?.name, Project(name.trim(), cents!!, state, note.trim())); onClose() },
                enabled = name.isNotBlank() && !taken && cents != null,
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClose) { Text("Cancelar") } },
    )
    if (deleting && old != null) {
        Confirm("¿Borrar el proyecto? Sus gastos se conservan.", { deleting = false }) {
            vm.deleteProject(old.name); onClose()
        }
    }
}

@Composable
fun Settings(vm: MainViewModel) {
    val c = vm.data.config
    var income by remember(c) { mutableStateOf(c.income.editable()) }
    var saving by remember(c) { mutableStateOf(c.saving.editable()) }
    var initial by remember(c) { mutableStateOf(c.initialBalance.editable()) }
    var first by remember(c) { mutableStateOf(c.firstIncome.editable()) }
    var payDay by remember(c) { mutableStateOf(c.payDay.toString()) }
    var category by remember { mutableStateOf<Int?>(null) }
    var pending by remember { mutableStateOf<Data?>(null) }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        if (it != null) vm.export(it)
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) pending = vm.read(it)
    }

    val i = parseCents(income)
    val s = parseCents(saving)
    val b = parseCents(initial)
    val f = parseCents(first)
    val d = payDay.toIntOrNull()?.takeIf { it in 1..28 }
    val valid = i != null && s != null && b != null && f != null && d != null && s <= i

    Column(
        Modifier.verticalScroll(rememberScrollState()).imePadding(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Field("Ingreso mensual (€)", income, { income = it }, number = true)
        Field("Ahorro objetivo (€)", saving, { saving = it }, number = true)
        Field("Saldo inicial (€)", initial, { initial = it }, number = true)
        Field("Ingreso del primer ciclo (€)", first, { first = it }, number = true)
        Field("Día de cobro habitual (1-28), si aún no hay nómina", payDay, { payDay = it }, number = true)
        Button(
            { vm.saveConfig(c.copy(income = i!!, saving = s!!, initialBalance = b!!, firstIncome = f!!, payDay = d!!)) },
            enabled = valid,
        ) { Text("Guardar cifras") }
        Text("Categorías", style = MaterialTheme.typography.titleMedium)
        Line("Tope de gasto", formatCents(c.spendingCap))
        Line("Sin asignar", formatCents(c.unassigned))
        c.categories.forEachIndexed { index, cat ->
            Box(Modifier.fillMaxWidth().clickable { category = index }.padding(vertical = 8.dp)) {
                Line(cat.name, formatCents(cat.budget))
            }
        }
        TextButton({ category = -1 }) { Text("Añadir categoría") }
        Text("Copia de seguridad", style = MaterialTheme.typography.titleMedium)
        Button({ export.launch("finanzas-${LocalDate.now()}.json") }) { Text("Exportar") }
        OutlinedButton({ import.launch(arrayOf("*/*")) }) { Text("Importar") }
        Spacer(Modifier.height(24.dp))
    }
    category?.let { CategoryDialog(vm, it) { category = null } }
    pending?.let { data ->
        Confirm("Se sustituirán todos los datos por los de la copia.", { pending = null }) { vm.restore(data) }
    }
}

@Composable
private fun CategoryDialog(vm: MainViewModel, index: Int, onClose: () -> Unit) {
    val categories = vm.data.config.categories
    val old = categories.getOrNull(index)
    var name by remember { mutableStateOf(old?.name ?: "") }
    var budget by remember { mutableStateOf(old?.budget?.editable() ?: "") }
    val cents = parseCents(budget)
    val taken = categories.any { it.name == name.trim() && it.name != old?.name }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Categoría") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Nombre", name, { name = it })
                Field("Presupuesto (€)", budget, { budget = it }, number = true)
                if (old != null) TextButton({ vm.deleteCategory(index); onClose() }) {
                    Text("Quitar (los gastos se conservan)", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                { vm.saveCategory(index, Category(name.trim(), cents!!)); onClose() },
                enabled = name.isNotBlank() && !taken && cents != null,
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClose) { Text("Cancelar") } },
    )
}
