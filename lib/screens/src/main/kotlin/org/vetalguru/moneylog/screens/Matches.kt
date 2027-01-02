package org.vetalguru.moneylog.screens

import java.time.LocalDate
import kotlin.math.abs
import org.vetalguru.moneylog.client.BankLine
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.core.Tx

/**
 * Which recorded operations the waiting lines of a bank are. An operation
 * moves an account once, so it is offered to one line: three equal
 * transfers on near days make three pairs and not nine questions.
 */
internal class Matches(private val books: Books, private val lines: List<BankLine>, private val day: (BankLine) -> LocalDate) {
    /** [sure]: the day is the same too, or the bank told the other side of the transfer at the same time. */
    data class Match(val tx: Tx, val sure: Boolean)

    /** An operation as [line] may be it. The closer the better: the time of the other side, then the day, then a rounded sum. */
    private class Pair(val line: BankLine, val tx: Tx, val rank: Int, val far: Long)

    private val one = HashMap<String, Match>()
    private val several = HashMap<String, List<Tx>>()

    // An operation with the account that it moves: a transfer stands in two statements.
    private val used = books.bank.mapNotNullTo(HashSet()) { l -> l.tx?.let { it to l.account } }
    private val unclear = HashSet<kotlin.Pair<String, String>>()
    private val otherSides = books.bank.filter { it.tx != null }.groupBy { it.tx!! }

    init {
        val byDay = books.operations.groupBy { it.date }
        val pairs = lines.flatMap { pairs(it, byDay) }
        pairs.filter { it.rank == OTHER_SIDE }.sortedBy { it.far }.forEach { if (it.isFree()) take(it, sure = true) }
        for (rank in SAME_DAY until ROUNDED) settle(pairs.filter { it.rank == rank && it.isFree() })
        for ((_, left) in pairs.filter { it.rank == ROUNDED && it.isFree() }.groupBy { it.line.id }) ask(left)
    }

    fun of(l: BankLine): Match? = one[l.id]

    /** The person has to tell which of them it is. */
    fun among(l: BankLine): List<Tx> = several[l.id].orEmpty()

    private fun pairs(l: BankLine, byDay: Map<String, List<Tx>>): List<Pair> = (-DAYS..DAYS).flatMap { far ->
        byDay[day(l).plusDays(far).toString()].orEmpty().filter { (it.id to l.account) !in used }.mapNotNull { t ->
            val sum = moved(t, l.account)?.takeIf { it > 0 == l.amount > 0 } ?: return@mapNotNull null
            val other = otherSides[t.id]?.filter { it.account != l.account && sameTime(it, l, day) }?.minOfOrNull { abs(it.at - l.at) }
            when {
                sum == l.amount && other != null -> Pair(l, t, OTHER_SIDE, other)
                sum == l.amount -> Pair(l, t, SAME_DAY + abs(far).toInt(), abs(far))
                abs(sum - l.amount) <= slack(l) || (paid(t) && ComingModel.near(sum, l.amount)) -> Pair(l, t, ROUNDED, abs(far))
                else -> null
            }
        }
    }

    private fun Pair.key() = tx.id to line.account
    private fun Pair.isFree() = line.id !in one && line.id !in several && key() !in used

    private fun take(p: Pair, sure: Boolean) {
        one[p.line.id] = Match(p.tx, sure)
        used += p.key()
    }

    private fun ask(pairs: List<Pair>) {
        several[pairs.first().line.id] = pairs.sortedBy { it.far }.map { it.tx }.take(MOST)
        unclear += pairs.map { it.key() }
    }

    /** Equal sums equally far away: each group of lines and operations that touch one another is settled on its own. */
    private fun settle(pairs: List<Pair>) {
        val left = pairs.toMutableList()
        while (left.isNotEmpty()) {
            val group = mutableListOf(left.removeAt(0))
            do {
                val more = left.filter { x -> group.any { it.line.id == x.line.id || it.key() == x.key() } }
                left.removeAll(more)
                group += more
            } while (more.isNotEmpty())
            settleGroup(group)
        }
    }

    private fun settleGroup(group: List<Pair>) {
        val found = group.distinctBy { it.key() }.map { it.tx }
        // Operations with nothing to tell them apart may go to the lines in any order.
        if (group.any { it.key() in unclear } || found.map(::looks).distinct().size > 1) {
            group.groupBy { it.line.id }.values.forEach(::ask)
            return
        }
        val name = Inbox.place(found.first().party)
        val here = group.map { it.line }.distinctBy { it.id }
            .sortedWith(compareBy({ name.isEmpty() || Inbox.place(it.description) != name }, { it.at }))
        val sure = group.first().rank == SAME_DAY && here.size <= found.size
        for ((l, t) in here.zip(found)) take(group.first { it.line.id == l.id && it.tx.id == t.id }, sure)
    }

    private fun looks(t: Tx): Any = books.operation(t.id)
        .map { listOf(it.book, it.type, it.date, it.lines, it.party, it.note, it.payer) }.toSet()

    // Confirmed by hand on a reminder, perhaps not to the kopeck.
    private fun paid(t: Tx) = t.id.startsWith(ComingModel.PLANNED)

    // People round what they type: 450 for 449,80.
    private fun slack(l: BankLine) = maxOf(ROUND_SUM, abs(l.amount) / PER_CENT)

    companion object {
        private const val DAYS = 3L
        private const val MOST = 4
        private const val OTHER_SIDE = 0
        private const val SAME_DAY = 1
        private const val ROUNDED = SAME_DAY + DAYS.toInt() + 1
        private const val ROUND_SUM = 100L
        private const val PER_CENT = 100
        private const val SAME_TIME = 15 * 60_000L

        /** What an operation changes on an account; null when nothing. */
        fun moved(t: Tx, account: String): Long? =
            t.lines.filter { it.acc.isAccount && it.acc.id == account }.sumOf { it.amount }.takeIf { it != 0L }

        /** Two sides of one transfer, or a day alone when a bank tells no more. */
        fun sameTime(a: BankLine, b: BankLine, day: (BankLine) -> LocalDate): Boolean =
            if (a.isDayAlone || b.isDayAlone) day(a) == day(b) else abs(a.at - b.at) <= SAME_TIME
    }
}
