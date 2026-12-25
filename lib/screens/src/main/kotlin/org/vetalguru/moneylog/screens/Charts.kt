package org.vetalguru.moneylog.screens

import java.time.LocalDate
import java.time.YearMonth
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.TxType

data class MonthBar(val month: String, val spending: Long, val income: Long)

/** A category in a month beside what is usual for it. */
data class CategoryBar(val category: String, val sum: Long, val usual: Long)

/** The spending of a month, summed up day by day; [plan] is all its limits, null with none. */
data class PaceLine(val month: String, val byDay: List<Long>, val days: Int, val plan: Long?)

/** What there was at the end of a month, in kopecks at the rates known by then. */
data class WealthPoint(val month: String, val sum: Long, val byKind: Map<AccountType, Long> = emptyMap())

/** How far back the categories are summed up, ending with the picked month. */
enum class Period(val months: Long) {
    MONTH(months = 1),
    QUARTER(months = 3),
    YEAR(months = 12),
    ALL(months = Long.MAX_VALUE),
}

/** What the charts show for one book, counted from the records each time. */
class Charts(private val books: Books, private val shared: Boolean, private val today: LocalDate, yearsBack: Int = 0) {
    private val book = if (shared) books.family else books.mine
    private val now = YearMonth.from(today)
    private val budget = Budget(books, shared, now.toString(), today)
    private val first = books.operations.lastOrNull()?.let { YearMonth.parse(it.date.take(MONTH)) } ?: now

    private val until = now.minusYears(yearsBack.toLong())

    /** There are records from before the shown year. */
    val hasOlder: Boolean = first <= until.minusMonths(SHOWN)

    /** A year, or as much of it as there are records for; oldest first. */
    val months: List<String> = (0L until SHOWN).map { until.minusMonths(it) }.filter { it >= first || it == until }
        .map { it.toString() }.reversed()

    val bars: List<MonthBar> by lazy { months.map { MonthBar(it, budget.spent(it).values.sum(), budget.income(it)) } }

    fun categories(month: String): List<CategoryBar> {
        val usual = Budget(books, shared, month, today).plan.associate { it.category.id to it.usual }
        val spent = budget.spent(month)
        return (spent.keys + usual.filter { it.value > 0 }.keys).map { CategoryBar(it, maxOf(0, spent[it] ?: 0), usual[it] ?: 0) }
            .filter { it.sum > 0 || it.usual > 0 }.sortedByDescending { it.sum }
    }

    /** The months of [period] that have records, the picked one last. */
    private fun months(month: String, period: Period): List<String> {
        val last = YearMonth.parse(month)
        return generateSequence(last) {
            it.minusMonths(1)
        }.takeWhile { it == last || (it >= first && it > last.back(period)) }.map { it.toString() }.toList()
    }

    private fun YearMonth.back(period: Period) = if (period == Period.ALL) first.minusMonths(1) else minusMonths(period.months)

    /** The categories of more than a month; what is usual is told for a single month only. */
    fun categories(month: String, period: Period): List<CategoryBar> {
        if (period == Period.MONTH) return categories(month)
        val sums = HashMap<String, Long>()
        for (m in months(month, period)) budget.spent(m).forEach { (c, sum) -> sums.merge(c, sum, Long::plus) }
        return sums.filterValues { it > 0 }.map { CategoryBar(it.key, it.value, 0) }.sortedByDescending { it.sum }
    }

    fun pace(month: String): PaceLine {
        val m = YearMonth.parse(month)
        val last = if (m == now) today.dayOfMonth else m.lengthOfMonth()
        val scope = if (shared) Scope.SHARED else Scope.MINE
        val byDay = Operations.spentByDay(books, scope, month)
        var sum = 0L
        return PaceLine(
            month,
            (1..last).map { day ->
                sum += byDay[day] ?: 0
                sum
            },
            m.lengthOfMonth(),
            Budget(books, shared, month, today).limits.takeIf { it > 0 },
        )
    }

    /** Everything the book holds. An old month keeps its own rate of a currency. */
    val wealth: List<WealthPoint> by lazy {
        val txs = books.operations(book ?: return@lazy emptyList()).sortedBy { it.date }
        val held = HashMap<Pair<AccountType, Currency>, Long>()
        val kinds = books.accounts.associate { it.id to it.type }
        val rates = Rates(books)
        var next = 0
        months.map { m ->
            while (next < txs.size && txs[next].date.take(MONTH) <= m) {
                for (l in txs[next++].lines) {
                    if (!l.acc.isAccount) continue
                    held.merge((kinds[l.acc.id] ?: AccountType.OTHER) to l.currency, l.amount, Long::plus)
                }
            }
            val byKind = held.entries.groupingBy { it.key.first }.fold(0L) { sum, (k, held) -> sum + (rates.worth(k.second, held, m) ?: 0) }
            WealthPoint(m, byKind.values.sum(), byKind.filterValues { it != 0L }.toSortedMap())
        }
    }

    companion object {
        const val SHOWN = 12L
        private const val MONTH = 7
    }
}
