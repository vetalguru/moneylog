package org.vetalguru.moneylog.screens

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.client.Every
import org.vetalguru.moneylog.client.PlannedBody

/**
 * What a deposit or bonds bring: [percent] a year of what the account
 * holds, less [tax] per cent of that, paid [every] so often from [start]
 * to [end]; [Every.ONCE] pays all of it at the end.
 */
data class Interest(
    val account: Account,
    val percent: BigDecimal,
    val tax: BigDecimal,
    val every: Every,
    val start: LocalDate,
    val end: LocalDate,
    /** Where it is paid to. */
    val target: String,
    /** The money itself goes there too at the end. */
    val giveBack: Boolean = true,
) {
    val isReady: Boolean get() = percent.signum() > 0 && tax.signum() >= 0 && tax < HUNDRED && end > start && first <= end

    private val first: LocalDate get() = if (every == Every.ONCE) end else start.plusMonths(every.months).plusDays(every.days)

    /** One payment, in the smallest units of the account's currency. */
    fun payment(books: Books): Long {
        val year = BigDecimal(books.balance(account)).multiply(percent).multiply(HUNDRED - tax).movePointLeft(PERCENTS)
        val (part, of) = when {
            every == Every.ONCE -> ChronoUnit.DAYS.between(start, end) to DAYS
            every.months > 0 -> every.months to MONTHS
            else -> every.days to DAYS
        }
        return year.multiply(BigDecimal(part)).divide(BigDecimal(of), 0, RoundingMode.HALF_UP).toLong()
    }

    internal fun plans(books: Books, today: LocalDate): List<PlannedBody> {
        val interest = PlannedBody(
            first = first.toString(),
            every = every,
            // What was paid before today is not asked for.
            done = today.minusDays(1).toString().takeIf { first < today },
            last = end.toString(),
            mode = "income",
            amount = payment(books),
            source = target,
            category = CATEGORY,
            party = account.name,
        )
        val back = PlannedBody(
            first = end.toString(),
            mode = "transfer",
            amount = books.balance(account),
            source = account.id,
            target = target,
            party = account.name,
        )
        return if (giveBack && target != account.id) listOf(interest, back) else listOf(interest)
    }

    companion object {
        private val HUNDRED = BigDecimal(100)
        private const val PERCENTS = 4
        private const val DAYS = 365L
        private const val MONTHS = 12L
        private const val CATEGORY = "interest"

        /** Accounts that bring something by themselves. */
        fun fits(a: Account) = a.type == AccountType.DEPOSIT || a.type == AccountType.BOND

        /** Where it can be paid to: the same owner and the same currency. */
        fun targets(books: Books, a: Account): List<Account> =
            Catalog.accounts(books).filter { it.book == a.book && it.currency == a.currency && (it.id == a.id || !fits(it)) }
                .sortedBy { it.id == a.id }

        /** Of bank interest 18% of income tax and 5% of the military levy go to the state. */
        const val BANK_TAX = "23"

        /** Government bonds are free of both. */
        fun usualTax(a: Account): String = if (a.type == AccountType.DEPOSIT) BANK_TAX else "0"
    }
}
