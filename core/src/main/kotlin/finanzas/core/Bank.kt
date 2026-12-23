package finanzas.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/*
 * Exportación de transacciones de Trade Republic (desde abril de 2026).
 * No hay documentación oficial; cabecera observada:
 * datetime,date,account_type,category,type,asset_class,name,symbol,shares,price,amount,fee,tax,
 * currency,original_amount,original_currency,fx_rate,description,transaction_id,
 * counterparty_name,counterparty_iban,payment_reference,mcc_code
 * Punto decimal; salidas en negativo.
 */

/** amount en céntimos, con signo: negativo = sale dinero. */
data class BankRow(
    val date: LocalDate,
    val amount: Long,
    val name: String,
    val card: Boolean,
    val salary: Boolean = false,
    /** Código de actividad del comercio (MCC), solo en pagos con tarjeta. */
    val mcc: String = "",
)

/** Variación de efectivo de cualquier apunte, inversiones incluidas. */
data class CashEntry(val date: LocalDate, val amount: Long)

data class BankFile(
    val rows: List<BankRow>,
    val from: LocalDate?,
    val to: LocalDate?,
    /** Líneas que no se han podido leer (número de registro). */
    val unreadable: List<Int>,
    val trades: List<Trade> = emptyList(),
    /** Operaciones societarias y entregas que no se contabilizan. */
    val ignoredTrades: Int = 0,
    val cash: List<CashEntry> = emptyList(),
)

internal fun splitCsv(text: String, sep: Char): List<List<String>> {
    val records = mutableListOf<List<String>>()
    var record = mutableListOf<String>()
    val cell = StringBuilder()
    var quoted = false
    var i = 0
    fun endCell() { record.add(cell.toString()); cell.clear() }
    fun endRecord() {
        endCell()
        if (record.any { it.isNotBlank() }) records.add(record)
        record = mutableListOf()
    }
    while (i < text.length) {
        val c = text[i]
        if (quoted) {
            if (c == '"' && text.getOrNull(i + 1) == '"') { cell.append('"'); i++ }
            else if (c == '"') quoted = false
            else cell.append(c)
        } else when (c) {
            '"' -> quoted = true
            sep -> endCell()
            '\n' -> endRecord()
            '\r' -> Unit
            else -> cell.append(c)
        }
        i++
    }
    require(!quoted) { "CSV cortado: hay comillas sin cerrar" }
    if (cell.isNotEmpty() || record.isNotEmpty()) endRecord()
    return records
}

private fun cents(text: String): Long =
    if (text.isBlank()) 0 else BigDecimal(text.trim()).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()

/** Solo se quedan los movimientos de dinero del día a día: tarjeta, transferencias y domiciliaciones. */
fun parseTradeRepublic(text: String): BankFile {
    val clean = text.removePrefix("\uFEFF")
    val header = clean.lineSequence().firstOrNull().orEmpty()
    val sep = if (header.count { it == ';' } > header.count { it == ',' }) ';' else ','
    val records = splitCsv(clean, sep)
    val columns = records.firstOrNull().orEmpty().map { it.trim().lowercase() }
    val needed = listOf("date", "category", "type", "amount", "transaction_id")
    require(columns.containsAll(needed)) { "No parece el CSV de transacciones de Trade Republic" }

    val rows = mutableListOf<BankRow>()
    val unreadable = mutableListOf<Int>()
    val seen = mutableSetOf<String>()
    val trades = mutableListOf<Trade>()
    var ignored = 0
    val cash = mutableListOf<CashEntry>()
    var from: LocalDate? = null
    var to: LocalDate? = null
    records.drop(1).forEachIndexed { index, r ->
        fun get(name: String) = columns.indexOf(name).let { if (it < 0) "" else r.getOrNull(it).orEmpty().trim() }
        try {
            require(r.size == columns.size)
            val date = LocalDate.parse(get("date"))
            from = minOf(from ?: date, date)
            to = maxOf(to ?: date, date)
            val id = get("transaction_id")
            if (id.isNotEmpty() && !seen.add(id)) return@forEachIndexed
            val type = get("type")
            val delta = cents(get("amount")) - Math.abs(cents(get("fee"))) + cents(get("tax"))
            if (delta != 0L) cash.add(CashEntry(date, delta))
            val card = type.startsWith("CARD_TRANSACTION")
            val category = get("category")
            val kind = when {
                category == "TRADING" && type == "BUY" -> TradeKind.BUY
                category == "TRADING" && type == "SELL" -> TradeKind.SELL
                category == "CASH" && type == "PRIVATE_MARKET_BUY" -> TradeKind.BUY
                category == "CASH" && type == "DIVIDEND" -> TradeKind.DIVIDEND
                category == "CASH" && type == "INTEREST_PAYMENT" -> TradeKind.INTEREST
                else -> null
            }
            val daily = category == "CASH" && (card || type.startsWith("TRANSFER"))
            if (kind == null && !daily) {
                if (category == "CORPORATE_ACTION" || category == "DELIVERY") ignored++
                return@forEachIndexed
            }
            require(get("amount").isNotEmpty())
            // La comisión siempre resta; el impuesto viene con su signo.
            val net = cents(get("amount")) - Math.abs(cents(get("fee")))
            val name = get("name").ifEmpty { get("counterparty_name") }.ifEmpty { get("description") }
            if (kind != null) {
                val shares = get("shares").ifEmpty { "0" }
                BigDecimal(shares)
                val isin = get("symbol")
                val key = id.ifEmpty { "$date|$type|$isin|$net|$shares" }
                trades.add(Trade(key, date, kind, isin, name, shares, net + cents(get("tax"))))
            } else {
                val text = listOf(get("description"), get("payment_reference"), name).joinToString(" ")
                rows.add(BankRow(date, net, name, card, net > 0 && !card && isSalary(text), get("mcc_code")))
            }
        } catch (e: Exception) {
            unreadable.add(index + 2)
        }
    }
    return BankFile(rows, from, to, unreadable, trades, ignored, cash)
}

