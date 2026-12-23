package finanzas.core

import java.text.Normalizer
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

/*
 * Extracto de cuenta (Ruralvia u otro banco español). El formato no está documentado,
 * así que las columnas se localizan por su nombre.
 */
const val STATEMENT_ID = "rv:"

data class StatementRow(
    val id: String,
    val date: LocalDate,
    val amount: Long,
    val concept: String,
    /** Saldo de la cuenta tras el apunte. */
    val balance: Long? = null,
)

data class Statement(
    val rows: List<StatementRow>,
    val unreadable: List<Int>,
    /** Titular de la cuenta, si el extracto lo indica. */
    val holder: String = "",
)

internal fun plain(text: String) =
    Normalizer.normalize(text.lowercase().trim(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

fun isSalary(text: String) = Regex("""\bnomina\b""").containsMatchIn(plain(text))

private val dateFormats = listOf("d/M/uuuu", "d-M-uuuu", "uuuu-M-d", "d/M/uu", "d.M.uuuu")
    .map { DateTimeFormatter.ofPattern(it).withResolverStyle(ResolverStyle.STRICT) }

private fun parseDate(text: String): LocalDate? {
    val first = text.trim().substringBefore(' ')
    // En XLSX las fechas son días desde el 30-12-1899.
    val serial = first.toBigDecimalOrNull()?.toInt()
    if (serial != null && serial in 30_000..80_000) return LocalDate.of(1899, 12, 30).plusDays(serial.toLong())
    return dateFormats.firstNotNullOfOrNull { runCatching { LocalDate.parse(first, it) }.getOrNull() }
}

private fun signedCents(text: String): Long? {
    var s = text.replace("EUR", "").replace("€", "").replace("\u00A0", "").replace(" ", "").replace('\u2212', '-')
    val negative = s.startsWith("-") || s.endsWith("-")
    s = s.removePrefix("-").removeSuffix("-").removePrefix("+")
    val value = parseCents(s) ?: return null
    return if (negative) -value else value
}

private class Columns(val date: Int, val concept: List<Int>, val amount: Int, val debit: Int, val credit: Int, val balance: Int)

private fun columnsOf(header: List<String>): Columns? {
    val names = header.map(::plain)
    fun find(vararg words: String) = names.indexOfFirst { n -> words.any { it in n } }
    val date = names.indexOfFirst { "fecha" in it && "valor" !in it }.takeIf { it >= 0 } ?: find("fecha")
    val amount = find("importe", "cantidad")
    val debit = find("cargo", "debe")
    val credit = find("abono", "haber")
    val concept = names.indices.filter { i ->
        listOf("concepto", "descripcion", "movimiento", "observaciones", "detalle")
            .any { it in names[i] } && "fecha" !in names[i] && "importe" !in names[i]
    }
    if (date < 0 || concept.isEmpty() || (amount < 0 && (debit < 0 || credit < 0))) return null
    return Columns(date, concept, amount, debit, credit, find("saldo"))
}

fun parseStatement(text: String): Statement {
    val clean = text.removePrefix("\uFEFF")
    for (sep in listOf(';', '\t', ',', '|')) {
        val records = runCatching { splitCsv(clean, sep) }.getOrNull() ?: continue
        // Los bancos suelen poner título y datos de la cuenta antes de la cabecera.
        if (records.take(25).none { columnsOf(it) != null }) continue
        return statementFrom(records)
    }
    throw IllegalArgumentException("No encuentro las columnas de fecha, concepto e importe")
}

/** Filas ya separadas en celdas, vengan de CSV o de XLSX. */
fun statementFrom(records: List<List<String>>): Statement {
        val at = records.take(25).indexOfFirst { columnsOf(it) != null }
        require(at >= 0) { "No encuentro las columnas de fecha, concepto e importe" }
        val c = columnsOf(records[at])!!
        val rows = mutableListOf<StatementRow>()
        val unreadable = mutableListOf<Int>()
        val seen = mutableMapOf<String, Int>()
        records.drop(at + 1).forEachIndexed { index, r ->
            fun get(i: Int) = r.getOrNull(i).orEmpty().trim()
            val date = parseDate(get(c.date))
            val amount = if (c.amount >= 0) signedCents(get(c.amount)) else {
                signedCents(get(c.credit))?.let { Math.abs(it) } ?: signedCents(get(c.debit))?.let { -Math.abs(it) }
            }
            if (date == null || amount == null) {
                // Los pies de página no traen fecha; una fila con fecha e importe ilegible sí importa.
                if (date != null || (c.amount >= 0 && get(c.amount).any { it.isDigit() })) unreadable.add(at + index + 2)
                return@forEachIndexed
            }
            val concept = c.concept.map(::get).filter { it.isNotEmpty() }.distinct().joinToString(" · ")
            val key = "$date|$amount|${plain(concept)}|${if (c.balance >= 0) get(c.balance) else ""}"
            val n = seen.merge(key, 1, Int::plus)
            val balance = if (c.balance >= 0) signedCents(get(c.balance)) else null
            rows.add(StatementRow("$STATEMENT_ID$key|$n", date, amount, concept, balance))
        }
        val holder = records.take(at).firstOrNull { plain(it.firstOrNull().orEmpty()) == "nombre" }?.getOrNull(1)
        return Statement(rows, unreadable, holder.orEmpty().trim())
}

/** Bizum, transferencias recibidas y devoluciones de compras. */
fun looksLikeRefund(concept: String): Boolean {
    val text = plain(concept)
    return "bizum" in text || text.startsWith("trf") || text.startsWith("dev")
}

data class Proposal(val movement: Movement, val include: Boolean, val reason: String = "")

// El orden importa: gasolineras antes que supermercados y "amazon prime" antes que "amazon".
private val keywords = listOf(
    "Efectivo" to "cajero|reintegro",
    GIFTS to "regalo",
    CAR to "norauto|recambio|oscaro|autodoc|taller|neumatic|midas",
    "Transporte" to "repsol|cepsa|galp|gasolin|carburante|\\beess\\b|\\be\\.? ?s\\.? |peaje|parking|renfe|fgv|metrovalencia|aeroporto",
    "Suscripciones y Móvil" to "netflix|spotify|movistar|vodafone|orange|digi\\b|amazon prime|google|anthropic",
    "Supermercado / Alimentación" to "mercadona|consum\\b|carref|lidl|aldi\\b|alcampo|supermercado",
    "Ocio y Restauración" to "restauran|restuval|\\bbar\\b|cafeter|cantina|vending|cine\\b|burger|kentacky|kentucky|pizz|ramen|\\bwok\\b|gelater|pomodoro|bowling|cena|comida|tiqets|musei",
    "Compras y Ropa" to "amazon|primor|druni|outfitters|media markt|pccomponentes|colchon",
    "Salud y Deporte" to "farmacia|gimnasio|decathlon|clinica",
)

private val merchantCodes = mapOf(
    "Supermercado / Alimentación" to listOf("5411", "5422", "5451", "5462", "5499"),
    "Ocio y Restauración" to listOf("5811", "5812", "5813", "5814", "7832", "7922", "7999"),
    "Compras y Ropa" to listOf("5311", "5611", "5621", "5631", "5641", "5651", "5661", "5691", "5699", "5944"),
    "Transporte" to listOf("4111", "4112", "4121", "4131", "4784", "5541", "5542", "7523"),
    CAR to listOf("5531", "5532", "5533", "7531", "7534", "7538"),
    "Suscripciones y Móvil" to listOf("4814", "4899", "5815", "5816", "5817", "5818"),
    "Salud y Deporte" to listOf("5912", "5941", "7997", "8011", "8021", "8099"),
    "Efectivo" to listOf("6010", "6011"),
)

/** Categoría probable de un pago con tarjeta: por código de comercio y, si no, por nombre. */
fun Data.guessCategory(row: BankRow): String {
    val known = expenseCategories()
    return merchantCodes.entries.firstOrNull { row.mcc in it.value && it.key in known }?.key ?: guessCategory(row.name)
}

fun Data.guessCategory(concept: String): String {
    val categories = expenseCategories()
    val hit = keywords.firstOrNull { it.first in categories && Regex(it.second).containsMatchIn(plain(concept)) }
    return hit?.first ?: categories.firstOrNull { it.startsWith("Otros") } ?: categories.first()
}

/** Lo ya importado no aparece; lo dudoso sale desmarcado. */
fun Data.proposeImport(
    rows: List<StatementRow>,
    incoming: List<BankRow> = emptyList(),
    holder: String = "",
): List<Proposal> {
    val owner = plain(holder)
    fun toSelf(concept: String) = owner.isNotEmpty() && owner in plain(concept)
    // Muchos bancos no escriben "nómina": una transferencia grande que se repite cada mes del mismo pagador lo es.
    val payers = rows
        .filter { it.amount >= 50_000 && plain(it.concept).startsWith("trf") && !toSelf(it.concept) }
        .groupBy { plain(it.concept) }
        .filterValues { list -> list.map { YearMonth.from(it.date) }.distinct().size >= 2 }
        .keys + movements.filter { it.kind == Kind.INCOME && it.category == SALARY && it.note.isNotBlank() }
        .map { plain(it.note) }
    // Entradas en Trade Republic: cada una puede explicar una salida de esta cuenta.
    val received = incoming.filter { it.amount > 0 && !it.card && !it.salary }.toMutableList()
    val known = movements.map { it.id }.toSet()
    val manual = movements.filterNot { it.id.startsWith(STATEMENT_ID) }.toMutableList()
    return rows.filter { it.id !in known && it.amount != 0L }.sortedBy { it.date }.map { row ->
        val kind = if (row.amount < 0) Kind.EXPENSE else Kind.INCOME
        val category = when {
            kind == Kind.EXPENSE -> guessCategory(row.concept)
            isSalary(row.concept) || plain(row.concept) in payers -> SALARY
            looksLikeRefund(row.concept) && !toSelf(row.concept) -> REFUND
            else -> INCOME_TYPES.last()
        }
        val method = if (category == GIFTS) CUSHION else if (Regex("^tj-|tarjeta|compra|tpv").containsMatchIn(plain(row.concept))) "Tarjeta" else "Transferencia bancaria"
        val movement = Movement(row.id, row.date, kind, category, Math.abs(row.amount), method, row.concept)
        val same = manual.firstOrNull {
            it.kind == kind && it.amount == movement.amount &&
                Math.abs(it.date.toEpochDay() - row.date.toEpochDay()) <= 3
        }
        if (same != null) manual.remove(same)
        val arrived = if (kind != Kind.EXPENSE) null else received.firstOrNull {
            it.amount == movement.amount && Math.abs(it.date.toEpochDay() - row.date.toEpochDay()) <= 3
        }
        if (arrived != null) received.remove(arrived)
        when {
            arrived != null -> Proposal(movement, false, "Entra ese día en Trade Republic: traspaso")
            same != null -> Proposal(movement, false, "Ya apuntado")
            toSelf(row.concept) -> Proposal(movement, false, "Transferencia a tu nombre: traspaso")
            Regex("trade republic|traspaso").containsMatchIn(plain(row.concept)) ->
                Proposal(movement, false, "Parece un traspaso entre tus cuentas")
            else -> Proposal(movement, true)
        }
    }
}

data class Opening(val account: Long, val brokerCash: Long, val invested: Long) {
    val total: Long get() = account + brokerCash + invested
}

/**
 * Dinero que había la víspera de `start`: saldo de la cuenta, efectivo en Trade Republic
 * e inversiones a coste. Null si algún fichero no cubre esa fecha.
 * El CSV de Trade Republic tiene que empezar en la apertura de la cuenta.
 */
fun openingAt(start: LocalDate, rows: List<StatementRow>, broker: BankFile): Opening? {
    val eve = start.minusDays(1)
    if (rows.isEmpty() || broker.unreadable.isNotEmpty()) return null
    if (rows.maxOf { it.date } < eve || (broker.to ?: return null) < eve) return null
    // Los bancos suelen listar lo más reciente primero.
    val chronological = if (rows.first().date > rows.last().date) rows.asReversed() else rows
    val account = chronological.sortedBy { it.date }.lastOrNull { it.date < start }?.balance ?: return null
    return Opening(
        account = account,
        brokerCash = broker.cash.filter { it.date < start }.sumOf { it.amount },
        invested = Data(trades = broker.trades.filter { it.date < start }).portfolio().invested,
    )
}
