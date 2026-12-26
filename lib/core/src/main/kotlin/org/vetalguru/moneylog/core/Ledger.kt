package org.vetalguru.moneylog.core

/**
 * Where a line of an operation goes. Three families, told apart by prefix:
 *
 * - `a:<id>` an account: a card, a cash envelope, a deposit;
 * - `c:<id>` a category of spending or income;
 * - `s:...` a system account that the program keeps itself.
 *
 * The system accounts tie a person's own book to the family book. The same
 * name stands in both, with opposite signs, so the two always agree:
 *
 * - `s:back:<person>`   the family owes the person for purchases;
 * - `s:pledge:<person>` the person has not yet passed on their share of an income;
 * - `s:borrow:<person>` the person spent common money on themselves;
 * - `s:given:<person>`  what the person has put into the family in all; with
 *   someone else's name in a person's own book, what they handed to that person.
 *
 * They are never set off against each other: the history keeps each one.
 */
@JvmInline
value class Acc(val key: String) {
    init {
        require(pattern.matches(key)) { "not an account: $key" }
    }

    val isAccount get() = key.startsWith("a:")
    val isCategory get() = key.startsWith("c:")

    /** The id inside `a:<id>` or `c:<id>`. */
    val id get() = key.substring(2)

    override fun toString() = key

    companion object {
        private val pattern = Regex("(a|c):[A-Za-z0-9_-]{1,64}|s:(back|pledge|borrow|given):[A-Za-z0-9_-]{1,64}|s:opening")

        fun account(id: String) = Acc("a:$id")
        fun category(id: String) = Acc("c:$id")
        fun claim(kind: Claim, person: String) = Acc("s:${kind.key}:$person")
        fun given(person: String) = Acc("s:given:$person")

        /** Stands for a person in [given] when it is nobody of the family, or was not said. */
        const val SOMEONE = "someone"

        /** The other side of an account's first balance. */
        val OPENING = Acc("s:opening")

        fun isValid(key: String) = pattern.matches(key)
    }
}

/** The three things a person and the family can owe each other. */
enum class Claim(val key: String) {
    /** The family owes the person for purchases. */
    BACK("back"),

    /** The person owes the family a share of an income. */
    PLEDGE("pledge"),

    /** The person owes the family for spending common money on themselves. */
    BORROW("borrow"),
}

/**
 * One line of an operation. [amount] is in the account's own [currency],
 * [value] is what it was worth in kopecks on that day. Only accounts hold a
 * foreign currency; categories and system accounts are always in hryvnias.
 */
data class Line(val acc: Acc, val amount: Long, val currency: Currency = Currency.BASE, val value: Long = amount)

enum class TxType {
    EXPENSE,
    INCOME,
    TRANSFER,
    REFUND,

    /** The family gives a person back what they paid. */
    COMPENSATION,

    /** A person passes on their share of an income. */
    PLEDGE,

    /** A person returns common money they spent on themselves. */
    GIVE_BACK,

    /** A person adds to the common money beyond their share. */
    GIFT,

    /** An account's first balance. */
    OPENING,

    /** The counted balance differed from the books. */
    ADJUSTMENT,
}

/**
 * An operation in one book. Its lines add up to zero, so money cannot
 * appear or vanish. An operation that touches both books is two of these
 * with the same [id], saved and deleted together.
 */
data class Tx(
    val id: String,
    val book: String,
    val type: TxType,
    /** The day it happened, `2026-12-25`. */
    val date: String,
    val lines: List<Line>,
    val party: String = "",
    val note: String = "",
    /** Who paid: a person's id, or empty for common money. Family book only. */
    val payer: String = "",
    /** The book that holds the other half. */
    val pair: String? = null,
    /** The operation this one settles: the income of a [TxType.PLEDGE], the purchase of a [TxType.REFUND]. */
    val settles: String? = null,
)

/** Sums over operations. Nothing here is stored: a stored balance could disagree with the history. */
object Balances {
    fun of(txs: Iterable<Tx>, acc: Acc): Long = txs.sumOf { t -> t.lines.filter { it.acc == acc }.sumOf { it.amount } }

    /** Every account, category and system account of one book. */
    fun all(txs: Iterable<Tx>, book: String): Map<Acc, Long> {
        val out = LinkedHashMap<Acc, Long>()
        for (t in txs) if (t.book == book) for (l in t.lines) out.merge(l.acc, l.amount, Long::plus)
        return out
    }

    /** How much is owed under [kind] between [person] and the family, never below zero. */
    fun claim(family: Iterable<Tx>, kind: Claim, person: String): Long {
        val b = of(family, Acc.claim(kind, person))
        return if (kind == Claim.BACK) -b else b
    }

    /** What is still to pass on from each income, oldest first: income id to kopecks. */
    fun openPledges(family: Iterable<Tx>, person: String): Map<String, Long> {
        val acc = Acc.claim(Claim.PLEDGE, person)
        val left = LinkedHashMap<String, Long>()
        for (t in family.sortedWith(compareBy({ it.date }, { it.id }))) {
            if (t.type == TxType.INCOME) of(listOf(t), acc).takeIf { it != 0L }?.let { left[t.id] = it }
        }
        for (t in family) if (t.settles in left) left.merge(t.settles!!, of(listOf(t), acc), Long::plus)
        return left.filterValues { it != 0L }
    }
}
