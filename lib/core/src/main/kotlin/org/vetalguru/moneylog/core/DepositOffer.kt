package org.vetalguru.moneylog.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/** What a deposit does with its interest. */
enum class Payout {
    /** Paid out every month. */
    MONTHLY,

    /** Added to the deposit every month, so it brings interest too. */
    ADDED,

    /** Paid once, with the money itself. */
    AT_END,
}

/**
 * A deposit counted day by day. Interest runs from the day after the money
 * comes to the day before it is given back, as article 1061 of the Civil Code
 * has it, by days of a 365-day year.
 */
data class DepositOffer(
    val sum: Long,
    /** Per cent a year, before tax. */
    val percent: BigDecimal,
    val start: LocalDate,
    val months: Int,
    val payout: Payout,
    /** Per cent of the interest that go to the state. */
    val tax: BigDecimal,
    /** Added by me every month on the day it was opened. */
    val topUp: Long = 0,
) {
    init {
        require(sum > 0 && topUp >= 0) { "nothing to put" }
        require(percent.signum() >= 0) { "a rate is not below zero" }
        require(tax.signum() >= 0 && tax < HUNDRED) { "tax is a part" }
        require(months in 1..Loan.MOST_MONTHS) { "months are out of range" }
    }

    /** One payment of interest; [interest] is before [tax], and [balance] is what the deposit holds after it. */
    data class Paid(val date: LocalDate, val interest: Long, val tax: Long, val balance: Long) {
        val net: Long get() = interest - tax
    }

    val end: LocalDate = start.plusMonths(months.toLong())

    /** All of my own money that goes there. */
    val put: Long = sum + topUp * (months - 1)

    val payments: List<Paid> = count()

    val interest: Long = payments.sumOf { it.interest }
    val taxed: Long = payments.sumOf { it.tax }

    /** Mine after tax. */
    val net: Long = interest - taxed

    /** All that comes back, the interest paid on the way too. */
    val total: Long = put + net

    /** Per cent a year after tax, with the interest paid out counted as it comes. */
    val yearly: BigDecimal? = Flows.yearly(flows())

    private fun count(): List<Paid> {
        val out = ArrayList<Paid>()
        var balance = sum
        // Put today, it brings interest from tomorrow.
        var fresh = sum
        // What each day held, added up: the interest of a period is a part of it.
        var held = BigDecimal.ZERO
        for (n in 1..months) {
            val from = start.plusMonths(n - 1L)
            val to = start.plusMonths(n.toLong())
            val days = to.toEpochDay() - from.toEpochDay()
            held += BigDecimal(balance).multiply(BigDecimal(days)) - BigDecimal(fresh)
            val last = n == months
            if (payout != Payout.AT_END || last) {
                val interest = held.multiply(percent).divide(BigDecimal(YEAR), 0, RoundingMode.HALF_UP).toLong()
                val taken = BigDecimal(interest).multiply(tax).movePointLeft(2).setScale(0, RoundingMode.HALF_UP).toLong()
                held = BigDecimal.ZERO
                if (payout == Payout.ADDED) balance += interest - taken
                out += Paid(to, interest, taken, balance)
            }
            fresh = if (last) 0 else topUp
            balance += fresh
        }
        return out
    }

    private fun flows(): List<Flow> {
        val puts = List(months) { Flow(start.plusMonths(it.toLong()), if (it == 0) -sum else -topUp) }
        val gets = if (payout == Payout.ADDED) emptyList() else payments.map { Flow(it.date, it.net) }
        return puts + gets + Flow(end, payments.last().balance)
    }

    private companion object {
        val HUNDRED = BigDecimal(100)

        // Days of a year and per cents together.
        const val YEAR = 36_500
    }
}
