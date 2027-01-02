package org.vetalguru.moneylog.screens

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.BankLine
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.client.MonoAccount
import org.vetalguru.moneylog.client.MonoLink
import org.vetalguru.moneylog.core.Tx
import org.vetalguru.moneylog.core.TxType

/** Why the books and the bank may say different sums. */
enum class Why {
    /** The bank has it, and it waits to be sorted. */
    WAITING,

    /** The person said that it needs no record. */
    SKIPPED,

    /** It is recorded with another sum. */
    SUM,

    /** It is recorded, and the bank has no such line. */
    NOT_IN_BANK,

    /** The bank's balance moved with no line for it. */
    GAP,

    /** The sums were different on the first day already. */
    START,

    /** A jar, of which the bank tells no more than what is in it. */
    JAR,
}

/** One thing that makes the books say more, or less when [sum] is below zero, than the bank. */
data class Difference(val why: Why, val sum: Long, val date: LocalDate, val line: BankLine? = null, val operation: OperationRow? = null)

/** An account here beside the same one at the bank. The [differences] add up to [by]. */
data class BankCheck(
    /** What the books say, and what the bank says without the [limit] that it lends. */
    val books: Long,
    val bank: Long,
    val limit: Long,
    /** The day of the bank's sum. */
    val day: LocalDate,
    /** From this day on everything is compared; null for a jar, of which the bank tells only a sum. */
    val from: LocalDate?,
    val differences: List<Difference>,
    /** Payments whose sum may still change. */
    val held: Int,
) {
    val by: Long get() = books - bank

    /** What is left when all that waits is sorted. */
    val afterSorting: Long get() = by - of(Why.WAITING).sumOf { it.sum }

    /** The day since which the sums have differed without a break. */
    val since: LocalDate? = run {
        var sum = 0L
        var day: LocalDate? = null
        for (d in differences) {
            if (sum == 0L) day = d.date
            sum += d.sum
        }
        day.takeIf { sum != 0L }
    }

    fun of(why: Why): List<Difference> = differences.filter { it.why == why }

    companion object {
        /** Null while the bank has not said a balance. Nothing in the books is changed by looking. */
        fun of(
            books: Books,
            a: Account,
            mono: MonoAccount,
            link: MonoLink,
            balances: Map<String, Long>,
            zone: ZoneId = ZoneId.systemDefault(),
        ): BankCheck? = Checking(books, a, mono, link, balances, zone).result()
    }
}

