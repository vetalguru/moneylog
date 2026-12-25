package org.vetalguru.moneylog.screens

import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.client.LoanBody
import org.vetalguru.moneylog.client.Planned
import org.vetalguru.moneylog.core.Extra
import org.vetalguru.moneylog.core.Loan
import org.vetalguru.moneylog.core.LoanKind
import org.vetalguru.moneylog.core.LoanPayment
import org.vetalguru.moneylog.core.LoanTerms

/** What happens if more is paid than the plan says. */
data class WhatIf(val end: LocalDate, val interest: Long, val monthsLess: Int, val saved: Long, val nextSum: Long)

/** One debt: what is left of it, and when it ends. */
class LoanView(private val books: Books, val account: Account, private val today: LocalDate) {
    private val body: LoanBody? = books.loan(account.id)?.body

    /** The payment that reminds of it. */
    val planned: Planned? = books.planned.find { it.body.target == account.id }

    val owed: Long = maxOf(0, -books.balance(account))

    /** What was owed at first, or the most that is known. */
    val total: Long = maxOf(owed, body?.total ?: 0)

    /** The part that is paid back, from 0 to 1. */
    val paid: Float = if (total == 0L) 1f else 1f - owed.toFloat() / total

    val percent: BigDecimal? = body?.percent?.toBigDecimalOrNull()

    val next: LocalDate? =
        planned?.let { p -> Payments(books).next.find { it.planned.id == p.id }?.date } ?: body?.let { roll(LocalDate.parse(it.next)) }

    /** Without the terms there is only the sum, kept by hand, such as of a credit card. */
    val hasTerms: Boolean get() = body != null

    private val plan: List<LoanPayment>? = next?.let { Loans.schedule(books, account.id, it) }

    /** Payment by payment to the end; empty when nothing is owed. */
    val payments: List<LoanPayment> = if (owed == 0L) emptyList() else plan.orEmpty()

    /** The payment does not cover the interest: the debt will never end like this. */
    val endless: Boolean = owed > 0 && hasTerms && plan == null

    val end: LocalDate? get() = payments.lastOrNull()?.date
    val interest: Long get() = payments.sumOf { it.interest }

    /** Null when even so it never ends. */
    fun whatIf(monthly: Long, once: Long, extra: Extra): WhatIf? {
        val t = Loans.terms(books, account.id, next ?: return null) ?: return null
        val all = Loan.schedule(t, monthly, once, extra) ?: return null
        val cost = all.sumOf { it.interest }
        return WhatIf(all.last().date, cost, payments.size - all.size, interest - cost, (all.getOrNull(1) ?: all.first()).sum)
    }

    // The day of the month stays: the 31st comes back after a short month.
    private fun roll(first: LocalDate): LocalDate = generateSequence(0L) { it + 1 }.map(first::plusMonths).first { it >= today }
}

object Loans {
    /** What the interest of a payment is called beside the payment itself. */
    const val INTEREST = "-i"
    private const val ANNUITY = "annuity"
    private const val EQUAL_PARTS = "equal_parts"

    fun all(books: Books, today: LocalDate): List<LoanView> =
        books.accounts.filter { it.type == AccountType.LOAN && !it.closed }.map { LoanView(books, it, today) }

    /** Where the interest is counted unless another category is picked. */
    fun category(books: Books): String? = Catalog.categories(books, income = false, hidden = true).map { it.id }.let { all ->
        "bills".takeIf { it in all } ?: all.firstOrNull()
    }

    fun kind(body: LoanBody) = if (body.kind == EQUAL_PARTS) LoanKind.EQUAL_PARTS else LoanKind.ANNUITY
    fun word(kind: LoanKind) = if (kind == LoanKind.EQUAL_PARTS) EQUAL_PARTS else ANNUITY

    /** What is owed now, to be paid from [next] on. Null with no terms or no debt. */
    fun terms(books: Books, account: String, next: LocalDate): LoanTerms? {
        val b = books.loan(account)?.body ?: return null
        val left = -books.balance(books.account(account) ?: return null)
        val percent = b.percent.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }
        if (left <= 0 || percent == null) return null
        val passed = ChronoUnit.MONTHS.between(YearMonth.from(LocalDate.parse(b.next)), YearMonth.from(next)).toInt()
        val months = b.months?.let { (it - passed).coerceIn(1, Loan.MOST_MONTHS) }
        val payment = if (months == null) b.payment?.takeIf { it > 0 } ?: return null else null
        return LoanTerms(left, percent, kind(b), next, months, payment)
    }

    fun schedule(books: Books, account: String, next: LocalDate): List<LoanPayment>? = terms(books, account, next)?.let {
        Loan.schedule(it)
    }
}