data class Mismatch(val bank: BankRow, val app: Movement)

data class Review(
    val matched: Int,
    /** Cargos del banco que no están en la app. */
    val missing: List<BankRow>,
    val differentAmount: List<Mismatch>,
    /** Gastos de la app (no en efectivo) que el banco no tiene: repetidos, mal fechados u otro banco. */
    val notInBank: List<Movement>,
    val refunds: List<BankRow>,
    val salaries: List<BankRow> = emptyList(),
)

private const val WINDOW = 3L

private fun near(a: LocalDate, b: LocalDate) = Math.abs(ChronoUnit.DAYS.between(a, b)) <= WINDOW

fun Data.review(file: BankFile, since: LocalDate): Review {
    val to = file.to ?: return Review(0, emptyList(), emptyList(), emptyList(), emptyList())
    val from = maxOf(since, file.from!!)
    val charges = file.rows.filter { it.amount < 0 && it.date >= since }.sortedBy { it.date }
    // Los de unos días antes pueden casar, pero no se denuncian.
    val candidates = movements
        .filter { it.kind == Kind.EXPENSE && (it.method != "Efectivo" || it.category == "Efectivo") }
        .filterNot { it.id.startsWith(STATEMENT_ID) }
        .filter { it.date >= from.minusDays(WINDOW) && it.date <= to.plusDays(WINDOW) }
        .sortedBy { it.date }

    val free = candidates.toMutableList()
    val missing = mutableListOf<BankRow>()
    var matched = 0
    // Con ambos ordenados por fecha, coger el primero válido maximiza las parejas.
    for (row in charges) {
        val hit = free.firstOrNull { it.amount == -row.amount && near(it.date, row.date) }
        if (hit == null) missing.add(row) else { free.remove(hit); matched++ }
    }
    val different = mutableListOf<Mismatch>()
    for (row in missing.toList()) {
        val limit = maxOf(100L, -row.amount / 5)
        val hit = free.filter { near(it.date, row.date) && Math.abs(it.amount + row.amount) <= limit }
            .minByOrNull { Math.abs(it.amount + row.amount) } ?: continue
        free.remove(hit)
        missing.remove(row)
        different.add(Mismatch(row, hit))
    }
    return Review(
        matched = matched,
        missing = missing,
        differentAmount = different,
        notInBank = free.filter { it.date in from..to },
        refunds = file.rows.filter { it.card && it.amount > 0 && it.date >= since },
        salaries = file.rows.filter { row ->
            row.salary && row.date >= since && movements.none {
                it.kind == Kind.INCOME && it.category == SALARY && near(it.date, row.date)
            }
        },
    )
}
