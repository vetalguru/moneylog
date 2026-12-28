package org.vetalguru.moneylog.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/** A loan that is not taken yet, with all that is asked for it beside the interest. */
data class LoanOffer(
    val sum: Long,
    /** Per cent a year. */
    val percent: BigDecimal,
    val months: Int,
    val kind: LoanKind,
    /** The day the money is given; the first payment is a month later. */
    val start: LocalDate,
    /** Per cent of [sum] taken at once. */
    val fee: BigDecimal = BigDecimal.ZERO,
    /** Per cent of [sum] taken with every payment. */
    val monthlyFee: BigDecimal = BigDecimal.ZERO,
    /** Paid at once and then every twelve months while the loan lasts. */
    val insurance: Long = 0,
) {
    init {
        require(fee.signum() >= 0 && monthlyFee.signum() >= 0 && insurance >= 0) { "a fee is not below zero" }
    }

    private val terms = LoanTerms(sum, percent, kind, start.plusMonths(1), months)

    /** Empty when it could never be paid back. */
    val payments: List<LoanPayment> = Loan.schedule(terms).orEmpty()

    /** Taken on the first day. */
    val atOnce: Long = part(fee) + insurance

    /** Beside each payment. */
    val eachMonth: Long = part(monthlyFee)

    // The last year's insurance is paid when it begins, so none is due with the last payment.
    private fun insuredWith(n: Int): Long = if (n % YEAR == 0 && n < payments.size) insurance else 0

    /** What payment [n], from 1, takes with all the fees. */
    fun toPay(n: Int): Long = payments[n - 1].sum + eachMonth + insuredWith(n)

    val interest: Long = payments.sumOf { it.interest }
    val total: Long = atOnce + (1..payments.size).sumOf(::toPay)

    /** What the loan costs: the interest and all the fees. */
    val cost: Long = total - sum

    /** The rate with everything counted, as the law has banks show it. */
    val yearly: BigDecimal? =
        Flows.yearly(listOf(Flow(start, sum - atOnce)) + payments.mapIndexed { i, p -> Flow(p.date, -toPay(i + 1)) })

    private fun part(percent: BigDecimal): Long =
        BigDecimal(sum).multiply(percent).movePointLeft(2).setScale(0, RoundingMode.HALF_UP).toLong()

    private companion object {
        const val YEAR = 12
    }
}
