package org.vetalguru.moneylog.screens

import java.time.LocalDate
import java.time.YearMonth
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.client.Category
import org.vetalguru.moneylog.client.Settings
import org.vetalguru.moneylog.client.Store
import org.vetalguru.moneylog.core.TxType

/** How the spending of a category goes against its limit. */
enum class Pace { FINE, FAST, OVER }

/** A category with a limit, in kopecks. */
data class LimitLine(val category: String, val limit: Long, val spent: Long, val pace: Pace) {
    val left: Long get() = limit - spent
}

/** A category in the plan of a month: what it may cost, and what it usually does. */
data class PlanLine(val category: Category, val limit: Long?, val usual: Long)

/**
 * The limits of one book: mine or the family's. A limit holds from its
 * month on, until another one replaces it; past months keep theirs. A
 * purchase for the family counts against the family's limit on the day it
 * was made, whoever paid and whenever it is compensated.
 */
class Budget(private val books: Books, private val shared: Boolean, val month: String, private val today: LocalDate = LocalDate.now()) {
    private val book = if (shared) books.family else books.mine
    private val scope = if (shared) Scope.SHARED else Scope.MINE
    private val spending = Catalog.categories(books, income = false, hidden = true)
    private val year = YearMonth.parse(month)

    /** Sums by category for each month that is needed, counted once. */
    private val spentIn = HashMap<String, Map<String, Long>>()

    /** Spent in [m] by category. */
    fun spent(m: String): Map<String, Long> = spentIn.getOrPut(m) { Operations.spentByCategory(books, scope, m) }

    fun limit(category: String, m: String = month): Long? = history(category).lastOrNull { it.first <= m }?.second?.takeIf { it > 0 }

    private fun history(category: String): List<Pair<String, Long>> = parse(books.setting(book, KEY + category))

    /** Categories with a limit: what is closest to its end comes first. */
    val lines: List<LimitLine> by lazy {
        spending.mapNotNull { c ->
            val limit = limit(c.id) ?: return@mapNotNull null
            val spent = spent(month)[c.id] ?: 0
            LimitLine(c.id, limit, spent, pace(limit, spent))
        }.sortedBy { it.left.toDouble() / it.limit }
    }

    /** Spent this month where there is no limit, largest first. */
    val free: List<Pair<String, Long>> by lazy {
        spent(month).filter { (c, sum) -> sum != 0L && limit(c) == null }.toList().sortedByDescending { it.second }
    }

    val limits: Long get() = lines.sumOf { it.limit }
    val left: Long get() = lines.sumOf { it.left }

    /** The part of the month that has passed, today included: 0 before it, 1 after it. */
    val passed: Double = when {
        year < YearMonth.from(today) -> 1.0
        year > YearMonth.from(today) -> 0.0
        else -> today.dayOfMonth.toDouble() / year.lengthOfMonth()
    }

    /** What is left, spread over the days that are left, today included. Null when nothing or no day is. */
    val perDay: Long? get() {
        if (year != YearMonth.from(today) || left <= 0) return null
        return left / (year.lengthOfMonth() - today.dayOfMonth + 1)
    }

    private fun pace(limit: Long, spent: Long) = when {
        spent > limit -> Pace.OVER
        spent > limit * passed && passed < 1.0 && passed > 0.0 -> Pace.FAST
        else -> Pace.FINE
    }

    // --- The plan --------------------------------------------------------

    /** Every category in use, those with a limit or a habit first. */
    val plan: List<PlanLine> by lazy {
        spending.filter { !it.hidden || limit(it.id) != null }.map { PlanLine(it, limit(it.id), usual { m -> spent(m)[it.id] ?: 0 }) }
            .sortedByDescending { maxOf(it.limit ?: 0, it.usual) }
    }

    /** What usually comes into this book in a month, less the share that goes to the family. In the first month: what has come. */
    val usualIncome: Long by lazy { if (before.isEmpty()) maxOf(0, income(YearMonth.from(today).toString())) else usual { m -> income(m) } }

    /** What the plan leaves without a purpose. */
    val unplanned: Long get() = usualIncome - limits

    // The three months before this one that are over and have records.
    private val before: List<String> by lazy {
        val last = minOf(year, YearMonth.from(today)).minusMonths(1)
        val first = books.operations.lastOrNull()?.let { YearMonth.parse(it.date.take(MONTH)) } ?: return@lazy emptyList()
        (0L until HABIT).map { last.minusMonths(it) }.filter { it >= first }.map { it.toString() }
    }

    private fun usual(sum: (String) -> Long): Long = if (before.isEmpty()) 0 else maxOf(0, before.sumOf(sum) / before.size)

    /** What came into this book in [m], less the share that went to the family. */
    fun income(m: String): Long {
        val income = Catalog.categories(books, income = true, hidden = true).map { it.id }.toSet()
        val lines = books.operations(book ?: return 0).filter { it.date.startsWith(m) }
            .filter { it.type == TxType.INCOME || it.type == TxType.GIFT }.flatMap { it.lines }
        return -lines.filter { (it.acc.isCategory && it.acc.id in income) || it.acc.key.startsWith(GIVEN) }.sumOf { it.value }
    }

    companion object {
        private const val KEY = "limit-"
        private const val GIVEN = "s:given:"
        private const val MONTH = 7
        private const val HABIT = 3L
        private const val KEPT = 100

        /** Sets the limit of a category from [month] on; null or zero takes it away from then on. */
        fun set(store: Store, shared: Boolean, category: String, month: String, limit: Long?) {
            val book = (if (shared) store.books.family else store.books.mine) ?: return
            val key = KEY + category
            if (key.length > Settings.MAX_NAME) return
            val before = parse(store.books.setting(book, key)).filter { it.first != month }
            val next = (before + (month to (limit ?: 0))).sortedBy { it.first }
            // The same limit twice in a row says nothing new.
            val short = next.filterIndexed { i, x -> i == 0 || next[i - 1].second != x.second }.takeLast(KEPT)
            store.setSetting(book, key, short.joinToString(";") { "${it.first}:${it.second}" })
        }

        /** Sets the limit for [month] alone: the next one goes on as before. */
        fun setOnly(store: Store, shared: Boolean, category: String, month: String, limit: Long?) {
            val budget = Budget(store.books, shared, month)
            val next = YearMonth.parse(month).plusMonths(1).toString()
            val after = budget.limit(category, next)
            set(store, shared, category, month, limit)
            if (Budget(store.books, shared, next).limit(category) != after) set(store, shared, category, next, after)
        }

        // `2026-12:800000;2027-02:900000`: from which month, how many kopecks.
        private fun parse(s: String?): List<Pair<String, Long>> = s.orEmpty().split(';').mapNotNull { x ->
            val (m, sum) = x.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
            m to (sum.toLongOrNull() ?: return@mapNotNull null)
        }
    }
}
