package finanzas.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class FinanceTest {
    private val dec = YearMonth.of(2026, 12)
    private fun day(s: String) = LocalDate.parse(s)
    private fun spend(date: String, amount: Long, method: String = "Tarjeta", cat: String = "Transporte") =
        Movement(date + amount + method, day(date), Kind.EXPENSE, cat, amount, method)
    private val salary = Movement("n", day("2026-12-22"), Kind.INCOME, SALARY, 546_956, "Transferencia bancaria", cycle = dec)

    @Test fun cycleBoundaries() {
        assertEquals(YearMonth.of(2026, 11), cycleOf(day("2026-12-27"), 28))
        assertEquals(dec, cycleOf(day("2026-12-28"), 28))
        assertEquals(dec, cycleOf(day("2027-01-27"), 28))
        assertEquals(day("2027-01-27"), cycleEnd(dec, 28))
    }

    @Test fun earlySalaryGoesToNextCycle() {
        assertEquals(dec, defaultCycle(day("2026-12-22"), SALARY, 28))
        assertEquals(YearMonth.of(2026, 11), defaultCycle(day("2026-12-22"), "Regalo", 28))
    }

    @Test fun figuresFromTheSheet() {
        val c = Config()
        assertEquals(50_000, c.spendingCap)
        assertEquals(10_000, c.unassigned)
        val year = Data().planYear(0)
        assertEquals(2_130_000, year.first().closingBalance)
        assertEquals(3_560_000, year.last().closingBalance)
        assertEquals(year.last().closingBalance, Data().planYear(1).first().openingBalance)
    }

    @Test fun salaryReplacesPlanAndIsNotCountedTwice() {
        val data = Data(movements = listOf(salary))
        assertEquals(2_136_956, data.overview(day("2026-12-22")).balance)
        assertEquals(2_136_956, data.overview(day("2026-12-30")).balance)
    }

    @Test fun cushionLowersBalanceButNotMargin() {
        val data = Data(movements = listOf(spend("2026-12-29", 1_000), spend("2026-12-30", 20_000, CUSHION)))
        val o = data.overview(day("2026-12-31"))
        assertEquals(49_000, o.margin)
        assertEquals(1_590_000L + 540_000 - 21_000, o.balance)
    }

    @Test fun spendingBeforeThePlanDoesNotCount() {
        val data = Data(movements = listOf(spend("2026-12-20", 5_000)))
        assertEquals(1_590_000, data.overview(day("2026-12-22")).balance)
    }

    @Test fun removedCategoryStillShows() {
        val data = Data(movements = listOf(spend("2026-12-29", 700, cat = "Borrada")))
        assertEquals(700, data.breakdown(dec).single { it.name == "Borrada" }.spent)
    }

    @Test fun giftsComeFromSavingsNotTheMonth() {
        val data = Data(movements = listOf(spend("2026-12-29", 3_000, defaultMethod(GIFTS), GIFTS)))
        val o = data.overview(day("2026-12-31"))
        assertEquals(50_000, o.margin)
        assertEquals(1_590_000L + 540_000 - 3_000, o.balance)
    }

    @Test fun trackedExpensesPerPlanYear() {
        val data = Data(movements = listOf(
            spend("2026-12-29", 100, CUSHION, CAR),
            spend("2027-12-27", 200, cat = CAR),
            spend("2027-12-28", 400, cat = CAR),
            spend("2026-12-20", 800, cat = CAR),
        ))
        assertEquals(300, data.expensesInYear(CAR, 0).sumOf { it.amount })
        assertEquals(400, data.expensesInYear(CAR, 1).sumOf { it.amount })
        assertEquals(1, Data().expenseCategories().count { it == CAR })
    }

    @Test fun amounts() {
        assertEquals(546_956L, parseCents("5.469,56"))
        assertEquals(1_250L, parseCents("12,5"))
        assertEquals(1_250L, parseCents("12.50"))
        assertEquals(500_000L, parseCents("5.000"))
        assertNull(parseCents(""))
        assertNull(parseCents("-3"))
        assertNull(parseCents("1,234"))
        assertNull(parseCents("abc"))
        assertEquals("-5.469,56 €", formatCents(-546_956))
    }
}
