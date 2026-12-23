package com.daniel.finanzas

import finanzas.core.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

class StoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val data = Data(
        movements = listOf(
            Movement("a", LocalDate.of(2026, 12, 22), Kind.INCOME, SALARY, 546_956, "Bizum", "ñ \"x\"", cycle = YearMonth.of(2026, 12)),
            Movement("b", LocalDate.of(2026, 12, 29), Kind.EXPENSE, "Transporte", 100, CUSHION, project = "Viaje"),
        ),
        projects = listOf(Project("Viaje", 50_000)),
        trades = listOf(Trade("t", LocalDate.of(2026, 12, 1), TradeKind.BUY, "IE00", "MSCI", "1.5", -10_000)),
    )

    @Test fun roundTrip() {
        Store(tmp.root).save(data)
        assertEquals(data, Store(tmp.root).load())
    }

    @Test fun brokenFileIsNeverOverwritten() {
        val file = File(tmp.root, "finanzas.json").apply { writeText("{roto") }
        val store = Store(tmp.root)
        store.load()
        assertTrue(store.broken)
        assertThrows(IllegalStateException::class.java) { store.save(Data()) }
        assertEquals("{roto", file.readText())
    }

    @Test fun badImportIsRejected() {
        assertThrows(Exception::class.java) { Codec.decode("{\"version\":1}") }
    }
}
