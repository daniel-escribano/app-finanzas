package finanzas.core

import java.time.LocalDate
import java.time.YearMonth

fun cycleOf(date: LocalDate, payDay: Int): YearMonth {
    val month = YearMonth.from(date)
    return if (date.dayOfMonth >= payDay) month else month.minusMonths(1)
}

fun cycleStart(cycle: YearMonth, payDay: Int): LocalDate = cycle.atDay(payDay)

fun cycleEnd(cycle: YearMonth, payDay: Int): LocalDate = cycle.plusMonths(1).atDay(payDay).minusDays(1)

/** Una nómina que llega unos días antes del cobro pertenece al ciclo siguiente. */
fun defaultCycle(date: LocalDate, category: String, payDay: Int): YearMonth {
    val byDate = cycleOf(date, payDay)
    val early = category == SALARY && date.dayOfMonth in (payDay - 10) until payDay
    return if (early) byDate.plusMonths(1) else byDate
}

/** El ciclo empieza el día en que entra su nómina; sin ella, el día de cobro habitual. */
fun Data.startOf(cycle: YearMonth): LocalDate {
    val usual = cycle.atDay(config.payDay)
    return movements
        .filter { it.kind == Kind.INCOME && it.category == SALARY && salaryCycle(it) == cycle }
        .filter { it.date >= usual.minusDays(10) && it.date <= usual.plusDays(7) }
        .maxByOrNull { it.amount }?.date ?: usual
}

fun Data.endOf(cycle: YearMonth): LocalDate = startOf(cycle.plusMonths(1)).minusDays(1)

fun Data.cycleOf(date: LocalDate): YearMonth {
    var cycle = YearMonth.from(date).plusMonths(1)
    while (date < startOf(cycle)) cycle = cycle.minusMonths(1)
    return cycle
}

private fun Data.salaryCycle(m: Movement) = m.cycle ?: defaultCycle(m.date, SALARY, config.payDay)

fun Data.cycleFor(m: Movement): YearMonth = when {
    m.kind == Kind.INCOME && m.category == SALARY -> salaryCycle(m)
    else -> m.cycle ?: cycleOf(m.date)
}

data class CycleSummary(
    val cycle: YearMonth,
    val openingBalance: Long,
    val income: Long,
    val plannedSaving: Long,
    val expenses: Long,
    /** Gastos que consumen el tope mensual (sin colchón). */
    val budgeted: Long,
    val saved: Long,
    val closingBalance: Long,
)

private fun Data.summary(cycle: YearMonth, opening: Long): CycleSummary {
    val mine = movements.filter { cycleFor(it) == cycle }
    val (refunds, incomes) = mine.filter { it.kind == Kind.INCOME }.partition { it.category == REFUND }
    val refunded = refunds.sumOf { it.amount }
    val salaries = incomes.filter { it.category == SALARY }
    val planned = if (cycle == config.start) config.firstIncome else config.income
    val base = if (salaries.isEmpty()) planned else salaries.sumOf { it.amount }
    val income = base + incomes.filter { it.category != SALARY }.sumOf { it.amount }
    val spent = mine.filter { it.kind == Kind.EXPENSE }
    val expenses = spent.sumOf { it.amount } - refunded
    return CycleSummary(
        cycle = cycle,
        openingBalance = opening,
        income = income,
        plannedSaving = planned - config.spendingCap,
        expenses = expenses,
        budgeted = spent.filter { it.method != CUSHION }.sumOf { it.amount } - refunded,
        saved = income - expenses,
        closingBalance = opening + income - expenses,
    )
}

/** Proyección de 12 ciclos. El año 0 empieza en config.start. */
fun Data.planYear(index: Int): List<CycleSummary> {
    var balance = config.initialBalance
    val all = (0 until 12 * (index + 1)).map { i ->
        summary(config.start.plusMonths(i.toLong()), balance).also { balance = it.closingBalance }
    }
    return all.takeLast(12)
}

data class Overview(
    val cycle: YearMonth,
    val balance: Long,
    val saved: Long,
    val margin: Long,
)

/** Los ciclos empezados cuentan enteros; de los futuros, solo lo ya registrado. */
fun Data.overview(today: LocalDate): Overview {
    val current = cycleOf(today)
    val shown = maxOf(current, config.start)
    var saved = 0L
    var cycle = config.start
    while (cycle <= current) {
        saved += summary(cycle, 0).saved
        cycle = cycle.plusMonths(1)
    }
    saved += movements
        .filter { cycleFor(it) >= config.start && cycleFor(it) > current }
        .sumOf { if (it.kind == Kind.INCOME) it.amount else -it.amount }
    return Overview(
        cycle = shown,
        balance = config.initialBalance + saved,
        saved = saved,
        margin = config.spendingCap - summary(shown, 0).budgeted,
    )
}

data class CategoryLine(val name: String, val budget: Long, val spent: Long)

fun Data.refundedIn(cycle: YearMonth): Long =
    movements.filter { it.kind == Kind.INCOME && it.category == REFUND && cycleFor(it) == cycle }.sumOf { it.amount }

/** Incluye categorías con gasto aunque ya no estén en Ajustes. Sin colchón. */
fun Data.breakdown(cycle: YearMonth): List<CategoryLine> {
    val spent = movements
        .filter { it.kind == Kind.EXPENSE && it.method != CUSHION && cycleFor(it) == cycle }
        .groupBy { it.category }
        .mapValues { (_, list) -> list.sumOf { it.amount } }
    val known = config.categories.map { CategoryLine(it.name, it.budget, spent[it.name] ?: 0) }
    val names = config.categories.map { it.name }.toSet()
    return known + spent.filterKeys { it !in names }.map { CategoryLine(it.key, 0, it.value) }
}

fun Data.spentOn(project: String): Long =
    movements.filter { it.kind == Kind.EXPENSE && it.project == project }.sumOf { it.amount }

data class ProjectTotals(val active: Long, val spent: Long, val committed: Long)

fun Data.projectTotals(): ProjectTotals {
    val open = projects.filter { it.state != "Cerrado" }
    return ProjectTotals(
        active = open.sumOf { it.budget },
        spent = projects.sumOf { spentOn(it.name) },
        committed = open.sumOf { (it.budget - spentOn(it.name)).coerceAtLeast(0) },
    )
}

/** Las de Ajustes más las fijas, sin repetir. */
fun Data.expenseCategories(): List<String> = (config.categories.map { it.name } + TRACKED).distinct()

/** Gastos de una categoría en un año del plan, incluidos los del colchón. */
fun Data.expensesInYear(category: String, year: Int): List<Movement> {
    val from = config.start.plusMonths(12L * year)
    val to = from.plusMonths(11)
    return movements
        .filter { it.kind == Kind.EXPENSE && it.category == category && cycleFor(it) in from..to }
        .sortedByDescending { it.date }
}

/** Regalos salen del ahorro anual salvo que se elija otra cosa. */
fun defaultMethod(category: String): String = if (category == GIFTS) CUSHION else METHODS[0]
