package org.vetalguru.moneylog.screens

import java.math.BigDecimal
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.client.Settings
import org.vetalguru.moneylog.client.Store
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Line
import org.vetalguru.moneylog.core.Rate
import org.vetalguru.moneylog.core.TxType

object Accounts {
    /** What a book holds, each currency on its own: hryvnias and dollars are not added up. */
    fun totals(books: Books, book: String): List<Pair<Currency, Long>> =
        books.accounts.filter { it.book == book && !it.closed }.groupBy { it.currency }
            .map { (c, list) -> c to list.sumOf(books::balance) }.sortedBy { it.first }

    /** An account whose currency can no longer change: it has operations. */
    fun inUse(books: Books, account: String): Boolean = lines(books).any { it.acc.isAccount && it.acc.id == account }

    /** Whether the person has said what was on the account at the start. */
    fun isOpened(books: Books, account: String): Boolean = opening(books, account) != null

    // What was there at the start may have turned out to be nothing: then only what was said is left.
    private fun opening(books: Books, account: String): String? =
        books.said.entries.find { it.value.opening && it.value.account == account }?.key
            ?: books.operations.lastOrNull { t -> t.type == TxType.OPENING && t.lines.any { it.acc.isAccount && it.acc.id == account } }?.id

    /**
     * The person says how much is there now. The first time the difference
     * is what was there at the start, even when purchases were recorded
     * before: it is no spending and no income. Later it is a correction.
     * What is recorded afterwards of the time before does not change what
     * was said. False when the books say the same.
     */
    fun count(store: Store, account: Account, counted: Long, rate: Rate, day: String): Boolean {
        if (counted == store.books.balance(account)) return false
        store.say(account, counted, rate, day, opening = !isOpened(store.books, account.id))
        return true
    }

    /** Whether [startOver] would help: after a correction the start does not matter any more. */
    fun canStartOver(books: Books, account: String): Boolean =
        isOpened(books, account) && books.said.values.none { it.account == account && !it.opening }

    /** The first sum came from an older version, and a bank brings purchases: most likely some of them are in it already. */
    fun startsWrong(books: Books, account: String): Boolean =
        canStartOver(books, account) && books.said.values.none { it.account == account } && books.bank.any { it.account == account }

    /**
     * There was another sum at the start than the person said, such as when
     * the bank had already taken a purchase that was recorded later. The
     * start changes, so it is no spending and no income.
     */
    fun startOver(store: Store, account: Account, counted: Long, rate: Rate, day: String) =
        store.say(account, counted, rate, day, opening = true, id = opening(store.books, account.id)!!)

    /** The last known rate of [currency], as it would be typed. */
    fun lastRate(books: Books, currency: Currency): String {
        if (currency == Currency.BASE) return ""
        return Rates(books).of(currency)?.rate?.show().orEmpty()
    }

    private fun BigDecimal.show() = stripTrailingZeros().toPlainString().replace('.', ',')
    private fun lines(books: Books): Sequence<Line> = books.operations.asSequence().flatMap { it.lines }

    /** The category of a correction. */
    const val OTHER = Settings.CORRECTIONS
}
