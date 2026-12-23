package finanzas.core

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

data class Position(val isin: String, val name: String, val shares: BigDecimal, val cost: Long)

data class Portfolio(
    val positions: List<Position>,
    val realized: Long,
    val dividends: Long,
    val interest: Long,
) {
    val invested: Long get() = positions.sumOf { it.cost }
}

/** Coste medio. No hay cotizaciones: es lo aportado, no el valor de mercado. */
fun Data.portfolio(): Portfolio {
    var realized = 0L
    val positions = trades
        .filter { it.kind == TradeKind.BUY || it.kind == TradeKind.SELL }
        .groupBy { it.isin.ifEmpty { it.name } }
        .map { (isin, list) ->
            var shares = BigDecimal.ZERO
            var cost = 0L
            // El CSV solo trae la fecha: en el mismo día, primero las compras.
            list.sortedWith(compareBy({ it.date }, { it.kind })).forEach { t ->
                val quantity = BigDecimal(t.shares).abs()
                if (t.kind == TradeKind.BUY) {
                    shares += quantity
                    cost -= t.amount
                } else {
                    val sold = quantity.min(shares)
                    val part = if (shares.signum() == 0) 0L else BigDecimal(cost).multiply(sold)
                        .divide(shares, MathContext.DECIMAL64).setScale(0, RoundingMode.HALF_UP).toLong()
                    shares -= sold
                    cost -= part
                    realized += t.amount - part
                }
            }
            Position(isin, list.last().name, shares, cost)
        }
        .filter { it.shares.signum() > 0 }
        .sortedByDescending { it.cost }
    return Portfolio(
        positions = positions,
        realized = realized,
        dividends = trades.filter { it.kind == TradeKind.DIVIDEND }.sumOf { it.amount },
        interest = trades.filter { it.kind == TradeKind.INTEREST }.sumOf { it.amount },
    )
}
