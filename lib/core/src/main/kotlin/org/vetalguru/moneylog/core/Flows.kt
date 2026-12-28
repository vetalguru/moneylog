package org.vetalguru.moneylog.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Money on a day: above zero comes to me, below zero goes away. */
data class Flow(val date: LocalDate, val sum: Long)

/**
 * What an offer is really worth: the one yearly rate, compounded, at which
 * all that goes away equals all that comes, by days of a 365-day year. The
 * same count serves a loan with its fees, a deposit after tax and a bond
 * bought above its face, so they can be compared with one another.
 */
object Flows {
    private const val DAYS = 365.0
    private const val STEPS = 200
    private const val LOWEST = -0.9999
    private const val HIGHEST = 1000.0
    private const val PERCENT = 100

    /** Per cent a year with two decimals; null when money does not go both ways or no rate fits. */
    fun yearly(flows: List<Flow>): BigDecimal? {
        val all = flows.filter { it.sum != 0L }
        if (all.none { it.sum > 0 } || all.none { it.sum < 0 }) return null
        val start = all.minOf { it.date }
        val parts = all.map { ChronoUnit.DAYS.between(start, it.date) / DAYS to it.sum.toDouble() }
        fun worth(rate: Double) = parts.sumOf { (years, sum) -> sum / Math.pow(1 + rate, years) }
        var low = LOWEST
        var high = HIGHEST
        val atLow = worth(low)
        if (atLow == 0.0 || atLow * worth(high) >= 0) return null
        repeat(STEPS) {
            val middle = (low + high) / 2
            if (worth(middle) * atLow > 0) low = middle else high = middle
        }
        return BigDecimal(low * PERCENT).setScale(2, RoundingMode.HALF_UP)
    }
}
