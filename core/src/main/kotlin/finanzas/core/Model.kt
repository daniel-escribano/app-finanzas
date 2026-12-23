package finanzas.core

import java.time.LocalDate
import java.time.YearMonth

/** Todos los importes son céntimos. */
data class Category(val name: String, val budget: Long)

enum class Kind { EXPENSE, INCOME }

const val SALARY = "Nómina"
const val CAR = "Coche"
const val GIFTS = "Regalos"
/** Categorías fijas que se siguen aparte. */
val TRACKED = listOf(CAR, GIFTS)
const val CUSHION = "Colchón / Extraordinario"
/** Dinero que te devuelven de un gasto: resta del gasto en vez de contar como ingreso. */
const val REFUND = "Reembolso"
val INCOME_TYPES = listOf(SALARY, REFUND, "Paga extra", "Devolución", "Regalo", "Otros ingresos")
val METHODS = listOf("Tarjeta", "Efectivo", "Bizum", "Transferencia bancaria", CUSHION)
val PROJECT_STATES = listOf("Planificado", "En curso", "Cerrado")

data class Movement(
    val id: String,
    val date: LocalDate,
    val kind: Kind,
    val category: String,
    val amount: Long,
    val method: String,
    val note: String = "",
    val project: String = "",
    /** Ciclo elegido a mano; null = el que toca por fecha. */
    val cycle: YearMonth? = null,
)

data class Project(
    val name: String,
    val budget: Long,
    val state: String = PROJECT_STATES[0],
    val note: String = "",
)

data class Config(
    val payDay: Int = 28,
    val income: Long = 130_000,
    val saving: Long = 80_000,
    val initialBalance: Long = 1_590_000,
    val start: YearMonth = YearMonth.of(2026, 12),
    val firstIncome: Long = 540_000,
    val categories: List<Category> = listOf(
        Category("Efectivo", 5_000),
        Category("Supermercado / Alimentación", 13_000),
        Category("Ocio y Restauración", 7_000),
        Category("Transporte", 7_000),
        Category("Suscripciones y Móvil", 3_500),
        Category("Compras y Ropa", 2_000),
        Category("Salud y Deporte", 1_000),
        Category("Otros / Imprevistos", 1_500),
    ),
) {
    val spendingCap: Long get() = income - saving
    val unassigned: Long get() = spendingCap - categories.sumOf { it.budget }
}

data class Data(
    val config: Config = Config(),
    val movements: List<Movement> = emptyList(),
    val projects: List<Project> = emptyList(),
    val trades: List<Trade> = emptyList(),
)

enum class TradeKind { BUY, SELL, DIVIDEND, INTEREST }

/** amount: céntimos con signo, ya con comisión e impuestos. shares: decimal como texto. */
data class Trade(
    val id: String,
    val date: LocalDate,
    val kind: TradeKind,
    val isin: String,
    val name: String,
    val shares: String,
    val amount: Long,
)
