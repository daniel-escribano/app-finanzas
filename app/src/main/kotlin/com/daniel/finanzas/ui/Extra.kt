package com.daniel.finanzas.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.daniel.finanzas.MainViewModel
import finanzas.core.*

@Composable
fun Investments(vm: MainViewModel, onClose: () -> Unit) {
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) vm.loadBank(it)
    }
    val p = vm.data.portfolio()
    BackHandler(onBack = onClose)
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClose) { Text("Volver") }
                Button({ open.launch(arrayOf("*/*")) }) { Text("Cargar CSV de Trade Republic") }
            }
            Stat("Invertido (a coste, no a valor de mercado)", formatCents(p.invested), Modifier.fillMaxWidth())
            Line("Ganancia realizada", formatCents(p.realized))
            Line("Dividendos", formatCents(p.dividends))
            Line("Intereses", formatCents(p.interest))
            val ignored = vm.bank?.ignoredTrades ?: 0
            if (ignored > 0) Text(
                "Hay $ignored operaciones societarias o entregas que no contabilizo.",
                color = MaterialTheme.colorScheme.error,
            )
            p.positions.forEach {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Line(it.name.ifEmpty { it.isin }, formatCents(it.cost), bold = true)
                        Text("${it.isin} · ${it.shares.stripTrailingZeros().toPlainString()} participaciones")
                    }
                }
            }
            if (p.positions.isEmpty()) Text("Carga el CSV con todo el historial para ver tus posiciones.")
        }
    }
}

@Composable
fun ImportScreen(vm: MainViewModel) {
    val list = vm.proposals ?: return
    fun change(index: Int, p: Proposal) {
        vm.proposals = list.toMutableList().also { it[index] = p }
    }
    BackHandler { vm.proposals = null }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val count = list.count { it.include }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton({ vm.proposals = null }) { Text("Cancelar") }
                val applies = vm.useOpening && vm.opening() != null
                Button({ vm.importProposals() }, enabled = count > 0 || applies) { Text("Importar $count") }
            }
            if (list.isEmpty()) Text("No hay movimientos nuevos en este fichero.")
            val opening = vm.opening()
            if (opening != null) Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(vm.useOpening, { vm.useOpening = it })
                    Column {
                        Line("Usar como saldo inicial", formatCents(opening.total), bold = true)
                        Text(
                            "Cuenta ${formatCents(opening.account)} + Trade Republic ${formatCents(opening.brokerCash)}" +
                                " + invertido ${formatCents(opening.invested)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            } else Text("Para calcular el saldo inicial, carga antes el CSV completo de Trade Republic.")
            if (vm.statementErrors.isNotEmpty()) Text(
                "Líneas ilegibles: ${vm.statementErrors.take(20).joinToString()} (${vm.statementErrors.size})",
                color = MaterialTheme.colorScheme.error,
            )
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(list, key = { _, p -> p.movement.id }) { i, p ->
                    val m = p.movement
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(p.include, { change(i, p.copy(include = it)) })
                                val sign = if (m.kind == Kind.INCOME) "+" else "-"
                                Column(Modifier.weight(1f)) {
                                    Line(m.date.pretty(), sign + formatCents(m.amount), bold = true)
                                    Text(m.note, style = MaterialTheme.typography.bodySmall)
                                    if (p.reason.isNotEmpty()) Text(p.reason, color = MaterialTheme.colorScheme.error)
                                }
                            }
                            val options = if (m.kind == Kind.INCOME) INCOME_TYPES else vm.data.expenseCategories()
                            Picker("Categoría", m.category, options) { change(i, p.copy(movement = m.copy(category = it))) }
                        }
                    }
                }
            }
        }
    }
}
