package org.vetalguru.moneylog.screens

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.core.Acc
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Tx
import org.vetalguru.moneylog.core.TxType

/** A planned payment and what is left after it, in kopecks. Null where the sum cannot be told, such as with no rate. */
data class ForecastLine(val payment: Payment, val change: Long?, val left: Long)

/**
 * How much money one book will have day by day: the hryvnias on its cards
 * and in cash, the planned payments, and what usually goes besides them.
 * Of a planned income the promised share goes to the family the same day.
 */
class Forecast(private val books: Books, private val shared: Boolean, private val today: LocalDate, private val plan: (Entry) -> Plan) {
    private val book = if (shared) books.family else books.mine
    private val accounts = books.accounts.filter {
        it.book == book && !it.closed && it.currency == Currency.BASE && (it.type == AccountType.CARD || it.type == AccountType.CASH)
    }
    private val ids = accounts.map { it.id }.toSet()
    private val payments = Payments(books)
    private val coming = payments.until(today.plusDays(DAYS)).map { it to change(it) }

    val now: Long = accounts.sumOf(books::balance)

    /** What usually goes in a day besides the planned payments. */
    val perDay: Long by lazy {
        val planned = coming.filter { it.first.planned.body.mode == EXPENSE }.sumOf { -(it.second ?: 0) }
        maxOf(0, usualPerMonth() / MONTH_DAYS - planned / DAYS)
    }

    private val days: List<Pair<LocalDate, Long>> by lazy {
        var left = now
        (0..DAYS).map { n ->
            val day = today.plusDays(n)
            // Today's spending is mostly behind.
            if (n > 0) left -= perDay
            left += coming.filter { maxOf(it.first.date, today) == day }.sumOf { it.second ?: 0 }
            day to left
        }
    }

    /** The day with the least money, the first of them. */
    val lowest: Pair<LocalDate, Long> by lazy { days.minBy { it.second } }

    /** What is to come and touches this book, soonest first. */
    val lines: List<ForecastLine> by lazy {
        coming.filter { touches(it.first) }.map { (x, change) ->
            ForecastLine(x, change, days.first { it.first == maxOf(x.date, today) }.second)
        }
    }

    private fun touches(x: Payment): Boolean {
        val b = x.planned.body
        val sides = listOfNotNull(b.source, b.target).mapNotNull { books.account(it)?.book }
        return book in sides || (shared && (b.person != null || b.whose == SHARED))
    }

    private fun change(x: Payment): Long? {
        val ready = plan(payments.entry(x)) as? Plan.Ready ?: return null
        val txs = ready.operations.flatten()
        val promised = txs.filter { it.type == TxType.INCOME && it.book == books.mine }.flatMap { it.lines }
            .filter { it.acc == Acc.claim(Claim.PLEDGE, books.me) }.sumOf { kotlin.math.abs(it.value) }
        return txs.sumOf(::moved) + if (shared) promised else -promised
    }

    private fun moved(t: Tx) = t.lines.filter { it.acc.isAccount && it.acc.id in ids }.sumOf { it.value }

    // What the family pays back for its purchases is no income, it makes them cheaper.
    private fun usualPerMonth(): Long {
        val first = books.operations.lastOrNull()?.let { YearMonth.parse(it.date.take(MONTH)) } ?: return 0
        val before = (1..HABIT).map { YearMonth.from(today).minusMonths(it) }.filter { it >= first }.map { it.toString() }
        if (before.isEmpty()) return soFar()
        val spent = books.operations(book ?: return 0)
            .filter { it.type in spending }
            .filter { it.date.take(MONTH) in before }
        return -spent.sumOf(::moved) / before.size
    }

    // In the first month: at the pace of its days, once there is a week of them.
    private fun soFar(): Long {
        val txs = books.operations(book ?: return 0).filter { it.date <= today.toString() }
        val days = txs.lastOrNull()?.let { ChronoUnit.DAYS.between(LocalDate.parse(it.date), today) + 1 } ?: 0
        return if (days < WEEK) 0 else -txs.filter { it.type in spending }.sumOf(::moved) * MONTH_DAYS / days
    }

    companion object {
        /** How far it looks. */
        const val DAYS = 60L
        private const val MONTH_DAYS = 30
        private const val MONTH = 7
        private const val HABIT = 3L
        private const val WEEK = 7
        private val spending = setOf(TxType.EXPENSE, TxType.REFUND, TxType.COMPENSATION)
        private const val EXPENSE = "expense"
        private const val SHARED = "shared"
    }
}
