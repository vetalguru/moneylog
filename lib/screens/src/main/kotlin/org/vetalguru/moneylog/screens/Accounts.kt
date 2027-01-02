package org.vetalguru.moneylog.screens

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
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
        canStartOver(books, account) && books.said.values.none { it.account == account && !it.kept } &&
            books.bank.any { it.account == account }

    /**
     * There was another sum at the start than the person said, such as when
     * the bank had already taken a purchase that was recorded later. The
     * start changes, so it is no spending and no income.
     */
    fun startOver(store: Store, account: Account, counted: Long, rate: Rate, day: String) =
        store.say(account, counted, rate, day, opening = true, id = opening(store.books, account.id)!!)

    /**
     * Purchases from [since] on are about to come from a bank. When an older
     * version wrote the opening, it does not know when the sum was said, and
     * each purchase of the time before would be taken from it once more. So
     * what comes from before the time that is here leaves the balance alone.
     */
    fun beforeOlder(store: Store, account: String, since: Long, zone: ZoneId = ZoneId.systemDefault()) {
        val books = store.books
        val a = books.account(account) ?: return
        val id = opening(books, account)?.takeIf { it !in books.said } ?: return
        val start = books.operation(id).firstOrNull() ?: return
        val first = books.bank.filter { it.account == account }.minOfOrNull { it.at }
            ?: LocalDate.parse(start.date).atStartOfDay(zone).toInstant().toEpochMilli()
        if (since < first) store.keepOpening(a, id, first, Instant.ofEpochMilli(first).atZone(zone).toLocalDate().toString())
    }

    /** Whether the balance that the person said holds when purchases of before [until], in milliseconds, are recorded now. */
    fun holds(books: Books, account: String, until: Long): Boolean {
        val said = books.said.values.filter { it.account == account }
        return if (said.isEmpty()) isOpened(books, account) else said.maxOf { it.at } >= until
    }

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
