package org.vetalguru.moneylog.screens

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.client.Goal
import org.vetalguru.moneylog.client.Saving
import org.vetalguru.moneylog.client.Store
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Rate

/** A purchase to save for, and how far it is. Sums are in its own currency. */
data class GoalView(
    val goal: Goal,
    val saved: Long,
    /** What goes to it in a month: as meant, or as it has gone lately. Zero when nothing does. */
    val pace: Long,
    /** When there will be enough at this pace; null when never. */
    val ready: LocalDate?,
    /** What it takes each month to be in time; null with no day to be ready by. */
    val needed: Long?,
) {
    val left: Long get() = maxOf(0, goal.body.price - saved)
    val part: Float get() = (saved.toFloat() / goal.body.price).coerceIn(0f, 1f)
    val enough: Boolean get() = left == 0L

    /** At this pace it will not be in time. */
    val late: Boolean get() = !enough && goal.body.by != null && (ready == null || ready > LocalDate.parse(goal.body.by))
}

/**
 * What is saved for. Nothing moves when money is put aside: it stays on the
 * accounts, and only less of it is free.
 */
class Goals(private val books: Books, shared: Boolean, private val today: LocalDate) {
    private val book = if (shared) books.family else books.mine
    private val saved: Map<String, List<Saving>> = books.savings.filter { it.book == book }.groupBy { it.body.goal }

    /** Those not bought yet, the most wanted first. */
    val open: List<GoalView> = books.goals.filter { it.book == book && it.body.bought == null }.map(::view)

    /** The ones that were bought, the last one first. */
    val bought: List<Goal> = books.goals.filter { it.book == book && it.body.bought != null }
        .sortedByDescending { g -> books.operation(g.body.bought!!).firstOrNull()?.date.orEmpty() }

    private fun view(g: Goal): GoalView {
        val own = saved[g.id].orEmpty()
        val sum = maxOf(0, own.sumOf { it.body.amount })
        val left = maxOf(0, g.body.price - sum)
        val pace = g.body.monthly ?: lately(own)
        return GoalView(
            g,
            sum,
            pace,
            ready = when {
                left == 0L -> today
                pace <= 0 -> null
                else -> up(left, pace).takeIf { it <= FAR }?.let(today::plusMonths)
            },
            needed = g.body.by?.let { by ->
                // The money of this month still helps, so a day in it counts as a month.
                val months = maxOf(1, ChronoUnit.MONTHS.between(today, LocalDate.parse(by)))
                up(left, months)
            },
        )
    }

    // The last three months, this one included, or as many as there were.
    private fun lately(own: List<Saving>): Long {
        val now = YearMonth.from(today)
        val first = own.firstOrNull()?.let { YearMonth.parse(it.body.date.take(MONTH)) } ?: return 0
        val months = (0L until HABIT).map { now.minusMonths(it) }.filter { it >= first }.map { it.toString() }
        if (months.isEmpty()) return 0
        return maxOf(0, own.filter { it.body.date.take(MONTH) in months }.sumOf { it.body.amount } / months.size)
    }

    private fun up(a: Long, b: Long) = (a + b - 1) / b

    /** Hryvnias that are put aside and not free, at today's rates. */
    val reserved: Long by lazy {
        val rates = Rates(books)
        open.sumOf { v -> rates.worth(v.goal.body.currency, maxOf(0, v.saved)) ?: 0 }
    }

    /** Hryvnias that all goals take in a month. */
    val perMonth: Long by lazy {
        val rates = Rates(books)
        open.filterNot { it.enough }.sumOf { v -> rates.worth(v.goal.body.currency, minOf(v.pace, v.left)) ?: 0 }
    }

    companion object {
        private const val MONTH = 7
        private const val HABIT = 3L

        /** A hundred years: as good as never. */
        private const val FAR = 1200L

        /** Puts [amount] aside, or takes it back when it is below zero. Returns how to undo it, or null when that much is not there. */
        fun put(store: Store, goal: Goal, amount: Long, day: LocalDate): (() -> Unit)? {
            val saved = store.books.savings.filter { it.body.goal == goal.id }.sumOf { it.body.amount }
            if (amount == 0L || saved + amount < 0) return null
            val s = Saving(store.newOperationId(), goal.book, org.vetalguru.moneylog.client.SavingBody(goal.id, day.toString(), amount))
            store.save(s)
            return { store.delete(s) }
        }

        /** The purchase as the entry screen would have it typed: what it costs, whose it is and what for. */
        fun entry(books: Books, goal: Goal, empty: Entry): Entry {
            val b = goal.body
            val mine = Catalog.paying(books)
            val same = mine.find { it.currency == b.currency }
            // Without an account in its currency it is paid in hryvnias, at the last known rate.
            val source = same ?: mine.find { it.currency == Currency.BASE }
            val price = if (same != null) b.price else Rates(books).of(b.currency)?.let { Rate(b.currency, it.rate).valueOf(b.price) }
            return empty.inMode(Mode.EXPENSE).copy(
                amount = price?.let { Entry.typed(it, same?.currency ?: Currency.BASE) }.orEmpty(),
                source = source?.let { Source.From(it.id) },
                rate = if (same == null || b.currency == Currency.BASE) "" else Accounts.lastRate(books, b.currency),
                whose = if (goal.book == books.family) Whose.SHARED else Whose.MINE,
                party = b.name,
                fresh = true,
            )
        }

        /** It is bought: what was put aside is free again, since the money is spent. */
        fun buy(store: Store, goal: Goal, operation: String) = store.save(goal.copy(body = goal.body.copy(bought = operation)))
    }
}
