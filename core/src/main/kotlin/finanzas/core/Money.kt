package finanzas.core

import java.math.BigDecimal

/** Acepta "12", "12,5", "12.50" y "5.469,56". Devuelve céntimos o null. */
fun parseCents(text: String): Long? {
    var s = text.trim().removeSuffix("€").trim()
    if (s.contains(',')) {
        if (!Regex("""\d{1,3}(\.\d{3})+,\d{0,2}|\d+,\d{0,2}""").matches(s)) return null
        s = s.replace(".", "").replace(',', '.')
    } else if (Regex("""\d{1,3}(\.\d{3})+""").matches(s)) {
        s = s.replace(".", "")
    } else if (!Regex("""\d+(\.\d{0,2})?""").matches(s)) {
        return null
    }
    if (s.length > 12) return null
    return BigDecimal(s).movePointRight(2).toLong()
}

fun formatCents(cents: Long): String {
    val abs = Math.abs(cents)
    val units = (abs / 100).toString().reversed().chunked(3).joinToString(".").reversed()
    val sign = if (cents < 0) "-" else ""
    return "$sign$units,${(abs % 100).toString().padStart(2, '0')} €"
}
