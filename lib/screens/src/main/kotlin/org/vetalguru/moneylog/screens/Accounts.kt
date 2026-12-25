package org.vetalguru.moneylog.screens

import java.math.BigDecimal
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Facts
import org.vetalguru.moneylog.core.Line
import org.vetalguru.moneylog.core.Rate
import org.vetalguru.moneylog.core.Rules
import org.vetalguru.moneylog.core.Tx
import org.vetalguru.moneylog.core.TxType

object Accounts {
    /** What a book holds, each currency on its own: hryvnias and dollars are not added up. */
    fun totals(books: Books, book: String): List<Pair<Currency, Long>> =
        books.accounts.filter { it.book == book && !it.closed }.groupBy { it.currency }
            .map { (c, list) -> c to list.sumOf(books::balance) }.sortedBy { it.first }

    /** An account whose currency can no longer change: it has operations. */
    fun inUse(books: Books, account: String): Boolean = lines(books).any { it.acc.isAccount && it.acc.id == account }

    /** Whether the person has said what was on the account at the start. */
    fun isOpened(books: Books, account: String): Boolean =
        books.operations.any { t -> t.type == TxType.OPENING && t.lines.any { it.acc.isAccount && it.acc.id == account } }

    /**
     * The person says how much is there now. The first time the difference
     * is what was there at the start, even when purchases were recorded
     * before: it is no spending and no income. Later it is a correction.
     * Null when the books say the same.
     */
    fun count(books: Books, rules: Rules, facts: Facts, account: Account, counted: Long, rate: Rate): List<Tx>? {
        val recorded = books.balance(account)
        return when {
            counted == recorded -> null
            !isOpened(books, account.id) -> rules.opening(
                facts.copy(date = start(books, account.id, facts.date)),
                account.ref,
                counted - recorded,
                rate,
            )
            else -> rules.adjust(facts, account.ref, recorded, counted, OTHER, rate)
        }
    }

    // It was there before the first purchase.
    private fun start(books: Books, account: String, today: String): String = books.operations.filter { t ->
        t.lines.any { it.acc.isAccount && it.acc.id == account }
    }.minOfOrNull { it.date }?.let { minOf(it, today) }
        ?: today

    /** The rate of the latest operation in [currency], to offer it again. */
    fun lastRate(books: Books, currency: Currency): String {
        if (currency == Currency.BASE) return ""
        val l = lines(books).firstOrNull { it.currency == currency && it.amount != 0L } ?: return ""
        val rate = Keypad.rateOf(kotlin.math.abs(l.value), kotlin.math.abs(l.amount), currency) ?: return ""
        return if (rate.signum() > 0) rate.show() else ""
    }

    private fun BigDecimal.show() = stripTrailingZeros().toPlainString().replace('.', ',')
    private fun lines(books: Books): Sequence<Line> = books.operations.asSequence().flatMap { it.lines }

    /** The category of a correction. */
    const val OTHER = "other"
}
