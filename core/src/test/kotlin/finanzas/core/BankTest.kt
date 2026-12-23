package finanzas.core

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class BankTest {
    private val header = "datetime,date,account_type,category,type,asset_class,name,symbol,shares,price,amount,fee,tax,currency,original_amount,original_currency,fx_rate,description,transaction_id,counterparty_name,counterparty_iban,payment_reference,mcc_code"
    private fun row(date: String, type: String, amount: String, id: String, category: String = "CASH", name: String = "Tienda") =
        listOf("${date}T10:00:00Z", date, "DEFAULT", category, type, "", "\"$name\"", "", "", "", amount, "", "", "EUR", "", "", "", "", id, "", "", "", "").joinToString(",")
    private fun file(vararg rows: String) = parseTradeRepublic("\uFEFF" + (listOf(header) + rows).joinToString("\r\n"))
    private fun day(s: String) = LocalDate.parse(s)
    private fun spend(id: String, date: String, amount: Long, method: String = "Tarjeta") =
        Movement(id, day(date), Kind.EXPENSE, "Transporte", amount, method)

    @Test fun keepsOnlyEverydayMoney() {
        val f = file(
            row("2026-12-29", "CARD_TRANSACTION", "-12.500000", "1", name = "Bar, \"\"El\"\" 2"),
            row("2026-12-29", "CARD_TRANSACTION", "-12.500000", "1"),
            row("2026-12-30", "SPLIT", "", "2", category = "CORPORATE_ACTION"),
            row("2026-12-30", "INTEREST_PAYMENT", "3.10", "3"),
            row("2026-12-31", "TRANSFER_INSTANT_OUTBOUND", "-20.000000", "4"),
        )
        assertEquals(listOf(-1_250L, -2_000L), f.rows.map { it.amount })
        assertEquals("Bar, \"El\" 2", f.rows[0].name)
        assertTrue(f.unreadable.isEmpty())
    }

    @Test fun reportsWhatItCannotRead() {
        val f = file(row("2026-12-29", "CARD_TRANSACTION", "12,50", "1"), "roto,1")
        assertEquals(listOf(2, 3), f.unreadable)
        assertThrows(IllegalArgumentException::class.java) { parseTradeRepublic("a,b\n1,2") }
    }

    @Test fun flagsEachKindOfError() {
        val f = file(
            row("2026-12-29", "CARD_TRANSACTION", "-10.00", "1"),
            row("2026-12-29", "CARD_TRANSACTION", "-45.90", "2"),
            row("2026-12-30", "CARD_TRANSACTION", "-7.00", "3"),
            row("2027-01-05", "CARD_TRANSACTION", "5.00", "4"),
        )
        val data = Data(movements = listOf(
            spend("ok", "2026-12-31", 1_000),
            spend("dup", "2026-12-31", 1_000),
            spend("typo", "2026-12-29", 4_950),
            spend("cash", "2026-12-30", 300, "Efectivo"),
        ))
        val r = data.review(f, day("2026-12-28"))
        assertEquals(1, r.matched)
        assertEquals(listOf(-700L), r.missing.map { it.amount })
        assertEquals("typo", r.differentAmount.single().app.id)
        assertEquals(listOf("dup"), r.notInBank.map { it.id })
        assertEquals(500L, r.refunds.single().amount)
    }

    @Test fun ignoresWhatIsBeforeTheChosenDate() {
        val f = file(row("2026-12-01", "CARD_TRANSACTION", "-10.00", "1"))
        assertTrue(Data().review(f, day("2026-12-28")).missing.isEmpty())
    }
}
