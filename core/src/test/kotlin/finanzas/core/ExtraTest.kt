package finanzas.core

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class ExtraTest {
    private val dec = YearMonth.of(2026, 12)
    private fun day(s: String) = LocalDate.parse(s)
    private fun salary(date: String) = Movement(date, day(date), Kind.INCOME, SALARY, 130_000, "Bizum")
    private fun spend(date: String) = Movement("s$date", day(date), Kind.EXPENSE, "Transporte", 100, "Tarjeta")

    @Test fun cycleStartsWhenSalaryArrives() {
        val data = Data(movements = listOf(salary("2026-12-22"), salary("2027-01-30")))
        assertEquals(day("2026-12-22"), data.startOf(dec))
        assertEquals(dec, data.cycleOf(day("2026-12-22")))
        assertEquals(dec.minusMonths(1), data.cycleOf(day("2026-12-21")))
        assertEquals(dec, data.cycleOf(day("2027-01-29")))
        assertEquals(dec.plusMonths(1), data.cycleOf(day("2027-01-30")))
        assertEquals(day("2027-01-29"), data.endOf(dec))
        assertEquals(dec, data.cycleFor(spend("2027-01-28")))
    }

    @Test fun withoutSalaryUsesUsualDay() {
        assertEquals(day("2026-12-28"), Data().startOf(dec))
    }

    @Test fun portfolioAtAverageCost() {
        fun t(id: String, kind: TradeKind, shares: String, amount: Long) =
            Trade(id, day("2026-12-0$id"), kind, "IE00", "MSCI", shares, amount)
        val p = Data(trades = listOf(
            t("1", TradeKind.BUY, "1.0", -10_000),
            t("2", TradeKind.BUY, "1.0", -20_000),
            t("3", TradeKind.SELL, "-1.0", 18_000),
            t("4", TradeKind.DIVIDEND, "0", 50),
        )).portfolio()
        assertEquals(15_000, p.invested)
        assertEquals(3_000, p.realized)
        assertEquals(50, p.dividends)
    }

    private val csv = """Cuenta: 1234
        |Fecha;Fecha valor;Concepto;Importe;Saldo
        |02/11/2026;02/11/2026;COMPRA TARJETA MERCADONA;-45,90;1.000,00
        |02/11/2026;02/11/2026;CAFE;-1,20;998,80
        |03/11/2026;03/11/2026;TRANSF NÓMINA EMPRESA;1.300,00;2.298,80
        |04/11/2026;04/11/2026;TRANSFERENCIA A TRADE REPUBLIC;-500,00;1.798,80
        |05/11/2026;05/11/2026;RARO;doce;1,00
        |Saldo final;;;;1.798,80
    """.trimMargin()

    @Test fun readsSpanishStatement() {
        val s = parseStatement(csv)
        assertEquals(listOf(-4_590L, -120L, 130_000L, -50_000L), s.rows.map { it.amount })
        assertEquals(listOf(7), s.unreadable)
        assertThrows(IllegalArgumentException::class.java) { parseStatement("a;b\n1;2") }
    }

    @Test fun proposesImportAndNeverDuplicates() {
        val rows = parseStatement(csv).rows
        val manual = Movement("m", day("2026-11-03"), Kind.EXPENSE, "Transporte", 120, "Tarjeta")
        val first = Data(movements = listOf(manual)).proposeImport(rows)
        assertEquals(listOf(true, false, true, false), first.map { it.include })
        assertEquals("Supermercado / Alimentación", first[0].movement.category)
        assertEquals(SALARY, first[2].movement.category)
        val after = Data(movements = first.filter { it.include }.map { it.movement })
        assertEquals(2, after.proposeImport(rows).size)
    }
}
