package org.vetalguru.moneylog.core

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate

/** How a loan is paid back. */
enum class LoanKind {
    /** The same sum every month; at first most of it is interest. */
    ANNUITY,

    /** The same part of the debt every month and the interest on what is left, so each payment is smaller. */
    EQUAL_PARTS,
}

/** What money paid beyond the plan does. */
enum class Extra {
    /** The payments stay, there are fewer of them. */
    SOONER,

    /** The term stays, the payments get smaller. */
    SMALLER,
}

/**
 * A debt as it stands today and how it is paid back. Money is in the
 * smallest units of its currency.
 */
data class LoanTerms(
    val left: Long,
    /** Per cent a year; zero for instalments without interest. */
    val percent: BigDecimal,
    val kind: LoanKind,
    /** The next payment; the ones after it come on the same day of the month. */
    val next: LocalDate,
    /** How many payments are left. Or [payment] is given, and the number follows. */
    val months: Int? = null,
    /** What is paid each month; for [LoanKind.EQUAL_PARTS] only the part of the debt. */
    val payment: Long? = null,
) {
    init {
        require(left > 0) { "nothing is owed" }
        require(percent.signum() >= 0) { "a rate is not below zero" }
        require((months == null) != (payment == null)) { "either the term or the payment" }
        require(months == null || months in 1..Loan.MOST_MONTHS) { "months are out of range" }
        require(payment == null || payment > 0) { "a payment is above zero" }
    }
}

/** One payment: [interest] is what the loan costs, [principal] is what makes the debt smaller. */
data class LoanPayment(val date: LocalDate, val interest: Long, val principal: Long, val left: Long) {
    val sum: Long get() = interest + principal
}

/**
 * The payments that are left. A bank counts days and rounds in its own way,
 * so its sums may differ by a little; what is owed can be corrected from
 * its statement at any time.
 */
object Loan {
    /** Fifty years: longer than any loan, and a stop for one that never ends. */
    const val MOST_MONTHS = 600

    private const val MONTHS = 12
    private const val PERCENT = 100
    private val exact = MathContext.DECIMAL64

    /**
     * Payment by payment to the end, or null when the payment does not cover
     * even the interest, so the debt would never end.
     *
     * [monthly] is paid beyond the plan every month, [once] with the next
     * payment; [extra] says what that changes.
     */
    fun schedule(t: LoanTerms, monthly: Long = 0, once: Long = 0, extra: Extra = Extra.SOONER): List<LoanPayment>? {
        require(monthly >= 0 && once >= 0) { "an extra payment is not below zero" }
        val term = t.months ?: plain(t)?.size ?: return null
        val base = t.payment ?: part(t.left, t.percent, term, t.kind)
        val out = ArrayList<LoanPayment>()
        var left = t.left
        var usual = base
        while (left > 0) {
            if (out.size == MOST_MONTHS) return null
            val n = out.size
            val interest = interest(left, t.percent)
            // With the term given, rounding leaves some kopecks for the last payment.
            val planned = if (t.months != null && n >= term - 1) left else principal(t.kind, usual, interest)
            val principal = minOf(left, planned + monthly + if (n == 0) once else 0)
            if (principal <= 0) return null
            left -= principal
            out += LoanPayment(t.next.plusMonths(n.toLong()), interest, principal, left)
            val months = term - n - 1
            val paidMore = monthly > 0 || (once > 0 && n == 0)
            if (extra == Extra.SMALLER && paidMore && months > 0 && left > 0) usual = part(left, t.percent, months, t.kind)
        }
        return out
    }

    /** What of a payment makes the debt smaller; none when the interest takes it all. */
    private fun principal(kind: LoanKind, payment: Long, interest: Long): Long =
        if (kind == LoanKind.ANNUITY) maxOf(0, payment - interest) else payment

    private fun plain(t: LoanTerms): List<LoanPayment>? {
        val out = ArrayList<LoanPayment>()
        var left = t.left
        while (left > 0) {
            if (out.size == MOST_MONTHS) return null
            val interest = interest(left, t.percent)
            val principal = minOf(left, principal(t.kind, t.payment!!, interest))
            if (principal <= 0) return null
            left -= principal
            out += LoanPayment(t.next.plusMonths(out.size.toLong()), interest, principal, left)
        }
        return out
    }

    /** What a month of owing [left] costs. */
    fun interest(left: Long, percent: BigDecimal): Long =
        (BigDecimal(left) * percent).divide(BigDecimal(MONTHS * PERCENT), 0, RoundingMode.HALF_UP).toLong()

    /** The sum of an annuity, or the part of the debt in each of equal parts, to end in [months]. */
    fun part(left: Long, percent: BigDecimal, months: Int, kind: LoanKind): Long {
        val equal = BigDecimal(left).divide(BigDecimal(months), 0, RoundingMode.UP).toLong()
        if (kind == LoanKind.EQUAL_PARTS || percent.signum() == 0) return equal
        val i = percent.divide(BigDecimal(MONTHS * PERCENT), exact)
        // P · i / (1 − (1 + i)^−n)
        val grown = (BigDecimal.ONE + i).pow(months, exact)
        return (BigDecimal(left) * i * grown).divide(grown - BigDecimal.ONE, 0, RoundingMode.HALF_UP).toLong()
    }
}
