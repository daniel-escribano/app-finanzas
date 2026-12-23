package finanzas.core

import java.text.Normalizer
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

/*
 * Extracto de cuenta (Ruralvia u otro banco español). El formato no está documentado,
 * así que las columnas se localizan por su nombre.
 */
const val STATEMENT_ID = "rv:"

data class StatementRow(val id: String, val date: LocalDate, val amount: Long, val concept: String)

data class Statement(val rows: List<StatementRow>, val unreadable: List<Int>)

internal fun plain(text: String) =
    Normalizer.normalize(text.lowercase().trim(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

fun isSalary(text: String) = Regex("""\bnomina\b""").containsMatchIn(plain(text))

private val dateFormats = listOf("d/M/uuuu", "d-M-uuuu", "uuuu-M-d", "d/M/uu", "d.M.uuuu")
    .map { DateTimeFormatter.ofPattern(it).withResolverStyle(ResolverStyle.STRICT) }

private fun parseDate(text: String): LocalDate? {
    val first = text.trim().substringBefore(' ')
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
        val at = records.take(25).indexOfFirst { columnsOf(it) != null }
        if (at < 0) continue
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
            rows.add(StatementRow("$STATEMENT_ID$key|$n", date, amount, concept))
        }
        return Statement(rows, unreadable)
    }
    throw IllegalArgumentException("No encuentro las columnas de fecha, concepto e importe")
}

data class Proposal(val movement: Movement, val include: Boolean, val reason: String = "")

private val keywords = listOf(
    "Efectivo" to "cajero|reintegro",
    CAR to "norauto|recambio|oscaro|autodoc|taller|neumatic|midas",
    "Transporte" to "repsol|cepsa|galp|gasolin|carburante|peaje|parking|renfe|metrovalencia",
    "Supermercado / Alimentación" to "mercadona|consum|carrefour|lidl|aldi|alcampo|supermercado",
    "Ocio y Restauración" to "restaurante|\\bbar\\b|cafeter|cine|burger|pizz",
    "Suscripciones y Móvil" to "netflix|spotify|movistar|vodafone|orange|digi|amazon prime",
    "Salud y Deporte" to "farmacia|gimnasio|decathlon|clinica",
)

private fun Data.guessCategory(concept: String): String {
    val categories = expenseCategories()
    val hit = keywords.firstOrNull { it.first in categories && Regex(it.second).containsMatchIn(plain(concept)) }
    return hit?.first ?: categories.firstOrNull { it.startsWith("Otros") } ?: categories.first()
}

/** Lo ya importado no aparece; lo dudoso sale desmarcado. */
fun Data.proposeImport(rows: List<StatementRow>): List<Proposal> {
    val known = movements.map { it.id }.toSet()
    val manual = movements.filterNot { it.id.startsWith(STATEMENT_ID) }.toMutableList()
    return rows.filter { it.id !in known && it.amount != 0L }.sortedBy { it.date }.map { row ->
        val kind = if (row.amount < 0) Kind.EXPENSE else Kind.INCOME
        val category = when {
            kind == Kind.EXPENSE -> guessCategory(row.concept)
            isSalary(row.concept) -> SALARY
            else -> INCOME_TYPES.last()
        }
        val method = if (Regex("tarjeta|compra|tpv").containsMatchIn(plain(row.concept))) "Tarjeta" else "Transferencia bancaria"
        val movement = Movement(row.id, row.date, kind, category, Math.abs(row.amount), method, row.concept)
        val same = manual.firstOrNull {
            it.kind == kind && it.amount == movement.amount &&
                Math.abs(it.date.toEpochDay() - row.date.toEpochDay()) <= 3
        }
        if (same != null) manual.remove(same)
        when {
            same != null -> Proposal(movement, false, "Ya apuntado")
            Regex("trade republic|traspaso").containsMatchIn(plain(row.concept)) ->
                Proposal(movement, false, "Parece un traspaso entre tus cuentas")
            else -> Proposal(movement, true)
        }
    }
}