private class Checking(
    private val books: Books,
    private val a: Account,
    private val mono: MonoAccount,
    link: MonoLink,
    private val balances: Map<String, Long>,
    private val zone: ZoneId,
) {
    // What the person said last is the beginning: what was missing before it is in that sum.
    private val said = books.said.values.filter { it.account == a.id }.maxByOrNull { it.at }
    private val begin = maxOf(said?.at ?: 0, link.have * MS)
    private val isSaid = said != null && said.at == begin
    private val firstDay = day(begin)

    private val times = books.bank.filter { it.account == a.id && it.tx != null && !it.isDayAlone }.associate { it.tx to it.at }
    private val lines = inOrder(books.bank.filter { it.account == a.id && it.at >= begin })

    fun result(): BankCheck? {
        val (bank, day) = now() ?: return null
        val all = oneAgain(ofLines(), notInBank()) + gaps()
        val rest = books.balance(a) - bank - all.sumOf { it.sum }
        // The bank gave another limit in between: its sums moved, and nobody's money did.
        val limit = all.find { it.why == Why.GAP && it.sum == -rest }
        val differences = when {
            rest == 0L -> all
            limit != null -> all - limit
            else -> all + Difference(Why.START, rest, firstDay)
        }
        val sorted = differences.sortedWith(compareBy({ it.date }, { it.why != Why.START }))
        return BankCheck(books.balance(a), bank, mono.limit, day, firstDay, sorted, lines.count { it.hold })
    }

    private fun day(at: Long): LocalDate = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()

    /** The bank's sum without what it lends, and its day. */
    private fun now(): Pair<Long, LocalDate>? {
        val last = lines.indexOfLast { it.id in balances }
        if (last >= 0) return own(balances.getValue(lines[last].id)) + lines.drop(last + 1).sumOf { it.amount } to day(lines.last().at)
        // No line has a balance: they are of an older version, or there are none.
        val sum = mono.balance ?: return null
        return sum - mono.limit + lines.filter { it.at > mono.at * MS }.sumOf { it.amount } to day(mono.at * MS)
    }

    // The account's sum has the limit in it. That a line's has it too is not in the bank's
    // papers, so the two are compared as they were when the bank was asked.
    private fun own(sum: Long): Long {
        val then = lines.lastOrNull { it.at <= mono.at * MS }?.let { balances[it.id] }
        val without = mono.limit != 0L && mono.balance != null && then == mono.balance!! - mono.limit
        return if (without) sum else sum - mono.limit
    }

    /** Lines of one second in the order that their balances tell. */
    private fun inOrder(all: List<BankLine>): List<BankLine> {
        var now: Long? = null
        return all.groupBy { it.at }.toSortedMap().values.flatMap { same ->
            val left = same.sortedBy { it.id }.toMutableList()
            List(same.size) {
                val next = left.find { l -> balances[l.id].let { it != null && it - l.amount == now } }
                    // The first of them comes after none of the others.
                    ?: left.find { l -> left.none { o -> o !== l && balances[o.id] == balances[l.id]?.minus(l.amount) } } ?: left.first()
                left -= next
                now = balances[next.id] ?: now?.plus(next.amount)
                next
            }
        }
    }

    private fun ofLines(): List<Difference> {
        val seen = HashSet<String>()
        return lines.mapNotNull { l ->
            val t = l.tx?.let(books::operation)?.takeIf { it.isNotEmpty() }
            // Two lines cannot be one operation: the second is as good as not recorded.
            val moved = if (t != null && seen.add(l.tx!!)) t.firstNotNullOfOrNull { Matches.moved(it, a.id) } ?: 0 else 0
            val why = when {
                t != null -> Why.SUM
                l.skip -> Why.SKIPPED
                else -> Why.WAITING
            }
            Difference(why, moved - l.amount, day(l.at), l, t?.let { Operations.row(books, it, Scope.ALL) }).takeIf { it.sum != 0L }
        }
    }

    /** One transfer to the family may pass on the shares of several incomes: in the books these are several operations. */
    private fun oneAgain(lines: List<Difference>, others: List<Difference>): List<Difference> {
        val left = others.toMutableList()
        val out = lines.filterNot { d ->
            val day = d.operation?.takeIf { d.why == Why.SUM && it.type in PASSED }?.date ?: return@filterNot false
            val rest = adding(left.filter { it.operation!!.type in PASSED && it.operation.date == day }.take(MOST), -d.sum)
            rest?.let(left::removeAll) ?: false
        }
        return out + left
    }

    /** Those of [all] that add up to [sum]. */
    private fun adding(all: List<Difference>, sum: Long): List<Difference>? = when {
        sum == 0L -> emptyList()
        all.isEmpty() -> null
        else -> adding(all.drop(1), sum - all[0].sum)?.let { listOf(all[0]) + it } ?: adding(all.drop(1), sum)
    }

    private fun notInBank(): List<Difference> {
        val told = books.bank.filter { it.account == a.id }.mapNotNullTo(HashSet()) { it.tx }
        return books.operations(a.book).filter { it.type != TxType.OPENING && it.id !in told && it.id !in books.said && !isBefore(it) }
            .mapNotNull { t ->
                val sum = Matches.moved(t, a.id) ?: return@mapNotNull null
                val row = Operations.row(books, books.operation(t.id), Scope.ALL)
                Difference(Why.NOT_IN_BANK, sum, LocalDate.parse(t.date), operation = row)
            }
    }

    private fun isBefore(t: Tx) = if (isSaid) said!!.includes(t, times[t.id]) else LocalDate.parse(t.date) < firstDay

    /** The bank's own sums, from one line to the next. */
    private fun gaps(): List<Difference> {
        val out = ArrayList<Difference>()
        var now: Long? = null
        for (l in lines) {
            val next = balances[l.id]
            val due = now?.plus(l.amount)
            if (due != null && next != null && due != next) out += Difference(Why.GAP, due - next, day(l.at), l)
            now = next ?: due
        }
        return out
    }

    private companion object {
        val PASSED = setOf(TxType.PLEDGE, TxType.GIVE_BACK, TxType.GIFT)
        const val MOST = 12
        const val MS = 1000L
    }
}
