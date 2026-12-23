package com.daniel.finanzas.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import finanzas.core.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

private val palette = listOf(
    0xFF3F5F92, 0xFFE07A5F, 0xFF3D9970, 0xFFF2B134, 0xFF8E6C8A,
    0xFF2A9D8F, 0xFFC1464F, 0xFF7A8B99, 0xFF9C6644, 0xFF5C6BC0,
).map { Color(it) }

private fun currentCycle(data: Data, today: LocalDate) =
    maxOf(data.cycleOf(today), data.config.start)

@Composable
private fun Page(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
fun Home(data: Data, today: LocalDate, onInvestments: () -> Unit, onStatement: () -> Unit) {
    val o = data.overview(today)
    val c = data.config
    Page {
        Stat("Margen de gasto del ciclo", formatCents(o.margin), Modifier.fillMaxWidth())
        val used = c.spendingCap - o.margin
        if (c.spendingCap > 0) LinearProgressIndicator(
            progress = { (used.toFloat() / c.spendingCap).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(8.dp),
            color = if (o.margin < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
        Text("${formatCents(used)} gastados de ${formatCents(c.spendingCap)}")
        Stat("Cuánto tengo (saldo)", formatCents(o.balance), Modifier.fillMaxWidth())
        Stat("Ahorrado en el plan", formatCents(o.saved), Modifier.fillMaxWidth())
        Stat(
            "Invertido (parte del saldo)", formatCents(data.portfolio().invested),
            Modifier.fillMaxWidth().clickable(onClick = onInvestments),
        )
        OutlinedButton(onStatement, Modifier.fillMaxWidth()) { Text("Importar extracto de Ruralvia") }
        val first = data.startOf(c.start)
        Text(
            if (today < first) "El plan empieza el ${first.pretty()}"
            else "Periodo ${o.cycle.label()} · ${data.range(o.cycle)}"
        )
    }
}

@Composable
fun Movements(data: Data, today: LocalDate, onReview: () -> Unit, onEdit: (Movement) -> Unit) {
    var selected by remember { mutableStateOf<YearMonth?>(null) }
    val cycle = selected ?: currentCycle(data, today)
    var filter by rememberSaveable { mutableStateOf<Kind?>(null) }
    val list = data.movements
        .filter { data.cycleFor(it) == cycle && (filter == null || it.kind == filter) }
        .sortedByDescending { it.date }
    Column {
        CycleSelector(data, cycle) { selected = it }
        OutlinedButton(onReview, Modifier.fillMaxWidth()) { Text("Revisar con Trade Republic") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(null to "Todos", Kind.EXPENSE to "Gastos", Kind.INCOME to "Ingresos").forEach { (kind, name) ->
                FilterChip(filter == kind, { filter = kind }, { Text(name) })
            }
        }
        if (list.isEmpty()) Text("Sin movimientos en este ciclo", Modifier.padding(16.dp))
        LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
            items(list, key = { it.id }) { m ->
                val sign = if (m.kind == Kind.INCOME) "+" else "-"
                ListItem(
                    headlineContent = { Text(m.category) },
                    supportingContent = {
                        Text(listOf(m.date.pretty(), m.method, m.note, m.project).filter { it.isNotEmpty() }.joinToString(" · "))
                    },
                    trailingContent = { Text(sign + formatCents(m.amount), fontWeight = FontWeight.Bold) },
                    modifier = Modifier.clickable { onEdit(m) },
                )
                HorizontalDivider()
            }
        }
    }
}

@Composable
fun Breakdown(data: Data, today: LocalDate) {
    var selected by remember { mutableStateOf<YearMonth?>(null) }
    val cycle = selected ?: currentCycle(data, today)
    val lines = data.breakdown(cycle)
    val gross = lines.sumOf { it.spent }
    val refunded = data.refundedIn(cycle)
    val total = gross - refunded
    val cash = data.movements
        .filter { it.kind == Kind.EXPENSE && it.category == "Efectivo" && data.cycleFor(it) == cycle }
        .sumOf { it.amount }
    Page {
        CycleSelector(data, cycle) { selected = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("Gasto", formatCents(total), Modifier.weight(1f))
            Stat("Margen", formatCents(data.config.spendingCap - total), Modifier.weight(1f))
        }
        if (refunded > 0) Line("Ya descontado en reembolsos", formatCents(refunded))
        Line("Retirado en efectivo", formatCents(cash))
        if (gross > 0) Canvas(Modifier.size(180.dp).align(Alignment.CenterHorizontally).padding(16.dp)) {
            var angle = -90f
            lines.forEachIndexed { i, line ->
                val sweep = 360f * line.spent / gross
                drawArc(palette[i % palette.size], angle, sweep, useCenter = false, style = Stroke(28.dp.toPx()))
                angle += sweep
            }
        }
        lines.forEachIndexed { i, line ->
            Column {
                val percent = if (gross > 0) line.spent * 100 / gross else 0
                Text("● ${line.name}", color = palette[i % palette.size], fontWeight = FontWeight.Bold)
                Line("${formatCents(line.spent)} de ${formatCents(line.budget)}", "$percent %")
                Line("Diferencia", formatCents(line.budget - line.spent))
            }
        }
        Line("Sin asignar", formatCents(data.config.unassigned), bold = true)
        Tracked(data, cycle)
    }
}

/** Coche y regalos: total del ciclo y del año del plan; al tocar, el detalle. */
@Composable
private fun Tracked(data: Data, cycle: YearMonth) {
    var open by remember { mutableStateOf("") }
    val year = (ChronoUnit.MONTHS.between(data.config.start, cycle).toInt() / 12).coerceAtLeast(0)
    Text("Seguimiento aparte", style = MaterialTheme.typography.titleMedium)
    TRACKED.forEach { name ->
        val list = data.expensesInYear(name, year)
        Card(Modifier.fillMaxWidth().clickable { open = if (open == name) "" else name }) {
            Column(Modifier.padding(12.dp)) {
                Line(name, if (open == name) "Ocultar" else "Ver", bold = true)
                Line("Este ciclo", formatCents(list.filter { data.cycleFor(it) == cycle }.sumOf { it.amount }))
                Line("Año del plan", formatCents(list.sumOf { it.amount }))
                Line("De ello, del ahorro", formatCents(list.filter { it.method == CUSHION }.sumOf { it.amount }))
                if (open == name) list.forEach {
                    Line("${it.date.pretty()} ${it.note}", formatCents(it.amount))
                }
            }
        }
    }
}

@Composable
fun Annual(data: Data) {
    var year by remember { mutableIntStateOf(0) }
    val rows = data.planYear(year)
    Page {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ year-- }, enabled = year > 0) { Text("Anterior") }
            Text(
                "${rows.first().cycle.label()} – ${rows.last().cycle.label()}",
                Modifier.weight(1f), fontWeight = FontWeight.Bold,
            )
            TextButton({ year++ }, enabled = year < 20) { Text("Siguiente") }
        }
        rows.forEach { r ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Line(r.cycle.label(), formatCents(r.closingBalance), bold = true)
                    Line("Saldo inicial", formatCents(r.openingBalance))
                    Line("Ingreso", formatCents(r.income))
                    Line("Ahorro plan", formatCents(r.plannedSaving))
                    Line("Gastos", formatCents(r.expenses))
                    Line("Ahorro real", formatCents(r.saved))
                }
            }
        }
        Line("Total ingresos", formatCents(rows.sumOf { it.income }), bold = true)
        Line("Total gastos", formatCents(rows.sumOf { it.expenses }), bold = true)
        Line("Total ahorro", formatCents(rows.sumOf { it.saved }), bold = true)
    }
}
