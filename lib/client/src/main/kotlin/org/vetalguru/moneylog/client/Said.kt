package org.vetalguru.moneylog.client

import java.math.BigDecimal
import java.math.MathContext
import kotlinx.serialization.Serializable
import org.vetalguru.moneylog.core.AccountRef
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Facts
import org.vetalguru.moneylog.core.Rate
import org.vetalguru.moneylog.core.Rules
import org.vetalguru.moneylog.core.Tx

/**
 * The person looked at an account and said how much is there. It stays true
 * whatever is recorded later of the time before it: a purchase of last week
 * that the bank brings today was in that sum already. So the opening or the
 * correction it made is counted again after every change.
 *
 * It is a setting named after its operation, which any older version keeps
 * and passes on without knowing it.
 */
@Serializable
data class Said(
    val account: String,
    /** The first time: what differs was there at the start. Later it is a correction. */
    val opening: Boolean,
    val sum: Long,
    /** When, in milliseconds, and the day of it where the person was. */
    val at: Long,
    val day: String,
    /** Hryvnias for one unit of the account's currency. */
    val rate: String? = null,
    /** Operations of that day or later that were recorded by then, so they are in the sum too. */
    val known: List<String> = emptyList(),
    /** The person did not say it: it only keeps an opening of an older version as it is, see [keeping]. */
    val kept: Boolean = false,
) {
    /** Whether the sum counts [t] in already; [bankTime] is when the bank says it was. */
    fun includes(t: Tx, bankTime: Long?): Boolean = t.id in known || if (bankTime != null) bankTime < at else t.date < day

    companion object {
        internal const val PREFIX = "said-"

        /** A setting holds 2000 characters. */
        private const val MOST_KNOWN = 40

        internal fun parse(value: String): Said? = try {
            wire.decodeFromString(serializer(), value)
        } catch (_: IllegalArgumentException) {
            null
        }

        internal fun Said.text() = wire.encodeToString(serializer(), this)

        /** What is recorded on [account] on [day] or after it. */
        fun known(books: Books, account: Account, day: String): List<String> =
            moves(books, account).filter { it.first.date >= day }.map { it.first.id }.take(MOST_KNOWN)

        /**
         * An opening of a version that did not know when the sum was said.
         * It stays what it is, but what is recorded later of the time before
         * [at] does not change the balance any more.
         */
        fun keeping(books: Books, a: Account, id: String, at: Long, day: String): Said? {
            val line = books.operation(id).find { it.book == a.book }?.lines?.find { it.acc == a.ref.acc } ?: return null
            val rate = line.takeIf { it.currency != Currency.BASE }?.let {
                BigDecimal(it.value).movePointLeft(Currency.BASE.digits)
                    .divide(BigDecimal(it.amount).movePointLeft(it.currency.digits), MathContext.DECIMAL32).toPlainString()
            }
            val bare = Said(a.id, opening = true, line.amount, at, day, rate, kept = true)
            val times = times(books, a)
            // The opening itself is among the moves until something is said of it.
            val before = moves(books, a).filter { (t, _) -> t.id != id && bare.includes(t, times[t.id]) }
            return bare.copy(sum = line.amount + before.sumOf { it.second })
        }

        // A transfer to cash or to savings stands only in the statement of the card: that tells when it was here too.
        private fun times(books: Books, a: Account): Map<String?, Long> {
            val (here, there) = books.bank.filter { it.tx != null && !it.isDayAlone }.partition { it.account == a.id }
            return there.associate { it.tx to it.at } + here.associate { it.tx to it.at }
        }

        private fun moves(books: Books, a: Account): List<Pair<Tx, Long>> = books.operations(a.book)
            .filter { books.said[it.id]?.account != a.id }
            .map { t -> t to t.lines.filter { it.acc == a.ref.acc }.sumOf { it.amount } }.filter { it.second != 0L }

        /** The openings and corrections that have to change, by their ids. Null: nothing is left of it. */
        internal fun due(books: Books, rules: Rules): Map<String, List<Tx>?> = books.said.entries.groupBy { it.value.account }
            .mapNotNull { (id, all) -> books.account(id)?.let { due(books, rules, it, all) } }.fold(emptyMap()) { a, b -> a + b }

        private fun due(books: Books, rules: Rules, a: Account, all: List<Map.Entry<String, Said>>): Map<String, List<Tx>?> {
            val moves = moves(books, a)
            val times = times(books, a)
            val out = HashMap<String, List<Tx>?>()
            var made = 0L
            for ((id, said) in all.sortedWith(compareBy({ !it.value.opening }, { it.value.at }, { it.key }))) {
                val before = moves.filter { (t, _) -> said.includes(t, times[t.id]) }
                val amount = said.sum - made - before.sumOf { it.second }
                made += amount
                val now = books.operation(id).find { it.book == a.book }
                val start = before.minOfOrNull { it.first.date }.takeIf { said.opening }
                val date = listOfNotNull(now?.date ?: said.day, start).min()
                if (amount == (now?.lines?.find { it.acc == a.ref.acc }?.amount ?: 0L) && (now == null || now.date == date)) continue
                out[id] = said.made(rules, a.ref, Facts(id, date, now?.party.orEmpty(), now?.note.orEmpty()), amount)
            }
            return out
        }

        private fun Said.made(rules: Rules, a: AccountRef, f: Facts, amount: Long): List<Tx>? {
            val r = rate?.takeIf { a.currency != Currency.BASE }?.let { Rate(a.currency, BigDecimal(it)) } ?: Rate.BASE
            return when {
                amount == 0L -> null
                opening -> rules.opening(f, a, amount, r)
                else -> rules.adjust(f, a, 0, amount, Settings.CORRECTIONS, r)
            }
        }
    }
}
