package finanzas.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class XlsxTest {
    private fun xlsx(vararg parts: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            parts.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test fun readsStatementWithNumericDates() {
        val ns = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        fun s(ref: String, i: Int) = """<c r="$ref" t="s"><v>$i</v></c>"""
        val bytes = xlsx(
            "xl/sharedStrings.xml" to "<sst xmlns=\"$ns\">" +
                listOf("Fecha", "Concepto", "Importe", "COMPRA CONSUM").joinToString("") { "<si><t>$it</t></si>" } + "</sst>",
            "xl/worksheets/sheet1.xml" to "<worksheet xmlns=\"$ns\"><sheetData>" +
                "<row>${s("A1", 0)}${s("C1", 1)}${s("D1", 2)}</row>" +
                "<row><c r=\"A2\" s=\"1\"><v>46366</v></c>${s("C2", 3)}<c r=\"D2\"><v>-45.899999999999999</v></c></row>" +
                "</sheetData></worksheet>",
        )
        val row = statementFrom(readXlsx(bytes)).rows.single()
        assertEquals(LocalDate.of(2026, 12, 10), row.date)
        assertEquals(-4_590L, row.amount)
        assertEquals("COMPRA CONSUM", row.concept)
    }

    @Test fun recurringTransferIsSalaryAndOwnTransfersAreSkipped() {
        fun row(id: String, date: String, amount: Long, concept: String) =
            StatementRow(id, LocalDate.parse(date), amount, concept)
        val p = Data().proposeImport(
            listOf(
                row("a", "2026-10-29", 128_000, "trf. empresa sa"),
                row("b", "2026-11-27", 128_000, "trf. empresa sa"),
                row("c", "2026-11-28", -200_000, "trf.ana perez"),
                row("d", "2026-11-28", -3_000, "tj-e.s. maritimo"),
                row("e", "2026-11-29", -3_000, "tj-e s alcampo"),
            ),
            holder = "Ana Perez",
        )
        assertEquals(listOf(SALARY, SALARY), p.take(2).map { it.movement.category })
        assertEquals(false, p[2].include)
        assertEquals(listOf("Transporte", "Transporte"), p.drop(3).map { it.movement.category })
    }

    @Test fun openingBalanceIsTheEveOfTheStart() {
        val day = LocalDate.of(2026, 12, 22)
        // Lo más reciente primero, como lo da el banco.
        val rows = listOf(
            StatementRow("c", day, 500, "x", 9_999),
            StatementRow("b", day.minusDays(1), -100, "x", 4_000),
            StatementRow("a", day.minusDays(1), -100, "x", 4_100),
        )
        val broker = BankFile(
            rows = emptyList(), from = day.minusDays(30), to = day, unreadable = emptyList(),
            trades = listOf(Trade("t", day.minusDays(9), TradeKind.BUY, "IE", "MSCI", "1", -300)),
            cash = listOf(CashEntry(day.minusDays(10), 1_000), CashEntry(day.minusDays(9), -300), CashEntry(day, 50)),
        )
        assertEquals(Opening(4_000, 700, 300), openingAt(day, rows, broker))
        assertEquals(null, openingAt(day.plusDays(5), rows, broker))
    }

    @Test fun refundsReduceSpendingButNotTheBalance() {
        val day = LocalDate.of(2026, 12, 29)
        fun rows(vararg r: Pair<Long, String>) = r.mapIndexed { i, (a, c) -> StatementRow("rv:$i", day, a, c) }
        val p = Data().proposeImport(
            rows(-5_000L to "tj-cena", 2_000L to "abono bizum - cena", 700L to "ingreso en efectivo"),
        ).map { it.movement }
        assertEquals(listOf("Ocio y Restauración", REFUND, "Otros ingresos"), p.map { it.category })
        val d = Data(movements = p)
        val cycle = d.cycleOf(day)
        val summary = d.planYear(0).first { it.cycle == cycle }
        assertEquals(3_000, summary.expenses)
        assertEquals(3_000, summary.budgeted)
        assertEquals(Data().config.firstIncome + 700, summary.income)
        assertEquals(2_000, d.refundedIn(cycle))
    }

    @Test fun suggestsFromMerchantCodeAndSpotsOwnTransfers() {
        val day = LocalDate.of(2026, 12, 5)
        assertEquals("Ocio y Restauración", Data().guessCategory(BankRow(day, -3_000, "NEKOSAN", true, mcc = "5812")))
        val out = StatementRow("rv:x", day, -200_000, "TRANSFERENCIA")
        val received = listOf(BankRow(day.plusDays(1), 200_000, "Yo", false))
        assertEquals(false, Data().proposeImport(listOf(out), received).single().include)
    }
}
